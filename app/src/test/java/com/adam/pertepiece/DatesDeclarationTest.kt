package com.adam.pertepiece

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DatesDeclarationTest {

    @Test
    fun `une date de la base s'affiche en francais`() {
        assertEquals("05/01/2026", dateAffichee("2026-01-05"))
    }

    @Test
    fun `une date non modifiee revient identique dans la base`() {
        for (date in listOf("2026-01-05", "2024-02-29", "2025-12-31")) {
            assertEquals(date, datePourBase(dateAffichee(date)))
        }
    }

    @Test
    fun `une date absente ou illisible ne bloque pas l'affichage`() {
        assertEquals("", dateAffichee(null as String?))
        assertEquals("", dateAffichee(""))
        assertEquals("inconnue", dateAffichee("inconnue"))
    }

    @Test
    fun `une date vide, mal ecrite ou impossible n'est pas enregistree`() {
        for (saisie in listOf("", "2026-01-05", "5 janvier", "31/02/2026", "05/13/2026")) {
            assertNull(saisie, datePourBase(saisie))
        }
    }
}
