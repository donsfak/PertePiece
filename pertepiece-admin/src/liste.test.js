import { test } from 'node:test'
import assert from 'node:assert/strict'
import { avecDelai, creerOrdre, photosADemander } from './liste.js'

test('un serveur qui ne répond pas donne une erreur au lieu d\'attendre sans fin', async () => {
  await assert.rejects(avecDelai(new Promise(() => {}), 10), /ne répond pas/)
})

test('dans les temps, la réponse et l\'erreur du serveur sont transmises telles quelles', async () => {
  assert.equal(await avecDelai(Promise.resolve('ok'), 1000), 'ok')
  await assert.rejects(avecDelai(Promise.reject(new Error('refus')), 1000), /refus/)
})

test('une relecture ne demande que les liens des photos sans lien', () => {
  const liste = ['connue', 'refusee', 'nouvelle', null].map(image_url => ({ image_url }))

  assert.deepEqual(photosADemander(liste, { connue: 'lien', refusee: undefined }), ['refusee', 'nouvelle'])
})

test('une lecture partie avant une modification locale est ignorée, la suivante est acceptée', () => {
  const ordre = creerOrdre()
  const avant = ordre.commencer()
  ordre.perimer()

  assert.equal(ordre.accepter(avant), false)
  assert.equal(ordre.accepter(ordre.commencer()), true)
})

test('une lecture lente n\'écrase pas une lecture plus récente déjà affichée', () => {
  const ordre = creerOrdre()
  const [lente, rapide] = [ordre.commencer(), ordre.commencer()]

  assert.equal(ordre.accepter(rapide), true)
  assert.equal(ordre.accepter(lente), false)
  assert.equal(ordre.estDepassee(lente), true)
  assert.equal(ordre.estDepassee(rapide), false)
})
