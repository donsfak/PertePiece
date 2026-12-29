package com.adam.pertepiece

import android.content.Context
import android.content.Intent
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** La base renvoie 2026-01-05 : chaque écran doit montrer 05/01/2026. */
@RunWith(AndroidJUnit4::class)
class DatesEcransTest {

    private val declaration = Declaration(
        id = "11111111-1111-4111-8111-111111111111",
        documentTypeId = 1,
        incidentDate = "2026-01-05",
        incidentLocation = "Cocody"
    )

    private fun ecran(classe: Class<out AppCompatActivity>, cle: String) = Intent(
        ApplicationProvider.getApplicationContext<Context>(), classe
    ).putExtra(cle, Json.encodeToString(declaration))

    private fun dateDe(intent: Intent, idChamp: Int): String {
        var date = ""
        ActivityScenario.launch<AppCompatActivity>(intent).use { scenario ->
            scenario.onActivity { date = it.findViewById<TextView>(idChamp).text.toString() }
        }
        return date
    }

    @Test
    fun leFormulaireDeModificationReprendLaDateDansLeFormatQuIlAccepte() {
        val intent = ecran(DeclarationFormActivity::class.java, "EDIT_DECLARATION_JSON")
        assertEquals("05/01/2026", dateDe(intent, R.id.inputDate))
    }

    @Test
    fun leDetailAfficheLaDateEnFrancais() {
        val intent = ecran(DeclarationDetailsActivity::class.java, "DECLARATION_JSON")
        assertEquals("05/01/2026", dateDe(intent, R.id.tvDate))
    }

    @Test
    fun laListeAfficheLaDateEnFrancais() {
        // Le formulaire sert seulement à obtenir le thème de l'app
        val intent = ecran(DeclarationFormActivity::class.java, "EDIT_DECLARATION_JSON")
        ActivityScenario.launch<AppCompatActivity>(intent).use { scenario ->
            scenario.onActivity { activite ->
                val adapter = DeclarationAdapter(listOf(declaration)) {}
                val ligne = adapter.onCreateViewHolder(FrameLayout(activite), 0)
                adapter.onBindViewHolder(ligne, 0)
                assertEquals("05/01/2026", ligne.tvDate.text.toString())
            }
        }
    }
}
