package com.adam.pertepiece

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.gotrue.MemoryCodeVerifierCache
import io.github.jan.supabase.gotrue.MemorySessionManager
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.resumable.MemoryResumableCache
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

/** Faux serveur Supabase en mémoire : des photos, au plus une déclaration, et des pannes à la demande. */
class FauxSupabase {

    enum class Panne { AUCUNE, REFUS, COUPURE, REPONSE_PERDUE, ERREUR_504 }

    val photos = mutableMapOf<String, ByteArray>()
    var declaration: Pair<String, String?>? = null // id, image_url
    var statut = "EN_ATTENTE"
    var derniereModification: JsonObject? = null

    var panneEnvoi = Panne.AUCUNE
    var panneEcriture = Panne.AUCUNE
    var coupureLecture = false
    var avantEcriture: suspend () -> Unit = {}
    var effacementIgnore = false
    var suppressionIgnoree = false

    val typesEnvoyes = mutableListOf<String?>()
    var liensCrees = 0
    var dureeDemandee = 0

    val client = createSupabaseClient("https://exemple.invalid", "cle-anonyme") {
        httpEngine = MockEngine { repondre(it) }
        install(Postgrest)
        install(Auth) {
            sessionManager = MemorySessionManager()
            codeVerifierCache = MemoryCodeVerifierCache()
            autoLoadFromStorage = false
            alwaysAutoRefresh = false
            enableLifecycleCallbacks = false
        }
        install(Storage) { resumable { cache = MemoryResumableCache() } }
    }

    private suspend fun MockRequestHandleScope.repondre(requete: HttpRequestData): HttpResponseData {
        val chemin = requete.url.encodedPath
        val corps = requete.body.toByteArray()
        fun json() = Json.parseToJsonElement(corps.decodeToString()).jsonObject
        return when {
            chemin.contains("/object/sign/") -> {
                liensCrees++
                dureeDemandee = json().getValue("expiresIn").jsonPrimitive.content.toInt()
                val photo = json().getValue("paths").jsonArray.single().jsonPrimitive.content
                ok("""[{"path":"$photo","signedURL":"/object/sign/declarations/$photo?token=$liensCrees"}]""")
            }
            chemin.contains("/object/list/") -> {
                if (coupureLecture) throw IOException("coupure")
                val dossier = json().getValue("prefix").jsonPrimitive.content
                val nom = json().getValue("search").jsonPrimitive.content
                val trouvees = photos.keys.filter { it == "$dossier/$nom" }
                ok(trouvees.joinToString(",", "[", "]") {
                    """{"name":"$nom","id":"1","updated_at":null,"created_at":null,"last_accessed_at":null,"metadata":null}"""
                })
            }
            chemin.contains("/storage/") && requete.method == HttpMethod.Delete -> {
                val cibles = json().getValue("prefixes").jsonArray.map { it.jsonPrimitive.content }
                if (!effacementIgnore) photos -= cibles.toSet()
                ok("[]")
            }
            chemin.contains("/storage/") -> panne(panneEnvoi, """{"Key":"cle","Id":"1"}""") {
                typesEnvoyes += requete.body.contentType?.toString()
                photos[chemin.substringAfter("/declarations/")] = corps
            }
            requete.method == HttpMethod.Get -> {
                if (coupureLecture) throw IOException("coupure")
                val filtres = requete.url.parameters
                val ligne = declaration?.takeIf { (id, image) ->
                    filtres["id"]?.let { it == "eq.$id" } ?: (filtres["image_url"] == "eq.$image")
                }
                ok(lignes(ligne))
            }
            requete.method == HttpMethod.Delete -> {
                avantEcriture()
                if (!suppressionIgnoree) declaration = null
                ok("[]")
            }
            requete.method == HttpMethod.Post -> {
                avantEcriture()
                panne(panneEcriture, "") {
                    val nouvelle = Json.parseToJsonElement(corps.decodeToString())
                        .let { runCatching { it.jsonArray.single() }.getOrDefault(it) }.jsonObject
                    declaration = "nouvelle" to nouvelle["image_url"]?.jsonPrimitive?.content
                }
            }
            else -> { // PATCH
                avantEcriture()
                derniereModification = json()
                val image = json()["image_url"]?.jsonPrimitive?.content
                val apres = declaration?.let { it.copy(second = image ?: it.second) }
                val nouveauStatut = json()["status"]?.jsonPrimitive?.content
                panne(panneEcriture, lignes(apres)) {
                    declaration = apres
                    nouveauStatut?.let { statut = it }
                }
            }
        }
    }

    private fun lignes(ligne: Pair<String, String?>?) = ligne?.let { (_, image) ->
        """[{"image_url":${image?.let { "\"$it\"" }},"status":"$statut"}]"""
    } ?: "[]"

    private fun MockRequestHandleScope.panne(panne: Panne, reponse: String, effet: () -> Unit): HttpResponseData {
        if (panne == Panne.COUPURE) throw IOException("coupure")
        if (panne == Panne.REFUS) {
            return respond(
                """{"code":"42501","message":"refus","statusCode":"403","error":"refus"}""",
                HttpStatusCode.Forbidden, TYPE_JSON
            )
        }
        effet()
        if (panne == Panne.ERREUR_504) return respond("", HttpStatusCode.GatewayTimeout)
        if (panne == Panne.REPONSE_PERDUE) throw IOException("réponse perdue")
        return ok(reponse)
    }

    private fun MockRequestHandleScope.ok(corps: String) = respond(corps, headers = TYPE_JSON)

    private companion object {
        val TYPE_JSON = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
