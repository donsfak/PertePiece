package com.adam.pertepiece

import androidx.annotation.ColorRes

/**
 * Les statuts de la base (type `declaration_status`) : leur affichage et ce que le citoyen peut encore faire.
 * L'app s'en sert pour montrer les bons boutons ; c'est la base qui refuse le reste.
 */
enum class StatutDeclaration(
    val libelle: String,
    /** Pour la liste de l'accueil. */
    val phraseListe: String,
    @ColorRes val couleurListe: Int,
    val modifiable: Boolean = false,
    val supprimable: Boolean = false
) {
    EN_ATTENTE("En attente", "Bien reçue, en attente", R.color.statut_attente, modifiable = true, supprimable = true),
    EN_TRAITEMENT("En traitement", "Un agent l'examine", R.color.statut_traitement),
    VALIDEE("Validée", "Validée", R.color.statut_validee),
    REJETEE("Rejetée", "Rejetée, à refaire", R.color.statut_rejetee),
    RETROUVE("Retrouvé", "Retrouvée", R.color.statut_retrouve, supprimable = true),

    /** Absent de la base : un statut ajouté plus tard, que cette version de l'app ne connaît pas. */
    INCONNU("Statut inconnu", "Statut inconnu", R.color.texte_secondaire);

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
