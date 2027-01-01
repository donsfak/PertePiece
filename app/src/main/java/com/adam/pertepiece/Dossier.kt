package com.adam.pertepiece

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes

enum class ActionDossier { MODIFIER, REPRENDRE, RETROUVER, SUPPRIMER }

/** Les actions que la base accepte pour ce statut, la principale d'abord. */
val StatutDeclaration.actions: List<ActionDossier>
    get() = listOfNotNull(
        ActionDossier.MODIFIER.takeIf { modifiable },
        ActionDossier.REPRENDRE.takeIf { this == StatutDeclaration.REJETEE },
        ActionDossier.RETROUVER.takeIf { this != StatutDeclaration.RETROUVE },
        ActionDossier.SUPPRIMER.takeIf { supprimable }
    )

/** Les étapes d'une déclaration, dans l'ordre. */
enum class Etape(val nom: String) {
    RECUE("Reçue"),
    TRAITEMENT("En traitement"),
    DECISION("Décision")
}

/**
 * Ce que le dossier répond au citoyen : où en est sa déclaration, et s'il doit faire quelque chose.
 * [etapesFaites] : `null` si les étapes n'ont plus de sens. La suivante est celle en cours.
 */
data class SuiviDossier(
    val titre: String,
    @ColorRes val couleur: Int,
    val texte: String? = null,
    val etapesFaites: Int? = null
) {
    /** Pour le lecteur d'écran : les couleurs des étapes ne lui disent rien. */
    val etapesLues: String?
        get() = etapesFaites?.let { faites ->
            val enCours = Etape.entries.getOrNull(faites) ?: return@let "Les trois étapes sont terminées"
            "Étape ${faites + 1} sur ${Etape.entries.size} : ${enCours.nom.lowercase()}"
        }
}

/** Le motif d'un rejet est à part, dans [motifRejet]. */
val Declaration.suivi: SuiviDossier
    get() = when (statut) {
        StatutDeclaration.EN_ATTENTE -> SuiviDossier(
            "Votre déclaration est bien reçue", R.color.statut_attente,
            "Un agent va l'examiner. Vous n'avez rien à faire pour l'instant.", etapesFaites = 0
        )
        StatutDeclaration.EN_TRAITEMENT -> SuiviDossier(
            "Un agent examine votre dossier", R.color.statut_traitement,
            "Vous n'avez rien à faire pour l'instant. La décision s'affichera ici.", etapesFaites = 1
        )
        StatutDeclaration.VALIDEE -> SuiviDossier(
            "Votre déclaration est validée", R.color.statut_validee,
            "Ce dossier est un document non officiel : il ne remplace pas votre pièce.", etapesFaites = 3
        )
        StatutDeclaration.REJETEE -> SuiviDossier("Cette déclaration est rejetée", R.color.erreur)
        StatutDeclaration.RETROUVE -> SuiviDossier(
            "Bonne nouvelle, vous l'avez ${piece.accorder("retrouvé")}", R.color.statut_retrouve,
            "Cette déclaration est close."
        )
        StatutDeclaration.INCONNU -> SuiviDossier(
            "Statut inconnu", R.color.texte_secondaire,
            "Mettez l'app à jour pour savoir où en est votre déclaration."
        )
    }

/** Le haut du dossier, dans la couleur de la pièce. */
class EnTeteDossier(
    @ColorRes val fond: Int,
    @ColorRes val texte: Int,
    @ColorRes val texteDoux: Int,
    @ColorRes val bouton: Int,
    @DrawableRes val dessin: Int
)

val TypePiece.enTete: EnTeteDossier
    get() = when (this) {
        TypePiece.CARTE_IDENTITE -> EnTeteDossier(
            R.color.piece_carte, R.color.sur_piece_carte, R.color.sur_piece_carte, R.color.bouton_carte, R.drawable.dossier_carte
        )
        TypePiece.PASSEPORT -> EnTeteDossier(
            R.color.piece_passeport, R.color.white, R.color.sur_piece_passeport_doux, R.color.bouton_passeport, R.drawable.dossier_passeport
        )
        TypePiece.PERMIS -> EnTeteDossier(
            R.color.piece_permis, R.color.sur_piece_permis, R.color.sur_piece_permis, R.color.bouton_permis, R.drawable.dossier_permis
        )
        TypePiece.EXTRAIT_NAISSANCE -> EnTeteDossier(
            R.color.piece_extrait, R.color.white, R.color.sur_piece_extrait_doux, R.color.bouton_extrait, R.drawable.dossier_extrait
        )
        TypePiece.AUTRE -> EnTeteDossier(
            R.color.piece_autre, R.color.texte, R.color.texte, R.color.bouton_autre, R.drawable.dossier_autre
        )
    }

/**
 * Les étapes, la photo et la description se mettent l'une sous l'autre si le mot « traitement » ne tient plus dans sa
 * colonne : sous 357 dp avec la police à 130 %. [police] : l'agrandissement choisi dans les réglages, 1 par défaut.
 */
fun dossierEnColonnes(largeurDp: Int, police: Float): Boolean = largeurDp >= 64 + 225 * police
