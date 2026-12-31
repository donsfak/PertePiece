package com.adam.pertepiece

/** Le premier champ à corriger avant l'envoi, dans l'ordre de l'écran. */
enum class Manque(val message: String) {
    PIECE("Choisissez la pièce perdue."),
    DATE("Choisissez la date de la perte."),
    LIEU("Indiquez le lieu de la perte.")
}

/** Ce que montrent les champs du formulaire. La photo est à part, dans [EtatFormulaire]. */
data class Saisie(
    val piece: TypePiece? = null,
    val date: String = "",
    val lieu: String = "",
    val description: String = ""
) {
    /** `null` : tout ce qui est obligatoire est rempli. */
    val manque: Manque?
        get() = when {
            piece == null -> Manque.PIECE
            lireDateAffichee(date) == null -> Manque.DATE
            lieu.isBlank() -> Manque.LIEU
            else -> null
        }

    /** Des espaces seuls ne comptent pas : il n'y a rien à perdre en quittant. */
    fun changeeDepuis(depart: Saisie): Boolean = sansEspaces() != depart.sansEspaces()

    private fun sansEspaces() = copy(lieu = lieu.trim(), description = description.trim())

    companion object {
        fun de(declaration: Declaration) = Saisie(
            piece = declaration.piece,
            date = dateAffichee(declaration.incidentDate),
            lieu = declaration.incidentLocation.orEmpty(),
            description = declaration.description.orEmpty()
        )
    }
}

/**
 * Deux colonnes seulement si « Passeport » et sa coche tiennent sur une ligne : 350 dp avec la police normale,
 * 400 dp avec la police à 130 %. [police] : l'agrandissement choisi dans les réglages, 1 par défaut.
 */
fun colonnesDuFormulaire(largeurDp: Int, police: Float): Int = if (largeurDp >= 194 + 156 * police) 2 else 1
