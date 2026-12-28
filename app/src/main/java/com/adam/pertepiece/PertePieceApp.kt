package com.adam.pertepiece

import android.app.Application
import android.os.SystemClock
import coil.ImageLoader
import coil.ImageLoaderFactory
import java.io.File
import kotlin.concurrent.thread

class PertePieceApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        // Les versions précédentes gardaient les photos dans ce dossier (cache disque de Coil).
        thread { File(cacheDir, "image_cache").deleteRecursively() }
    }

    /** Le chargeur d'images de toute l'app : photos privées par lien temporaire, rien sur le disque. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(LienPhotoInterceptor(PhotosDeclarations(SupabaseClient.client, SystemClock::elapsedRealtime)))
        }
        .diskCache(null)
        .build()
}
