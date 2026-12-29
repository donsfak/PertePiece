package com.adam.pertepiece

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.NonCancellable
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

    /**
     * Crée la déclaration, ou la modifie si elle a un id. Sans [nouvellePhoto], la photo ne change pas.
     * Renvoie `false` si tout est enregistré mais que l'ancienne photo n'a pas pu être effacée.
     */
    suspend fun enregistrer(
        declaration: Declaration,
        nouvellePhoto: ByteArray?
    ): Boolean = withContext(NonCancellable) {
        if (nouvellePhoto == null) {
            ecrire(declaration, null)
            return@withContext true
        }

        val ancienne = declaration.id?.let { lirePhoto(it) }
        val chemin = photos.nouveauChemin(requireNotNull(declaration.userId))
        try {
            photos.envoyer(chemin, nouvellePhoto)
            ecrire(declaration, chemin)
        } catch (e: Exception) {
            if (!enregistreeMalgre(e, chemin)) {
                annulerEnvoi(chemin, e)
                throw e
            }
        }

        try {
            ancienne?.let { photos.effacer(it.chemin) }
            true
        } catch (e: Exception) {
            journaliser("Effacement de l'ancienne photo", e)
            false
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

    private suspend fun ecrire(declaration: Declaration, chemin: String?) {
        if (declaration.id == null) {
            client.from("declarations").insert(declaration.copy(imageUrl = chemin))
            return
        }
        val modifiees = try {
            modifier(declaration, declaration.id, chemin)
        } catch (e: RestException) {
            // Les règles RLS bloquent la modification une fois la déclaration traitée par l'admin
            if (e.statusCode == 403) throw ErreurUtilisateur("Cette déclaration ne peut plus être modifiée.", e)
            throw e
        }
        if (modifiees.isEmpty()) throw ErreurUtilisateur("Cette déclaration n'existe plus.")
    }

    private suspend fun modifier(declaration: Declaration, id: String, chemin: String?) =
        client.from("declarations").update(
            {
                set("document_type_id", declaration.documentTypeId)
                set("incident_date", declaration.incidentDate)
                set("incident_location", declaration.incidentLocation)
                set("description", declaration.description)
                if (chemin != null) set("image_url", chemin)
            }
        ) {
            select(Columns.list("image_url"))
            filter { eq("id", id) }
        }.decodeList<LignePhoto>()

    /**
     * Quand la connexion coupe ou que le serveur tombe (5xx), on ignore si le serveur a enregistré la déclaration. Effacer la photo
     * sans vérifier pourrait laisser une déclaration enregistrée avec une photo manquante.
     */
    private suspend fun enregistreeMalgre(erreur: Exception, chemin: String): Boolean {
        val refusCertain = erreur is ErreurUtilisateur ||
            (erreur is RestException && erreur.statusCode in 400..499)
        if (refusCertain) return false
        return try {
            client.from("declarations")
                .select(Columns.list("image_url")) { filter { eq("image_url", chemin) } }
                .decodeList<LignePhoto>().isNotEmpty()
        } catch (e: Exception) {
            throw ErreurUtilisateur(
                "Connexion perdue. Vérifiez votre liste avant de recommencer.", e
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

    // Relue sur le serveur : la copie affichée peut dater d'avant un remplacement de photo.
    private suspend fun lirePhoto(id: String) = lireLigne(id)?.photo

    private val LignePhoto.photo get() = Declaration(imageUrl = imageUrl).photo

    private suspend fun lireLigne(id: String): LignePhoto? = client.from("declarations")
        .select(Columns.list("image_url", "status")) { filter { eq("id", id) } }
        .decodeList<LignePhoto>().firstOrNull()
}
