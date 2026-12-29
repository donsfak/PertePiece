// Statuts d'une déclaration (type declaration_status) : affichage et changements permis à l'admin.
// Ces listes guident l'admin ; ce sont les règles de la base qui refusent le reste.

import { demanderLiens } from './photos.js'

export const MOTIF_MAX = 500

// `couleurs` sert sur la carte, dont les bulles restent claires en mode sombre
const STATUTS = {
  EN_ATTENTE: {
    libelle: 'En attente', badge: 'badge-warning', couleurs: 'bg-amber-100 text-amber-700',
    suivants: ['EN_TRAITEMENT', 'RETROUVE']
  },
  EN_TRAITEMENT: {
    libelle: 'En traitement', badge: 'badge-info', couleurs: 'bg-blue-100 text-blue-700',
    suivants: ['VALIDEE', 'REJETEE', 'RETROUVE']
  },
  VALIDEE: {
    libelle: 'Validée', badge: 'badge-success', couleurs: 'bg-emerald-100 text-emerald-700',
    suivants: ['EN_TRAITEMENT', 'RETROUVE']
  },
  REJETEE: {
    libelle: 'Rejetée', badge: 'badge-danger', couleurs: 'bg-red-100 text-red-700',
    suivants: ['EN_TRAITEMENT', 'RETROUVE']
  },
  RETROUVE: {
    libelle: 'Retrouvé', badge: 'badge-success', couleurs: 'bg-emerald-100 text-emerald-700',
    suivants: []
  }
}
const INCONNU = {
  libelle: 'Statut inconnu', badge: 'badge-neutral', couleurs: 'bg-gray-100 text-gray-700', suivants: []
}

export const statutDe = (code) => (Object.hasOwn(STATUTS, code) ? STATUTS[code] : INCONNU)

// Change le statut et renvoie la ligne telle que la base la connaît : le citoyen a pu la modifier
// depuis l'affichage. Un rejet demande un motif, que le citoyen lit dans l'app.
export async function changerStatut(client, declaration, statut, motif = '') {
  const changement = { status: statut }
  if (statut === 'REJETEE') {
    changement.admin_comment = motif.trim()
    if (!changement.admin_comment) throw new Error('un rejet demande un motif.')
  } else if (statut === 'EN_TRAITEMENT') {
    changement.admin_comment = null // Le motif d'un rejet annulé ne vaut plus
  }

  const { data, error } = await client
    .from('declarations')
    .update(changement)
    .eq('id', declaration.id)
    .eq('status', declaration.status) // Personne ne doit avoir changé le statut entre-temps
    .select()
  if (error) throw error
  if (data.length === 0) throw new Error('cette déclaration a changé entre-temps. Actualisez la liste.')
  return data[0]
}

// Change le statut, puis redemande le lien de la photo si elle a pu changer. Renvoie les liens à
// remplacer dans l'affichage. À la mise en traitement, il est toujours redemandé : le citoyen a pu
// remplacer le fichier sans changer son chemin, et l'admin doit juger la photo désormais figée.
export async function changerStatutEtPhoto(client, declaration, statut, motif) {
  const ligne = await changerStatut(client, declaration, statut, motif)
  const chemin = ligne.image_url
  if (!chemin || (statut !== 'EN_TRAITEMENT' && chemin === declaration.image_url)) {
    return { ligne, liens: {}, photoIllisible: false }
  }
  try {
    const liens = await demanderLiens(client, [chemin])
    // Sans nouveau lien, l'ancien est retiré : il montrerait une photo qui n'existe plus
    return { ligne, liens: { [chemin]: liens[chemin] }, photoIllisible: false }
  } catch (error) {
    console.error('Erreur chargement photo:', error.message)
    return { ligne, liens: { [chemin]: undefined }, photoIllisible: true }
  }
}
