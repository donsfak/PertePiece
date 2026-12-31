package com.adam.pertepiece

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Le lien vers la politique, la saisie gardée au retour, et des écrans utilisables au lecteur d'écran et au doigt. */
@RunWith(AndroidJUnit4::class)
class EcransCompteTest {

    private val outils = InstrumentationRegistry.getInstrumentation()

    /** Un vrai appui, à [x] et [y] dp du coin de la vue (depuis la droite ou le bas si négatif), relevé [glisse] dp plus loin. */
    private fun appuyer(scenario: ActivityScenario<out Activity>, id: Int, x: Int, y: Int, glisse: Int = 0) {
        val point = FloatArray(2)
        var densite = 1f
        scenario.onActivity { ecran -> ecran.findViewById<View>(id).let { it.requestRectangleOnScreen(Rect(0, 0, it.width, it.height), true) } }
        outils.waitForIdleSync()
        scenario.onActivity { ecran ->
            val vue = ecran.findViewById<View>(id)
            densite = ecran.resources.displayMetrics.density
            val coin = IntArray(2).also(vue::getLocationOnScreen)
            point[0] = coin[0] + x * densite + if (x < 0) vue.width else 0
            point[1] = coin[1] + y * densite + if (y < 0) vue.height else 0
        }
        val debut = SystemClock.uptimeMillis()
        outils.sendPointerSync(MotionEvent.obtain(debut, debut, MotionEvent.ACTION_DOWN, point[0], point[1], 0))
        outils.sendPointerSync(MotionEvent.obtain(debut, debut + 50, MotionEvent.ACTION_UP, point[0] + glisse * densite, point[1], 0))
        outils.waitForIdleSync()
    }

    private fun ouvrirLaPolitique(scenario: ActivityScenario<SignUpActivity>, x: Int = 100, y: Int = 24, glisse: Int = 0): Activity {
        val attendue = outils.addMonitor(PolitiqueActivity::class.java.name, null, false)
        appuyer(scenario, R.id.tvPolicy, x, y, glisse)
        val politique = outils.waitForMonitorWithTimeout(attendue, 5_000)
        outils.removeMonitor(attendue)
        assertNotNull("La politique ne s'est pas ouverte", politique)
        return politique
    }

    @Test
    fun lireLaPolitiqueNAcceptePasALaPlaceDuCitoyen() {
        ActivityScenario.launch(SignUpActivity::class.java).use { scenario ->
            fun accepte(): Boolean {
                var coche = false
                scenario.onActivity { coche = it.findViewById<CheckBox>(R.id.cbPolicy).isChecked }
                return coche
            }
            assertFalse("Cochée à l'ouverture", accepte())

            // Au milieu du lien, au-dessus et au-dessous de ses lettres, puis un doigt qui glisse vers lui
            listOf(listOf(100, 24, 0), listOf(100, 3, 0), listOf(100, -3, 0), listOf(60, 24, 40)).forEach { (x, y, glisse) ->
                val politique = ouvrirLaPolitique(scenario, x, y, glisse)
                outils.runOnMainSync { politique.findViewById<View>(R.id.btnRetour).performClick() }
                outils.waitForIdleSync()
                SystemClock.sleep(500) // La fermeture est animée
                assertFalse("Cochée après un appui à $x, $y", accepte())
            }

            appuyer(scenario, R.id.cbPolicy, 3, 24)
            assertTrue("Le bord de la case ne répond pas", accepte())
        }
    }

    @Test
    fun lInscriptionGardeLaSaisieAuRetourDeLaPolitique() {
        val saisie = mapOf(
            R.id.inputName to "Awa Fictive", R.id.inputEmail to "awa@exemple.com", R.id.inputPassword to "motdepasse-fictif"
        )
        fun verifier(scenario: ActivityScenario<SignUpActivity>) = scenario.onActivity { ecran ->
            assertEquals(saisie, saisie.mapValues { ecran.findViewById<EditText>(it.key).text.toString() })
            assertTrue(ecran.findViewById<CheckBox>(R.id.cbPolicy).isChecked)
        }
        ActivityScenario.launch(SignUpActivity::class.java).use { scenario ->
            scenario.onActivity { ecran ->
                saisie.forEach { (id, valeur) -> ecran.findViewById<EditText>(id).setText(valeur) }
                ecran.findViewById<CheckBox>(R.id.cbPolicy).isChecked = true
            }

            val politique = ouvrirLaPolitique(scenario)
            outils.runOnMainSync { politique.onBackPressed() }
            verifier(scenario)

            // Android peut aussi fermer l'inscription pendant la lecture, s'il manque de mémoire
            scenario.recreate()
            verifier(scenario)
        }
    }

    private fun vues(vue: View): List<View> =
        listOf(vue) + ((vue as? ViewGroup)?.let { groupe -> (0 until groupe.childCount).flatMap { vues(groupe.getChildAt(it)) } } ?: emptyList())

    private fun verifierLesZonesTactiles(ecran: Activity, nom: String) {
        val minimum = (48 * ecran.resources.displayMetrics.density).toInt()
        val vues = vues(ecran.findViewById(android.R.id.content)).filter { it.isShown }
        vues.filterIsInstance<TextView>().forEach { texte ->
            val liens = (texte.text as? Spanned)?.getSpans(0, texte.length(), ClickableSpan::class.java).orEmpty()
            assertEquals("$nom : « ${texte.text} », un lien dans un texte ne réagit que sur ses lettres", 0, liens.size)
        }
        val zones = vues.filter { it.isClickable }
        assertTrue("$nom : aucune zone tactile trouvée", zones.isNotEmpty())
        zones.forEach { vue ->
            val description = "$nom, ${ecran.resources.getResourceEntryName(vue.id)}"
            // La partie qui dépasse de son parent se voit, mais ne reçoit pas l'appui
            vue.requestRectangleOnScreen(Rect(0, 0, vue.width, vue.height), true)
            val utile = Rect().also(vue::getGlobalVisibleRect)
            assertTrue("$description : ${utile.width()} x ${utile.height()}, minimum $minimum", utile.width() >= minimum && utile.height() >= minimum)
            if (vue is ImageButton) assertFalse("$description : sans description", vue.contentDescription.isNullOrBlank())
        }
    }

    @Test
    fun chaqueBoutonSeToucheEtSeLitAuLecteurDEcran() {
        val code = CodeActivity.intention(outils.targetContext, UsageCode.MOT_DE_PASSE, "awa@exemple.com", envoyer = false)
        val ecrans = listOf(
            Intent(outils.targetContext, LoginActivity::class.java),
            Intent(outils.targetContext, SignUpActivity::class.java),
            Intent(outils.targetContext, PolitiqueActivity::class.java),
            Intent(outils.targetContext, ProfileActivity::class.java),
            Intent(outils.targetContext, DeclarationFormActivity::class.java),
            code
        )
        ecrans.forEach { intention ->
            ActivityScenario.launch<Activity>(intention).use { scenario ->
                scenario.onActivity { verifierLesZonesTactiles(it, it.javaClass.simpleName) }
            }
        }
        // Le nouveau mot de passe se ferme sans code accepté : seule sa vue est vérifiée ici
        ActivityScenario.launch(PolitiqueActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContentView(R.layout.activity_reset_password) }
            outils.waitForIdleSync()
            scenario.onActivity { verifierLesZonesTactiles(it, "Nouveau mot de passe") }

            // De même, l'accueil se ferme sans session
            scenario.onActivity { ecran ->
                ecran.setContentView(R.layout.activity_main)
                listOf(R.id.ecranListe, R.id.searchEditText, R.id.zoneMessage).forEach {
                    ecran.findViewById<View>(it).visibility = View.VISIBLE
                }
            }
            outils.waitForIdleSync()
            scenario.onActivity { verifierLesZonesTactiles(it, "Accueil") }
        }
    }
}
