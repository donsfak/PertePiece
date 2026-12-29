package com.adam.pertepiece

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatutDeclarationTest {

    @Test
    fun `les cinq statuts de la base ont un libelle en francais`() {
        val libelles = listOf("EN_ATTENTE", "EN_TRAITEMENT", "VALIDEE", "REJETEE", "RETROUVE")
            .map { StatutDeclaration.depuis(it).libelle }

        assertEquals(listOf("En attente", "En traitement", "Validée", "Rejetée", "Retrouvé"), libelles)
    }

    @Test
    fun `un code absent de la base n'est jamais pris pour un statut connu`() {
        listOf("VALIDE", "REJETE", "TROUVE", "INCONNU", "").forEach {
            assertEquals(it, StatutDeclaration.INCONNU, StatutDeclaration.depuis(it))
        }
    }

    @Test
    fun `le citoyen modifie en attente seulement, et supprime en attente ou retrouve`() {
        val statuts = StatutDeclaration.entries

        assertEquals(listOf(StatutDeclaration.EN_ATTENTE), statuts.filter { it.modifiable })
        assertEquals(
            listOf(StatutDeclaration.EN_ATTENTE, StatutDeclaration.RETROUVE),
            statuts.filter { it.supprimable }
        )
    }

    @Test
    fun `le motif est lu dans admin_comment, et montre seulement pour un rejet`() {
        val rejetee = Json.decodeFromString<Declaration>(
            """{"status":"REJETEE","admin_comment":"Photo illisible"}"""
        )

        assertEquals("Photo illisible", rejetee.motifRejet)
        assertNull(rejetee.copy(status = "RETROUVE").motifRejet)
        assertNull(rejetee.copy(adminComment = " ").motifRejet)
    }
}
