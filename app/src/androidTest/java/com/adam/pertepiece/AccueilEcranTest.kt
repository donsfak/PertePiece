package com.adam.pertepiece

import android.app.Activity
import android.graphics.drawable.VectorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Sans session, MainActivity ouvre la connexion : la page de l'accueil est posée dans un autre écran de la refonte. */
@RunWith(AndroidJUnit4::class)
class AccueilEcranTest {

    private fun dansLAccueil(verifier: (Activity) -> Unit) {
        ActivityScenario.launch(PolitiqueActivity::class.java).use { scenario ->
            scenario.onActivity { ecran ->
                ecran.setContentView(R.layout.activity_main)
                verifier(ecran)
            }
        }
    }

    @Test
    fun leTitreNommeLaPieceEtMontreSonDessin() = dansLAccueil { ecran ->
        fun visible(id: Int) = ecran.findViewById<View>(id).isVisible

        TypePiece.entries.forEach { piece ->
            afficherTitre(ecran.window.decorView, TitreAccueil(piece, "Votre déclaration est bien reçue."))

            assertEquals(piece.nom, ecran.findViewById<TextView>(R.id.tvPiece).text.toString())
            assertTrue(piece.nom, visible(R.id.tvPiece))
            val attendu = if (piece == TypePiece.AUTRE) listOf(false, true) else listOf(true, false)
            assertEquals(piece.nom, attendu, listOf(visible(R.id.dessinPiece), visible(R.id.dessinPieces)))
            piece.dessin?.let {
                val montre = ecran.findViewById<ImageView>(R.id.dessinPiece).drawable.toBitmap(97, 110)
                assertTrue(piece.nom, montre.sameAs(ContextCompat.getDrawable(ecran, it)!!.toBitmap(97, 110)))
            }
        }

        afficherTitre(ecran.window.decorView, TitreAccueil(null, "Tout est à jour."))
        assertEquals("Tout est à jour.", ecran.findViewById<TextView>(R.id.tvTitre).text.toString())
        assertEquals(listOf(false, false, true), listOf(R.id.tvPiece, R.id.dessinPiece, R.id.dessinPieces).map(::visible))

        // Liste pas encore lue
        afficherTitre(ecran.window.decorView, null)
        assertEquals(listOf(false, true), listOf(R.id.blocTitre, R.id.dessinPieces).map(::visible))
    }

    @Test
    fun leLecteurDEcranLitLaPiecePuisLeTitre() = dansLAccueil { ecran ->
        val bloc = ecran.findViewById<ViewGroup>(R.id.blocTitre)

        assertEquals(listOf(R.id.tvPiece, R.id.tvTitre), (0 until bloc.childCount).map { bloc.getChildAt(it).id })
        assertTrue("Lus séparément", ViewCompat.isScreenReaderFocusable(bloc))
        listOf(R.id.dessinPiece, R.id.dessinPieces).forEach {
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, ecran.findViewById<View>(it).importantForAccessibility)
        }
    }

    @Test
    fun unLieuTropLongEstCoupeJamaisLaDate() = dansLAccueil { ecran ->
        val longue = Declaration(
            documentTypeId = 4, incidentDate = "2026-12-20", status = "REJETEE",
            incidentLocation = "Cocody Angré, derrière la pharmacie, près du grand carrefour"
        )
        val adapter = DeclarationAdapter(lignesAccueil(listOf(longue))) {}
        val ligne = adapter.onCreateViewHolder(FrameLayout(ecran), 0)
        adapter.onBindViewHolder(ligne, 0)
        val petitEcran = (320 * ecran.resources.displayMetrics.density).toInt()
        ligne.itemView.measure(
            View.MeasureSpec.makeMeasureSpec(petitEcran, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED
        )

        val page = ligne.tvDateLieu.layout
        assertEquals(1, page.lineCount)
        assertTrue("Le lieu n'est pas coupé", page.getEllipsisCount(0) > 0)
        assertTrue("La date est coupée", page.getEllipsisStart(0) > "20/12/2026".length)
    }

    @Test
    fun chaquePieceASesDessins() = dansLAccueil { ecran ->
        TypePiece.entries.forEach { piece ->
            listOfNotNull(piece.vignette, piece.dessin).forEach {
                val image = ImageView(ecran).apply { setImageResource(it) }
                assertNotNull(piece.nom, image.drawable as? VectorDrawable)
            }
        }
    }
}
