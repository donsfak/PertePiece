package com.adam.pertepiece

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ErrorResult
import coil.request.SuccessResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/** Aucun de ces tests n'appelle la vraie base : lectures, écritures et photos sont remplacées. */
@RunWith(AndroidJUnit4::class)
class DossierEcranTest {

    private val outils = InstrumentationRegistry.getInstrumentation()
    private val application = outils.targetContext.applicationContext as Application

    /** Les photos qui se chargent, par chemin. Les autres échouent. */
    private val photosDuServeur = mutableMapOf<String, GradientDrawable>()
    private val demandees = mutableListOf<String>()

    @Before
    fun remplacerLeServeur() = Coil.setImageLoader(
        ImageLoader.Builder(application).components {
            add(Interceptor { chaine ->
                val demande = chaine.request
                val photo = demande.data as? PhotoPrivee ?: return@Interceptor chaine.proceed(demande)
                demandees += photo.chemin
                photosDuServeur[photo.chemin]?.let { SuccessResult(it, demande, DataSource.NETWORK) }
                    ?: ErrorResult(null, demande, IOException("Hors ligne"))
            })
        }.build()
    )

    @After
    fun nettoyer() = Coil.reset()

    private fun declaration(statut: String = "EN_ATTENTE", piece: Long = 1, photo: String? = null) = Declaration(
        id = "11111111-1111-4111-8111-111111111111", userId = "99999999-9999-4999-8999-999999999999", documentTypeId = piece,
        incidentDate = "2026-01-05", incidentLocation = "Cocody", description = "Dans un taxi", status = statut,
        adminComment = "Photo illisible", imageUrl = photo
    )

    /** [lue] : ce que la base répond à une relecture. */
    private fun dansLeDossier(
        declaration: Declaration, lue: () -> Declaration? = { null },
        verifier: (ActivityScenario<DeclarationDetailsActivity>, DeclarationDetailsActivity) -> Unit
    ) = ActivityScenario.launch<DeclarationDetailsActivity>(
        Intent(application, DeclarationDetailsActivity::class.java).putExtra("DECLARATION_JSON", Json.encodeToString(declaration))
    ).use { scenario ->
        lateinit var ecran: DeclarationDetailsActivity
        scenario.onActivity { ecran = it; it.etat.lire = { lue() }; it.etat.verifierSession = {} }
        verifier(scenario, ecran)
    }

    private fun attendre(quoi: String, condition: () -> Boolean) {
        val limite = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < limite) {
            var vrai = false
            outils.runOnMainSync { vrai = condition() }
            if (vrai) return
            SystemClock.sleep(50)
        }
        fail("Attendu : $quoi")
    }

    private fun Activity.vue(id: Int): View = findViewById(id)
    private fun Activity.texte(id: Int) = findViewById<TextView>(id).text.toString()
    private fun Activity.appuyer(id: Int, fois: Int = 1) = outils.runOnMainSync { repeat(fois) { vue(id).performClick() } }
    private fun Activity.montres(vararg ids: Int) = ids.filter { vue(it).isShown }

    private fun aLEcran(texte: String): AccessibilityNodeInfo? =
        outils.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText(texte)?.firstOrNull()

    private fun attendreALEcran(texte: String): AccessibilityNodeInfo {
        val limite = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < limite) aLEcran(texte)?.let { return it } ?: SystemClock.sleep(50)
        throw AssertionError("« $texte » n'est pas à l'écran")
    }

    /** Le bouton exact : le titre de la question contient souvent le même mot. */
    private fun repondre(bouton: String) {
        attendreALEcran(bouton)
        outils.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(bouton)
            .single { it.text.toString() == bouton }.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private inline fun <reified A : Activity> ouvrir(appui: () -> Unit): A {
        val moniteur: Instrumentation.ActivityMonitor = outils.addMonitor(A::class.java.name, null, false)
        appui()
        return requireNotNull(outils.waitForMonitorWithTimeout(moniteur, 5_000)) { "${A::class.simpleName} ne s'est pas ouvert" } as A
    }

    private fun ecransEmpiles() = (application.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
        .appTasks.sumOf { it.taskInfo.numActivities }

    // --- Ce que montre le dossier ---

    @Test
    fun chaquePieceASonNomSonAccordEtSonDessin() {
        TypePiece.entries.forEach { piece ->
            dansLeDossier(declaration(piece = piece.id)) { _, ecran ->
                val feminin = piece == TypePiece.CARTE_IDENTITE || piece == TypePiece.AUTRE
                outils.runOnMainSync {
                    assertEquals(piece.nom, ecran.texte(R.id.tvDocType))
                    assertEquals(if (feminin) "Perdue le 05/01/2026" else "Perdu le 05/01/2026", ecran.texte(R.id.tvDate))
                    assertEquals("Cocody", ecran.texte(R.id.tvLocation))
                    assertEquals(if (feminin) "Je l'ai retrouvée" else "Je l'ai retrouvé", ecran.texte(R.id.btnMarkFound))
                    assertTrue(ecran.findViewById<ImageView>(R.id.dessinPiece).drawable != null)
                }
            }
        }
    }

    @Test
    fun laPhotoEstMontreeAbsenteOuSignalee() {
        val blocs = intArrayOf(R.id.cadrePhoto, R.id.icAgrandir, R.id.tvPhotoIndisponible)
        photosDuServeur[PHOTO_A] = GradientDrawable().apply { setSize(300, 200) }
        dansLeDossier(declaration(photo = PHOTO_A)) { _, ecran ->
            attendre("Photo montrée") { ecran.montres(*blocs) == listOf(R.id.cadrePhoto, R.id.icAgrandir) }
        }
        dansLeDossier(declaration(photo = PHOTO_B)) { _, ecran ->
            attendre("Message à la place de la photo") { ecran.montres(*blocs) == listOf(R.id.tvPhotoIndisponible) }
        }
        // Les anciennes adresses web comptent comme sans photo
        listOf(null, "https://exemple.invalid/photo.jpg").forEach { adresse ->
            dansLeDossier(declaration(photo = adresse)) { _, ecran ->
                attendre("Description en pleine largeur") {
                    ecran.montres(*blocs).isEmpty() && ecran.vue(R.id.blocDescription).run { width > 0 && width == ecran.vue(R.id.photoEtDescription).width }
                }
            }
        }
    }

    @Test
    fun leLecteurDEcranLitLesEtapesEnUnePhrase() = dansLeDossier(declaration("EN_TRAITEMENT")) { _, ecran ->
        outils.runOnMainSync {
            val etapes = ecran.vue(R.id.etapes)
            assertEquals("Étape 2 sur 3 : en traitement", etapes.contentDescription)
            assertTrue(ViewCompat.isScreenReaderFocusable(etapes))
            assertTrue("Pièce, date et lieu lus séparément", ViewCompat.isScreenReaderFocusable(ecran.vue(R.id.blocTitre)))
            assertEquals("Retour", ecran.vue(R.id.btnRetour).contentDescription)
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, ecran.vue(R.id.dessinPiece).importantForAccessibility)
        }
        assertFalse("Le nom d'une étape est lu à part", attendreALEcran("Reçue").isImportantForAccessibility)
        assertTrue(attendreALEcran("Dans un taxi").isImportantForAccessibility)
    }

    @Test
    fun lesEtapesPassentLUneSousLAutreQuandLaPlaceManque() = dansLeDossier(declaration()) { _, ecran ->
        val etapes = ecran.findViewById<LinearLayout>(R.id.etapes)
        listOf(411 to true, 250 to false, 411 to true).forEach { (largeur, enLigne) ->
            outils.runOnMainSync {
                ecran.onConfigurationChanged(Configuration(ecran.resources.configuration).apply { screenWidthDp = largeur })
            }
            attendre("En ligne à $largeur dp : $enLigne") {
                !etapes.isLayoutRequested && (etapes.getChildAt(0).top == etapes.getChildAt(1).top) == enLigne &&
                    (0..2).all { etapes.getChildAt(it).width > 0 }
            }
        }
    }

    // --- Photo en plein écran ---

    @Test
    fun laPhotoSOuvreEnEntierEtSeFerme() {
        photosDuServeur[PHOTO_A] = GradientDrawable().apply { setSize(300, 200) }
        dansLeDossier(declaration(photo = PHOTO_A)) { _, ecran ->
            attendre("Photo chargée") { ecran.vue(R.id.cadrePhoto).isEnabled }
            assertEquals("Agrandir la photo jointe", ecran.vue(R.id.cadrePhoto).contentDescription)

            val fermetures = listOf<(Activity) -> Unit>(
                { it.vue(R.id.btnFermer).performClick() },
                { (it as PhotoActivity).onBackPressedDispatcher.onBackPressed() }
            )
            fermetures.forEach { fermer ->
                val avant = ecransEmpiles()
                val photo = ouvrir<PhotoActivity> { ecran.appuyer(R.id.cadrePhoto, fois = 2) }
                assertEquals("Un seul écran malgré le double appui", avant + 1, ecransEmpiles())
                val entiere = photo.findViewById<ImageView>(R.id.photoEntiere)
                attendre("Photo entière") { entiere.isShown && entiere.drawable === photosDuServeur[PHOTO_A] }
                outils.runOnMainSync {
                    assertEquals(ImageView.ScaleType.FIT_CENTER, entiere.scaleType)
                    assertEquals("Photo jointe à la déclaration", entiere.contentDescription)
                    assertEquals("Fermer la photo", photo.vue(R.id.btnFermer).contentDescription)
                    assertTrue("Le bouton cache la photo", photo.vue(R.id.btnFermer).bottom <= entiere.top)
                    fermer(photo)
                }
                attendre("Retour au dossier") { photo.isFinishing && ecran.hasWindowFocus() }
            }
        }
    }

    @Test
    fun unePhotoEntiereQuiNeSeChargePasEstDite() {
        val photo = outils.startActivitySync(
            PhotoActivity.intention(application, PhotoPrivee(PHOTO_B)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        attendre("Message") { photo.montres(R.id.photoEntiere, R.id.tvPhotoIndisponible) == listOf(R.id.tvPhotoIndisponible) }
        outils.runOnMainSync { photo.finish() }
    }

    // --- Confirmations et double envoi ---

    @Test
    fun supprimerDemandeUneFoisPuisNEnvoieQuUneFois() {
        var effacements = 0
        val reponse = CompletableDeferred<Unit>()
        dansLeDossier(declaration(photo = PHOTO_B)) { _, ecran ->
            ecran.etat.effacer = { effacements++; reponse.await() }

            ecran.appuyer(R.id.btnDelete, fois = 2)
            attendreALEcran("sa photo sera effacée")
            repondre("Annuler")
            attendreALEcran("Votre déclaration est bien reçue") // Pas de seconde question dessous
            assertEquals(0, effacements)

            ecran.appuyer(R.id.btnDelete)
            attendreALEcran("Annuler")
            repondre("Supprimer")
            attendre("Suppression en cours") { ecran.texte(R.id.btnDelete) == "Suppression en cours…" }
            outils.runOnMainSync {
                assertFalse(ecran.vue(R.id.btnDelete).isClickable)
                listOf(R.id.btnEdit, R.id.btnMarkFound).forEach { assertFalse(ecran.vue(it).isEnabled) }
                ecran.onBackPressedDispatcher.onBackPressed()
                assertFalse("Le retour ferme pendant la suppression", ecran.isFinishing)
            }

            reponse.complete(Unit)
            attendre("Dossier fermé") { ecran.isFinishing }
            assertEquals(1, effacements)
        }
    }

    @Test
    fun apresUnEchecLesBoutonsReviennentSelonLeNouveauStatut() =
        dansLeDossier(declaration(), lue = { declaration("EN_TRAITEMENT") }) { _, ecran ->
            ecran.etat.effacer = { throw ErreurUtilisateur("Panne simulée") }
            ecran.appuyer(R.id.btnDelete)
            attendreALEcran("Annuler")
            repondre("Supprimer")

            val boutons = intArrayOf(R.id.btnEdit, R.id.btnNouvelle, R.id.btnMarkFound, R.id.btnDelete)
            attendre("Statut de l'agent") { ecran.texte(R.id.tvStatus) == "Un agent examine votre dossier" }
            attendre("Un seul bouton, actif") {
                ecran.montres(*boutons) == listOf(R.id.btnMarkFound) && ecran.vue(R.id.btnMarkFound).run { isEnabled && isClickable }
            }
            assertFalse(ecran.isFinishing)
        }

    @Test
    fun uneRotationGardeLaQuestionEtLEnvoiEnCours() {
        val reponse = CompletableDeferred<Unit>()
        var marques = 0
        dansLeDossier(declaration("VALIDEE")) { scenario, ecran ->
            ecran.etat.marquer = { marques++; reponse.await() }
            fun tourner(sens: Int, orientation: Int) {
                outils.runOnMainSync { ecran.requestedOrientation = sens }
                attendre("Écran tourné") { ecran.resources.configuration.orientation == orientation }
                scenario.onActivity { assertSame("Écran recréé", ecran, it) }
            }
            ecran.appuyer(R.id.btnMarkFound)
            attendreALEcran("Vous l'avez retrouvée")
            tourner(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            repondre("Je l'ai retrouvée")
            attendre("En cours") { ecran.texte(R.id.btnMarkFound) == "Enregistrement en cours…" }
            tourner(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)

            reponse.complete(Unit)
            attendre("Retrouvée") { ecran.texte(R.id.tvStatus) == "Bonne nouvelle, vous l'avez retrouvée" }
            outils.runOnMainSync {
                assertEquals(
                    listOf(R.id.btnDelete), ecran.montres(R.id.btnEdit, R.id.btnNouvelle, R.id.btnMarkFound, R.id.btnDelete)
                )
            }
            assertEquals(1, marques)
        }
    }

    // --- Fermeture par Android ---

    /** Sans son ViewModel, l'écran recréé n'a plus que l'intent et la mémoire enregistrée, comme après une fermeture. */
    @Test
    fun apresUneFermetureParAndroidLaDerniereVersionRevient() =
        dansLeDossier(declaration(), lue = { declaration("REJETEE").copy(incidentLocation = "Plateau") }) { scenario, ecran ->
            outils.runOnMainSync { ecran.etat.revenirDuFormulaire(null, photoChangee = false) }
            attendre("Version relue") { ecran.texte(R.id.tvLocation) == "Plateau" }

            scenario.onActivity { it.viewModelStore.clear() }
            scenario.recreate()

            scenario.onActivity { apres ->
                assertNotSame(ecran.etat, apres.etat)
                assertTrue("L'intent a changé", apres.intent.getStringExtra("DECLARATION_JSON")!!.contains("Cocody"))
                assertEquals(
                    listOf("Plateau", "Cette déclaration est rejetée", "Photo illisible"),
                    listOf(R.id.tvLocation, R.id.tvStatus, R.id.tvMotif).map { apres.texte(it) }
                )
            }
        }

    // --- Formulaire ---

    @Test
    fun unDoubleAppuiNOuvreQuUnFormulaire() {
        listOf("EN_ATTENTE" to R.id.btnEdit, "REJETEE" to R.id.btnNouvelle).forEach { (statut, bouton) ->
            dansLeDossier(declaration(statut)) { _, ecran ->
                val avant = ecransEmpiles()
                val formulaire = ouvrir<DeclarationFormActivity> { ecran.appuyer(bouton, fois = 2) }
                assertEquals(avant + 1, ecransEmpiles())

                // Une fois revenu, il se rouvre
                outils.runOnMainSync { formulaire.onBackPressedDispatcher.onBackPressed() }
                attendre("Retour au dossier") { ecran.hasWindowFocus() }
                val second = ouvrir<DeclarationFormActivity> { ecran.appuyer(bouton) }
                outils.runOnMainSync { second.finish() }
                attendre("Second retour au dossier") { ecran.hasWindowFocus() }
            }
        }
    }

    @Test
    fun apresModifierLeDossierEstAJourOuInchange() {
        val enregistree = declaration().copy(incidentLocation = "Plateau", adminComment = null)
        var base = declaration()
        dansLeDossier(declaration(), lue = { base }) { _, ecran ->
            val quitte = ouvrir<DeclarationFormActivity> { ecran.appuyer(R.id.btnEdit) }
            outils.runOnMainSync { quitte.onBackPressedDispatcher.onBackPressed() }
            attendre("Retour au dossier") { ecran.hasWindowFocus() }
            assertEquals("Cocody", ecran.texte(R.id.tvLocation))

            val formulaire = ouvrir<DeclarationFormActivity> { ecran.appuyer(R.id.btnEdit) }
            outils.runOnMainSync {
                formulaire.etat.enregistrer = { _, _, creation -> assertFalse(creation); base = enregistree; true }
                formulaire.findViewById<EditText>(R.id.inputLocation).setText("Plateau")
                formulaire.vue(R.id.btnEnvoyer).performClick()
            }
            attendre("Dossier à jour") { ecran.hasWindowFocus() && ecran.texte(R.id.tvLocation) == "Plateau" }
            assertFalse(ecran.isFinishing)
        }
    }

    /** L'ancienne photo est effacée du serveur, mais l'app pourrait encore l'avoir en mémoire. */
    @Test
    fun lAnciennePhotoNeRevientPasApresUnRemplacement() {
        photosDuServeur[PHOTO_A] = GradientDrawable().apply { setSize(300, 200) }
        photosDuServeur[PHOTO_B] = GradientDrawable().apply { setSize(200, 300) }
        var lue: () -> Declaration? = { throw IOException("coupure") }
        dansLeDossier(declaration(photo = PHOTO_A), lue = { lue() }) { scenario, ecran ->
            val vignette = ecran.findViewById<ImageView>(R.id.ivDetailImage)
            attendre("Ancienne photo") { vignette.drawable === photosDuServeur[PHOTO_A] }

            outils.runOnMainSync { ecran.etat.revenirDuFormulaire(declaration(), photoChangee = true) }
            attendre("Message, sans l'ancienne photo") {
                ecran.montres(R.id.cadrePhoto, R.id.tvPhotoIndisponible) == listOf(R.id.tvPhotoIndisponible) && vignette.drawable == null
            }
            val formulaire = ouvrir<DeclarationFormActivity> { ecran.appuyer(R.id.btnEdit) }
            attendre("Ni ancienne photo, ni « Ajouter une photo » dans le formulaire") {
                formulaire.montres(R.id.apercuPhoto, R.id.btnAjouterPhoto, R.id.tvPhotoIndisponible, R.id.btnChangerPhoto) ==
                    listOf(R.id.tvPhotoIndisponible, R.id.btnChangerPhoto)
            }
            outils.runOnMainSync { formulaire.onBackPressedDispatcher.onBackPressed() }
            attendre("Retour au dossier") { ecran.hasWindowFocus() }
            assertEquals(listOf(PHOTO_A), demandees)

            // Le réseau revient : il suffit de rouvrir l'app
            scenario.moveToState(Lifecycle.State.CREATED)
            lue = { declaration(photo = PHOTO_B) }
            scenario.moveToState(Lifecycle.State.RESUMED)
            attendre("Nouvelle photo") { ecran.vue(R.id.cadrePhoto).isShown && vignette.drawable === photosDuServeur[PHOTO_B] }
        }
    }

    @Test
    fun uneNouvelleDeclarationReprendLesChampsSansToucherAuRejet() {
        val rejetee = declaration("REJETEE", piece = 4, photo = PHOTO_B)
        val envois = mutableListOf<Triple<Declaration, ByteArray?, Boolean>>()
        dansLeDossier(rejetee, lue = { fail("Le dossier rejeté n'a pas à être relu"); null }) { _, ecran ->
            val quitte = ouvrir<DeclarationFormActivity> { ecran.appuyer(R.id.btnNouvelle) }
            outils.runOnMainSync {
                assertEquals("Envoyer ma déclaration", quitte.texte(R.id.btnEnvoyer))
                assertEquals(
                    listOf("05/01/2026", "Cocody", "Dans un taxi"),
                    listOf(R.id.inputDate, R.id.inputLocation, R.id.inputDescription).map { quitte.texte(it) }
                )
                assertTrue("La photo est reprise", quitte.vue(R.id.btnAjouterPhoto).isShown)
                quitte.onBackPressedDispatcher.onBackPressed()
                assertTrue("Une question alors que rien n'a changé", quitte.isFinishing)
            }
            attendre("Retour au dossier") { ecran.hasWindowFocus() }
            assertEquals("Cette déclaration est rejetée", ecran.texte(R.id.tvStatus))

            val formulaire = ouvrir<DeclarationFormActivity> { ecran.appuyer(R.id.btnNouvelle) }
            outils.runOnMainSync {
                formulaire.etat.enregistrer = { declaration, photo, creation -> envois.add(Triple(declaration, photo, creation)) }
                formulaire.vue(R.id.btnEnvoyer).performClick()
            }
            attendre("Dossier rejeté fermé") { ecran.isFinishing }

            val (envoyee, photo, creation) = envois.single()
            assertTrue(creation)
            assertEquals(null, photo)
            assertNotEquals(rejetee.id, envoyee.id)
            assertEquals(formulaire.etat.idCreation, envoyee.id)
            // Rien d'autre du rejet ne part : ni photo, ni motif, ni statut
            assertEquals(
                Declaration(
                    id = envoyee.id, documentTypeId = 4, incidentDate = "2026-01-05", incidentLocation = "Cocody", description = "Dans un taxi"
                ),
                envoyee
            )
            assertEquals(rejetee, ecran.etat.affichage.value.declaration)
        }
    }

    private companion object {
        const val PHOTO_A = "11111111-1111-4111-8111-111111111111/22222222-2222-4222-8222-222222222222.jpg"
        const val PHOTO_B = "11111111-1111-4111-8111-111111111111/33333333-3333-4333-8333-333333333333.jpg"
    }
}
