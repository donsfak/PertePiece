import { beforeEach, test } from 'node:test'
import assert from 'node:assert/strict'
import { createClient } from '@supabase/supabase-js'
import { changerStatut, changerStatutEtPhoto, statutDe } from './statuts.js'

// Le vrai client Supabase, face à un faux serveur qui garde une seule déclaration
let ligne, envois, client

const json = (corps, status = 200) =>
  new Response(JSON.stringify(corps), { status, headers: { 'content-type': 'application/json' } })

beforeEach(() => {
  ligne = { id: 'd1', status: 'EN_TRAITEMENT', admin_comment: null, description: 'Taxi' }
  envois = []
  client = createClient('https://exemple.invalid', 'cle-anonyme', {
    global: {
      fetch: async (adresse, { method, body }) => {
        const filtres = new URL(adresse).searchParams
        assert.equal(method, 'PATCH')
        envois.push(JSON.parse(body))
        if (filtres.get('id') !== `eq.${ligne.id}` || filtres.get('status') !== `eq.${ligne.status}`) return json([])
        Object.assign(ligne, JSON.parse(body))
        return json([ligne])
      }
    },
    auth: { persistSession: false, autoRefreshToken: false }
  })
})

test('chaque statut de la base a son libellé et sa couleur', () => {
  const affiches = ['EN_ATTENTE', 'EN_TRAITEMENT', 'VALIDEE', 'REJETEE', 'RETROUVE']
    .map(code => [statutDe(code).libelle, statutDe(code).badge])

  assert.deepEqual(affiches, [
    ['En attente', 'badge-warning'], ['En traitement', 'badge-info'], ['Validée', 'badge-success'],
    ['Rejetée', 'badge-danger'], ['Retrouvé', 'badge-success']
  ])
})

test('un statut inconnu n\'est pas affiché « En attente » et ne propose rien', () => {
  for (const code of ['VALIDE', 'toString', null, undefined]) {
    assert.equal(statutDe(code).libelle, 'Statut inconnu')
    assert.deepEqual(statutDe(code).suivants, [])
  }
})

test('les changements proposés sont ceux que la base accepte', () => {
  const permis = ['EN_ATTENTE', 'EN_TRAITEMENT', 'VALIDEE', 'REJETEE', 'RETROUVE']
    .flatMap(avant => statutDe(avant).suivants.map(apres => `${avant}>${apres}`))

  // Même liste que dans supabase/tests/statuts.sql
  assert.deepEqual(permis, [
    'EN_ATTENTE>EN_TRAITEMENT', 'EN_ATTENTE>RETROUVE',
    'EN_TRAITEMENT>VALIDEE', 'EN_TRAITEMENT>REJETEE', 'EN_TRAITEMENT>RETROUVE',
    'VALIDEE>EN_TRAITEMENT', 'VALIDEE>RETROUVE',
    'REJETEE>EN_TRAITEMENT', 'REJETEE>RETROUVE'
  ])
})

test('un rejet enregistre le motif, sans espaces autour', async () => {
  const recue = await changerStatut(client, { id: 'd1', status: 'EN_TRAITEMENT' }, 'REJETEE', '  Photo illisible \n')

  assert.deepEqual(envois, [{ status: 'REJETEE', admin_comment: 'Photo illisible' }])
  assert.equal(recue.description, 'Taxi') // La ligne de la base, pas la copie affichée
})

test('un rejet sans motif n\'est pas envoyé', async () => {
  for (const motif of [undefined, '', ' \n ']) {
    await assert.rejects(changerStatut(client, ligne, 'REJETEE', motif), /demande un motif/)
  }
  assert.deepEqual(envois, [])
})

test('reprendre le traitement efface le motif, marquer retrouvé n\'y touche pas', async () => {
  ligne = { id: 'd1', status: 'REJETEE', admin_comment: 'Photo illisible' }

  await changerStatut(client, { ...ligne }, 'EN_TRAITEMENT')
  await changerStatut(client, { ...ligne }, 'RETROUVE')

  assert.deepEqual(envois, [{ status: 'EN_TRAITEMENT', admin_comment: null }, { status: 'RETROUVE' }])
})

test('si le statut a changé depuis l\'affichage, rien n\'est écrasé et l\'admin est prévenu', async () => {
  ligne.status = 'RETROUVE'

  await assert.rejects(changerStatut(client, { id: 'd1', status: 'EN_TRAITEMENT' }, 'VALIDEE'), /a changé entre-temps/)
  assert.equal(ligne.status, 'RETROUVE')
})

test('un refus de la base remonte avec son message', async () => {
  const refus = createClient('https://exemple.invalid', 'cle-anonyme', {
    global: { fetch: async () => json({ code: '42501', message: 'Changement refusé' }, 403) },
    auth: { persistSession: false, autoRefreshToken: false }
  })

  await assert.rejects(changerStatut(refus, ligne, 'VALIDEE'), { message: 'Changement refusé' })
})

// Même déclaration, avec une photo : `photo` dit ce que répond le stockage
const CHEMIN = '11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa.jpg'
const NOUVEAU_CHEMIN = CHEMIN.replaceAll('a', 'b')

function clientAvecPhoto(photo, cheminEnBase = CHEMIN) {
  const appels = []
  const avecPhoto = createClient('https://exemple.invalid', 'cle-anonyme', {
    global: {
      fetch: async (adresse, { method, body }) => {
        const recu = JSON.parse(body)
        if (!new URL(adresse).pathname.includes('/object/sign/')) {
          appels.push(method)
          return json([{ ...recu, id: 'd1', image_url: cheminEnBase }])
        }
        appels.push(...recu.paths)
        if (photo === 'refus') return json({ message: 'refus' }, 500)
        return json(recu.paths.map(path => ({
          path, signedURL: photo === 'absente' ? null : `/object/sign/declarations/${path}?token=neuf`, error: null
        })))
      }
    },
    auth: { persistSession: false, autoRefreshToken: false }
  })
  return { client: avecPhoto, appels }
}

test('la mise en traitement redemande le lien, même si le chemin n\'a pas changé', async () => {
  for (const status of ['EN_ATTENTE', 'VALIDEE', 'REJETEE']) {
    const { client, appels } = clientAvecPhoto('presente')

    const { ligne, liens } = await changerStatutEtPhoto(client, { id: 'd1', status, image_url: CHEMIN }, 'EN_TRAITEMENT')

    assert.equal(ligne.status, 'EN_TRAITEMENT')
    assert.match(liens[CHEMIN], /token=neuf$/)
    assert.deepEqual(appels, ['PATCH', CHEMIN]) // Après le changement : la photo est alors figée
  }
})

test('une photo effacée ou illisible retire l\'ancien lien au lieu de le laisser affiché', async (t) => {
  t.mock.method(console, 'error', () => {})
  for (const [photo, photoIllisible] of [['absente', false], ['refus', true]]) {
    const { client } = clientAvecPhoto(photo)

    const resultat = await changerStatutEtPhoto(client, { id: 'd1', status: 'EN_ATTENTE', image_url: CHEMIN }, 'EN_TRAITEMENT')

    assert.equal(resultat.ligne.status, 'EN_TRAITEMENT') // Le statut, lui, est bien enregistré
    assert.deepEqual({ ancien: 'x', [CHEMIN]: 'vieux', ...resultat.liens }, { ancien: 'x', [CHEMIN]: undefined })
    assert.equal(resultat.photoIllisible, photoIllisible)
  }
})

test('les autres changements ne redemandent un lien que si la photo a changé', async () => {
  const depart = { id: 'd1', status: 'EN_TRAITEMENT', image_url: CHEMIN }

  const meme = clientAvecPhoto('presente')
  assert.deepEqual((await changerStatutEtPhoto(meme.client, depart, 'VALIDEE')).liens, {})
  assert.deepEqual(meme.appels, ['PATCH'])

  const autre = clientAvecPhoto('presente', NOUVEAU_CHEMIN)
  assert.match((await changerStatutEtPhoto(autre.client, depart, 'RETROUVE')).liens[NOUVEAU_CHEMIN], /token=neuf$/)
})

test('sans photo, la mise en traitement ne demande aucun lien', async () => {
  const { client, appels } = clientAvecPhoto('presente', null)

  assert.deepEqual((await changerStatutEtPhoto(client, { id: 'd1', status: 'EN_ATTENTE', image_url: null }, 'EN_TRAITEMENT')).liens, {})
  assert.deepEqual(appels, ['PATCH'])
})
