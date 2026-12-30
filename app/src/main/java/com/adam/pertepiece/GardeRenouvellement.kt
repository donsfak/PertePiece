package com.adam.pertepiece

import io.github.jan.supabase.gotrue.SessionManager
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.http.content.TextContent
import kotlinx.coroutines.awaitCancellation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Ne laisse renouveler que la session enregistrée. Hors ligne, la bibliothèque réessaie en boucle de renouveler
 * une session expirée, et rien n'arrête cette boucle, même si la session est fermée ou remplacée. Au retour du
 * réseau, elle prendrait la place du compte connecté entre-temps, ou le déconnecterait si le serveur refuse.
 */
fun gardeRenouvellement(sessions: () -> SessionManager) = createClientPlugin("GardeRenouvellement") {
    on(Send) { requete ->
        val jeton = jetonARenouveler(requete) ?: return@on proceed(requete)
        val resultat = runCatching { proceed(requete) }
        // Attente sans fin : une réponse ou une erreur ferait changer l'état de la session en cours
        if (sessions().loadSession()?.refreshToken != jeton) awaitCancellation()
        resultat.getOrThrow()
    }
}

private fun jetonARenouveler(requete: HttpRequestBuilder): String? {
    if (requete.url.parameters["grant_type"] != "refresh_token") return null
    val corps = (requete.body as? TextContent)?.text ?: return null
    return Json.parseToJsonElement(corps).jsonObject["refresh_token"]?.jsonPrimitive?.content
}
