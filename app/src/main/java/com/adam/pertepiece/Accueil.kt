package com.adam.pertepiece

import java.text.Normalizer

/** Une ligne de la liste. [remplacee] : une déclaration plus récente existe pour le même type de pièce. */
data class LigneAccueil(val declaration: Declaration, val remplacee: Boolean) {

    val aRefaire: Boolean
        get() = declaration.statut == StatutDeclaration.REJETEE && !remplacee

    /** Un rejet déjà remplacé n'est plus « à refaire ». */
    val phraseStatut: String
        get() = declaration.statut.run { if (this == StatutDeclaration.REJETEE && remplacee) libelle else phraseListe }

    val lieu: String
        get() = declaration.incidentLocation ?: "Lieu non précisé"

    /** La date d'abord : c'est le lieu qui est coupé s'il manque de place. */
    val dateEtLieu: String
        get() = listOf(dateAffichee(declaration.incidentDate), lieu).filter { it.isNotBlank() }.joinToString(" · ")
}

/** Le haut de l'accueil. Sans [piece], le titre ne parle d'aucune déclaration en particulier. */
data class TitreAccueil(val piece: TypePiece?, val titre: String)

/** [declarations] va de la plus récente à la plus ancienne. */
fun lignesAccueil(declarations: List<Declaration>): List<LigneAccueil> {
    val typesVus = mutableSetOf<Long?>()
    return declarations.map { LigneAccueil(it, remplacee = !typesVus.add(it.documentTypeId)) }
}

/** La première situation trouvée : un rejet à refaire, puis en traitement, puis en attente. */
fun titreAccueil(lignes: List<LigneAccueil>): TitreAccueil {
    fun titre(texte: String, situation: (LigneAccueil) -> Boolean) =
        lignes.find(situation)?.let { TitreAccueil(it.declaration.piece, texte) }

    return titre("Votre déclaration est à refaire.") { it.aRefaire }
        ?: titre("Votre déclaration est en cours d'examen.") { it.declaration.statut == StatutDeclaration.EN_TRAITEMENT }
        ?: titre("Votre déclaration est bien reçue.") { it.declaration.statut == StatutDeclaration.EN_ATTENTE }
        ?: TitreAccueil(null, if (lignes.isEmpty()) "Vous n'avez aucune déclaration." else "Tout est à jour.")
}

/** NFD sépare chaque lettre de son accent, qu'il suffit alors de retirer. */
private fun String.sansAccents() =
    Normalizer.normalize(this, Normalizer.Form.NFD).filterNot { it.category == CharCategory.NON_SPACING_MARK }

/** Ce que montre l'accueil. La recherche s'applique à toute liste lue, même après elle : la relire ne l'efface pas. */
class EtatAccueil {

    var recherche: String = ""

    /** Toutes les déclarations, sans la recherche. `null` tant qu'aucune liste n'a été lue. */
    var lignes: List<LigneAccueil>? = null
        private set

    val visibles: List<LigneAccueil>
        get() {
            val cherche = recherche.trim().sansAccents()
            return lignes.orEmpty().filter { ligne ->
                listOf(ligne.declaration.piece.nom, ligne.lieu).any { it.sansAccents().contains(cherche, ignoreCase = true) }
            }
        }

    val titre: TitreAccueil?
        get() = lignes?.let(::titreAccueil)

    /** [declarations] va de la plus récente à la plus ancienne. */
    fun charger(declarations: List<Declaration>) {
        lignes = lignesAccueil(declarations)
    }
}
