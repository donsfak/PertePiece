package com.adam.pertepiece

import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.widget.EditText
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
import java.time.LocalDate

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
        assertEquals("Perdue le 05/01/2026", dateDe(intent, R.id.tvDate))
    }

    @Test
    fun laListeAfficheLaDateEnFrancais() {
        // Le formulaire sert seulement à obtenir le thème de l'app
        val intent = ecran(DeclarationFormActivity::class.java, "EDIT_DECLARATION_JSON")
        ActivityScenario.launch<AppCompatActivity>(intent).use { scenario ->
            scenario.onActivity { activite ->
                val adapter = DeclarationAdapter(lignesAccueil(listOf(declaration))) {}
                val ligne = adapter.onCreateViewHolder(FrameLayout(activite), 0)
                adapter.onBindViewHolder(ligne, 0)
                assertEquals("05/01/2026 · Cocody", ligne.tvDateLieu.text.toString())
            }
        }
    }

    /** Ouvre le calendrier du formulaire et renvoie la date qu'il propose. */
    private fun dateProposee(intent: Intent): LocalDate {
        lateinit var date: LocalDate
        ActivityScenario.launch<DeclarationFormActivity>(intent).use { scenario ->
            scenario.onActivity { formulaire ->
                val calendrier = formulaire.creerCalendrier(formulaire.findViewById(R.id.inputDate))
                calendrier.show()
                val choix = calendrier.datePicker
                date = LocalDate.of(choix.year, choix.month + 1, choix.dayOfMonth)
                calendrier.dismiss()
            }
        }
        return date
    }

    @Test
    fun enModificationLeCalendrierSOuvreSurLaDateSaisie() {
        val intent = ecran(DeclarationFormActivity::class.java, "EDIT_DECLARATION_JSON")
        assertEquals(LocalDate.of(2026, 1, 5), dateProposee(intent))
    }

    @Test
    fun enCreationLeCalendrierSOuvreSurAujourdHui() {
        val intent = Intent(
            ApplicationProvider.getApplicationContext<Context>(), DeclarationFormActivity::class.java
        )
        assertEquals(LocalDate.now(), dateProposee(intent))
    }

    @Test
    fun validerLeCalendrierSansRienChangerGardeLaDate() {
        val intent = ecran(DeclarationFormActivity::class.java, "EDIT_DECLARATION_JSON")
        ActivityScenario.launch<DeclarationFormActivity>(intent).use { scenario ->
            scenario.onActivity { formulaire ->
                val champ = formulaire.findViewById<EditText>(R.id.inputDate)
                val calendrier = formulaire.creerCalendrier(champ)
                calendrier.onClick(calendrier, DialogInterface.BUTTON_POSITIVE)
                assertEquals("05/01/2026", champ.text.toString())
            }
        }
    }
}
