package com.adam.pertepiece

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** L'id de la déclaration à créer ne change pas d'un essai à l'autre : la base refuse alors un doublon. */
@RunWith(AndroidJUnit4::class)
class FormulaireEcranTest {

    private fun ActivityScenario<DeclarationFormActivity>.ecran(): DeclarationFormActivity {
        lateinit var ecran: DeclarationFormActivity
        onActivity { ecran = it }
        return ecran
    }

    @Test
    fun lEcranRecreeGardeLIdEtLaSaisie() {
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            val avant = scenario.ecran()
            scenario.onActivity { it.findViewById<EditText>(R.id.inputLocation).setText("Cocody") }

            scenario.recreate()

            assertTrue("L'écran n'a pas été recréé", scenario.ecran() !== avant)
            assertEquals(avant.idCreation, scenario.ecran().idCreation)
            scenario.onActivity { assertEquals("Cocody", it.findViewById<EditText>(R.id.inputLocation).text.toString()) }
        }
    }

    @Test
    fun deuxFormulairesOntDeuxIds() {
        val ids = List(2) {
            ActivityScenario.launch(DeclarationFormActivity::class.java).use { it.ecran().idCreation }
        }
        assertNotEquals(ids[0], ids[1])
    }

    /** L'envoi et la photo vivent dans l'écran : le recréer les perdrait. */
    @Test
    fun uneRotationNeRecreePasLEcran() {
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            val avant = scenario.ecran()
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }

            val limite = SystemClock.uptimeMillis() + 5_000
            fun enPaysage() =
                scenario.ecran().resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            while (!enPaysage() && SystemClock.uptimeMillis() < limite) SystemClock.sleep(50)

            assertTrue("L'écran n'a pas tourné", enPaysage())
            assertSame(avant, scenario.ecran())
        }
    }
}
