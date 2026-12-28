package com.adam.pertepiece

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Limite du bucket « declarations » (voir la migration photos_privees). */
const val TAILLE_MAX_PHOTO = 5 * 1024 * 1024

/** Assez grand pour lire une pièce d'identité, assez petit pour un réseau mobile. */
private const val COTE_MAX_PHOTO = 2048
private const val QUALITE_JPEG = 85

/**
 * Transforme l'image choisie en JPEG prêt à envoyer : réduite, dans le bon sens et sans
 * métadonnées. Seuls les pixels sont réécrits, donc l'EXIF d'origine (dont le GPS) disparaît.
 */
suspend fun preparerPhoto(
    context: Context,
    uri: Uri,
    tailleMax: Int = TAILLE_MAX_PHOTO
): ByteArray {
    // Coil lit l'orientation EXIF et redresse l'image pendant le décodage.
    val requete = ImageRequest.Builder(context)
        .data(uri)
        .size(COTE_MAX_PHOTO)
        .precision(Precision.INEXACT) // Réduit si besoin, n'agrandit jamais
        .allowHardware(false)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .diskCachePolicy(CachePolicy.DISABLED)
        .build()
    val resultat = context.imageLoader.execute(requete) as? SuccessResult
        ?: throw ErreurUtilisateur("Cette photo est illisible. Choisissez-en une autre.")

    val jpeg = withContext(Dispatchers.Default) {
        ByteArrayOutputStream().also { sortie ->
            surFondBlanc(resultat.drawable.toBitmap())
                .compress(Bitmap.CompressFormat.JPEG, QUALITE_JPEG, sortie)
        }.toByteArray()
    }
    if (jpeg.size > tailleMax) {
        throw ErreurUtilisateur("Cette photo est trop lourde (5 Mo maximum). Choisissez-en une autre.")
    }
    return jpeg
}

/** Le JPEG n'a pas de transparence : sans fond, les zones transparentes d'un PNG seraient noires. */
private fun surFondBlanc(image: Bitmap): Bitmap {
    if (!image.hasAlpha()) return image
    return Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also {
        Canvas(it).apply {
            drawColor(Color.WHITE)
            drawBitmap(image, 0f, 0f, null)
        }
    }
}
