package com.adam.pertepiece

import android.app.DatePickerDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.dispose
import coil.load
import com.adam.pertepiece.EtatFormulaire.Occupation
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.time.LocalDate

/** Crée une déclaration, vide ou d'après [A_REPRENDRE]. Avec [A_MODIFIER], en modifie une. */
class DeclarationFormActivity : AppCompatActivity() {

    internal val etat: EtatFormulaire by viewModels()

    /** `null` pour une création. */
    private var aModifier: Declaration? = null

    /** La photo enregistrée a changé, mais le dossier n'a pas pu relire son chemin : [aModifier] a encore l'ancien. */
    private val photoRemplacee by lazy { intent.getBooleanExtra(PHOTO_REMPLACEE, false) }

    /** Une photo est enregistrée, sans qu'on puisse la montrer. */
    private object PhotoInconnue

    /** Ce que montrait le formulaire à l'ouverture, même si Android a recréé l'écran depuis. */
    private var saisieDeDepart = Saisie()

    private lateinit var tuiles: Map<TypePiece, RadioButton>
    private lateinit var inputDate: EditText
    private lateinit var inputLocation: EditText
    private lateinit var inputDescription: EditText

    /** Ce que montre l'aperçu, pour ne pas le recharger à chaque changement d'état. */
    private var photoAffichee: Any? = null

    private val ouverture = OuvertureUnique(this)

    private var question: AlertDialog? = null

    // Le sélecteur d'image (Galerie)
    private val galerie = registerForActivityResult(ActivityResultContracts.GetContent()) { adresse: Uri? ->
        if (adresse != null) etat.choisirPhoto(adresse)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_declaration_form)
        ecarterDesBarres(findViewById(R.id.panneau), haut = R.color.white)

        inputDate = findViewById(R.id.inputDate)
        inputLocation = findViewById(R.id.inputLocation)
        inputDescription = findViewById(R.id.inputDescription)
        preparerTuiles()
        repartirEnColonnes(resources.configuration)

        // 1. Création ou modification
        intent.getStringExtra(A_REPRENDRE)?.let { remplir(Json.decodeFromString(it)) }
        intent.getStringExtra(A_MODIFIER)?.let { modifier(Json.decodeFromString(it)) }

        // 2. Actions
        findViewById<View>(R.id.apercuPhoto).clipToOutline = true // En XML, l'attribut n'existe qu'à partir d'Android 12
        inputDate.setOnClickListener { creerCalendrier(inputDate).show() }
        listOf(R.id.btnAjouterPhoto, R.id.btnChangerPhoto).forEach { id ->
            findViewById<View>(id).setOnClickListener { ouvrirGalerie() }
        }
        findViewById<View>(R.id.btnRetirerPhoto).setOnClickListener { etat.retirerPhoto() }
        findViewById<View>(R.id.btnEnvoyer).setOnClickListener { envoyer() }
        findViewById<View>(R.id.btnRetour).setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        onBackPressedDispatcher.addCallback(this) { quitter() }

        // 3. Photo et envoi
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { etat.affichage.collect(::afficher) }
        }
    }

    /** Une rotation ne recrée pas l'écran (voir le manifeste) : la place disponible change quand même. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        repartirEnColonnes(newConfig)
    }

    /** Un seul choix à la fois. La coche le montre : le bord jaune se voit mal sur une tuile claire. */
    private fun preparerTuiles() {
        tuiles = mapOf(
            TypePiece.CARTE_IDENTITE to R.id.tuileCarte,
            TypePiece.PASSEPORT to R.id.tuilePasseport,
            TypePiece.PERMIS to R.id.tuilePermis,
            TypePiece.EXTRAIT_NAISSANCE to R.id.tuileExtrait,
            TypePiece.AUTRE to R.id.tuileAutre
        ).mapValues { (_, id) -> findViewById(id) }
        tuiles.forEach { (piece, tuile) ->
            tuile.text = piece.nom
            tuile.setOnCheckedChangeListener { _, choisie ->
                val coche = if (choisie) R.drawable.ic_piece_choisie else 0
                tuile.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, coche, 0)
                if (choisie) tuiles.values.filter { it !== tuile }.forEach { it.isChecked = false }
            }
        }
    }

    private fun repartirEnColonnes(reglages: Configuration) {
        val colonnes = colonnesDuFormulaire(reglages.screenWidthDp, reglages.fontScale)
        val densite = resources.displayMetrics.density

        fun repartir(grille: GridLayout, cote: Int, hauteur: Int) {
            val cases = grille.children.toList()
            fun occuper(case: View, largeur: Int) = case.updateLayoutParams<GridLayout.LayoutParams> {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                rowSpec = GridLayout.spec(GridLayout.UNDEFINED, GridLayout.FILL) // Même hauteur que sa voisine
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, largeur, GridLayout.FILL, 1f)
                val x = (cote * densite).toInt()
                val y = (hauteur * densite).toInt()
                setMargins(x, y, x, y)
            }
            // GridLayout refuse un nombre de colonnes plus petit que ses cases
            cases.forEach { occuper(it, largeur = 1) }
            grille.columnCount = colonnes
            // Une case seule sur sa ligne la remplit
            if (cases.size % colonnes != 0) occuper(cases.last(), largeur = colonnes)
        }
        repartir(findViewById(R.id.grillePieces), cote = 5, hauteur = 5)
        repartir(findViewById(R.id.grilleDateLieu), cote = 6, hauteur = 10)
    }

    /** Les champs seulement : ni l'id, ni la photo, ni le statut. */
    private fun remplir(declaration: Declaration) {
        saisieDeDepart = Saisie.de(declaration).also {
            tuiles[it.piece]?.isChecked = true
            inputDate.setText(it.date)
            inputLocation.setText(it.lieu)
            inputDescription.setText(it.description)
        }
    }

    private fun modifier(declaration: Declaration) {
        aModifier = declaration
        remplir(declaration)
        findViewById<TextView>(R.id.tvTitre).text = "Modifiez votre déclaration"
        findViewById<View>(R.id.tvPiece).isVisible = true
    }

    private fun saisie() = Saisie(
        piece = tuiles.entries.find { it.value.isChecked }?.key,
        date = inputDate.text.toString(),
        lieu = inputLocation.text.toString(),
        description = inputDescription.text.toString()
    )

    /** Photo, boutons et messages : ce que [Saisie] ne dit pas. */
    private fun afficher(affichage: EtatFormulaire.Affichage) {
        val enregistree = if (photoRemplacee) PhotoInconnue else aModifier?.photo
        val occupe = affichage.occupation != null
        val photo: Any? = affichage.photo ?: enregistree.takeUnless { affichage.photoPerdue }

        // 1. Zone d'ajout, ou aperçu
        findViewById<View>(R.id.btnAjouterPhoto).apply {
            isVisible = photo == null
            isEnabled = !occupe
        }
        findViewById<TextView>(R.id.tvAjouterPhoto).apply {
            ecrire(
                when {
                    affichage.occupation == Occupation.PHOTO -> "Préparation de la photo…"
                    affichage.photoPerdue -> "Choisissez votre photo à nouveau"
                    else -> "Ajouter une photo"
                }
            )
            setTextColor(ContextCompat.getColor(context, if (affichage.photoPerdue) R.color.erreur else R.color.texte))
        }
        findViewById<TextView>(R.id.tvAidePhoto).text =
            if (affichage.photoPerdue) "L'app a été fermée et ne peut plus la lire." else "Facultatif, visible par vous et l'agent"
        montrerApercu(photo)

        // 2. Changer, retirer
        findViewById<View>(R.id.boutonsPhoto).isVisible = photo != null || affichage.photoPerdue
        findViewById<Button>(R.id.btnChangerPhoto).apply {
            isVisible = photo != null
            isEnabled = !occupe
            text = if (affichage.occupation == Occupation.PHOTO) "Préparation…" else "Changer"
        }
        findViewById<Button>(R.id.btnRetirerPhoto).apply {
            isVisible = affichage.photo != null || affichage.photoPerdue
            isEnabled = !occupe
            text = when {
                enregistree != null -> "Garder l'ancienne"
                affichage.photoPerdue -> "Continuer sans photo"
                else -> "Retirer"
            }
        }

        // 3. Envoi. Rien ne se corrige plus : la saisie est déjà partie, et l'écran se fermera sans le dire.
        // Le bouton garde ses couleurs pour rester lisible, mais ne réagit plus
        (tuiles.values + inputDate + inputLocation + inputDescription).forEach {
            it.isEnabled = affichage.occupation != Occupation.ENVOI
        }
        findViewById<Button>(R.id.btnEnvoyer).apply {
            isEnabled = affichage.occupation != Occupation.PHOTO
            isClickable = !occupe
            ecrire(
                when {
                    affichage.occupation == Occupation.ENVOI -> "Envoi en cours…"
                    aModifier != null -> "Enregistrer"
                    else -> "Envoyer ma déclaration"
                }
            )
        }

        // 4. Messages
        if (affichage.erreur != null) {
            Toast.makeText(this, affichage.erreur, Toast.LENGTH_LONG).show()
            etat.erreurMontree()
        }
        if (affichage.reussite != null) {
            Toast.makeText(this, affichage.reussite, Toast.LENGTH_LONG).show()
            setResult(
                RESULT_OK,
                Intent().putExtra(ENREGISTREE, Json.encodeToString(affichage.enregistree))
                    .putExtra(PHOTO_CHANGEE, affichage.photo != null)
            )
            finish()
        }
    }

    private fun ouvrirGalerie() {
        try {
            ouverture.ouvrir { galerie.launch("image/*") }
        } catch (e: ActivityNotFoundException) {
            journaliser("Ouverture de la galerie", e)
            Toast.makeText(this, "Aucune app ne permet de choisir une photo.", Toast.LENGTH_LONG).show()
        }
    }

    /** [photo] : le JPEG choisi, la photo déjà enregistrée, [PhotoInconnue], ou `null`. */
    private fun montrerApercu(photo: Any?) {
        if (photo == photoAffichee) return
        photoAffichee = photo
        val indisponible = findViewById<View>(R.id.tvPhotoIndisponible)
        indisponible.isVisible = photo == PhotoInconnue
        findViewById<ImageView>(R.id.apercuPhoto).apply {
            isVisible = photo != null && photo != PhotoInconnue
            when (photo) {
                null, PhotoInconnue -> {
                    dispose()
                    setImageDrawable(null)
                }
                is ByteArray -> {
                    contentDescription = "Photo choisie"
                    load(ByteBuffer.wrap(photo))
                }
                else -> {
                    contentDescription = "Photo enregistrée"
                    load(photo) {
                        listener(onError = { _, _ -> // Sans réseau, par exemple
                            isVisible = false
                            indisponible.isVisible = true
                        })
                    }
                }
            }
        }
    }

    private fun envoyer() {
        val saisie = saisie()
        val manque = saisie.manque
        if (manque != null) {
            signaler(
                manque.message,
                when (manque) {
                    Manque.PIECE -> R.id.tvTitre
                    Manque.DATE -> R.id.inputDate
                    Manque.LIEU -> R.id.inputLocation
                }
            )
            return
        }
        if (etat.affichage.value.photoPerdue) {
            signaler("Choisissez votre photo à nouveau, ou continuez sans elle.", R.id.btnAjouterPhoto)
            return
        }
        val creation = aModifier == null
        etat.envoyer(
            Declaration(
                id = aModifier?.id ?: etat.idCreation,
                documentTypeId = saisie.piece?.id,
                incidentDate = datePourBase(saisie.date),
                incidentLocation = saisie.lieu,
                description = saisie.description,
                status = "EN_ATTENTE" // Ignoré en modification
            ),
            creation
        )
    }

    /** Montre le champ à corriger, sans quoi le message parlerait d'un champ hors de l'écran. */
    private fun signaler(message: String, champ: Int) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        val vue = findViewById<View>(champ)
        vue.requestFocus()
        val etiquette = (40 * resources.displayMetrics.density).toInt() // Au-dessus du champ, à montrer aussi
        vue.requestRectangleOnScreen(Rect(0, -etiquette, vue.width, vue.height))
    }

    /** Demande confirmation s'il y a quelque chose à perdre. Pendant l'envoi, le retour attend le résultat. */
    private fun quitter() {
        val affichage = etat.affichage.value
        if (affichage.occupation == Occupation.ENVOI) return

        val photoChoisie = affichage.photo != null || affichage.photoPerdue || affichage.occupation == Occupation.PHOTO
        if (!photoChoisie && !saisie().changeeDepuis(saisieDeDepart)) return finish()

        if (question?.isShowing == true) return // Second appui avant l'ouverture de la première
        question = MaterialAlertDialogBuilder(this)
            .setTitle("Quitter sans envoyer\u00A0?")
            .setMessage("Ce que vous avez saisi ou changé sera perdu.")
            .setPositiveButton("Quitter") { _, _ -> finish() }
            .setNegativeButton("Rester", null)
            .show()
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

    companion object {
        /** La déclaration à modifier. */
        const val A_MODIFIER = "EDIT_DECLARATION_JSON"

        /** Avec [A_MODIFIER] : sa photo est l'ancienne, à ne pas montrer. */
        const val PHOTO_REMPLACEE = "PHOTO_REMPLACEE"

        /** La déclaration rejetée dont une nouvelle reprend les champs. */
        const val A_REPRENDRE = "REPRISE_DECLARATION_JSON"

        // Avec RESULT_OK : ce qui vient d'être enregistré, et si une nouvelle photo est partie avec
        const val ENREGISTREE = "DECLARATION_ENREGISTREE_JSON"
        const val PHOTO_CHANGEE = "PHOTO_CHANGEE"
    }
}
