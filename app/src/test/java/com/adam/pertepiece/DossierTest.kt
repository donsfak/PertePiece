package com.adam.pertepiece

import com.adam.pertepiece.ActionDossier.MODIFIER
import com.adam.pertepiece.ActionDossier.REPRENDRE
import com.adam.pertepiece.ActionDossier.RETROUVER
import com.adam.pertepiece.ActionDossier.SUPPRIMER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DossierTest {

    private fun declaration(statut: StatutDeclaration, piece: TypePiece = TypePiece.PASSEPORT) =
        Declaration(documentTypeId = piece.id, status = statut.name, adminComment = "Photo illisible")

    @Test
    fun `chaque statut a ses actions, la principale d'abord`() {
        val attendues = mapOf(
            StatutDeclaration.EN_ATTENTE to listOf(MODIFIER, RETROUVER, SUPPRIMER),
            StatutDeclaration.EN_TRAITEMENT to listOf(RETROUVER),
            StatutDeclaration.VALIDEE to listOf(RETROUVER),
            StatutDeclaration.REJETEE to listOf(REPRENDRE, RETROUVER),
            StatutDeclaration.RETROUVE to listOf(SUPPRIMER),
            StatutDeclaration.INCONNU to listOf(RETROUVER)
        )
        assertEquals(attendues, StatutDeclaration.entries.associateWith { it.actions })
    }

    @Test
    fun `chaque statut a son titre`() {
        val attendus = mapOf(
            StatutDeclaration.EN_ATTENTE to "Votre déclaration est bien reçue",
            StatutDeclaration.EN_TRAITEMENT to "Un agent examine votre dossier",
            StatutDeclaration.VALIDEE to "Votre déclaration est validée",
            StatutDeclaration.REJETEE to "Cette déclaration est rejetée",
            StatutDeclaration.RETROUVE to "Bonne nouvelle, vous l'avez retrouvé",
            StatutDeclaration.INCONNU to "Statut inconnu"
        )
        assertEquals(attendus, StatutDeclaration.entries.associateWith { declaration(it).suivi.titre })
    }

    @Test
    fun `les etapes sont lues en une phrase, et absentes une fois la declaration close ou rejetee`() {
        fun lues(statut: StatutDeclaration) = declaration(statut).suivi.etapesLues

        assertEquals("Étape 1 sur 3 : reçue", lues(StatutDeclaration.EN_ATTENTE))
        assertEquals("Étape 2 sur 3 : en traitement", lues(StatutDeclaration.EN_TRAITEMENT))
        assertEquals("Les trois étapes sont terminées", lues(StatutDeclaration.VALIDEE))
        listOf(StatutDeclaration.REJETEE, StatutDeclaration.RETROUVE, StatutDeclaration.INCONNU).forEach { assertNull(it.name, lues(it)) }
    }

    @Test
    fun `une declaration validee rappelle que le document n'est pas officiel`() {
        assertTrue(declaration(StatutDeclaration.VALIDEE).suivi.texte!!.contains("document non officiel"))
    }

    @Test
    fun `l'accord suit la piece`() {
        val titres = TypePiece.entries.associateWith { declaration(StatutDeclaration.RETROUVE, it).suivi.titre.substringAfter("l'avez ") }

        assertEquals(
            mapOf(
                TypePiece.CARTE_IDENTITE to "retrouvée", TypePiece.PASSEPORT to "retrouvé", TypePiece.PERMIS to "retrouvé",
                TypePiece.EXTRAIT_NAISSANCE to "retrouvé", TypePiece.AUTRE to "retrouvée"
            ),
            titres
        )
    }

    @Test
    fun `tout passe l'un sous l'autre quand une etape ne tient plus dans sa colonne`() {
        assertEquals(listOf(true, true, true), listOf(320, 360, 411).map { dossierEnColonnes(it, 1f) })
        assertEquals(listOf(false, true, true), listOf(320, 360, 411).map { dossierEnColonnes(it, 1.3f) })
        assertFalse(dossierEnColonnes(411, 2f))
    }
}
