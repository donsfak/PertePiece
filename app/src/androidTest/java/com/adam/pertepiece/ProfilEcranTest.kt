package com.adam.pertepiece

import android.app.Activity
import android.content.Intent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfilEcranTest {

    private val outils = InstrumentationRegistry.getInstrumentation()

    @Before
    fun sansSession() {
        // Avec une session, la déconnexion s'adresserait au vrai serveur
        assumeTrue(runBlocking { SupabaseClient.client.auth.sessionManager.loadSession() } == null)
    }

    private fun ouvrirLeProfil(): Activity = outils.startActivitySync(
        Intent(outils.targetContext, ProfileActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    /** Appuie sur [bouton] et renvoie l'écran [attendu], une fois ouvert. */
    private fun appuyer(profil: Activity, bouton: Int, attendu: Class<out Activity>, ensuite: () -> Unit = {}): Activity? {
        val moniteur = outils.addMonitor(attendu.name, null, false)
        outils.runOnMainSync {
            profil.findViewById<View>(bouton).performClick()
            ensuite()
        }
        return outils.waitForMonitorWithTimeout(moniteur, 10_000)
    }

    @Test
    fun leProfilOuvreLaPolitique() {
        val profil = ouvrirLeProfil()

        val politique = appuyer(profil, R.id.btnPolitique, PolitiqueActivity::class.java)

        assertNotNull("La politique ne s'est pas ouverte", politique)
        outils.runOnMainSync { politique!!.finish(); profil.finish() }
    }

    @Test
    fun pendantLaDeconnexionRienDAutreNeSOuvre() {
        val profil = ouvrirLeProfil()
        val boutons = listOf(R.id.btnLogout, R.id.btnRetour, R.id.btnPolitique)
        fun actifs() = boutons.map { profil.findViewById<View>(it).isEnabled }
        assertEquals(listOf(true, true, true), actifs())

        var pendant = emptyList<Boolean>()
        val connexion = appuyer(profil, R.id.btnLogout, LoginActivity::class.java) { pendant = actifs() }

        assertEquals(listOf(false, false, false), pendant)
        assertNotNull("L'app n'est pas revenue à la connexion", connexion)
        outils.runOnMainSync { connexion!!.finish() }
    }
}
