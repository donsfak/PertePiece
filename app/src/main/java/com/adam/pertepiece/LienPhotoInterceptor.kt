package com.adam.pertepiece

import coil.intercept.Interceptor
import coil.network.HttpException
import coil.request.ErrorResult
import coil.request.ImageResult

/**
 * Permet d'écrire `imageView.load(PhotoPrivee(chemin))` : demande le lien temporaire juste avant
 * le chargement, et en redemande un seul si le serveur refuse le premier (lien expiré).
 */
class LienPhotoInterceptor(private val photos: PhotosDeclarations) : Interceptor {

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val photo = chain.request.data as? PhotoPrivee ?: return chain.proceed(chain.request)

        val resultat = chain.charger(photo, photos.lien(photo))
        val refuse = ((resultat as? ErrorResult)?.throwable as? HttpException)?.response?.code in 400..499
        return if (refuse) chain.charger(photo, photos.lien(photo, renouveler = true)) else resultat
    }

    // Le lien change à chaque renouvellement, pas le chemin : c'est lui qui identifie la photo en mémoire.
    private suspend fun Interceptor.Chain.charger(photo: PhotoPrivee, lien: String) = proceed(
        request.newBuilder().data(lien).memoryCacheKey(photo.chemin).build()
    )
}
