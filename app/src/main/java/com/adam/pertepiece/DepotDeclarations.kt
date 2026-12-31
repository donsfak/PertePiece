package com.adam.pertepiece

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Enregistre et supprime les déclarations avec leur photo, sans laisser l'une sans l'autre.
 * Une opération commencée va à son terme, même si l'utilisateur quitte l'écran.
 */
class DepotDeclarations(
    private val client: SupabaseClient,
    private val photos: PhotosDeclarations
) {
    @Serializable
    private data class LignePhoto(
        @SerialName("image_url") val imageUrl: String? = null,
        val status: String? = null
    )

    /** Un enregistrement à la fois : si deux se chevauchent, le second attend et sa saisie l'emporte. */
    private val enregistrementEnCours = Mutex()

    /**
     * Les photos envoyées par les essais de chaque création, par id de déclaration. Après une coupure, on ignore
     * parfois si l'une d'elles est liée : au premier succès confirmé, toutes sont effacées sauf celle de la déclaration.
     */
    private val photosDesEssais = mutableMapOf<String, Set<String>>()

    /**
     * Crée la déclaration sous son id, choisi par l'app et gardé d'un essai à l'autre : un nouvel essai ne crée pas
     * de doublon. Si un essai précédent est déjà enregistré, la dernière saisie le remplace, photo comprise.
     * Renvoie `false` si tout est enregistré mais que l'ancienne photo n'a pas pu être effacée.
     */
    suspend fun creer(declaration: Declaration, photo: ByteArray?): Boolean = withContext(NonCancellable) {
        enregistrementEnCours.withLock {
            val id = requireNotNull(declaration.id)
            val chemin = photo?.let { photos.nouveauChemin(requireNotNull(declaration.userId)) }
            retenirPhoto(id, chemin)
            avecPhoto(chemin, photo) {
                try {
                    client.from("declarations").insert(declaration.copy(imageUrl = chemin))
                } catch (e: Exception) {
                    val precedente = essaiPrecedent(id, e)
                    if (chemin == null || precedente.imageUrl != chemin) { // Sinon, seule la réponse était perdue
                        retenirPhoto(id, precedente.photo?.chemin)
                        remplacer(precedente, declaration, chemin)
                    }
                }
            }
            val anciennes = photosDesEssais.remove(id).orEmpty() - setOfNotNull(chemin)
            anciennes.map { effacerAncienne(it) }.all { it }
        }
    }

    private fun retenirPhoto(id: String, chemin: String?) {
        if (chemin != null) photosDesEssais[id] = photosDesEssais[id].orEmpty() + chemin
    }

    /**
     * Modifie une déclaration existante. Sans [nouvellePhoto], la photo ne change pas.
     * Renvoie `false` si tout est enregistré mais que l'ancienne photo n'a pas pu être effacée.
     */
    suspend fun modifier(
        declaration: Declaration,
        nouvellePhoto: ByteArray?
    ): Boolean = withContext(NonCancellable) {
        enregistrementEnCours.withLock {
            val ancienne = if (nouvellePhoto != null) lireLigne(requireNotNull(declaration.id))?.photo else null
            val chemin = nouvellePhoto?.let { photos.nouveauChemin(requireNotNull(declaration.userId)) }
            avecPhoto(chemin, nouvellePhoto) {
                mettreAJour(declaration, chemin, garderPhoto = chemin == null, "Cette déclaration ne peut plus être modifiée.")
            }
            ancienne == null || effacerAncienne(ancienne.chemin)
        }
    }

    /** Efface la photo d'abord : si cela échoue, la déclaration est gardée. */
    suspend fun supprimer(id: String) = withContext(NonCancellable) {
        try {
            val ligne = lireLigne(id)
            if (ligne != null && !StatutDeclaration.depuis(ligne.status).supprimable) {
                throw ErreurUtilisateur("Cette déclaration est traitée et ne peut plus être supprimée.")
            }
            ligne?.photo?.let { photos.effacer(it.chemin) }
        } catch (e: ErreurUtilisateur) {
            throw e
        } catch (e: Exception) {
            throw ErreurUtilisateur(
                "Photo non effacée, déclaration conservée. Réessayez plus tard.", e
            )
        }
        client.from("declarations").delete { filter { eq("id", id) } }
        // Un refus des règles RLS ne lève pas d'erreur : la ligne est simplement toujours là.
        if (lireLigne(id) != null) {
            throw ErreurUtilisateur("La déclaration n'a pas pu être supprimée. Réessayez plus tard.")
        }
    }

    /** Définitif : la base refuse ensuite tout autre changement. */
    suspend fun marquerRetrouvee(id: String) = withContext(NonCancellable) {
        val modifiees = client.from("declarations").update(
            { set("status", StatutDeclaration.RETROUVE.name) }
        ) {
            select(Columns.list("image_url", "status"))
            filter { eq("id", id) }
        }.decodeList<LignePhoto>()
        // Un refus des règles RLS ne lève pas d'erreur : aucune ligne n'est renvoyée.
        if (modifiees.isEmpty()) throw ErreurUtilisateur("Cette déclaration n'existe plus.")
    }

    /** Envoie la photo à [chemin], puis lance [ecrire]. Si l'écriture échoue, la photo envoyée est effacée. */
    private suspend fun avecPhoto(chemin: String?, photo: ByteArray?, ecrire: suspend () -> Unit) {
        if (chemin == null || photo == null) return ecrire()

        try {
            photos.envoyer(chemin, photo)
            ecrire()
        } catch (e: Exception) {
            if (!enregistreeMalgre(e, chemin)) {
                annulerEnvoi(chemin, e)
                throw e
            }
        }
    }

    private suspend fun effacerAncienne(chemin: String): Boolean = try {
        photos.effacer(chemin)
        true
    } catch (e: Exception) {
        journaliser("Effacement de l'ancienne photo", e)
        false
    }

    /**
     * La déclaration déjà enregistrée sous cet id, après l'échec d'une création. Relance [erreur] s'il n'y en a pas,
     * ou si elle est à quelqu'un d'autre : la base ne la montre pas, et rien ne doit révéler qu'elle existe.
     */
    private suspend fun essaiPrecedent(id: String, erreur: Exception): LignePhoto {
        // 409 : l'id est déjà pris. Les autres refus sont de vrais refus.
        if (refusCertain(erreur) && (erreur as? RestException)?.statusCode != 409) throw erreur
        val ligne = try {
            lireLigne(id)
        } catch (e: Exception) {
            erreur.addSuppressed(e)
            null
        }
        return ligne ?: throw erreur
    }

    private suspend fun remplacer(precedente: LignePhoto, declaration: Declaration, chemin: String?) {
        val statut = StatutDeclaration.depuis(precedente.status)
        if (!statut.modifiable) {
            throw ErreurUtilisateur(
                if (statut == StatutDeclaration.EN_TRAITEMENT) PREMIERE_VERSION_EXAMINEE
                else "Votre première version est enregistrée et n'est plus modifiable."
            )
        }
        // Un refus ici : un agent vient de la prendre en traitement
        mettreAJour(declaration, chemin, garderPhoto = false, PREMIERE_VERSION_EXAMINEE)
    }

    private suspend fun mettreAJour(declaration: Declaration, chemin: String?, garderPhoto: Boolean, siRefus: String) {
        val modifiees = try {
            client.from("declarations").update(
                {
                    set("document_type_id", declaration.documentTypeId)
                    set("incident_date", declaration.incidentDate)
                    set("incident_location", declaration.incidentLocation)
                    set("description", declaration.description)
                    if (!garderPhoto) set("image_url", chemin)
                }
            ) {
                select(Columns.list("image_url"))
                filter { eq("id", requireNotNull(declaration.id)) }
            }.decodeList<LignePhoto>()
        } catch (e: RestException) {
            // Les règles RLS bloquent la modification une fois la déclaration traitée par l'admin
            if (e.statusCode == 403) throw ErreurUtilisateur(siRefus, e)
            throw e
        }
        if (modifiees.isEmpty()) throw ErreurUtilisateur("Cette déclaration n'existe plus.")
    }

    /** Le serveur a répondu non : rien n'est enregistré. Après une coupure ou une erreur 5xx, on l'ignore. */
    private fun refusCertain(erreur: Exception) = erreur is ErreurUtilisateur ||
        (erreur is RestException && erreur.statusCode in 400..499)

    /**
     * Quand la connexion coupe ou que le serveur tombe (5xx), on ignore si le serveur a enregistré la déclaration. Effacer la photo
     * sans vérifier pourrait laisser une déclaration enregistrée avec une photo manquante.
     */
    private suspend fun enregistreeMalgre(erreur: Exception, chemin: String): Boolean {
        if (refusCertain(erreur)) return false
        return try {
            client.from("declarations")
                .select(Columns.list("image_url")) { filter { eq("image_url", chemin) } }
                .decodeList<LignePhoto>().isNotEmpty()
        } catch (e: Exception) {
            throw ErreurUtilisateur(
                "Enregistrement non confirmé. Réessayez, ou vérifiez votre liste.", e
            )
        }
    }

    private suspend fun annulerEnvoi(chemin: String, erreur: Exception) {
        try {
            photos.effacer(chemin)
        } catch (e: Exception) {
            erreur.addSuppressed(e)
            throw ErreurUtilisateur(
                "Échec : la photo envoyée n'a pas pu être effacée. Réessayez.", erreur
            )
        }
    }

    private val LignePhoto.photo get() = Declaration(imageUrl = imageUrl).photo

    // Relue sur le serveur : la copie affichée peut dater d'avant un remplacement de photo.
    private suspend fun lireLigne(id: String): LignePhoto? = client.from("declarations")
        .select(Columns.list("image_url", "status")) { filter { eq("id", id) } }
        .decodeList<LignePhoto>().firstOrNull()

    private companion object {
        const val PREMIERE_VERSION_EXAMINEE = "Votre première version est enregistrée et en cours d'examen."
    }
}
