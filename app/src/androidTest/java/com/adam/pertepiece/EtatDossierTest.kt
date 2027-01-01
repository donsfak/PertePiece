package com.adam.pertepiece

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/** Ce que le dossier retient, relit et annonce. Aucun appel à la vraie base. */
@RunWith(AndroidJUnit4::class)
class EtatDossierTest {

    private val outils = InstrumentationRegistry.getInstrumentation()

    private val carte = Declaration(
        id = "11111111-1111-4111-8111-111111111111", documentTypeId = 1, incidentDate = "2026-01-05",
        incidentLocation = "Cocody", description = "Dans un taxi", status = "EN_ATTENTE"
    )

    private var marques = 0
    private var effacements = 0
    private var lectures = 0

    /** [lue] : ce que répond la base à une relecture, ou l'erreur levée. */
    private fun etat(declaration: Declaration = carte, lue: () -> Declaration? = { fail("Relecture inattendue"); null }): EtatDossier {
        lateinit var etat: EtatDossier
        outils.runOnMainSync {
            etat = EtatDossier(SavedStateHandle(mapOf(EtatDossier.DECLARATION to Json.encodeToString(declaration))))
            etat.lire = { lectures++; lue() }
            etat.marquer = { marques++ }
            etat.verifierSession = {}
            etat.effacer = { effacements++ }
        }
        return etat
    }

    private fun EtatDossier.faire(action: EtatDossier.() -> Unit): EtatDossier.Affichage {
        outils.runOnMainSync { action() }
        val limite = SystemClock.uptimeMillis() + 5_000
        while (affichage.value.run { this.action != null || relecture } && SystemClock.uptimeMillis() < limite) SystemClock.sleep(20)
        return affichage.value
    }

    @Test
    fun retrouveeEtSupprimeeSansRelecture() {
        val retrouvee = etat().faire { marquerRetrouvee() }
        assertEquals("RETROUVE", retrouvee.declaration.status)
        assertEquals("C'est noté, vous l'avez retrouvée.", retrouvee.message)
        assertFalse(retrouvee.supprimee)

        val passeport = etat(carte.copy(documentTypeId = 2)).faire { marquerRetrouvee() }
        assertEquals("C'est noté, vous l'avez retrouvé.", passeport.message)

        assertTrue(etat().faire { supprimer() }.supprimee)
        assertEquals(0, lectures)
    }

    /** La base a enregistré, mais sa réponse s'est perdue : l'erreur serait fausse. */
    @Test
    fun uneReponsePerdueNEstPasUnEchec() {
        val etat = etat(lue = { carte.copy(status = "RETROUVE") })
        etat.marquer = { marques++; throw IOException("réponse perdue") }

        val apres = etat.faire { marquerRetrouvee() }

        assertEquals("RETROUVE", apres.declaration.status)
        assertEquals("C'est noté, vous l'avez retrouvée.", apres.message)
        assertEquals(listOf(1, 1), listOf(marques, lectures))
    }

    @Test
    fun unEchecMontreLeStatutDonneParUnAgent() {
        val rejetee = carte.copy(status = "REJETEE", adminComment = "Photo illisible")
        val refus = ErreurUtilisateur("Cette déclaration est traitée et ne peut plus être supprimée.")
        val etat = etat(lue = { rejetee })
        etat.effacer = { throw refus }

        val apresSuppression = etat.faire { supprimer() }
        assertEquals(rejetee, apresSuppression.declaration)
        assertEquals(refus.message, apresSuppression.message)
        assertFalse(apresSuppression.supprimee)

        val autre = etat(lue = { rejetee })
        autre.marquer = { throw IOException("coupure") }
        val apresRetrouvee = autre.faire { marquerRetrouvee() }
        assertEquals(rejetee, apresRetrouvee.declaration)
        assertEquals("Mise à jour impossible. Vérifiez votre connexion puis réessayez.", apresRetrouvee.message)
    }

    /** Une session expirée ou une coupure : ni succès, ni suppression annoncés, et le dossier reste. */
    @Test
    fun sansRelectureRienNEstAffirme() {
        listOf<() -> Declaration?>({ null }, { throw IOException("coupure") }).forEach { lue ->
            val suppression = etat(lue = lue).apply { effacer = { throw IOException("réponse perdue") } }.faire { supprimer() }
            assertEquals("Suppression non confirmée. Vérifiez votre connexion puis réessayez.", suppression.message)
            assertFalse(suppression.supprimee)
            assertEquals(carte, suppression.declaration)

            // Le dépôt dit « n'existe plus » quand la base ne renvoie aucune ligne
            val retrouvee = etat(lue = lue).apply { marquer = { throw ErreurUtilisateur("Cette déclaration n'existe plus.") } }
                .faire { marquerRetrouvee() }
            assertEquals("Mise à jour non confirmée. Vérifiez votre connexion puis réessayez.", retrouvee.message)
            assertEquals(carte, retrouvee.declaration)
        }
    }

    /** Sans session, la base ne montre aucune ligne : le dépôt croirait la déclaration déjà effacée. */
    @Test
    fun sansSessionRienNEstSupprimeNiAnnonce() {
        val etat = etat(lue = { null })
        etat.verifierSession = { throw ErreurUtilisateur("Votre session a expiré. Reconnectez-vous.") }

        val apres = etat.faire { supprimer() }

        assertEquals("Votre session a expiré. Reconnectez-vous.", apres.message)
        assertFalse(apres.supprimee)
        assertEquals(0, effacements)
    }

    /** L'app passe en arrière-plan pendant la suppression : la bibliothèque met la session de côté. */
    @Test
    fun uneSessionPerdueEnCoursDeRouteNeConfirmeRien() {
        val etat = etat(lue = { null })
        etat.verifierSession = { message -> if (effacements > 0) throw ErreurUtilisateur(message) }

        val apres = etat.faire { supprimer() }

        assertEquals("Suppression non confirmée. Vérifiez votre connexion puis réessayez.", apres.message)
        assertFalse(apres.supprimee)
        assertEquals(1, effacements)
    }

    @Test
    fun uneSeuleActionALaFois() {
        val reponse = CompletableDeferred<Unit>()
        val etat = etat()
        etat.marquer = { marques++; reponse.await() }
        outils.runOnMainSync {
            repeat(2) { etat.marquerRetrouvee() }
            etat.supprimer()
            assertEquals(ActionDossier.RETROUVER, etat.affichage.value.action)
        }
        etat.faire { reponse.complete(Unit) }
        assertEquals(listOf(1, 0), listOf(marques, effacements))

        val supprimee = etat()
        supprimee.faire { supprimer() }
        supprimee.faire { supprimer(); marquerRetrouvee() } // L'écran se ferme
        assertEquals(listOf(1, 1), listOf(marques, effacements))
    }

    @Test
    fun uneModificationEnregistreeSeVoitMemeSansRelecture() {
        val saisie = Declaration(
            id = carte.id, documentTypeId = 2, incidentDate = "2026-01-06", incidentLocation = "Plateau", description = "Au marché"
        )
        val avecPhoto = carte.copy(imageUrl = ANCIENNE)
        val etat = etat(avecPhoto, lue = { throw IOException("coupure") })

        val sansNouvellePhoto = etat.faire { revenirDuFormulaire(saisie, photoChangee = false) }
        assertEquals(saisie.copy(imageUrl = ANCIENNE), sansNouvellePhoto.declaration)
        assertFalse(sansNouvellePhoto.photoRemplacee)

        // Le chemin de la nouvelle photo reste inconnu, même après une autre modification ou « Je l'ai retrouvé »
        assertTrue(etat.faire { revenirDuFormulaire(saisie, photoChangee = true) }.photoRemplacee)
        assertTrue(etat.faire { revenirDuFormulaire(saisie, photoChangee = false) }.photoRemplacee)
        assertTrue(etat.faire { marquerRetrouvee() }.photoRemplacee)

        etat.lire = { avecPhoto.copy(imageUrl = NOUVELLE) }
        val relue = etat.faire { revenirDuFormulaire(null, photoChangee = false) }
        assertEquals(NOUVELLE, relue.declaration.imageUrl)
        assertFalse(relue.photoRemplacee)
    }

    /** « Je l'ai retrouvé » arrête la relecture en cours : la nouvelle photo resterait introuvable. */
    @Test
    fun uneActionNEmpechePasDeRelireLaNouvellePhoto() {
        val etat = etat(carte.copy(imageUrl = ANCIENNE))
        etat.lire = { CompletableDeferred<Declaration?>().await() }
        outils.runOnMainSync { etat.revenirDuFormulaire(carte, photoChangee = true) }

        etat.lire = { carte.copy(imageUrl = NOUVELLE, status = "RETROUVE") }
        etat.faire { marquerRetrouvee() }
        etat.faire { } // La relecture qui suit

        assertEquals(NOUVELLE, etat.affichage.value.declaration.imageUrl)
        assertFalse(etat.affichage.value.photoRemplacee)
    }

    @Test
    fun unFormulaireQuitteRelitLaLigneSansRienAnnoncer() {
        val prise = etat(lue = { carte.copy(status = "EN_TRAITEMENT") }).faire { revenirDuFormulaire(null, photoChangee = false) }
        assertEquals("EN_TRAITEMENT", prise.declaration.status)

        val vide = etat(lue = { null }).faire { revenirDuFormulaire(null, photoChangee = false) }
        assertEquals(carte, vide.declaration)
        assertNull(vide.message)
    }

    /** Une relecture partie avant « Je l'ai retrouvé » répondrait l'ancien statut. */
    @Test
    fun uneRelectureLenteNeRamenePasLAncienStatut() {
        val reponse = CompletableDeferred<Unit>()
        val etat = etat()
        etat.lire = { reponse.await(); carte }
        outils.runOnMainSync { etat.revenirDuFormulaire(null, photoChangee = false) }

        etat.faire { marquerRetrouvee() }
        val apres = etat.faire { reponse.complete(Unit) }
        SystemClock.sleep(200)

        assertEquals("RETROUVE", apres.declaration.status)
        assertEquals("RETROUVE", etat.affichage.value.declaration.status)
    }

    private companion object {
        const val ANCIENNE = "11111111-1111-4111-8111-111111111111/22222222-2222-4222-8222-222222222222.jpg"
        const val NOUVELLE = "11111111-1111-4111-8111-111111111111/33333333-3333-4333-8333-333333333333.jpg"
    }
}
