package com.adam.pertepiece

import android.app.DatePickerDialog
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import coil.load
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.time.LocalDate
import java.util.UUID

class DeclarationFormActivity : AppCompatActivity() {

    private var declarationIdToEdit: String? = null

    /** Un seul id par formulaire, gardé d'un essai à l'autre : un nouvel essai ne crée pas de doublon. */
    internal lateinit var idCreation: String

    // Variables pour l'image
    private var photoPreparee: ByteArray? = null
    private lateinit var ivPreview: ImageView
    private lateinit var btnSubmit: Button
    private lateinit var btnSelectImage: Button

    // Le sélecteur d'image (Galerie)
    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) choisirPhoto(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_declaration_form)
        idCreation = savedInstanceState?.getString(ID_CREATION) ?: UUID.randomUUID().toString()

        // 1. Liaison des éléments visuels
        val spinner = findViewById<Spinner>(R.id.spinnerDocType)
        val inputDate = findViewById<EditText>(R.id.inputDate)
        val inputLocation = findViewById<EditText>(R.id.inputLocation)
        val inputDescription = findViewById<EditText>(R.id.inputDescription)
        btnSubmit = findViewById<Button>(R.id.btnSubmit)
        val headerTitle = findViewById<TextView>(R.id.tvHeaderTitle)
        btnSelectImage = findViewById<Button>(R.id.btnSelectImage)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)

        ivPreview = findViewById(R.id.ivPreview)

        inputDate.setOnClickListener { creerCalendrier(inputDate).show() }

        // 2. Remplir le menu déroulant
        val docTypes = listOf(
            DocumentType(1, "Carte Nationale d'Identité"),
            DocumentType(2, "Passeport Biométrique"),
            DocumentType(3, "Permis de Conduire"),
            DocumentType(4, "Extrait de Naissance"),
            DocumentType(5, "Autre Document")
        )
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, docTypes)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter

        // Action bouton retour
        btnBack.setOnClickListener {
            finish()
        }

        // 3. CHECK EDIT MODE (Mode Modification)
        val editJson = intent.getStringExtra("EDIT_DECLARATION_JSON")
        if (editJson != null) {
            val declaration = Json.decodeFromString<Declaration>(editJson)
            declarationIdToEdit = declaration.id

            // Remplir les champs
            inputDate.setText(dateAffichee(declaration.incidentDate))
            inputLocation.setText(declaration.incidentLocation)
            inputDescription.setText(declaration.description)

            // Sélectionner le spinner
            val index = docTypes.indexOfFirst { it.id == declaration.documentTypeId }
            if (index >= 0) spinner.setSelection(index)

            // Changement des textes
            btnSubmit.text = "Mettre à jour"
            headerTitle.text = "Modifier la Déclaration"
        }

        // Android a fermé puis rouvert l'écran : les champs reviennent, pas la photo. Envoyée sans elle,
        // la déclaration perdrait celle d'un premier essai déjà enregistré.
        if (savedInstanceState?.getBoolean(PHOTO_CHOISIE) == true) {
            Toast.makeText(this, "Choisissez votre photo à nouveau.", Toast.LENGTH_LONG).show()
        }

        // 4. Clic sur "Ajouter une photo"
        btnSelectImage.setOnClickListener {
            pickImage.launch("image/*") // Ouvre la galerie
        }

        // 5. Gestion du clic sur "Soumettre" (Upload + Save)
        btnSubmit.setOnClickListener {
            val selectedDoc = spinner.selectedItem as DocumentType
            val dateStr = inputDate.text.toString()
            val locationStr = inputLocation.text.toString()
            val descriptionStr = inputDescription.text.toString()

            if (locationStr.isNotBlank()) {
                val formattedDate = datePourBase(dateStr)
                if (formattedDate == null) {
                    Toast.makeText(this, "Format de date invalide (JJ/MM/AAAA)", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }

                val user = SupabaseClient.client.auth.currentUserOrNull()
                if (user == null) {
                    lifecycleScope.launch {
                        val message = if (SupabaseClient.comptes.utilisateur() == null) {
                            "Votre session a expiré. Reconnectez-vous."
                        } else { // Session expirée pas encore renouvelée, faute de réseau
                            "Enregistrement impossible. Vérifiez votre connexion puis réessayez."
                        }
                        Toast.makeText(this@DeclarationFormActivity, message, Toast.LENGTH_LONG).show()
                    }
                    return@setOnClickListener
                }

                // On lance le processus (Photo -> Database)
                bloquerBoutons(true) // Évite un double envoi
                lifecycleScope.launch {
                    try {
                        val creation = declarationIdToEdit == null
                        val declaration = Declaration(
                            id = declarationIdToEdit ?: idCreation,
                            userId = user.id,
                            documentTypeId = selectedDoc.id,
                            incidentDate = formattedDate,
                            incidentLocation = locationStr,
                            description = descriptionStr,
                            status = "EN_ATTENTE" // Ignoré en modification
                        )
                        val ancienneEffacee =
                            if (creation) SupabaseClient.declarations.creer(declaration, photoPreparee)
                            else SupabaseClient.declarations.modifier(declaration, photoPreparee)
                        val message = when {
                            !ancienneEffacee -> "Déclaration mise à jour, mais l'ancienne photo n'a pas pu être effacée."
                            !creation -> "Déclaration mise à jour !"
                            else -> "Déclaration enregistrée !"
                        }
                        Toast.makeText(this@DeclarationFormActivity, message, Toast.LENGTH_LONG).show()
                        finish() // Ferme l'écran
                    } catch (e: CancellationException) {
                        throw e // Écran quitté : rien à afficher
                    } catch (e: Exception) {
                        val message = messagePour(e, "Enregistrement impossible. Vérifiez votre connexion puis réessayez.")
                        Toast.makeText(this@DeclarationFormActivity, message, Toast.LENGTH_LONG).show()
                        journaliser("Enregistrement d'une déclaration", e)
                        bloquerBoutons(false)
                    }
                }
            } else {
                Toast.makeText(this, "Le lieu est obligatoire", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(ID_CREATION, idCreation)
        outState.putBoolean(PHOTO_CHOISIE, photoPreparee != null)
    }

    /** S'ouvre sur la date déjà saisie, ou sur aujourd'hui si le champ est vide. */
    internal fun creerCalendrier(inputDate: EditText): DatePickerDialog {
        val depart = lireDateAffichee(inputDate.text.toString()) ?: LocalDate.now()
        val calendrier = DatePickerDialog(
            this,
            { _, annee, mois, jour ->
                // Le calendrier Android compte les mois à partir de 0
                inputDate.setText(dateAffichee(LocalDate.of(annee, mois + 1, jour)))
            },
            depart.year, depart.monthValue - 1, depart.dayOfMonth
        )
        calendrier.datePicker.maxDate = System.currentTimeMillis() // Pas de perte dans le futur
        return calendrier
    }

    /** Pendant la préparation ou l'envoi d'une photo, on ne peut ni en choisir une autre ni soumettre. */
    private fun bloquerBoutons(bloquer: Boolean) {
        btnSubmit.isEnabled = !bloquer
        btnSelectImage.isEnabled = !bloquer
    }

    /** Prépare la photo tout de suite : une photo refusée est signalée avant l'envoi du formulaire. */
    private fun choisirPhoto(uri: Uri) {
        bloquerBoutons(true)
        lifecycleScope.launch {
            try {
                val jpeg = preparerPhoto(this@DeclarationFormActivity, uri)
                photoPreparee = jpeg
                ivPreview.load(ByteBuffer.wrap(jpeg)) // Affiche l'aperçu
                ivPreview.visibility = View.VISIBLE
            } catch (e: CancellationException) {
                throw e // Écran quitté : rien à afficher
            } catch (e: Exception) {
                val message = messagePour(e, "Cette photo est illisible. Choisissez-en une autre.")
                Toast.makeText(this@DeclarationFormActivity, message, Toast.LENGTH_LONG).show()
                journaliser("Préparation d'une photo", e)
            } finally {
                bloquerBoutons(false)
            }
        }
    }

    private companion object {
        const val ID_CREATION = "id_creation"
        const val PHOTO_CHOISIE = "photo_choisie"
    }
}
