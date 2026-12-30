package com.adam.pertepiece

import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LancementTest {

    @Test
    fun lIconeOuvreLaConnexionSansSession() {
        // Avec une session, l'app lirait la base réelle
        assumeTrue(runBlocking { SupabaseClient.client.auth.sessionManager.loadSession() } == null)
        val outils = InstrumentationRegistry.getInstrumentation()
        val icone = outils.targetContext.packageManager.getLaunchIntentForPackage(outils.targetContext.packageName)!!
        assertEquals(MainActivity::class.java.name, icone.component?.className)
        val connexion = outils.addMonitor(LoginActivity::class.java.name, null, false)

        outils.targetContext.startActivity(icone.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))

        val ecran = outils.waitForMonitorWithTimeout(connexion, 10_000)
        assertNotNull("L'écran de connexion ne s'est pas ouvert", ecran)
        outils.runOnMainSync { ecran.finish() }
    }

    @Test
    fun leNouveauMotDePasseNeSOuvrePasSansCode() {
        assumeTrue(runBlocking { SupabaseClient.client.auth.sessionManager.loadSession() } == null)
        val outils = InstrumentationRegistry.getInstrumentation()
        val intention = Intent(outils.targetContext, ResetPasswordActivity::class.java)

        val ecran = outils.startActivitySync(intention.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

        val limite = SystemClock.elapsedRealtime() + 10_000
        while (!ecran.isFinishing && SystemClock.elapsedRealtime() < limite) SystemClock.sleep(50)
        assertTrue("L'écran est resté ouvert", ecran.isFinishing)
    }
}
