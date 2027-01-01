package com.adam.pertepiece

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.TextView
import androidx.lifecycle.SavedStateHandle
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/**
 * Aucun de ces tests n'appelle la vraie base : l'enregistrement et le chargement de la photo enregistrée sont remplacés.
 * Les photos sont dessinées ici.
 */
@RunWith(AndroidJUnit4::class)
class FormulaireEcranTest {

    private val outils = InstrumentationRegistry.getInstrumentation()
    private val application = outils.targetContext.applicationContext as Application
    private val fichiers = listOf("photo-a", "photo-b").map { File(application.cacheDir, it) }

    /** Ce que le formulaire a demandé d'enregistrer. */
    private val envois = mutableListOf<Pair<Declaration, ByteArray?>>()

    /** Ce que donne la photo enregistrée. `null` : elle ne se charge pas. */
    private var photoDuServeur: Drawable? = null

    @Before
    fun remplacerLeServeur() = Coil.setImageLoader(
        ImageLoader.Builder(application).components {
            add(Interceptor { chaine ->
                val demande = chaine.request
                if (demande.data !is PhotoPrivee) return@Interceptor chaine.proceed(demande)
                photoDuServeur?.let { SuccessResult(it, demande, DataSource.NETWORK) }
                    ?: ErrorResult(null, demande, IOException("Hors ligne"))
            })
        }.build()
    )

    @After
    fun nettoyer() {
        Coil.reset()
        fichiers.forEach { it.delete() }
    }

    private fun dessiner(fichier: File, couleur: Int, largeur: Int = 300, hauteur: Int = 200): Uri {
        val image = Bitmap.createBitmap(largeur, hauteur, Bitmap.Config.ARGB_8888).apply { eraseColor(couleur) }
        fichier.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(fichier)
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
    private fun Activity.pieces() = PIECES.filter { findViewById<RadioButton>(it).isChecked }

    private fun DeclarationFormActivity.remplir() {
        vue(R.id.tuilePasseport).performClick()
        findViewById<EditText>(R.id.inputDate).setText("05/01/2026")
        findViewById<EditText>(R.id.inputLocation).setText("Cocody")
    }

    private fun modification(photo: String? = null) = Intent(application, DeclarationFormActivity::class.java).putExtra(
        "EDIT_DECLARATION_JSON",
        Json.encodeToString(
            Declaration(
                id = "11111111-1111-4111-8111-111111111111", documentTypeId = 4, incidentDate = "2026-01-05",
                incidentLocation = "Cocody", description = "Dans un taxi", imageUrl = photo
            )
        )
    )

    /** La fenêtre au premier plan montre-t-elle ce texte ? */
    private fun aLEcran(texte: String): AccessibilityNodeInfo? =
        outils.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText(texte)?.firstOrNull()

    private fun attendreALEcran(texte: String): AccessibilityNodeInfo {
        val limite = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < limite) aLEcran(texte)?.let { return it } ?: SystemClock.sleep(50)
        throw AssertionError("« $texte » n'est pas à l'écran")
    }

    private fun ActivityScenario<DeclarationFormActivity>.ecran(): DeclarationFormActivity {
        lateinit var ecran: DeclarationFormActivity
        onActivity { ecran = it }
        return ecran
    }

    /** La base refuse un doublon si l'id ne change pas d'un essai à l'autre. */
    @Test
    fun lEcranRecreeGardeLIdEtLaSaisie() {
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            val avant = scenario.ecran()
            scenario.onActivity { it.findViewById<EditText>(R.id.inputLocation).setText("Cocody") }

            scenario.recreate()

            assertTrue("L'écran n'a pas été recréé", scenario.ecran() !== avant)
            assertEquals(avant.etat.idCreation, scenario.ecran().etat.idCreation)
            scenario.onActivity { assertEquals("Cocody", it.findViewById<EditText>(R.id.inputLocation).text.toString()) }
        }
    }

    @Test
    fun deuxFormulairesOntDeuxIds() {
        val ids = List(2) {
            ActivityScenario.launch(DeclarationFormActivity::class.java).use { it.ecran().etat.idCreation }
        }
        assertNotEquals(ids[0], ids[1])
    }

    /** Le recréer fermerait le calendrier ou la question du retour. */
    @Test
    fun uneRotationNeRecreePasLEcran() {
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            val avant = scenario.ecran()
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }

            val limite = SystemClock.uptimeMillis() + 5_000
            fun enPaysage() =
                scenario.ecran().resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            while (!enPaysage() && SystemClock.uptimeMillis() < limite) SystemClock.sleep(50)

            assertTrue("L'écran n'a pas tourné", enPaysage())
            assertSame(avant, scenario.ecran())
        }
    }

    @Test
    fun aucunePieceAuDepartPuisUneSeuleAvecSaCoche() {
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            scenario.onActivity { ecran ->
                assertEquals(emptyList<Int>(), ecran.pieces())
                assertEquals(TypePiece.entries.map { it.nom }, PIECES.map { ecran.texte(it) })

                listOf(R.id.tuileCarte, R.id.tuileAutre).forEach { choisie ->
                    ecran.vue(choisie).performClick()

                    assertEquals(listOf(choisie), ecran.pieces())
                    PIECES.forEach { id ->
                        val tuile = ecran.findViewById<RadioButton>(id)
                        assertEquals("Coche", id == choisie, tuile.compoundDrawablesRelative[2] != null)
                        val annonce = tuile.createAccessibilityNodeInfo()
                        assertEquals(RadioButton::class.java.name, annonce.className)
                        assertTrue(annonce.isCheckable)
                        @Suppress("DEPRECATION")
                        assertEquals("Annonce", id == choisie, annonce.isChecked)
                    }
                }
            }
        }
    }

    @Test
    fun laModificationEstPreremplie() {
        ActivityScenario.launch<DeclarationFormActivity>(modification()).use { scenario ->
            scenario.onActivity { ecran ->
                assertEquals("Modifiez votre déclaration", ecran.texte(R.id.tvTitre))
                assertEquals("Enregistrer", ecran.texte(R.id.btnEnvoyer))
                assertEquals(listOf(R.id.tuileExtrait), ecran.pieces())
                assertEquals(listOf("05/01/2026", "Cocody", "Dans un taxi"), CHAMPS.map { ecran.texte(it) })
            }
        }
    }

    @Test
    fun unChampManquantNEnvoieRien() {
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            scenario.onActivity { ecran ->
                ecran.etat.enregistrer = { declaration, photo, _ -> envois.add(declaration to photo) }
                ecran.vue(R.id.btnEnvoyer).performClick()
                ecran.vue(R.id.tuilePasseport).performClick()
                ecran.vue(R.id.btnEnvoyer).performClick()
                ecran.findViewById<EditText>(R.id.inputDate).setText("05/01/2026")
                ecran.vue(R.id.btnEnvoyer).performClick()

                assertEquals(0, envois.size)
                assertEquals("Envoyer ma déclaration", ecran.texte(R.id.btnEnvoyer))
            }
        }
    }

    @Test
    fun unDoubleAppuiNEnvoieQuUneFoisMemeSiLEcranEstRecree() {
        val reponse = CompletableDeferred<Boolean>()
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            val avant = scenario.ecran()
            scenario.onActivity { ecran ->
                ecran.etat.enregistrer = { declaration, photo, _ -> envois.add(declaration to photo); reponse.await() }
                ecran.remplir()
                repeat(2) { ecran.vue(R.id.btnEnvoyer).performClick() }
            }
            attendre("Envoi en cours") { avant.texte(R.id.btnEnvoyer) == "Envoi en cours…" }

            scenario.recreate()

            val apres = scenario.ecran()
            assertTrue("L'écran n'a pas été recréé", apres !== avant)
            attendre("Envoi en cours, écran recréé") { apres.texte(R.id.btnEnvoyer) == "Envoi en cours…" }
            scenario.onActivity { ecran ->
                (PIECES + CHAMPS).forEach { assertFalse("Une correction serait perdue", ecran.vue(it).isEnabled) }
                ecran.vue(R.id.btnEnvoyer).performClick()
                ecran.etat.envoyer(envois.single().first, creation = true)
                ecran.onBackPressedDispatcher.onBackPressed()
                assertFalse("Le retour ferme pendant l'envoi", ecran.isFinishing)
            }
            assertEquals(1, envois.size)

            reponse.complete(true)
            attendre("Formulaire fermé") { apres.isFinishing }
            assertEquals(1, envois.size)
        }
    }

    @Test
    fun apresUneErreurToutResteEtLeNouvelEssaiGardeLId() {
        val photo = dessiner(fichiers[0], Color.RED)
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            val ecran = scenario.ecran()
            scenario.onActivity {
                it.etat.enregistrer = { declaration, jpeg, _ ->
                    envois.add(declaration to jpeg)
                    if (envois.size == 1) throw ErreurUtilisateur("Panne simulée") else true
                }
                it.remplir()
                it.etat.choisirPhoto(photo)
            }
            attendre("Photo prête") { ecran.etat.affichage.value.photo != null }

            scenario.onActivity { it.vue(R.id.btnEnvoyer).performClick() }
            attendre("Bouton de nouveau actif") {
                envois.size == 1 && ecran.texte(R.id.btnEnvoyer) == "Envoyer ma déclaration" && ecran.vue(R.id.btnEnvoyer).isClickable
            }
            scenario.onActivity {
                (PIECES + CHAMPS).forEach { id -> assertTrue("Impossible à corriger", it.vue(id).isEnabled) }
                assertEquals(listOf(R.id.tuilePasseport), it.pieces())
                assertEquals("Cocody", it.texte(R.id.inputLocation))
                assertTrue(it.vue(R.id.apercuPhoto).isShown)
                it.findViewById<EditText>(R.id.inputLocation).setText("Plateau")
                it.vue(R.id.btnEnvoyer).performClick()
            }
            attendre("Formulaire fermé") { ecran.isFinishing }

            assertEquals(listOf(ecran.etat.idCreation, ecran.etat.idCreation), envois.map { it.first.id })
            assertEquals(listOf("Cocody", "Plateau"), envois.map { it.first.incidentLocation })
            assertNotNull(envois[0].second)
            assertSame(envois[0].second, envois[1].second)
        }
    }

    @Test
    fun laPhotoSeChangeEtSeRetireAvantLEnvoi() {
        val photos = listOf(dessiner(fichiers[0], Color.RED), dessiner(fichiers[1], Color.BLUE))
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            val ecran = scenario.ecran()
            fun montres() = BLOCS_PHOTO.filter { ecran.vue(it).isShown }
            attendre("Zone d'ajout") { montres() == listOf(R.id.btnAjouterPhoto) }

            photos.forEach { photo ->
                val precedente = ecran.etat.affichage.value.photo
                scenario.onActivity { it.etat.choisirPhoto(photo) }
                attendre("Photo montrée") {
                    ecran.etat.affichage.value.photo.let { it != null && it !== precedente } && montres() == BLOCS_PHOTO.drop(1)
                }
            }

            // Une photo refusée laisse la précédente
            val bonne = ecran.etat.affichage.value.photo
            fichiers[0].writeText("ceci n'est pas une image")
            scenario.onActivity { it.etat.choisirPhoto(photos[0]) }
            attendre("Refus signalé") { ecran.etat.affichage.value.run { occupation == null && erreur == null } }
            assertSame(bonne, ecran.etat.affichage.value.photo)

            scenario.onActivity { it.vue(R.id.btnRetirerPhoto).performClick() }
            attendre("Zone d'ajout, photo retirée") { montres() == listOf(R.id.btnAjouterPhoto) }
        }
    }

    @Test
    fun enModificationLaPhotoEnregistreeSeChangeMaisNeSeRetirePas() {
        val nouvelle = dessiner(fichiers[0], Color.RED)
        photoDuServeur = GradientDrawable().apply { setSize(300, 200) }
        ActivityScenario.launch<DeclarationFormActivity>(modification(PHOTO_ENREGISTREE)).use { scenario ->
            val ecran = scenario.ecran()
            fun montres() = BLOCS_PHOTO.filter { ecran.vue(it).isShown }
            val enregistree = listOf(R.id.apercuPhoto, R.id.btnChangerPhoto)
            attendre("Photo enregistrée, sans « Retirer »") {
                montres() == enregistree && ecran.findViewById<ImageView>(R.id.apercuPhoto).drawable === photoDuServeur
            }

            scenario.onActivity { it.etat.choisirPhoto(nouvelle) }
            attendre("Garder l'ancienne") {
                montres() == BLOCS_PHOTO.drop(1) && ecran.texte(R.id.btnRetirerPhoto) == "Garder l'ancienne"
            }

            scenario.onActivity { it.vue(R.id.btnRetirerPhoto).performClick() }
            attendre("Photo enregistrée de nouveau") { montres() == enregistree }
        }
    }

    @Test
    fun unePhotoEnregistreeImpossibleAChargerEstDite() {
        ActivityScenario.launch<DeclarationFormActivity>(modification(PHOTO_ENREGISTREE)).use { scenario ->
            val ecran = scenario.ecran()
            attendre("Message à la place de l'aperçu") {
                ecran.vue(R.id.tvPhotoIndisponible).isShown && BLOCS_PHOTO.filter { ecran.vue(it).isShown } == listOf(R.id.btnChangerPhoto)
            }

            scenario.onActivity { it.etat.choisirPhoto(dessiner(fichiers[0], Color.RED)) }
            attendre("Nouvelle photo à la place du message") {
                ecran.vue(R.id.apercuPhoto).isShown && !ecran.vue(R.id.tvPhotoIndisponible).isShown
            }
        }
    }

    /** Android ferme l'app : du ViewModel, seule la mémoire enregistrée revient. Ici, elle est recopiée. */
    @Test
    fun lIdEtLaPhotoReviennentApresLaFermetureDeLApp() {
        val photo = dessiner(fichiers[0], Color.RED)
        val memoire = SavedStateHandle()
        lateinit var avant: EtatFormulaire
        lateinit var apres: EtatFormulaire
        outils.runOnMainSync {
            avant = EtatFormulaire(application, memoire)
            avant.choisirPhoto(photo)
        }
        attendre("Photo prête") { avant.affichage.value.photo != null }

        outils.runOnMainSync {
            apres = EtatFormulaire(application, SavedStateHandle(memoire.keys().associateWith { memoire.get<Any?>(it) }))
        }
        attendre("Photo relue") { apres.affichage.value.photo != null }
        assertEquals(avant.idCreation, apres.idCreation)
        assertFalse(apres.affichage.value.photoPerdue)
    }

    @Test
    fun lesColonnesSuiventLaPlaceDisponible() {
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            val ecran = scenario.ecran()
            val grilles = listOf(R.id.grillePieces, R.id.grilleDateLieu).map { ecran.findViewById<GridLayout>(it) }
            fun premieresLignes() = listOf(R.id.tuileCarte to R.id.tuilePasseport, R.id.tuilePermis to R.id.tuileExtrait)
                .map { (a, b) -> ecran.vue(a).top == ecran.vue(b).top }

            listOf(411 to 2, 320 to 1, 411 to 2).forEach { (largeur, colonnes) ->
                outils.runOnMainSync {
                    ecran.onConfigurationChanged(Configuration(ecran.resources.configuration).apply { screenWidthDp = largeur })
                }
                attendre("$colonnes colonne(s) à $largeur dp") {
                    grilles.all { !it.isLayoutRequested && it.columnCount == colonnes } &&
                        premieresLignes() == List(2) { colonnes == 2 }
                }
                outils.runOnMainSync {
                    val pleineLargeur = if (colonnes == 1) R.id.tuileCarte else R.id.tuileAutre
                    assertEquals(ecran.vue(R.id.btnEnvoyer).width.toFloat(), ecran.vue(pleineLargeur).width.toFloat(), 3f)
                }
            }
        }
    }

    @Test
    fun uneNouvellePhotoRemplaceCelleEnCoursDeRelecture() {
        // Bien plus longue à lire : sans annulation, elle arriverait après la nouvelle et la remplacerait
        val ancienne = dessiner(fichiers[0], Color.RED, 4000, 3000)
        val nouvelle = dessiner(fichiers[1], Color.BLUE)
        lateinit var etat: EtatFormulaire
        outils.runOnMainSync {
            etat = EtatFormulaire(application, SavedStateHandle(mapOf("photo" to ancienne)))
            etat.choisirPhoto(nouvelle) // Android rend le choix de la galerie dès l'ouverture de l'écran
        }

        attendre("Photo prête") { etat.affichage.value.photo != null }
        SystemClock.sleep(1_500) // L'ancienne ne doit pas revenir ensuite
        val jpeg = etat.affichage.value.photo!!
        assertTrue(Color.blue(BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).getPixel(150, 100)) > 200)
    }

    @Test
    fun sansSaPhotoRienNEstEnvoyeSansAccord() {
        val memoire = SavedStateHandle(mapOf("photo" to Uri.fromFile(fichiers[0]))) // Jamais dessinée
        lateinit var etat: EtatFormulaire
        outils.runOnMainSync {
            etat = EtatFormulaire(application, memoire)
            etat.enregistrer = { declaration, photo, _ -> envois.add(declaration to photo) }
        }
        attendre("Photo perdue") { etat.affichage.value.photoPerdue }

        outils.runOnMainSync { etat.envoyer(Declaration(), creation = true) }
        assertEquals(0, envois.size)
        // Une seconde fermeture ne fait pas oublier la photo
        assertTrue(memoire.contains("photo"))

        outils.runOnMainSync {
            etat.retirerPhoto()
            etat.envoyer(Declaration(), creation = true)
        }
        attendre("Envoyée") { etat.affichage.value.reussite != null }
        assertEquals(listOf(null), envois.map { it.second })
    }

    @Test
    fun leRetourFermeUnFormulaireVideOuInchange() {
        listOf(Intent(application, DeclarationFormActivity::class.java), modification()).forEach { intention ->
            ActivityScenario.launch<DeclarationFormActivity>(intention).use { scenario ->
                scenario.recreate() // Les champs relus ne comptent pas comme un changement
                val ecran = scenario.ecran()
                outils.runOnMainSync { ecran.vue(R.id.btnRetour).performClick() }
                assertTrue("Fermé sans question", ecran.isFinishing)
            }
        }
    }

    @Test
    fun leRetourDemandeAvantDePerdreLaSaisie() {
        listOf(Intent(application, DeclarationFormActivity::class.java), modification()).forEach { intention ->
            ActivityScenario.launch<DeclarationFormActivity>(intention).use { scenario ->
                val ecran = scenario.ecran()
                fun demander() {
                    outils.runOnMainSync { ecran.onBackPressedDispatcher.onBackPressed() }
                    attendreALEcran("Quitter sans envoyer")
                }
                outils.runOnMainSync { ecran.vue(R.id.tuilePermis).performClick() }

                demander()
                attendreALEcran("Rester").performAction(AccessibilityNodeInfo.ACTION_CLICK)
                attendreALEcran("Permis de conduire")
                outils.runOnMainSync {
                    assertFalse(ecran.isFinishing)
                    assertEquals(listOf(R.id.tuilePermis), ecran.pieces())
                }

                demander()
                outils.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText("Quitter")
                    .single { it.text.toString() == "Quitter" }.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                attendre("Formulaire fermé") { ecran.isFinishing }
            }
        }
    }

    @Test
    fun unDoubleAppuiSurRetourNePoseQuUneQuestion() {
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            val ecran = scenario.ecran()
            outils.runOnMainSync {
                ecran.remplir()
                repeat(2) { ecran.vue(R.id.btnRetour).performClick() }
            }
            attendreALEcran("Rester").performAction(AccessibilityNodeInfo.ACTION_CLICK)

            attendre("Le formulaire, sans seconde question par-dessus") { ecran.hasWindowFocus() }
            assertFalse(ecran.isFinishing)
        }
    }

    /** La galerie ne s'ouvre pas : la demande est comptée, puis annulée. */
    @Test
    fun unDoubleAppuiSurLaPhotoNOuvreQuUneGalerie() {
        val demandes = outils.addMonitor(
            IntentFilter(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                addDataType("image/*")
            },
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true
        )
        try {
            ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
                val ecran = scenario.ecran()
                outils.runOnMainSync { repeat(2) { ecran.vue(R.id.btnAjouterPhoto).performClick() } }
                assertEquals(1, demandes.hits)

                // Une fois revenu sans photo, le bouton marche encore
                outils.waitForIdleSync()
                outils.runOnMainSync { ecran.vue(R.id.btnAjouterPhoto).performClick() }
                assertEquals(2, demandes.hits)
            }
        } finally {
            outils.removeMonitor(demandes)
        }
    }

    /** Android lève cette erreur quand aucune app ne sait choisir une image. Elle fermait l'app, et la saisie avec. */
    @Test
    fun sansAppPourChoisirUnePhotoLeFormulaireLeDitEtResteOuvert() {
        var demandes = 0
        val sansGalerie = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(demande: Intent): Instrumentation.ActivityResult? {
                if (demande.action != Intent.ACTION_GET_CONTENT) return null
                demandes++
                throw ActivityNotFoundException()
            }
        }
        outils.addMonitor(sansGalerie)
        try {
            ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
                val ecran = scenario.ecran()
                outils.runOnMainSync { ecran.remplir() }
                // Le second appui compte aussi : rien ne s'est ouvert, le bouton doit encore répondre
                for (appui in 1..2) {
                    outils.uiAutomation.executeAndWaitForEvent(
                        { outils.runOnMainSync { ecran.vue(R.id.btnAjouterPhoto).performClick() } },
                        { "Aucune app ne permet de choisir une photo." in it.text.map(CharSequence::toString) },
                        10_000 // Le second message attend la fin du premier
                    )
                    assertEquals(appui, demandes)
                }
                assertFalse(ecran.isFinishing)
                assertEquals("Cocody", ecran.texte(R.id.inputLocation))
            }
        } finally {
            outils.removeMonitor(sansGalerie)
        }
    }

    /** Avant Android 9, le focus est donné à l'ouverture, même au doigt : la page défilerait jusqu'au champ. */
    @Test
    fun aucunChampNePrendLeFocusALOuverture() {
        ActivityScenario.launch(DeclarationFormActivity::class.java).use { scenario ->
            scenario.onActivity { ecran ->
                ecran.window.decorView.requestFocus()
                assertFalse("${ecran.currentFocus}", ecran.currentFocus is EditText)
            }
        }
    }

    private companion object {
        const val PHOTO_ENREGISTREE = "11111111-1111-4111-8111-111111111111/22222222-2222-4222-8222-222222222222.jpg"
        val PIECES = listOf(R.id.tuileCarte, R.id.tuilePasseport, R.id.tuilePermis, R.id.tuileExtrait, R.id.tuileAutre)
        val CHAMPS = listOf(R.id.inputDate, R.id.inputLocation, R.id.inputDescription)
        val BLOCS_PHOTO = listOf(R.id.btnAjouterPhoto, R.id.apercuPhoto, R.id.btnChangerPhoto, R.id.btnRetirerPhoto)
    }
}
