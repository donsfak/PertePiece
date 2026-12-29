import { test } from 'node:test'
import assert from 'node:assert/strict'
import { jsPDF } from 'jspdf'
import autoTable from 'jspdf-autotable'
import { ajouterMention } from './mentionPdf.js'

// Même tableau que le rapport du dashboard, avec des lignes fictives
const rapport = (lignes) => {
  const doc = new jsPDF()
  autoTable(doc, {
    startY: 90,
    head: [['Type', 'Date', 'Lieu', 'Description']],
    body: Array.from({ length: lignes }, (_, i) => ['CNI', '01/01/2026', 'Abidjan', `Exemple ${i}`])
  })
  return doc
}

// La première case de « pages » est toujours vide dans jsPDF
const mentionsParPage = (doc) => doc.internal.pages.slice(1)
  .map(page => page.join('\n').split('(Document non officiel) Tj').length - 1)

test('un rapport d\'une page porte la mention', () => {
  const doc = rapport(3)
  ajouterMention(doc)
  assert.deepEqual(mentionsParPage(doc), [1])
})

test('un rapport long porte la mention une fois sur chaque page', () => {
  const doc = rapport(100)
  ajouterMention(doc)
  assert.ok(doc.getNumberOfPages() > 2)
  assert.deepEqual(mentionsParPage(doc), Array(doc.getNumberOfPages()).fill(1))
})
