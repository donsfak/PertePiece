const MARGE_MM = 14
const BAS_DE_PAGE_MM = 10

// À appeler une fois le contenu terminé : les pages ajoutées ensuite n'auraient pas la mention
export function ajouterMention(doc) {
  const pageHeight = doc.internal.pageSize.getHeight()
  doc.setFontSize(10)
  doc.setTextColor(0)
  for (let page = 1; page <= doc.getNumberOfPages(); page++) {
    doc.setPage(page)
    doc.text('Document non officiel', MARGE_MM, pageHeight - BAS_DE_PAGE_MM)
  }
}
