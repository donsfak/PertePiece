package com.adam.pertepiece

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.ColorRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.dispose
import coil.load
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Le dossier d'une déclaration, reçue dans [EtatDossier.DECLARATION]. */
class DeclarationDetailsActivity : AppCompatActivity() {

    internal val etat: EtatDossier by viewModels()

    private val ouverture = OuvertureUnique(this)

    private var confirmation: AlertDialog? = null

    /** Ce que montre la zone de la photo, vide au départ, pour ne pas la recharger à chaque changement d'état. */
    private var photoAffichee: Any? = null

    private val modification = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { retour ->
        val enregistree = retour.data?.takeIf { retour.resultCode == RESULT_OK }
        etat.revenirDuFormulaire(
            enregistree?.getStringExtra(DeclarationFormActivity.ENREGISTREE)?.let { Json.decodeFromString<Declaration>(it) },
            photoChangee = enregistree?.getBooleanExtra(DeclarationFormActivity.PHOTO_CHANGEE, false) == true
        )
    }

    private val nouvelleDeclaration = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { retour ->
        // Envoyée : l'accueil la montre. Ce dossier rejeté inviterait à recommencer
        if (retour.resultCode == RESULT_OK) finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (etat.affichage.value.declaration.id == null) return finish()
        setContentView(R.layout.activity_declaration_details)
        ecarterDesBarres(findViewById(R.id.panneau))
        findViewById<View>(R.id.cadrePhoto).clipToOutline = true // En XML, l'attribut n'existe qu'à partir d'Android 12
        disposer(resources.configuration)

        // 1. Actions
        findViewById<View>(R.id.btnEdit).setOnClickListener {
            ouverture.ouvrir {
                modification.launch(
                    formulaire(DeclarationFormActivity.A_MODIFIER)
                        .putExtra(DeclarationFormActivity.PHOTO_REMPLACEE, etat.affichage.value.photoRemplacee)
                )
            }
        }
        findViewById<View>(R.id.btnNouvelle).setOnClickListener {
            ouverture.ouvrir { nouvelleDeclaration.launch(formulaire(DeclarationFormActivity.A_REPRENDRE)) }
        }
        findViewById<View>(R.id.btnMarkFound).setOnClickListener { confirmerRetrouvee() }
        findViewById<View>(R.id.btnDelete).setOnClickListener { confirmerSuppression() }
        findViewById<View>(R.id.cadrePhoto).setOnClickListener {
            etat.affichage.value.declaration.photo?.let { ouverture.ouvrir { startActivity(PhotoActivity.intention(this, it)) } }
        }

        // 2. Retour. Pendant une action, il attend le résultat
        findViewById<View>(R.id.btnRetour).setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        onBackPressedDispatcher.addCallback(this) { if (etat.affichage.value.action == null) finish() }

        // 3. Affichage
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { etat.affichage.collect(::afficher) }
        }
    }

    override fun onStart() {
        super.onStart()
        etat.relirePhoto() // Le réseau est peut-être revenu
    }

    /** Une rotation ne recrée pas l'écran (voir le manifeste) : la place disponible change quand même. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        disposer(newConfig)
    }

    private fun disposer(reglages: Configuration) {
        val enLigne = dossierEnColonnes(reglages.screenWidthDp, reglages.fontScale)
        listOf(R.id.etapes, R.id.photoEtDescription).forEach { id ->
            findViewById<LinearLayout>(id).apply {
                orientation = if (enLigne) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                children.filter { it.id != R.id.cadrePhoto }.forEach { case ->
                    case.updateLayoutParams<LinearLayout.LayoutParams> {
                        width = if (enLigne) 0 else ViewGroup.LayoutParams.MATCH_PARENT
                        weight = if (enLigne) 1f else 0f
                    }
                }
            }
        }
    }

    private fun formulaire(cle: String) = Intent(this, DeclarationFormActivity::class.java)
        .putExtra(cle, Json.encodeToString(etat.affichage.value.declaration))

    private fun afficher(affichage: EtatDossier.Affichage) {
        val declaration = affichage.declaration
        afficherEnTete(declaration)
        afficherSuivi(declaration)
        afficherPhoto(declaration.photo, affichage.photoRemplacee, affichage.relecture)
        findViewById<TextView>(R.id.tvDescription).text = declaration.description
        findViewById<View>(R.id.blocDescription).isVisible = !declaration.description.isNullOrBlank()
        afficherActions(declaration, affichage.action)

        if (affichage.message != null) {
            Toast.makeText(this, affichage.message, Toast.LENGTH_LONG).show()
            etat.messageMontre()
        }
        if (affichage.supprimee) finish()
    }

    private fun afficherEnTete(declaration: Declaration) {
        val piece = declaration.piece
        val enTete = piece.enTete
        val texte = couleur(enTete.texte)
        val texteDoux = couleur(enTete.texteDoux)

        findViewById<View>(R.id.enTete).setBackgroundColor(couleur(enTete.fond))
        colorerLeHaut(couleur(enTete.fond), iconesFoncees = enTete.texte != R.color.white)
        findViewById<ImageButton>(R.id.btnRetour).apply {
            backgroundTintList = ColorStateList.valueOf(couleur(enTete.bouton))
            imageTintList = ColorStateList.valueOf(texte)
        }
        findViewById<ImageView>(R.id.dessinPiece).setImageResource(enTete.dessin)

        // Les largeurs suivent la taille du texte : le dessin prend la place qui reste
        findViewById<TextView>(R.id.tvDocType).apply {
            text = piece.nom
            setTextColor(texte)
            maxWidth = (textSize * LARGEUR_NOM).toInt()
        }
        val date = dateAffichee(declaration.incidentDate)
        mapOf(
            R.id.tvDate to if (date.isEmpty()) "" else "${piece.accorder("Perdu")} le $date",
            R.id.tvLocation to declaration.incidentLocation.orEmpty()
        ).forEach { (id, ligne) ->
            findViewById<TextView>(id).apply {
                isVisible = ligne.isNotBlank()
                text = ligne
                setTextColor(texteDoux)
                maxWidth = (textSize * LARGEUR_DATE_LIEU).toInt()
            }
        }
    }

    private fun afficherSuivi(declaration: Declaration) {
        val suivi = declaration.suivi
        findViewById<TextView>(R.id.tvStatus).apply {
            ecrire(suivi.titre)
            setTextColor(couleur(suivi.couleur))
        }
        findViewById<TextView>(R.id.tvExplication).apply {
            isVisible = suivi.texte != null
            text = suivi.texte
        }

        findViewById<LinearLayout>(R.id.etapes).apply {
            isVisible = suivi.etapesFaites != null
            contentDescription = suivi.etapesLues
            val enCours = suivi.etapesFaites ?: return@apply
            children.forEachIndexed { rang, case ->
                case.findViewById<View>(R.id.barreEtape).backgroundTintList = ColorStateList.valueOf(
                    couleur(if (rang < enCours) R.color.marque else if (rang == enCours) R.color.repere else R.color.etape_a_venir)
                )
                case.findViewById<TextView>(R.id.nomEtape).apply {
                    text = Etape.entries[rang].nom
                    setTextColor(couleur(if (rang <= enCours) R.color.texte else R.color.texte_exemple))
                    typeface = ResourcesCompat.getFont(
                        context,
                        if (rang < enCours) R.font.figtree_semibold else if (rang == enCours) R.font.figtree_bold else R.font.figtree_regular
                    )
                }
            }
        }

        val motif = declaration.motifRejet
        findViewById<View>(R.id.blocMotif).isVisible = motif != null
        findViewById<TextView>(R.id.tvMotif).text = motif
    }

    /** [remplacee] : [photo] est l'ancienne. Ne jamais la montrer, même gardée en mémoire par Coil. */
    private fun afficherPhoto(photo: PhotoPrivee?, remplacee: Boolean, relecture: Boolean) {
        val voulue: Any? = if (!remplacee) photo else if (relecture) "attendue" else "introuvable"
        if (voulue == photoAffichee) return
        photoAffichee = voulue

        val cadre = findViewById<View>(R.id.cadrePhoto)
        val agrandir = findViewById<View>(R.id.icAgrandir)
        val indisponible = findViewById<View>(R.id.tvPhotoIndisponible)
        fun montrer(chargee: Boolean, echec: Boolean) {
            cadre.isVisible = voulue != null && !echec
            cadre.isEnabled = chargee
            agrandir.isVisible = chargee
            indisponible.isVisible = echec
        }
        montrer(chargee = false, echec = voulue == "introuvable")
        findViewById<ImageView>(R.id.ivDetailImage).apply {
            dispose()
            setImageDrawable(null)
            if (voulue is PhotoPrivee) load(voulue) {
                listener(
                    onSuccess = { _, _ -> montrer(chargee = true, echec = false) },
                    onError = { _, _ -> montrer(chargee = false, echec = true) } // Sans réseau, par exemple
                )
            }
        }
    }

    private fun afficherActions(declaration: Declaration, enCours: ActionDossier?) {
        val permises = declaration.statut.actions
        val boutons = mapOf(
            ActionDossier.MODIFIER to R.id.btnEdit,
            ActionDossier.REPRENDRE to R.id.btnNouvelle,
            ActionDossier.RETROUVER to R.id.btnMarkFound,
            ActionDossier.SUPPRIMER to R.id.btnDelete
        ).mapValues { (_, id) -> findViewById<MaterialButton>(id) }
        boutons.forEach { (action, bouton) ->
            bouton.isVisible = action in permises
            // Celui qui travaille garde ses couleurs pour rester lisible, mais ne réagit plus
            bouton.isEnabled = enCours == null || enCours == action
            bouton.isClickable = enCours == null
        }
        boutons.getValue(ActionDossier.RETROUVER).apply {
            ecrire(
                if (enCours == ActionDossier.RETROUVER) "Enregistrement en cours…"
                else "Je l'ai ${declaration.piece.accorder("retrouvé")}"
            )
            dimensionner(
                gros = permises.firstOrNull() == ActionDossier.RETROUVER,
                fond = R.color.fond_gros_bouton, texteSurFond = R.color.white, texteSeul = R.color.fond_gros_bouton
            )
        }
        boutons.getValue(ActionDossier.SUPPRIMER).apply {
            ecrire(if (enCours == ActionDossier.SUPPRIMER) "Suppression en cours…" else "Supprimer")
            val gros = permises.firstOrNull() == ActionDossier.SUPPRIMER
            dimensionner(gros, fond = R.color.white, texteSurFond = R.color.contour_deconnexion, texteSeul = R.color.contour_deconnexion)
            strokeWidth = if (gros) enPixels(2) else 0
        }
    }

    /** La première action du dossier est un gros bouton, les autres de simples textes. */
    private fun MaterialButton.dimensionner(
        gros: Boolean, @ColorRes fond: Int, @ColorRes texteSurFond: Int, @ColorRes texteSeul: Int
    ) {
        minHeight = enPixels(if (gros) 58 else 48)
        minimumHeight = minHeight
        textSize = if (gros) 18f else 17f
        backgroundTintList = ContextCompat.getColorStateList(context, if (gros) fond else android.R.color.transparent)
        setTextColor(ContextCompat.getColorStateList(context, if (gros) texteSurFond else texteSeul))
    }

    private fun confirmerRetrouvee() {
        val retrouve = etat.affichage.value.declaration.piece.accorder("retrouvé")
        confirmer(
            "Vous l'avez $retrouve\u00A0?",
            "C'est définitif : la déclaration sera close et ne pourra plus être modifiée.",
            "Je l'ai $retrouve", etat::marquerRetrouvee
        )
    }

    private fun confirmerSuppression() {
        val avecPhoto = etat.affichage.value.run { declaration.photo != null || photoRemplacee }
        confirmer(
            "Supprimer cette déclaration\u00A0?",
            "C'est définitif : elle disparaîtra de votre liste" +
                if (avecPhoto) " et sa photo sera effacée. Les agents gardent une copie du reste."
                else ". Les agents en gardent une copie.",
            "Supprimer", etat::supprimer
        )
    }

    private fun confirmer(titre: String, message: String, action: String, faire: () -> Unit) {
        if (confirmation?.isShowing == true) return // Second appui avant l'ouverture de la première
        confirmation = MaterialAlertDialogBuilder(this)
            .setTitle(titre)
            .setMessage(message)
            .setPositiveButton(action) { _, _ -> faire() }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun couleur(@ColorRes id: Int) = ContextCompat.getColor(this, id)

    private fun enPixels(dp: Int) = (dp * resources.displayMetrics.density).toInt()

    private companion object {
        // En nombre de fois la taille du texte : 220 et 190 dp dans la maquette
        const val LARGEUR_NOM = 6.5f
        const val LARGEUR_DATE_LIEU = 11.2f
    }
}
