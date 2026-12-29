import { beforeEach, test } from 'node:test'
import assert from 'node:assert/strict'
import { createClient } from '@supabase/supabase-js'
import { changerStatut, statutDe } from './statuts.js'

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
