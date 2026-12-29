import { beforeEach, test } from 'node:test'
import assert from 'node:assert/strict'
import { createClient } from '@supabase/supabase-js'
import { creerRenouvellement, demanderLiens, estCheminPhoto, supprimerCompte, supprimerDeclaration } from './photos.js'

// Le vrai client Supabase, face à un faux serveur en mémoire
const AWA = '11111111-1111-4111-8111-111111111111'
const PHOTO = `${AWA}/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa.jpg`
const REMPLACEE = `${AWA}/cccccccc-cccc-4ccc-8ccc-cccccccccccc.jpg`

let serveur, client

const json = (corps, status = 200) =>
  new Response(JSON.stringify(corps), { status, headers: { 'content-type': 'application/json' } })

async function repondre(adresse, { method, body }) {
  const { pathname } = new URL(adresse)
  const recu = body ? JSON.parse(body) : null
  serveur.appels.push(`${method} ${pathname}`)
  if (pathname.includes('/object/sign/')) {
    serveur.duree = recu.expiresIn
    return json(recu.paths.map(path => serveur.photos.has(path)
      ? { path, signedURL: `/object/sign/declarations/${path}?token=t`, error: null }
      : { path, signedURL: null, error: 'introuvable' }))
  }
  if (pathname.includes('/object/list/')) {
    if (serveur.coupure) throw new TypeError('coupure')
    return json([...serveur.photos].filter(p => p.startsWith(`${recu.prefix}/`))
      .map(p => ({ name: p.split('/')[1] }))
      .filter(p => p.name.includes(recu.search ?? '')).slice(0, 2)) // Petites pages, pour tester la boucle
  }
  if (pathname.startsWith('/storage/')) {
    if (!serveur.refuseEffacement) recu.prefixes.forEach(p => serveur.photos.delete(p))
    return json([])
  }
  if (pathname.endsWith('/rpc/delete_user_account')) {
    serveur.compte = false
    return json(null)
  }
  if (method === 'DELETE') {
    if (!serveur.refuseSuppression) serveur.declaration = null
    return new Response(null, { status: 204 })
  }
  return json(serveur.declaration ? [serveur.declaration] : [])
}

beforeEach(() => {
  serveur = { photos: new Set([PHOTO]), declaration: { image_url: PHOTO }, compte: true, appels: [] }
  client = createClient('https://exemple.invalid', 'cle-anonyme', {
    global: { fetch: repondre },
    auth: { persistSession: false, autoRefreshToken: false }
  })
})

test('les liens durent 10 minutes et les anciennes adresses web sont ignorées', async () => {
  const liens = await demanderLiens(client, [PHOTO, REMPLACEE, 'https://exemple.invalid/img-1.jpg', null])

  assert.deepEqual(Object.keys(liens), [PHOTO])
  assert.match(liens[PHOTO], /^https:\/\/exemple\.invalid\/storage\/v1\/object\/sign\/declarations\/.*token=t$/)
  assert.equal(serveur.duree, 600)
})

test('sans photo, aucun lien n\'est demandé', async () => {
  assert.deepEqual(await demanderLiens(client, [null]), {})
  assert.deepEqual(serveur.appels, [])
  assert.equal(estCheminPhoto(`${AWA}/x.svg`), false)
})

test('un lien expiré est redemandé une seule fois, puis à nouveau après un succès', async () => {
  let demandes = 0
  const renouvellement = creerRenouvellement(async () => `lien-${++demandes}`)

  assert.equal(await renouvellement.apresEchec(), 'lien-1')
  assert.equal(await renouvellement.apresEchec(), null)
  renouvellement.apresSucces()
  assert.equal(await renouvellement.apresEchec(), 'lien-2')
})

test('si le nouveau lien est refusé, la photo est abandonnée sans planter', async (t) => {
  t.mock.method(console, 'error', () => {})
  const renouvellement = creerRenouvellement(async () => { throw new Error('refus') })

  assert.equal(await renouvellement.apresEchec(), null)
})

test('« Réessayer » redemande toujours un lien, même après un abandon', async (t) => {
  t.mock.method(console, 'error', () => {})
  const reponses = [new Error('coupure'), new Error('coupure'), 'lien-2', 'lien-3']
  let demandes = 0
  const renouvellement = creerRenouvellement(async () => {
    const reponse = reponses[demandes++]
    if (reponse instanceof Error) throw reponse
    return reponse
  })
  assert.equal(await renouvellement.apresEchec(), null)
  assert.equal(await renouvellement.apresEchec(), null)
  assert.equal(demandes, 1) // Abandon : plus aucune demande automatique

  assert.equal(await renouvellement.reessayer(), null) // Toujours coupé
  assert.equal(await renouvellement.reessayer(), 'lien-2')
  assert.equal(await renouvellement.apresEchec(), null) // Le lien vient d'être demandé : pas de boucle
  assert.equal(await renouvellement.reessayer(), 'lien-3')
  assert.equal(demandes, 4)
})

test('supprimer une déclaration efface aussi sa photo, telle que le serveur la connaît', async () => {
  serveur.photos = new Set([REMPLACEE])
  serveur.declaration = { image_url: REMPLACEE }

  await supprimerDeclaration(client, 'd1')

  assert.equal(serveur.photos.size, 0)
  assert.equal(serveur.declaration, null)
})

test('si la photo ne s\'efface pas, la déclaration est gardée avec un message clair', async () => {
  serveur.refuseEffacement = true
  await assert.rejects(supprimerDeclaration(client, 'd1'), /La déclaration est conservée/)
  assert.ok(serveur.declaration)

  serveur.refuseEffacement = false
  serveur.coupure = true
  await assert.rejects(supprimerDeclaration(client, 'd1'), /La déclaration est conservée/)
  assert.ok(serveur.declaration)
})

test('un refus silencieux de la base est signalé', async () => {
  serveur.refuseSuppression = true
  await assert.rejects(supprimerDeclaration(client, 'd1'), /n'a pas pu être supprimée/)
})

test('une déclaration avec une ancienne adresse web se supprime sans toucher au stockage', async () => {
  serveur.declaration = { image_url: 'https://exemple.invalid/img-1.jpg' }

  await supprimerDeclaration(client, 'd1')

  assert.equal(serveur.declaration, null)
  assert.equal(serveur.appels.some(a => a.includes('/storage/')), false)
})

test('supprimer un compte efface toutes ses photos, et seulement les siennes', async () => {
  const autre = PHOTO.replaceAll('1', '2')
  serveur.photos = new Set([autre, ...['a', 'b', 'c', 'd', 'e'].map(l => `${AWA}/${l}.jpg`)])

  await supprimerCompte(client, AWA)

  assert.deepEqual([...serveur.photos], [autre])
  assert.equal(serveur.compte, false)
})

test('si les photos ne s\'effacent pas, le compte est gardé avec un message clair', async () => {
  serveur.refuseEffacement = true

  await assert.rejects(supprimerCompte(client, AWA), /Le compte est conservé/)
  assert.equal(serveur.compte, true)
})
