package com.adam.pertepiece

import androidx.annotation.ColorRes

/**
 * Les statuts de la base (type `declaration_status`) : leur affichage et ce que le citoyen peut encore faire.
 * L'app s'en sert pour montrer les bons boutons ; c'est la base qui refuse le reste.
 */
enum class StatutDeclaration(
    val libelle: String,
    @ColorRes val couleurTexte: Int,
    @ColorRes val couleurFond: Int,
    val modifiable: Boolean = false,
    val supprimable: Boolean = false
) {
    EN_ATTENTE(
        "En attente", R.color.status_pending, R.color.status_pending_background,
        modifiable = true, supprimable = true
    ),
    EN_TRAITEMENT("En traitement", R.color.status_processing, R.color.status_processing_background),
    VALIDEE("Validée", R.color.status_found, R.color.status_found_background),
    REJETEE("Rejetée", R.color.status_rejected, R.color.status_rejected_background),
    RETROUVE("Retrouvé", R.color.status_found, R.color.status_found_background, supprimable = true),

    /** Absent de la base : un statut ajouté plus tard, que cette version de l'app ne connaît pas. */
    INCONNU("Statut inconnu", R.color.status_unknown, R.color.status_unknown_background);

    companion object {
        fun depuis(code: String?): StatutDeclaration =
            if (code == null) EN_ATTENTE else entries.find { it.name == code } ?: INCONNU
    }
}

val Declaration.statut: StatutDeclaration
    get() = StatutDeclaration.depuis(status)

/** Le motif écrit par l'admin, seulement pour une déclaration rejetée. */
val Declaration.motifRejet: String?
    get() = adminComment?.takeIf { statut == StatutDeclaration.REJETEE && it.isNotBlank() }
