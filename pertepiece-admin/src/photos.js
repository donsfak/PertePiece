// Photos du bucket privé « declarations » : liens temporaires et effacement.
// Une déclaration enregistre un chemin (<id du citoyen>/<uuid>.jpg), jamais une adresse web.

const DUREE_LIEN_SECONDES = 10 * 60
const CHEMIN_PHOTO = /^[0-9a-f-]{36}\/[0-9a-f-]{36}\.(jpg|png|webp)$/

// Les anciennes adresses web ne fonctionnent plus : elles sont ignorées
export const estCheminPhoto = (valeur) => CHEMIN_PHOTO.test(valeur ?? '')

const bucket = (client) => client.storage.from('declarations')

const donnees = ({ data, error }) => {
  if (error) throw error
  return data
}

// Renvoie { chemin: lien }. Une photo introuvable n'a pas de lien.
export async function demanderLiens(client, chemins) {
  const valides = chemins.filter(estCheminPhoto)
  if (valides.length === 0) return {}
  const liens = donnees(await bucket(client).createSignedUrls(valides, DUREE_LIEN_SECONDES))
  return Object.fromEntries(liens.filter(l => l.signedUrl).map(l => [l.path, l.signedUrl]))
}

// Gère une image qui ne se charge pas : un lien expiré est redemandé une seule fois,
// sinon une photo vraiment absente ferait boucler les demandes.
export function creerRenouvellement(demanderLien) {
  let dejaRenouvele = false
  // Renvoie le nouveau lien, ou null si la demande échoue
  const renouveler = async () => {
    dejaRenouvele = true
    try {
      return (await demanderLien()) ?? null
    } catch (error) {
      console.error('Lien de photo refusé:', error.message)
      return null
    }
  }
  return {
    apresSucces() {
      dejaRenouvele = false
    },
    // Renvoie le nouveau lien, ou null s'il faut abandonner
    async apresEchec() {
      return dejaRenouvele ? null : renouveler()
    },
    // Demande explicite (bouton « Réessayer ») : possible même après un abandon
    reessayer: renouveler
  }
}

// Le serveur répond « OK » même quand il refuse d'effacer : seule une relecture du dossier le montre
async function effacerPhoto(client, chemin) {
  donnees(await bucket(client).remove([chemin]))
  const [dossier, nom] = chemin.split('/')
  const restantes = donnees(await bucket(client).list(dossier, { search: nom }))
  if (restantes.some(p => p.name === nom)) throw new Error('Photo toujours présente')
}

// Vide tout le dossier : une photo oubliée par un envoi interrompu part aussi
async function effacerPhotosUtilisateur(client, userId) {
  let precedentes = null
  for (;;) {
    const photos = donnees(await bucket(client).list(userId, { limit: 1000 }))
    if (photos.length === 0) return
    const noms = photos.map(p => p.name).join()
    if (noms === precedentes) throw new Error('Photos toujours présentes')
    precedentes = noms
    donnees(await bucket(client).remove(photos.map(p => `${userId}/${p.name}`)))
  }
}

async function lireDeclaration(client, id) {
  return donnees(await client.from('declarations').select('image_url').eq('id', id).maybeSingle())
}

// Efface la photo d'abord : si cela échoue, la déclaration est gardée
export async function supprimerDeclaration(client, id) {
  try {
    // Relue sur le serveur : le citoyen a pu changer de photo depuis l'affichage
    const chemin = (await lireDeclaration(client, id))?.image_url
    if (estCheminPhoto(chemin)) await effacerPhoto(client, chemin)
  } catch (cause) {
    throw new Error("la photo n'a pas pu être effacée. La déclaration est conservée, réessayez plus tard.", { cause })
  }
  donnees(await client.from('declarations').delete().eq('id', id))
  // Un refus des règles RLS ne renvoie pas d'erreur : la ligne est simplement toujours là
  if (await lireDeclaration(client, id)) throw new Error("la déclaration n'a pas pu être supprimée.")
}

// Efface les photos d'abord : si cela échoue, le compte est gardé
export async function supprimerCompte(client, userId) {
  try {
    await effacerPhotosUtilisateur(client, userId)
  } catch (cause) {
    throw new Error("les photos n'ont pas pu être effacées. Le compte est conservé, réessayez plus tard.", { cause })
  }
  donnees(await client.rpc('delete_user_account', { target_user_id: userId }))
}
