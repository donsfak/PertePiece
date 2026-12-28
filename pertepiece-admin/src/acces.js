// Qui peut ouvrir le dashboard. Ce contrôle guide l'utilisateur ; ce sont les règles RLS
// de la base qui protègent les données.

// Renvoie { userId, etat, nom }, où etat vaut 'admin', 'refuse' ou 'erreur' (rôle illisible)
export async function verifierAcces(client, userId) {
  const { data, error } = await client
    .from('profiles')
    .select('full_name, role')
    .eq('id', userId)
    .maybeSingle()

  if (error) {
    console.error('Erreur de lecture du rôle:', error.message)
    return { userId, etat: 'erreur' }
  }
  return { userId, etat: data?.role === 'ADMIN' ? 'admin' : 'refuse', nom: data?.full_name }
}

// Une coupure réseau ne doit pas fermer le dashboard d'un admin déjà vérifié
export const accesSuivant = (precedent, nouveau) =>
  nouveau.etat === 'erreur' && precedent?.etat === 'admin' && precedent.userId === nouveau.userId
    ? precedent
    : nouveau
