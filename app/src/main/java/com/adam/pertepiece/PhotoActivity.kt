package com.adam.pertepiece

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import coil.load

/** La photo d'une déclaration, entière et en plein écran. */
class PhotoActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val chemin = intent.getStringExtra(CHEMIN) ?: return finish()
        setContentView(R.layout.activity_photo)
        // À partir d'Android 15, l'écran passe sous les barres du système. Avant, ces marges valent zéro
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.ecranPhoto)) { ecran, marges ->
            val barres = marges.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            ecran.updatePadding(barres.left, barres.top, barres.right, barres.bottom)
            WindowInsetsCompat.CONSUMED
        }

        findViewById<View>(R.id.btnFermer).setOnClickListener { finish() }
        findViewById<ImageView>(R.id.photoEntiere).apply {
            load(PhotoPrivee(chemin)) {
                placeholderMemoryCacheKey(chemin) // La vignette du dossier, le temps de charger la photo entière
                listener(onError = { _, _ -> // Sans réseau, par exemple
                    isVisible = false
                    this@PhotoActivity.findViewById<View>(R.id.tvPhotoIndisponible).isVisible = true
                })
            }
        }
    }

    companion object {
        private const val CHEMIN = "CHEMIN_PHOTO"

        fun intention(contexte: Context, photo: PhotoPrivee): Intent = Intent(contexte, PhotoActivity::class.java)
            .putExtra(CHEMIN, photo.chemin)
    }
}
