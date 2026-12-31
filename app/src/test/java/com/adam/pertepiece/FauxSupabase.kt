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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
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
    var creations = 0

    /** Le contenu envoyé pour la déclaration : sa création, puis ses modifications par-dessus. */
    var contenu = emptyMap<String, JsonElement>()

    /** La déclaration est à un autre citoyen : invisible, mais son id est pris. */
    var aQuelquUnDAutre = false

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
                    !aQuelquUnDAutre &&
                    (filtres["id"]?.let { it == "eq.$id" } ?: (filtres["image_url"] == "eq.$image"))
                }
                ok(lignes(ligne))
            }
            requete.method == HttpMethod.Delete -> {
                avantEcriture()
                if (!suppressionIgnoree && vise(requete)) declaration = null
                ok("[]")
            }
            requete.method == HttpMethod.Post -> {
                avantEcriture()
                val nouvelle = Json.parseToJsonElement(corps.decodeToString())
                    .let { runCatching { it.jsonArray.single() }.getOrDefault(it) }.jsonObject
                val id = nouvelle["id"]?.jsonPrimitive?.content ?: "nouvelle"
                if (panneEcriture != Panne.COUPURE && declaration?.first == id) refus(HttpStatusCode.Conflict, "23505")
                else panne(panneEcriture, "") {
                    declaration = id to nouvelle["image_url"]?.jsonPrimitive?.content
                    contenu = nouvelle
                    creations++
                }
            }
            else -> { // PATCH
                avantEcriture()
                val modification = json()
                derniereModification = modification
                val apres = declaration?.takeIf { !aQuelquUnDAutre && vise(requete) }?.let { avant ->
                    if ("image_url" in modification) avant.copy(second = modification["image_url"]?.jsonPrimitive?.contentOrNull)
                    else avant
                }
                val nouveauStatut = modification["status"]?.jsonPrimitive?.content
                // Comme le trigger de la base : le contenu ne change qu'en attente
                if (apres != null && nouveauStatut == null && statut != "EN_ATTENTE") refus(HttpStatusCode.Forbidden, "42501")
                else panne(panneEcriture, lignes(apres)) {
                    if (apres != null) {
                        declaration = apres
                        contenu = contenu + modification
                    }
                    nouveauStatut?.let { statut = it }
                }
            }
        }
    }

    private fun vise(requete: HttpRequestData) = requete.url.parameters["id"] == "eq.${declaration?.first}"

    private fun lignes(ligne: Pair<String, String?>?) = ligne?.let { (_, image) ->
        """[{"image_url":${image?.let { "\"$it\"" }},"status":"$statut"}]"""
    } ?: "[]"

    private fun MockRequestHandleScope.panne(panne: Panne, reponse: String, effet: () -> Unit): HttpResponseData {
        if (panne == Panne.COUPURE) throw IOException("coupure")
        if (panne == Panne.REFUS) return refus(HttpStatusCode.Forbidden, "42501")
        effet()
        if (panne == Panne.ERREUR_504) return respond("", HttpStatusCode.GatewayTimeout)
        if (panne == Panne.REPONSE_PERDUE) throw IOException("réponse perdue")
        return ok(reponse)
    }

    private fun MockRequestHandleScope.refus(statut: HttpStatusCode, code: String) = respond(
        """{"code":"$code","message":"refus","statusCode":"${statut.value}","error":"refus"}""", statut, TYPE_JSON
    )

    private fun MockRequestHandleScope.ok(corps: String) = respond(corps, headers = TYPE_JSON)

    private companion object {
        val TYPE_JSON = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
