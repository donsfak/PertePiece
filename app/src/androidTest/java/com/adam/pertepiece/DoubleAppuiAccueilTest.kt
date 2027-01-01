package com.adam.pertepiece

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Deux formulaires ouverts ont deux ids : la base accepterait les deux déclarations. */
@RunWith(AndroidJUnit4::class)
class DoubleAppuiAccueilTest {

    private val outils = InstrumentationRegistry.getInstrumentation()

    @Before
    fun sansSession() {
        // Avec une session, l'accueil lirait la base réelle
        assumeTrue(runBlocking { SupabaseClient.client.auth.sessionManager.loadSession() } == null)
    }

    private fun tache() = (outils.targetContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).appTasks.first()

    /** Lance [appuyer] sur l'accueil avant qu'il ne passe à la connexion, et compte les écrans ajoutés par-dessus. */
    private fun ecransOuverts(attendu: Class<out Activity>, appuyer: (Activity) -> Unit): Int {
        var ajoutes: Int? = null
        val suivi = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(ecran: Activity) {
                if (ecran !is MainActivity || ajoutes != null) return
                val avant = tache().taskInfo.numActivities
                appuyer(ecran)
                val apres = tache().taskInfo
                assertEquals(attendu.name, apres.topActivity?.className)
                ajoutes = apres.numActivities - avant
            }
            override fun onActivityCreated(ecran: Activity, etat: Bundle?) = Unit
            override fun onActivityResumed(ecran: Activity) = Unit
            override fun onActivityPaused(ecran: Activity) = Unit
            override fun onActivityStopped(ecran: Activity) = Unit
            override fun onActivitySaveInstanceState(ecran: Activity, etat: Bundle) = Unit
            override fun onActivityDestroyed(ecran: Activity) = Unit
        }
        val application = outils.targetContext.applicationContext as Application
        application.registerActivityLifecycleCallbacks(suivi)
        try {
            outils.startActivitySync(MainActivity.intentionDeLancement(outils.targetContext))
            return requireNotNull(ajoutes) { "L'accueil ne s'est pas ouvert" }
        } finally {
            application.unregisterActivityLifecycleCallbacks(suivi)
            tache().finishAndRemoveTask()
        }
    }

    @Test
    fun deuxAppuisSurJAiPerduUnePieceNOuvrentQuUnFormulaire() {
        val ouverts = ecransOuverts(DeclarationFormActivity::class.java) { accueil ->
            repeat(2) { accueil.findViewById<View>(R.id.btnDeclarer).performClick() }
        }
        assertEquals(1, ouverts)
    }

    @Test
    fun deuxAppuisSurMonProfilNOuvrentQuUnProfil() {
        val ouverts = ecransOuverts(ProfileActivity::class.java) { accueil ->
            repeat(2) { accueil.findViewById<View>(R.id.btnProfile).performClick() }
        }
        assertEquals(1, ouverts)
    }

    @Test
    fun deuxAppuisSurUneLigneNOuvrentQuUnDossier() {
        val declaration = Declaration(
            id = "11111111-1111-4111-8111-111111111111", documentTypeId = 1, incidentDate = "2026-01-05", incidentLocation = "Cocody"
        )
        val ouverts = ecransOuverts(DeclarationDetailsActivity::class.java) { accueil ->
            val adapter = accueil.findViewById<RecyclerView>(R.id.recyclerView).adapter as DeclarationAdapter
            adapter.updateList(lignesAccueil(listOf(declaration)))
            val ligne = adapter.onCreateViewHolder(FrameLayout(accueil), 0)
            adapter.onBindViewHolder(ligne, 0)
            repeat(2) { ligne.itemView.performClick() }
        }
        assertEquals(1, ouverts)
    }
}
