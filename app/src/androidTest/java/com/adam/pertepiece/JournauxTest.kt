package com.adam.pertepiece

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jan.supabase.logging.LogLevel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Aucun lien ni jeton dans les logs, lisibles par toute personne qui branche le téléphone. */
@RunWith(AndroidJUnit4::class)
class JournauxTest {

    @Test
    fun aucunEcranNeRecoitLeLienDeLEmail() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val lien = Intent(Intent.ACTION_VIEW, Uri.parse("pertepiece://login-callback#access_token=jeton-fictif"))

        assertEquals(emptyList<ResolveInfo>(), app.packageManager.queryIntentActivities(lien.setPackage(app.packageName), 0))
    }

    @Test
    fun laBibliothequeSupabaseNEcritRienDansLesLogs() {
        SupabaseClient.client // Ses erreurs contiennent l'URL et les en-têtes de la requête

        assertEquals(LogLevel.NONE, io.github.jan.supabase.SupabaseClient.DEFAULT_LOG_LEVEL)
    }
}
