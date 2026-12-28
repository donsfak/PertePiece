package com.adam.pertepiece

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.storage.storage
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.minutes

/** Chemin d'une photo dans le bucket privé, à charger avec Coil (voir [LienPhotoInterceptor]). */
data class PhotoPrivee(val chemin: String)

private val CHEMIN_PHOTO = Regex("""[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp)""")

/** La photo de la déclaration. Les anciennes adresses web ne fonctionnent plus : elles sont ignorées. */
val Declaration.photo: PhotoPrivee?
    get() = imageUrl?.takeIf(CHEMIN_PHOTO::matches)?.let(::PhotoPrivee)

/** Envoi, effacement et liens temporaires des photos du bucket privé « declarations ». */
class PhotosDeclarations(
    client: SupabaseClient,
    private val maintenant: () -> Long
) {
    private class Lien(val url: String, val expireA: Long)

    private val bucket = client.storage.from("declarations")
    private val liens = ConcurrentHashMap<String, Lien>()

    fun nouveauChemin(userId: String) = "$userId/${UUID.randomUUID()}.jpg"

    suspend fun envoyer(chemin: String, jpeg: ByteArray) {
        bucket.upload(chemin, jpeg)
    }

    /**
     * Efface une photo, ou lève une erreur si elle existe encore. Le serveur répond « OK » même
     * quand il refuse d'effacer : seule une nouvelle lecture du dossier le montre.
     */
    suspend fun effacer(chemin: String) {
        bucket.delete(listOf(chemin))
        val nom = chemin.substringAfterLast('/')
        val restantes = bucket.list(chemin.substringBeforeLast('/')) { search = nom }
        if (restantes.any { it.name == nom }) throw IOException("Photo toujours présente")
    }

    /** Lien valable 10 minutes, réutilisé jusqu'à son expiration. [renouveler] en force un nouveau. */
    suspend fun lien(photo: PhotoPrivee, renouveler: Boolean = false): String {
        liens[photo.chemin]
            ?.takeIf { !renouveler && maintenant() < it.expireA }
            ?.let { return it.url }

        val demandeA = maintenant()
        val url = bucket.createSignedUrls(DUREE_LIEN, listOf(photo.chemin)).single().signedURL
        // Une minute de marge : un lien ne doit pas expirer pendant le téléchargement.
        liens[photo.chemin] = Lien(url, demandeA + (DUREE_LIEN - 1.minutes).inWholeMilliseconds)
        return url
    }

    companion object {
        val DUREE_LIEN = 10.minutes
    }
}
