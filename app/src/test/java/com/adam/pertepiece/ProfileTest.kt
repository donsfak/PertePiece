package com.adam.pertepiece

import io.github.jan.supabase.gotrue.user.UserInfo
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileTest {

    private fun citoyen(vararg donnees: Pair<String, JsonPrimitive>) =
        UserInfo(aud = "", id = "citoyen-fictif", userMetadata = JsonObject(donnees.toMap()))

    @Test
    fun `le nom est celui de l'inscription, tel quel`() {
        listOf("Awa Fictive", "Aya N'Guessan", "Awa \"Nana\" Fictive").forEach {
            assertEquals(it, citoyen("full_name" to JsonPrimitive(it)).nomComplet)
        }
    }

    @Test
    fun `sans nom, rien n'est invente`() {
        assertNull(citoyen().nomComplet)
        assertNull(citoyen("full_name" to JsonNull).nomComplet)
        assertNull(citoyen("full_name" to JsonPrimitive("  ")).nomComplet)
        assertNull(UserInfo(aud = "", id = "citoyen-fictif").nomComplet)
    }

    @Test
    fun `les initiales viennent du premier et du dernier mot`() {
        mapOf(
            "Awa Fictive" to "AF", "Awa Marie  Fictive" to "AF", "awa" to "A", "Élodie d'Exemple" to "ÉD",
            "(Awa) Fictive" to "AF", " " to "", "" to ""
        ).forEach { (nom, attendues) -> assertEquals("« $nom »", attendues, initiales(nom)) }
    }
}
