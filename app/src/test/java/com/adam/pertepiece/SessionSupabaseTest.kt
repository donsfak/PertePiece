package com.adam.pertepiece

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.gotrue.MemoryCodeVerifierCache
import io.github.jan.supabase.gotrue.MemorySessionManager
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.gotrue.user.UserSession
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.resumable.MemoryResumableCache
import io.github.jan.supabase.storage.storage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Vérifie que chaque module Supabase envoie le jeton de l'utilisateur connecté.
 *
 * Si les modules ne sont pas dans la même version, le stockage ne voit pas la session
 * et envoie les photos avec la clé anonyme, sans erreur à la compilation.
 * Une NoSuchMethodError ici signale elle aussi un mélange de versions (Ktor).
 */
class SessionSupabaseTest {

    private val jetonsEnvoyes = mutableListOf<String?>()

    private val client = createSupabaseClient("https://exemple.invalid", "cle-anonyme") {
        httpEngine = MockEngine { requete ->
            jetonsEnvoyes += requete.headers[HttpHeaders.Authorization]
            val corps = if (requete.url.encodedPath.startsWith("/storage")) {
                """{"Key":"declarations/photo.jpg","Id":"1"}"""
            } else {
                "[]"
            }
            respond(corps, headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        install(Postgrest)
        // Les caches par défaut ont besoin d'un appareil Android : on les garde en mémoire.
        install(Auth) {
            sessionManager = MemorySessionManager()
            codeVerifierCache = MemoryCodeVerifierCache()
            autoLoadFromStorage = false
            alwaysAutoRefresh = false
            enableLifecycleCallbacks = false
        }
        install(Storage) {
            resumable { cache = MemoryResumableCache() }
        }
    }

    private suspend fun connecter() = client.auth.importSession(
        UserSession(
            accessToken = "jeton-citoyen",
            refreshToken = "rafraichissement",
            expiresIn = 3600,
            tokenType = "bearer",
            user = null
        ),
        autoRefresh = false
    )

    @Test
    fun `la photo est envoyee avec le jeton de l'utilisateur`() = runBlocking {
        connecter()

        client.storage.from("declarations").upload("photo.jpg", byteArrayOf(1))

        assertEquals(listOf<String?>("Bearer jeton-citoyen"), jetonsEnvoyes)
    }

    @Test
    fun `les declarations sont lues avec le jeton de l'utilisateur`() = runBlocking {
        connecter()

        client.from("declarations").select()

        assertEquals(listOf<String?>("Bearer jeton-citoyen"), jetonsEnvoyes)
    }
}
