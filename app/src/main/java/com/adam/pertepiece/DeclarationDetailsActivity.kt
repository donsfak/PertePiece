package com.adam.pertepiece

import android.content.Intent
import android.os.Bundle
import android.view.View // Indispensable pour .visibility = View.GONE
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView // Indispensable pour ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import coil.load // Indispensable pour charger l'image
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class DeclarationDetailsActivity : AppCompatActivity() {

    private lateinit var declarationId: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_declaration_details)

        // 1. Receive Data
        val json = intent.getStringExtra("DECLARATION_JSON") ?: run {
            finish()
            return
        }
        val declaration = Json.decodeFromString<Declaration>(json)
        declarationId = declaration.id ?: run {
            finish()
            return
        }

        // 2. Init Views
        val ivDetailImage = findViewById<ImageView>(R.id.ivDetailImage)
        val tvDocType = findViewById<TextView>(R.id.tvDocType)
        val tvDate = findViewById<TextView>(R.id.tvDate)
        val tvLocation = findViewById<TextView>(R.id.tvLocation)
        val tvDescription = findViewById<TextView>(R.id.tvDescription)

        val btnMarkFound = findViewById<Button>(R.id.btnMarkFound)
        val btnDelete = findViewById<Button>(R.id.btnDelete)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnEdit = findViewById<ImageButton>(R.id.btnEdit) // Assure-toi d'avoir cet ID dans le XML

        // 3. Bind Data
        tvDocType.text = getDocName(declaration.documentTypeId ?: 0L)
        tvDate.text = dateAffichee(declaration.incidentDate)
        tvLocation.text = declaration.incidentLocation
        tvDescription.text = declaration.description

        afficherStatut(declaration.statut, declaration.motifRejet)

        // --- GESTION IMAGE ---
        val photo = declaration.photo
        if (photo != null) {
            ivDetailImage.visibility = View.VISIBLE // On force l'affichage
            ivDetailImage.load(photo) {
                crossfade(true)
                error(android.R.drawable.ic_menu_gallery)
            }
            ivDetailImage.scaleType = ImageView.ScaleType.CENTER_CROP
        } else {
            // AMÉLIORATION ICI : On cache la vue si pas d'image
            ivDetailImage.visibility = View.GONE
        }

        // 4. Actions
        btnBack.setOnClickListener { finish() }

        btnEdit.setOnClickListener {
            val intent = Intent(this, DeclarationFormActivity::class.java)
            val jsonToSend = Json.encodeToString(declaration)
            intent.putExtra("EDIT_DECLARATION_JSON", jsonToSend)
            startActivity(intent)
            finish()
        }

        btnMarkFound.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Pièce retrouvée ?")
                .setMessage("C'est définitif : la déclaration sera close et ne pourra plus être modifiée.")
                .setPositiveButton("OUI") { _, _ -> marquerRetrouvee() }
                .setNegativeButton("NON", null)
                .show()
        }

        btnDelete.setOnClickListener {
            Toast.makeText(this, "Confirmation suppression...", Toast.LENGTH_SHORT).show()
            AlertDialog.Builder(this)
                .setTitle("Suppression")
                .setMessage("Confirmez-vous la suppression ?")
                .setPositiveButton("OUI") { _, _ ->
                    deleteDeclaration()
                }
                .setNegativeButton("NON", null)
                .show()
        }
    } // <--- N'oublie pas cette accolade fermante pour finir la méthode !

    /** Affiche le statut, le motif d'un rejet, et seulement les actions encore permises. */
    private fun afficherStatut(statut: StatutDeclaration, motif: String?) {
        val tvStatus = findViewById<TextView>(R.id.tvStatus)
        tvStatus.text = statut.libelle
        tvStatus.setTextColor(ContextCompat.getColor(this, statut.couleurTexte))
        findViewById<CardView>(R.id.cvStatusBadge)
            .setCardBackgroundColor(ContextCompat.getColor(this, statut.couleurFond))

        findViewById<View>(R.id.blocMotif).isVisible = motif != null
        findViewById<TextView>(R.id.tvMotif).text = motif

        findViewById<View>(R.id.btnEdit).isVisible = statut.modifiable
        findViewById<View>(R.id.btnMarkFound).isVisible = statut != StatutDeclaration.RETROUVE
        findViewById<View>(R.id.btnDelete).isVisible = statut.supprimable
    }

    private fun getDocName(id: Long): String {
        return when (id) {
            1L -> "Carte Nationale d'Identité"
            2L -> "Passeport Biométrique"
            3L -> "Permis de Conduire"
            4L -> "Extrait de Naissance"
            else -> "Autre Document"
        }
    }

    private fun marquerRetrouvee() {
        val btnMarkFound = findViewById<Button>(R.id.btnMarkFound)
        btnMarkFound.isEnabled = false // Évite un double envoi
        lifecycleScope.launch {
            try {
                SupabaseClient.declarations.marquerRetrouvee(declarationId)
                Toast.makeText(this@DeclarationDetailsActivity, "Déclaration marquée comme retrouvée", Toast.LENGTH_SHORT).show()
                afficherStatut(StatutDeclaration.RETROUVE, motif = null)
            } catch (e: CancellationException) {
                throw e // Écran quitté : rien à afficher
            } catch (e: Exception) {
                val message = messagePour(e, "Mise à jour impossible. Vérifiez votre connexion puis réessayez.")
                Toast.makeText(this@DeclarationDetailsActivity, message, Toast.LENGTH_LONG).show()
                journaliser("Déclaration marquée comme retrouvée", e)
                btnMarkFound.isEnabled = true
            }
        }
    }

    private fun deleteDeclaration() {
        if (declarationId.isEmpty()) {
             Toast.makeText(this, "Erreur: ID manquant", Toast.LENGTH_SHORT).show()
             return
        }
        val btnDelete = findViewById<Button>(R.id.btnDelete)
        btnDelete.isEnabled = false // Évite une deuxième suppression pendant la première
        lifecycleScope.launch {
            try {
                SupabaseClient.declarations.supprimer(declarationId)
                Toast.makeText(this@DeclarationDetailsActivity, "Déclaration supprimée avec succès", Toast.LENGTH_SHORT).show()
                finish()
            } catch (e: CancellationException) {
                throw e // Écran quitté : rien à afficher
            } catch (e: Exception) {
                val message = messagePour(e, "Suppression impossible. Vérifiez votre connexion puis réessayez.")
                Toast.makeText(this@DeclarationDetailsActivity, message, Toast.LENGTH_LONG).show()
                journaliser("Suppression d'une déclaration", e)
                btnDelete.isEnabled = true
            }
        }
    }
}
