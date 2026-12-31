package com.adam.pertepiece

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormulaireTest {

    private val complete = Saisie(TypePiece.PASSEPORT, "05/01/2026", "Cocody")

    @Test
    fun `le premier champ manquant est signale dans l'ordre de l'ecran`() {
        assertEquals(Manque.PIECE, Saisie().manque)
        assertEquals(Manque.DATE, Saisie(TypePiece.PASSEPORT).manque)
        assertEquals(Manque.LIEU, Saisie(TypePiece.PASSEPORT, "05/01/2026").manque)
        assertNull(complete.manque)
    }

    @Test
    fun `une date impossible et un lieu fait d'espaces sont refuses`() {
        assertEquals(Manque.DATE, complete.copy(date = "31/02/2026").manque)
        assertEquals(Manque.LIEU, complete.copy(lieu = "   ").manque)
    }

    @Test
    fun `la description est facultative`() {
        assertNull(complete.copy(description = "").manque)
    }

    @Test
    fun `chaque champ saisi compte comme un changement`() {
        val vide = Saisie()
        assertFalse(vide.changeeDepuis(vide))
        listOf(
            Saisie(piece = TypePiece.AUTRE), Saisie(date = "05/01/2026"),
            Saisie(lieu = "Cocody"), Saisie(description = "Dans un taxi")
        ).forEach { assertTrue("$it", it.changeeDepuis(vide)) }
    }

    @Test
    fun `des espaces ou un retour a la valeur de depart ne comptent pas`() {
        assertFalse(Saisie(lieu = "  ", description = "\n").changeeDepuis(Saisie()))
        assertFalse(complete.copy(lieu = "Cocody ").changeeDepuis(complete))
        assertFalse(complete.copy(lieu = "Plateau").copy(lieu = "Cocody").changeeDepuis(complete))
    }

    @Test
    fun `une modification part de la declaration enregistree`() {
        val declaration = Declaration(
            documentTypeId = 4, incidentDate = "2026-01-05", incidentLocation = "Cocody", description = null
        )
        assertEquals(Saisie(TypePiece.EXTRAIT_NAISSANCE, "05/01/2026", "Cocody", ""), Saisie.de(declaration))
    }

    @Test
    fun `une seule colonne quand la piece et sa coche ne tiennent pas a deux`() {
        fun colonnes(largeur: Int, police: Float) = colonnesDuFormulaire(largeur, police)

        assertEquals(listOf(1, 1, 2, 2), listOf(320, 349, 350, 411).map { colonnes(it, 1f) })
        assertEquals(listOf(1, 1, 2), listOf(360, 396, 400).map { colonnes(it, 1.3f) })
        assertEquals(1, colonnes(411, 2f))
    }
}
