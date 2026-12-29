package com.adam.pertepiece

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.gotrue.MemoryCodeVerifierCache
import io.github.jan.supabase.gotrue.MemorySessionManager
import io.github.jan.supabase.gotrue.SessionStatus
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.gotrue.user.UserSession
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.Clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Les réponses imitent celles du serveur Supabase Auth, avec des données fictives. */
class ComptesTest {

    private val email = "awa@exemple.invalid"
    private val motDePasse = "mot-de-passe"
    private val sessions = MemorySessionManager()
    private val requetes = CopyOnWriteArrayList<String>()

    /** Statut et corps de la prochaine réponse ; `null` : pas de réseau. */
    @Volatile
    private var reponse: Pair<Int, String>? = 200 to "{}"

    private val client = createSupabaseClient("https://exemple.invalid", "cle-anonyme") {
        httpEngine = MockEngine { requete ->
            requetes += requete.url.encodedPath
            val (statut, corps) = reponse ?: throw IOException("coupure")
            respond(corps, HttpStatusCode.fromValue(statut), headersOf(HttpHeaders.ContentType, "application/json"))
        }
        install(Auth) {
            sessionManager = sessions
            codeVerifierCache = MemoryCodeVerifierCache()
            autoLoadFromStorage = false
            alwaysAutoRefresh = true // Comme dans l'app
            enableLifecycleCallbacks = false
            retryDelay = 50.milliseconds
        }
    }
    private val comptes = Comptes(client)

    private fun refus(statut: Int, code: String) = statut to """{"code":$statut,"error_code":"$code","msg":"$code"}"""

    /** Ce que lit l'utilisateur : le message d'erreur, ou `null` si l'action se termine normalement. */
    private fun messageDe(action: suspend () -> Unit): String? = try {
        runBlocking { action() }
        null
    } catch (e: Exception) {
        messagePour(e, "réseau")
    }

    private suspend fun ouvrirSession() = client.auth.importSession(
        UserSession("jeton", "rafraichissement", expiresIn = 3600, tokenType = "bearer", user = null),
        autoRefresh = false
    )

    // --- Connexion ---

    @Test
    fun `un compte inconnu, un mauvais mot de passe et un compte banni ont le meme message`() {
        val messages = listOf("invalid_credentials", "user_banned").map {
            reponse = refus(400, it)
            messageDe { comptes.connecter(email, motDePasse) }
        }

        assertEquals(List(2) { "Email ou mot de passe incorrect." }, messages)
    }

    @Test
    fun `la connexion distingue le serveur, le reseau et le compte non confirme`() {
        reponse = refus(400, "email_not_confirmed")
        assertEquals("Votre adresse email n'est pas encore confirmée.", messageDe { comptes.connecter(email, motDePasse) })

        reponse = refus(429, "over_request_rate_limit")
        assertEquals("Trop de tentatives. Réessayez dans quelques minutes.", messageDe { comptes.connecter(email, motDePasse) })

        reponse = 503 to "panne"
        assertEquals("Connexion impossible pour le moment. Réessayez plus tard.", messageDe { comptes.connecter(email, motDePasse) })

        reponse = null
        assertEquals("réseau", messageDe { comptes.connecter(email, motDePasse) })
    }

    @Test
    fun `un ancien mot de passe court permet toujours de se connecter`() {
        reponse = 200 to """{"access_token":"jeton","refresh_token":"r","expires_in":3600,"token_type":"bearer"}"""

        assertNull(messageDe { comptes.connecter(email, "court6") })

        assertNotNull(client.auth.currentSessionOrNull())
    }

    // --- Inscription ---

    @Test
    fun `l'inscription se termine pareil si l'email a deja un compte`() {
        reponse = 200 to """{"id":"11111111-1111-4111-8111-111111111111","aud":"authenticated","email":"$email"}"""
        assertNull(messageDe { comptes.inscrire("Awa", email, motDePasse) })

        reponse = refus(422, "user_already_exists")
        assertNull(messageDe { comptes.inscrire("Awa", email, motDePasse) })
    }

    @Test
    fun `une inscription refusee n'est pas annoncee comme reussie`() {
        reponse = refus(422, "weak_password")
        assertEquals(
            "Mot de passe trop facile à deviner. Choisissez-en un autre.",
            messageDe { comptes.inscrire("Awa", email, motDePasse) }
        )

        reponse = refus(400, "validation_failed")
        assertEquals("Vérifiez l'adresse email.", messageDe { comptes.inscrire("Awa", "awa@", motDePasse) })

        reponse = refus(500, "unexpected_failure")
        assertEquals(
            "Inscription impossible pour le moment. Réessayez plus tard.",
            messageDe { comptes.inscrire("Awa", email, motDePasse) }
        )
    }

    // --- Mot de passe ---

    @Test
    fun `8 caracteres sont exiges a la creation et au changement, sans appeler le serveur`() {
        val attendu = "Le mot de passe doit contenir au moins 8 caractères."

        assertEquals(attendu, messageDe { comptes.inscrire("Awa", email, "1234567") })
        assertEquals(attendu, messageDe { comptes.changerMotDePasse("1234567") })
        assertTrue(requetes.isEmpty())

        reponse = 200 to """{"id":"11111111-1111-4111-8111-111111111111","aud":"authenticated"}"""
        assertNull(messageDe { comptes.inscrire("Awa", email, "12345678") })
        assertNull(messageDe { ouvrirSession(); comptes.changerMotDePasse("12345678") })
    }

    @Test
    fun `un mot de passe trop long pour le serveur est explique`() {
        val attendu = "Ce mot de passe est trop long. Choisissez-en un plus court."

        assertEquals(attendu, messageDe { comptes.inscrire("Awa", email, "é".repeat(37)) }) // 74 octets
        assertTrue(requetes.isEmpty())
    }

    @Test
    fun `reprendre l'ancien mot de passe est explique`() {
        reponse = refus(422, "same_password")

        assertEquals(
            "Choisissez un mot de passe différent de l'ancien.",
            messageDe { ouvrirSession(); comptes.changerMotDePasse(motDePasse) }
        )
    }

    // --- Mot de passe oublié ---

    @Test
    fun `la demande de reinitialisation se termine pareil pour toute reponse du serveur`() {
        val reponses = listOf(
            200 to "{}", // Compte inconnu, ou email envoyé
            refus(429, "over_email_send_rate_limit"), // Seulement si le compte existe
            refus(500, "unexpected_failure") // Envoi raté : seulement si le compte existe
        )

        assertEquals(List(3) { null }, reponses.map {
            reponse = it
            messageDe { comptes.demanderReinitialisation(email) }
        })
    }

    @Test
    fun `une panne de reseau pendant la demande est signalee`() {
        reponse = null

        assertEquals("réseau", messageDe { comptes.demanderReinitialisation(email) })
    }

    // --- Déconnexion ---

    @Test
    fun `la deconnexion efface la session meme si le serveur ne repond pas`() = runBlocking {
        for (panne in listOf(null, 503 to "panne")) {
            ouvrirSession()
            assertNotNull(sessions.loadSession())
            reponse = panne
            requetes.clear()

            comptes.deconnecter()

            assertFalse(requetes.isEmpty()) // Le serveur a bien été prévenu, ou on a essayé
            assertNull(sessions.loadSession())
            assertNull(client.auth.currentSessionOrNull())
        }
    }

    @Test
    fun `une session expiree fermee hors ligne ne revient pas avec le reseau`() = runBlocking {
        sessions.saveSession(
            UserSession(
                "vieux-jeton", "vieux-rafraichissement", expiresIn = 3600, tokenType = "bearer", user = null,
                expiresAt = Clock.System.now() - 60.seconds
            )
        )
        reponse = null
        // Comme au retour dans l'app : la bibliothèque réessaie en boucle, avec la session en mémoire
        val boucle = launch(Dispatchers.Default) { client.auth.loadFromStorage(autoRefresh = true) }
        withTimeout(5_000) { client.auth.sessionStatus.first { it is SessionStatus.NetworkError } }

        comptes.deconnecter()
        requetes.clear()
        reponse = 200 to """{"access_token":"jeton","refresh_token":"r","expires_in":3600,"token_type":"bearer"}"""

        withTimeout(5_000) {
            boucle.join()
            while ("/auth/v1/logout" !in requetes || sessions.loadSession() != null) delay(10)
        }
        assertNull(client.auth.currentSessionOrNull())
    }
}
