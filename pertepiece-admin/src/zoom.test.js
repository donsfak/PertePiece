import { test } from 'node:test'
import assert from 'node:assert/strict'
import { ZOOM_MAX, ZOOM_MIN, centrer, zoomApresTouche, zoomer } from './zoom.js'

const touche = (key, autres = {}) => ({ key, ctrlKey: false, metaKey: false, altKey: false, ...autres })

test('le zoom reste entre l\'image ajustée et l\'agrandissement maximal', () => {
  assert.equal(zoomer(100, 1), 150)
  assert.equal(zoomer(150, -1), 100)
  assert.equal(zoomer(ZOOM_MIN, -1), ZOOM_MIN)
  assert.equal(zoomer(ZOOM_MAX, 1), ZOOM_MAX)
})

test('+, - et 0 règlent le zoom, = aussi car c\'est la touche + sans Maj', () => {
  assert.equal(zoomApresTouche(200, touche('+')), 250)
  assert.equal(zoomApresTouche(200, touche('=')), 250)
  assert.equal(zoomApresTouche(200, touche('-')), 150)
  assert.equal(zoomApresTouche(200, touche('0')), ZOOM_MIN)
})

test('les autres touches et le zoom du navigateur sont laissés tranquilles', () => {
  assert.equal(zoomApresTouche(200, touche('ArrowDown')), null)
  assert.equal(zoomApresTouche(200, touche('a')), null)
  assert.equal(zoomApresTouche(200, touche('+', { ctrlKey: true })), null)
  assert.equal(zoomApresTouche(200, touche('-', { metaKey: true })), null)
})

test('le point au centre de la zone y reste après un zoom', () => {
  // Zone de 400 px sur une image de 400 px : le centre est à 200, puis à 400 une fois doublé
  assert.equal(centrer(0, 400, 2), 200)
  assert.equal(centrer(200, 400, 0.5), 0)
})
