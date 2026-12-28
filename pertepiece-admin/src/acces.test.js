import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createClient } from '@supabase/supabase-js'
import { accesSuivant, verifierAcces } from './acces.js'

const KOFFI = '22222222-2222-4222-8222-222222222222'
const ADMIN = '99999999-9999-4999-8999-999999999999'

// Un admin voit tous les profils : le faux serveur applique donc le filtre demandé
const PROFILS = [
  { id: KOFFI, full_name: 'Koffi Fictif', role: 'CITOYEN' },
  { id: ADMIN, full_name: 'Admin Fictif', role: 'ADMIN' }
]

const client = (repondre) => createClient('https://exemple.invalid', 'cle-anonyme', {
  global: { fetch: async (adresse) => repondre(new URL(adresse).searchParams) },
  auth: { persistSession: false, autoRefreshToken: false }
})
const json = (corps, status = 200) =>
  new Response(JSON.stringify(corps), { status, headers: { 'content-type': 'application/json' } })
const base = client(filtres => json(PROFILS.filter(p => !filtres.has('id') || filtres.get('id') === `eq.${p.id}`)))

test('un admin entre, avec son nom', async () => {
  assert.deepEqual(await verifierAcces(base, ADMIN), { userId: ADMIN, etat: 'admin', nom: 'Admin Fictif' })
})

test('un citoyen est refusé', async () => {
  assert.equal((await verifierAcces(base, KOFFI)).etat, 'refuse')
})

test('un compte sans profil est refusé', async () => {
  assert.equal((await verifierAcces(base, '11111111-1111-4111-8111-111111111111')).etat, 'refuse')
})

test('un rôle illisible n\'ouvre jamais le dashboard', async (t) => {
  t.mock.method(console, 'error', () => {})
  const refus = client(() => json({ message: 'refus' }, 403))
  const coupure = client(() => { throw new TypeError('coupure') })

  assert.equal((await verifierAcces(refus, ADMIN)).etat, 'erreur')
  assert.equal((await verifierAcces(coupure, ADMIN)).etat, 'erreur')
})

test('une coupure ne ferme pas le dashboard d\'un admin déjà vérifié', () => {
  const admin = { userId: ADMIN, etat: 'admin' }

  assert.equal(accesSuivant(admin, { userId: ADMIN, etat: 'erreur' }), admin)
})

test('un admin qui perd son rôle, ou un autre compte, n\'hérite pas de l\'accès', () => {
  const admin = { userId: ADMIN, etat: 'admin' }

  assert.equal(accesSuivant(admin, { userId: ADMIN, etat: 'refuse' }).etat, 'refuse')
  assert.equal(accesSuivant(admin, { userId: KOFFI, etat: 'erreur' }).etat, 'erreur')
  assert.equal(accesSuivant(null, { userId: ADMIN, etat: 'erreur' }).etat, 'erreur')
})
