// Lecture de la liste des déclarations : délai maximal, et relecture régulière en arrière-plan.

export const PERIODE_RELECTURE_MS = 60 * 1000
const DELAI_MAX_MS = 15 * 1000

// Échoue si le serveur ne répond pas à temps : sans cela, l'affichage attendrait sans fin
export function avecDelai(promesse, ms = DELAI_MAX_MS) {
  let minuteur
  const delai = new Promise((_, reject) => {
    minuteur = setTimeout(() => reject(new Error('le serveur ne répond pas.')), ms)
  })
  return Promise.race([promesse, delai]).finally(() => clearTimeout(minuteur))
}

// Photos dont une relecture doit demander le lien. Les autres gardent le leur : en changer
// rechargerait toutes les images. Un lien expiré est redemandé par l'image qui ne se charge pas.
export const photosADemander = (liste, liens) =>
  liste.map(d => d.image_url).filter(chemin => chemin && !liens[chemin])

// Écarte une liste dépassée : lue avant une modification faite ici, ou avant une liste déjà affichée
export function creerOrdre() {
  let derniere = 0
  let affichee = 0
  const estDepassee = (lecture) => lecture < affichee
  return {
    commencer: () => ++derniere,
    // À appeler après une modification locale ou une déconnexion : les lectures déjà parties ne valent plus
    perimer() {
      affichee = ++derniere
    },
    // L'échec d'une lecture dépassée ne concerne plus la liste affichée
    estDepassee,
    accepter(lecture) {
      if (estDepassee(lecture)) return false
      affichee = lecture
      return true
    }
  }
}
