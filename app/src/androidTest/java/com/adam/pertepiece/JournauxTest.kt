package com.adam.pertepiece

import android.content.Intent
import android.net.Uri
import android.os.Process
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jan.supabase.logging.LogLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** Aucun lien ni jeton dans les logs, lisibles par toute personne qui branche le téléphone. */
@RunWith(AndroidJUnit4::class)
class JournauxTest {

    @Test
    fun leLienRecuNEstPasNoteDansLesLogs() {
        val jeton = "jeton-fictif-${System.nanoTime()}"
        val lien = Uri.parse("pertepiece://login-callback?code=$jeton#access_token=$jeton")

        ActivityScenario.launch<ResetPasswordActivity>(
            Intent(ApplicationProvider.getApplicationContext(), ResetPasswordActivity::class.java).setData(lien)
        ).use { scenario -> scenario.onActivity { } }

        val journal = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "--pid=${Process.myPid()}"))
            .inputStream.bufferedReader().readText()
        assertFalse("Journal vide : le test ne prouverait rien", journal.isBlank())
        assertFalse(journal.contains(jeton))
    }

    @Test
    fun laBibliothequeSupabaseNEcritRienDansLesLogs() {
        SupabaseClient.client // Ses erreurs contiennent l'URL et les en-têtes de la requête

        assertEquals(LogLevel.NONE, io.github.jan.supabase.SupabaseClient.DEFAULT_LOG_LEVEL)
    }
}
