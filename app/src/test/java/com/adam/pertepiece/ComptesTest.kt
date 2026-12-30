package com.adam.pertepiece

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.gotrue.MemoryCodeVerifierCache
import io.github.jan.supabase.gotrue.MemorySessionManager
import io.github.jan.supabase.gotrue.SessionManager
import io.github.jan.supabase.gotrue.SessionStatus
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.gotrue.minimalSettings
import io.github.jan.supabase.gotrue.user.UserSession
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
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
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Les réponses imitent celles du serveur Supabase Auth, avec des données fictives. */
class ComptesTest {

    private val email = "awa@exemple.invalid"
    private val motDePasse = "mot-de-passe"
    private val sessions = MemorySessionManager()
    private val requetes = CopyOnWriteArrayList<String>()

    @Volatile
    private var dernierCorps = ""

    /** Statut et corps de la prochaine réponse ; `null` : pas de réseau. */
    @Volatile
    private var reponse: Pair<Int, String>? = 200 to "{}"

    /** Réponse à une connexion par mot de passe, si elle diffère de [reponse]. */
    @Volatile
    private var reponseConnexion: Pair<Int, String>? = null

    /** Tant qu'il n'est pas terminé, le serveur ne répond pas : un réseau très lent. */
    @Volatile
    private var lenteur = Job().apply { complete() }

    private val serveur = MockEngine { requete ->
        requetes += requete.url.encodedPath
        dernierCorps = (requete.body as? TextContent)?.text.orEmpty()
        lenteur.join()
        val connexion = reponseConnexion.takeIf { requete.url.parameters["grant_type"] == "password" }
        val (statut, corps) = connexion ?: reponse ?: throw IOException("coupure")
        respond(corps, HttpStatusCode.fromValue(statut), headersOf(HttpHeaders.ContentType, "application/json"))
    }

    @OptIn(SupabaseInternal::class)
    private fun creerClient(
        lireSession: Boolean,
        delaiEssai: Duration = 50.milliseconds,
        stockage: SessionManager = sessions,
        delaiRequete: Duration = 300.milliseconds // Une boucle en attente dure plus longtemps qu'une requête
    ) = createSupabaseClient("https://exemple.invalid", "cle-anonyme") {
        httpEngine = serveur
        requestTimeout = delaiRequete
        httpConfig { install(gardeRenouvellement { stockage }) } // Comme dans l'app
        install(Auth) {
            sessionManager = stockage
            codeVerifierCache = MemoryCodeVerifierCache()
            autoLoadFromStorage = lireSession
            alwaysAutoRefresh = true // Comme dans l'app
            enableLifecycleCallbacks = false
            retryDelay = delaiEssai
        }
    }

    private fun creerClientTemporaire() = createSupabaseClient("https://exemple.invalid", "cle-anonyme") {
        httpEngine = serveur
        install(Auth) { minimalSettings() }
    }

    private fun comptesDe(client: SupabaseClient) = Comptes(client, ::creerClientTemporaire)

    private val client = creerClient(lireSession = false)
    private val comptes = comptesDe(client)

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

    // --- Lancement ---

    private val renouvellement = 200 to
        """{"access_token":"jeton","refresh_token":"r","expires_in":3600,"token_type":"bearer"}"""

    private suspend fun enregistrerSession(
        expireDans: Duration,
        rafraichissement: String = "vieux-rafraichissement"
    ) = sessions.saveSession(
        UserSession(
            "vieux-jeton", rafraichissement, expiresIn = 3600, tokenType = "bearer", user = null,
            expiresAt = Clock.System.now() + expireDans
        )
    )

    /** L'app qui démarre : la bibliothèque lit elle-même la session enregistrée. */
    private fun lancerApp() = creerClient(lireSession = true)

    private suspend fun Comptes.attendre(etat: EtatSession) = withTimeout(5_000) {
        suivreSession().first { it == etat }
    }

    @Test
    fun `sans session, l'app ouvre la connexion sans appeler le serveur`() = runBlocking<Unit> {
        assertEquals(EtatSession.ABSENTE, comptesDe(lancerApp()).suivreSession().first())
        assertTrue(requetes.isEmpty())
    }

    @Test
    fun `une session valide ouvre la liste sans reseau`() = runBlocking<Unit> {
        reponse = null
        enregistrerSession(expireDans = 3600.seconds)

        comptesDe(lancerApp()).attendre(EtatSession.OUVERTE)

        assertTrue(requetes.isEmpty())
    }

    @Test
    fun `une session expiree n'attend pas le reseau pour montrer la liste`() = runBlocking<Unit> {
        lenteur = Job()
        reponse = renouvellement
        enregistrerSession(expireDans = (-60).seconds)
        val app = comptesDe(lancerApp())

        assertEquals(EtatSession.CHARGEMENT, withTimeout(5_000) { app.suivreSession().first() })

        lenteur.complete()
        app.attendre(EtatSession.OUVERTE)
    }

    @Test
    fun `une session expiree hors ligne est gardee et s'ouvre au retour du reseau`() = runBlocking<Unit> {
        reponse = null
        enregistrerSession(expireDans = (-60).seconds)
        val app = comptesDe(lancerApp())
        app.attendre(EtatSession.HORS_LIGNE)
        assertNotNull(sessions.loadSession())

        reponse = renouvellement

        app.attendre(EtatSession.OUVERTE)
    }

    @Test
    fun `reessayer ouvre la session sans attendre la bibliotheque`() = runBlocking<Unit> {
        reponse = null
        enregistrerSession(expireDans = (-60).seconds)
        // Un seul essai de la bibliothèque : le suivant n'aurait lieu qu'après une minute
        val app = comptesDe(creerClient(lireSession = true, delaiEssai = 60.seconds))
        app.attendre(EtatSession.HORS_LIGNE)
        assertEquals("réseau", messageDe { app.renouvelerSession() })
        assertNotNull(sessions.loadSession())

        reponse = renouvellement
        app.renouvelerSession()

        app.attendre(EtatSession.OUVERTE)
        assertEquals("r", sessions.loadSession()?.refreshToken)
    }

    @Test
    fun `une session revoquee est absente et effacee`() = runBlocking<Unit> {
        reponse = refus(400, "refresh_token_not_found")
        enregistrerSession(expireDans = (-60).seconds)

        comptesDe(lancerApp()).attendre(EtatSession.ABSENTE)

        assertNull(sessions.loadSession())
    }

    @Test
    fun `renouveler le jeton ne change pas l'etat`() = runBlocking<Unit> {
        ouvrirSession()
        val etats = CopyOnWriteArrayList<EtatSession>()
        val suivi = launch(Dispatchers.Unconfined) { comptes.suivreSession().collect { etats += it } } // Voit chaque valeur
        withTimeout(5_000) { while (etats.isEmpty()) delay(5) }

        reponse = renouvellement
        client.auth.refreshCurrentSession()
        client.auth.clearSession()

        withTimeout(5_000) { while (EtatSession.ABSENTE !in etats) delay(5) }
        suivi.cancelAndJoin()
        assertEquals(listOf(EtatSession.OUVERTE, EtatSession.ABSENTE), etats.toList())
    }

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
    fun `l'inscription se termine pareil si l'email a deja un compte`() = runBlocking<Unit> {
        // Le serveur répond la même chose pour un compte nouveau et un compte existant
        reponse = 200 to """{"id":"11111111-1111-4111-8111-111111111111","aud":"authenticated","email":"$email"}"""

        assertEquals(SuiteInscription.CODE_A_SAISIR, comptes.inscrire("Awa", email, motDePasse))
        assertNull(sessions.loadSession())
    }

    @Test
    fun `sans confirmation de l'email, l'inscription connecte ou renvoie a la connexion`() = runBlocking<Unit> {
        reponse = refus(422, "user_already_exists")
        assertEquals(SuiteInscription.SE_CONNECTER, comptes.inscrire("Awa", email, motDePasse))

        reponse = renouvellement
        assertEquals(SuiteInscription.SESSION_OUVERTE, comptes.inscrire("Awa", email, motDePasse))
        comptes.attendre(EtatSession.OUVERTE)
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
        accepterCode()
        assertNull(messageDe { comptes.changerMotDePasse("12345678") })
    }

    @Test
    fun `un mot de passe trop long pour le serveur est explique`() {
        val attendu = "Ce mot de passe est trop long. Choisissez-en un plus court."

        assertEquals(attendu, messageDe { comptes.inscrire("Awa", email, "é".repeat(37)) }) // 74 octets
        assertTrue(requetes.isEmpty())
    }

    @Test
    fun `reprendre l'ancien mot de passe est explique`() {
        accepterCode()
        reponse = refus(422, "same_password")

        assertEquals(
            "Choisissez un mot de passe différent de l'ancien.",
            messageDe { comptes.changerMotDePasse(motDePasse) }
        )
        assertTrue(comptes.peutChangerMotDePasse()) // Sans demander un nouveau code
    }

    // --- Codes reçus par email ---

    private val code = "12345678"

    /** Le citoyen saisit le bon code de mot de passe. */
    private fun accepterCode() {
        val suite = reponse
        reponse = renouvellement
        assertNull(messageDe { comptes.verifierCode(UsageCode.MOT_DE_PASSE, email, code) })
        reponse = suite
    }

    @Test
    fun `la demande d'un code se termine pareil pour toute reponse du serveur`() {
        val reponses = listOf(
            200 to "{}", // Compte inconnu, ou email envoyé
            refus(429, "over_email_send_rate_limit"), // Seulement si le compte existe
            refus(500, "unexpected_failure") // Envoi raté : seulement si le compte existe
        )

        for (usage in UsageCode.values()) {
            assertEquals(List(3) { null }, reponses.map {
                reponse = it
                messageDe { comptes.envoyerCode(usage, email) }
            })
        }
        assertEquals(List(3) { "/auth/v1/resend" } + List(3) { "/auth/v1/recover" }, requetes.toList())
    }

    @Test
    fun `une panne de reseau pendant la demande d'un code est signalee`() {
        reponse = null

        for (usage in UsageCode.values()) {
            assertEquals("réseau", messageDe { comptes.envoyerCode(usage, email) })
        }
    }

    @Test
    fun `un code de 6 a 10 chiffres est envoye, meme colle avec des espaces`() {
        reponse = renouvellement

        for (saisie in listOf("123456", "12345678", " 1234 5678 ", "1234567890")) {
            assertNull(messageDe { comptes.verifierCode(UsageCode.INSCRIPTION, email, saisie) })
            assertTrue(dernierCorps, "\"token\":\"${saisie.replace(" ", "")}\"" in dernierCorps)
        }
    }

    @Test
    fun `un code incomplet n'est pas envoye et n'indique aucune longueur`() {
        for (saisie in listOf("", "12345", "12345678901", "abcdefgh")) {
            val message = messageDe { comptes.verifierCode(UsageCode.INSCRIPTION, email, saisie) }

            assertEquals("Entrez le code reçu par email, en entier.", message)
        }
        assertTrue(requetes.isEmpty())
    }

    @Test
    fun `un code refuse ne revele rien sur le compte`() {
        for (usage in UsageCode.values()) {
            // Code faux, expiré ou compte inconnu, puis compte banni
            for (erreur in listOf("otp_expired", "user_banned")) {
                reponse = refus(403, erreur)
                assertEquals(
                    "Code incorrect ou expiré. Vérifiez-le ou demandez-en un nouveau.",
                    messageDe { comptes.verifierCode(usage, email, code) }
                )
            }
            reponse = refus(429, "over_request_rate_limit")
            assertEquals(
                "Trop de tentatives. Réessayez dans quelques minutes.",
                messageDe { comptes.verifierCode(usage, email, code) }
            )
            reponse = 503 to "panne"
            assertEquals(
                "Vérification impossible pour le moment. Réessayez plus tard.",
                messageDe { comptes.verifierCode(usage, email, code) }
            )
        }
    }

    @Test
    fun `le code d'inscription connecte le citoyen`() = runBlocking<Unit> {
        reponse = renouvellement

        comptes.verifierCode(UsageCode.INSCRIPTION, email, code)

        assertTrue(dernierCorps, "\"type\":\"signup\"" in dernierCorps)
        assertTrue(comptes.suivreCode(UsageCode.INSCRIPTION).first())
        comptes.attendre(EtatSession.OUVERTE)
    }

    @Test
    fun `le code du mot de passe ne connecte qu'apres le changement`() = runBlocking<Unit> {
        accepterCode()
        assertTrue(dernierCorps, "\"type\":\"recovery\"" in dernierCorps)
        assertTrue(comptes.suivreCode(UsageCode.MOT_DE_PASSE).first())
        assertNull(sessions.loadSession())
        assertNull(client.auth.currentSessionOrNull())

        reponse = 200 to """{"id":"11111111-1111-4111-8111-111111111111","aud":"authenticated"}"""
        comptes.changerMotDePasse("nouveau-mot")

        comptes.attendre(EtatSession.OUVERTE)
        assertFalse(comptes.peutChangerMotDePasse()) // Un code ne sert qu'à un changement
    }

    @Test
    fun `sans code accepte, le mot de passe ne change pas`() = runBlocking<Unit> {
        ouvrirSession() // Même connecté

        assertEquals(
            "Votre code n'est plus valable. Demandez-en un nouveau.",
            messageDe { comptes.changerMotDePasse("nouveau-mot") }
        )
        assertTrue(requetes.isEmpty())
    }

    @Test
    fun `une verification trop ancienne demande un nouveau code`() {
        accepterCode()
        reponse = refus(403, "bad_jwt")

        assertEquals(
            "Votre code n'est plus valable. Demandez-en un nouveau.",
            messageDe { comptes.changerMotDePasse("nouveau-mot") }
        )
        assertFalse(comptes.peutChangerMotDePasse())
    }

    @Test
    fun `une panne pendant le changement permet de reessayer sans nouveau code`() {
        accepterCode()

        for ((panne, message) in listOf(
            null to "réseau",
            (503 to "panne") to "Modification impossible pour le moment. Réessayez plus tard."
        )) {
            reponse = panne
            assertEquals(message, messageDe { comptes.changerMotDePasse("nouveau-mot") })
            assertTrue(comptes.peutChangerMotDePasse())
        }
    }

    @Test
    fun `une nouvelle demande oublie le code accepte pour un autre compte`() {
        accepterCode()

        assertNull(messageDe { comptes.envoyerCode(UsageCode.MOT_DE_PASSE, "kofi@exemple.invalid") })

        assertFalse(comptes.peutChangerMotDePasse())
    }

    @Test
    fun `un code accepte pendant une rotation de l'ecran n'est pas perdu`() = runBlocking<Unit> {
        reponse = renouvellement
        lenteur = Job()
        val ecran = launch(Dispatchers.Default) { comptes.verifierCode(UsageCode.INSCRIPTION, email, code) }
        withTimeout(5_000) { while (requetes.isEmpty()) delay(5) }

        ecran.cancel()
        delay(50)
        lenteur.complete()

        withTimeout(5_000) { comptes.suivreCode(UsageCode.INSCRIPTION).first { it } }
    }

    @Test
    fun `une coupure est distinguee d'un refus du serveur`() {
        reponse = null
        assertTrue(estPanneReseau(assertThrows(Exception::class.java) { runBlocking { comptes.renouvelerExpiree() } }))

        reponse = 503 to "panne"
        assertFalse(estPanneReseau(assertThrows(Exception::class.java) { runBlocking { comptes.renouvelerExpiree() } }))
    }

    private suspend fun Comptes.renouvelerExpiree() {
        enregistrerSession(expireDans = (-60).seconds)
        renouvelerSession()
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

            assertTrue("/auth/v1/logout" in requetes) // Le serveur a bien été prévenu, ou on a essayé
            assertNull(sessions.loadSession())
            assertNull(client.auth.currentSessionOrNull())
        }
    }

    @Test
    fun `se deconnecter pendant un renouvellement demande ferme quand meme la session`() = runBlocking<Unit> {
        lenteur = Job()
        reponse = renouvellement
        enregistrerSession(expireDans = (-60).seconds)
        val essai = launch(Dispatchers.Default) { comptes.renouvelerSession() }
        withTimeout(5_000) { while (requetes.isEmpty()) delay(5) }

        comptes.deconnecter() // Le jeton est expiré : aucun appel au serveur
        requetes.clear()
        lenteur.complete()

        withTimeout(5_000) {
            while ("/auth/v1/logout" !in requetes || sessions.loadSession() != null) delay(10)
        }
        delay(200) // La réponse à l'essai est arrivée : elle ne rouvre rien
        essai.cancelAndJoin()
        assertNull(sessions.loadSession())
        assertNull(client.auth.currentSessionOrNull())
    }

    @Test
    fun `se deconnecter pendant que l'app lit la session la ferme quand meme`() = runBlocking<Unit> {
        enregistrerSession(expireDans = 3600.seconds)
        val lecture = Job()
        val suite = Job()
        val app = comptesDe(creerClient(lireSession = true, stockage = object : SessionManager by sessions {
            override suspend fun saveSession(session: UserSession) {
                lecture.complete()
                suite.join()
                sessions.saveSession(session)
            }
        }))
        withTimeout(5_000) { lecture.join() } // La bibliothèque a lu la session et va la réécrire

        val deconnexion = launch(Dispatchers.Default) { app.deconnecter() }
        delay(200)
        suite.complete()
        withTimeout(5_000) { deconnexion.join() }

        assertTrue("/auth/v1/logout" in requetes)
        assertNull(sessions.loadSession())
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
            while ("/auth/v1/logout" !in requetes || sessions.loadSession() != null) delay(10)
        }
        delay(200) // Plusieurs essais de la boucle : elle ne rouvre rien
        boucle.cancelAndJoin()
        assertNull(sessions.loadSession())
        assertNull(client.auth.currentSessionOrNull())
    }

    /** Un autre compte se connecte, puis la bibliothèque continue d'essayer l'ancienne session. */
    private suspend fun verifierQueLAutreCompteReste(app: SupabaseClient, suite: () -> Unit) {
        reponseConnexion = 200 to
            """{"access_token":"autre-jeton","refresh_token":"autre","expires_in":3600,"token_type":"bearer"}"""
        comptesDe(app).connecter("kofi@exemple.invalid", motDePasse)
        delay(200) // Quelques essais pendant la coupure
        suite()

        repeat(50) {
            assertEquals("autre", sessions.loadSession()?.refreshToken)
            assertEquals("autre-jeton", app.auth.currentAccessTokenOrNull())
            delay(10)
        }
    }

    @Test
    fun `une session fermee hors ligne ne remplace pas le compte connecte ensuite`() = runBlocking<Unit> {
        // Au retour du réseau, le serveur renouvelle l'ancienne session, ou la refuse
        listOf(renouvellement, refus(400, "refresh_token_not_found")).forEachIndexed { i, retour ->
            reponse = null
            enregistrerSession(expireDans = (-60).seconds, rafraichissement = "ferme-$i")
            val app = lancerApp()
            comptesDe(app).attendre(EtatSession.HORS_LIGNE)
            comptesDe(app).deconnecter()

            verifierQueLAutreCompteReste(app) { reponse = retour }
        }
    }

    @Test
    fun `une session fermee pendant son renouvellement ne remplace pas le compte connecte ensuite`() = runBlocking<Unit> {
        listOf(renouvellement, refus(400, "refresh_token_not_found"), null).forEachIndexed { i, retour ->
            reponse = null
            enregistrerSession(expireDans = (-60).seconds, rafraichissement = "ferme-$i")
            val app = creerClient(lireSession = true, delaiRequete = 10.seconds)
            comptesDe(app).attendre(EtatSession.HORS_LIGNE)
            val reseauLent = Job()
            lenteur = reseauLent
            requetes.clear()
            withTimeout(5_000) { while (requetes.isEmpty()) delay(5) } // La boucle attend une réponse
            comptesDe(app).deconnecter()
            lenteur = Job().apply { complete() }

            verifierQueLAutreCompteReste(app) {
                reponse = retour
                reseauLent.complete()
            }
        }
    }

    @Test
    fun `une ancienne boucle ne remplace pas le compte connecte apres Reessayer`() = runBlocking<Unit> {
        listOf(renouvellement, refus(400, "refresh_token_not_found")).forEachIndexed { i, retour ->
            reponse = null
            enregistrerSession(expireDans = (-60).seconds, rafraichissement = "ferme-$i")
            val app = lancerApp()
            comptesDe(app).attendre(EtatSession.HORS_LIGNE)
            // « Réessayer » ouvre une nouvelle session, mais la bibliothèque essaie encore l'ancienne
            enregistrerSession(expireDans = 3600.seconds, rafraichissement = "nouvelle-$i")
            app.auth.importSession(sessions.loadSession()!!)
            comptesDe(app).deconnecter()

            verifierQueLAutreCompteReste(app) { reponse = retour }
        }
    }
}
