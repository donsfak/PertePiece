package com.adam.pertepiece

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Le détail et la liste montrent le bon statut, et seulement les actions que la base accepte. */
@RunWith(AndroidJUnit4::class)
class StatutsEcransTest {

    private fun declaration(statut: String) = Declaration(
        id = "11111111-1111-4111-8111-111111111111",
        documentTypeId = 1,
        incidentDate = "2026-01-05",
        incidentLocation = "Cocody",
        status = statut,
        adminComment = "Photo illisible"
    )

    private fun ouvrirDetail(statut: String): ActivityScenario<DeclarationDetailsActivity> =
        ActivityScenario.launch(
            Intent(ApplicationProvider.getApplicationContext<Context>(), DeclarationDetailsActivity::class.java)
                .putExtra("DECLARATION_JSON", Json.encodeToString(declaration(statut)))
        )

    /** Ce que l'écran de détail montre : titre, motif, puis les boutons visibles. */
    private fun detail(statut: String): List<Any?> {
        lateinit var vu: List<Any?>
        ouvrirDetail(statut).use { scenario ->
            scenario.onActivity { ecran ->
                fun visible(id: Int) = ecran.findViewById<View>(id).visibility == View.VISIBLE
                vu = listOf(
                    ecran.findViewById<TextView>(R.id.tvStatus).text.toString(),
                    ecran.findViewById<TextView>(R.id.tvMotif).text.toString().takeIf { visible(R.id.blocMotif) },
                    visible(R.id.btnEdit), visible(R.id.btnNouvelle), visible(R.id.btnMarkFound), visible(R.id.btnDelete)
                )
            }
        }
        return vu
    }

    @Test
    fun leDetailSuitLeStatut() {
        //                   titre, motif, modifier, faire une nouvelle déclaration, marquer retrouvé, supprimer
        assertEquals(listOf("Votre déclaration est bien reçue", null, true, false, true, true), detail("EN_ATTENTE"))
        assertEquals(listOf("Un agent examine votre dossier", null, false, false, true, false), detail("EN_TRAITEMENT"))
        assertEquals(listOf("Votre déclaration est validée", null, false, false, true, false), detail("VALIDEE"))
        assertEquals(listOf("Cette déclaration est rejetée", "Photo illisible", false, true, true, false), detail("REJETEE"))
        assertEquals(listOf("Bonne nouvelle, vous l'avez retrouvée", null, false, false, false, true), detail("RETROUVE"))
    }

    @Test
    fun laListeMontreLaPhraseEtLaCouleurDeChaqueStatut() {
        val phrases = mapOf(
            "EN_ATTENTE" to "Bien reçue, en attente", "EN_TRAITEMENT" to "Un agent l'examine", "VALIDEE" to "Validée",
            "REJETEE" to "Rejetée, à refaire", "RETROUVE" to "Retrouvée", "INCONNU" to "Statut inconnu"
        )
        ouvrirDetail("EN_ATTENTE").use { scenario ->
            scenario.onActivity { ecran ->
                val statuts = StatutDeclaration.entries
                val adapter = DeclarationAdapter(statuts.map { LigneAccueil(declaration(it.name), remplacee = false) }) {}
                // Une seule ligne, réutilisée comme dans la vraie liste
                val ligne = adapter.onCreateViewHolder(FrameLayout(ecran), 0)
                statuts.forEachIndexed { position, statut ->
                    adapter.onBindViewHolder(ligne, position)
                    assertEquals(phrases[statut.name], ligne.tvStatus.text.toString())
                    assertEquals(
                        ContextCompat.getColor(ecran, statut.couleurListe), ligne.tvStatus.currentTextColor
                    )
                }
            }
        }
    }

    // Par l'accessibilité : Espresso 3.x ne sait pas cliquer sur les versions récentes d'Android
    private fun attendreTexte(texte: String, present: Boolean = true): AccessibilityNodeInfo? {
        val automate = InstrumentationRegistry.getInstrumentation().uiAutomation
        val limite = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < limite) {
            val trouve = automate.rootInActiveWindow?.findAccessibilityNodeInfosByText(texte)?.firstOrNull()
            if ((trouve != null) == present) return trouve
            SystemClock.sleep(50)
        }
        throw AssertionError("« $texte » ${if (present) "absent de" else "encore à"} l'écran")
    }

    @Test
    fun marquerRetrouveDemandeUneConfirmationDefinitive() {
        ouvrirDetail("VALIDEE").use { scenario ->
            scenario.onActivity { it.findViewById<View>(R.id.btnMarkFound).performClick() }
            attendreTexte("C'est définitif")

            attendreTexte("Annuler")!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)

            attendreTexte("C'est définitif", present = false)
            scenario.onActivity {
                assertEquals("Votre déclaration est validée", it.findViewById<TextView>(R.id.tvStatus).text.toString())
                assertEquals(true, it.findViewById<View>(R.id.btnMarkFound).isEnabled) // Rien n'est parti
            }
        }
    }
}
