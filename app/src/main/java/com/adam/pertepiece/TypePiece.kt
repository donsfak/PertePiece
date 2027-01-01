package com.adam.pertepiece

import androidx.annotation.DrawableRes

/** Les types de pièce de la base (table `document_types`) : leur nom et leurs dessins à l'écran. */
enum class TypePiece(
    val id: Long,
    val nom: String,
    @DrawableRes val vignette: Int,
    /** `null` : les pièces ensemble. */
    @DrawableRes val dessin: Int?,
    private val feminin: Boolean = false
) {
    CARTE_IDENTITE(1, "Carte d'identité", R.drawable.vignette_carte, R.drawable.dessin_carte_accueil, feminin = true),
    PASSEPORT(2, "Passeport", R.drawable.vignette_passeport, R.drawable.dessin_passeport),
    PERMIS(3, "Permis de conduire", R.drawable.vignette_permis, R.drawable.dessin_permis),
    EXTRAIT_NAISSANCE(4, "Extrait de naissance", R.drawable.vignette_extrait, R.drawable.dessin_extrait),
    AUTRE(5, "Autre pièce", R.drawable.vignette_autre, null, feminin = true);

    /** « perdu » devient « perdue » pour une carte d'identité. */
    fun accorder(participe: String): String = if (feminin) participe + "e" else participe

    companion object {
        fun depuis(id: Long?): TypePiece = entries.find { it.id == id } ?: AUTRE
    }
}

val Declaration.piece: TypePiece
    get() = TypePiece.depuis(documentTypeId)
