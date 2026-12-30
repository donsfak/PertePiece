package com.adam.pertepiece

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.gotrue.OtpType
import io.github.jan.supabase.gotrue.SessionSource
import io.github.jan.supabase.gotrue.SessionStatus
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.gotrue.providers.builtin.Email
import io.github.jan.supabase.gotrue.user.UserInfo
import io.github.jan.supabase.gotrue.user.UserSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Exigée à la création et au changement, jamais à la connexion : d'anciens comptes ont moins. */
const val LONGUEUR_MIN_MOT_DE_PASSE = 8

/** Limite du serveur, en octets : une lettre accentuée en compte deux. */
private const val TAILLE_MAX_MOT_DE_PASSE = 72

/** Longueurs que Supabase permet de régler. L'app les accepte toutes et n'en affiche aucune. */
private val LONGUEURS_CODE = 6..10

/** L'état de la session, pour choisir l'écran à montrer au lancement. */
enum class EtatSession { ABSENTE, CHARGEMENT, OUVERTE, HORS_LIGNE }

/** Ce qui suit une inscription acceptée. SE_CONNECTER : l'email a peut-être déjà un compte. */
enum class SuiteInscription { SESSION_OUVERTE, CODE_A_SAISIR, SE_CONNECTER }

/** Ce que permet le code reçu par email. */
enum class UsageCode(val type: OtpType.Email) {
    INSCRIPTION(OtpType.Email.SIGNUP),
    MOT_DE_PASSE(OtpType.Email.RECOVERY)
}

/** Le mot de passe est bon, mais le code d'inscription n'a pas encore été saisi. */
class EmailNonConfirme(cause: Throwable) :
    ErreurUtilisateur("Votre adresse email n'est pas encore confirmée.", cause)

/**
 * Les opérations sur le compte du citoyen. Quand la réponse du serveur dépend de l'existence
 * d'un compte, l'app ne le montre pas. Une exception est notée dans [inscrire].
 *
 * [creerClientTemporaire] donne un client dont la session reste en mémoire, sans toucher celle du citoyen.
 */
class Comptes(
    private val client: SupabaseClient,
    private val creerClientTemporaire: () -> SupabaseClient
) {

    /** Survit aux écrans : la session peut revenir après la fermeture du profil. */
    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Garde la session ouverte par un code de mot de passe : elle ne connecte pas le citoyen avant le changement. */
    private val recuperation by lazy(creerClientTemporaire)

    /**
     * Suit la session enregistrée. Une session expirée est en CHARGEMENT pendant son renouvellement, puis
     * HORS_LIGNE sans réseau : la bibliothèque réessaie alors toutes les 10 s. ABSENTE si le serveur la refuse.
     */
    fun suivreSession(): Flow<EtatSession> = flow {
        // Lecture sur le téléphone : la réponse ne dépend pas du réseau
        if (client.auth.sessionManager.loadSession() == null) {
            emit(EtatSession.ABSENTE)
            return@flow
        }
        emitAll(client.auth.sessionStatus.map { statut ->
            when (statut) {
                is SessionStatus.Authenticated -> EtatSession.OUVERTE
                SessionStatus.LoadingFromStorage -> EtatSession.CHARGEMENT
                SessionStatus.NetworkError -> EtatSession.HORS_LIGNE
                is SessionStatus.NotAuthenticated -> EtatSession.ABSENTE
            }
        })
    }.distinctUntilChanged() // Un simple renouvellement du jeton ne recharge pas la liste

    /**
     * Renouvelle tout de suite une session expirée, sans attendre le prochain essai de la bibliothèque.
     * Un refus du serveur est seulement signalé : c'est l'essai de la bibliothèque qui ferme la session.
     */
    suspend fun renouvelerSession() {
        val expiree = client.auth.sessionManager.loadSession() ?: return
        val nouvelle = client.auth.refreshSession(expiree.refreshToken)
        client.auth.importSession(nouvelle, source = SessionSource.Refresh(expiree))
    }

    /** Lu sur le téléphone : connu aussi hors ligne avec une session expirée. */
    suspend fun utilisateur(): UserInfo? = client.auth.sessionManager.loadSession()?.user

    suspend fun connecter(email: String, motDePasse: String) {
        try {
            client.auth.signInWith(Email) {
                this.email = email
                this.password = motDePasse
            }
        } catch (e: RestException) {
            // Le serveur ne le dit qu'après avoir vérifié le mot de passe : cela ne révèle rien
            if (e.error == "email_not_confirmed") throw EmailNonConfirme(e)
            throw ErreurUtilisateur(
                when {
                    // Email inconnu, mot de passe faux et compte banni : même réponse
                    e.statusCode == 400 -> "Email ou mot de passe incorrect."
                    e.statusCode == 429 -> "Trop de tentatives. Réessayez dans quelques minutes."
                    else -> "Connexion impossible pour le moment. Réessayez plus tard."
                }, e
            )
        }
    }

    /**
     * Si le serveur demande un code, la suite est la même quand l'email a déjà un compte. S'il n'en demande
     * pas, un compte nouveau est connecté aussitôt : la différence vient du serveur. Un email de confirmation qui ne part
     * pas reste signalé, alors qu'il n'est envoyé qu'à un compte nouveau ou non confirmé : sans cela,
     * un citoyen attendrait un compte qui n'a pas été créé.
     */
    suspend fun inscrire(nom: String, email: String, motDePasse: String): SuiteInscription {
        exigerLongueur(motDePasse)
        try {
            val sansSession = client.auth.signUpWith(Email) {
                this.email = email
                this.password = motDePasse
                // Un trigger SQL lit « full_name » pour créer le profil
                this.data = buildJsonObject { put("full_name", nom) }
            }
            return if (sansSession == null) SuiteInscription.SESSION_OUVERTE else SuiteInscription.CODE_A_SAISIR
        } catch (e: RestException) {
            if (e.error == "user_already_exists") return SuiteInscription.SE_CONNECTER
            throw ErreurUtilisateur(
                when (e.error) {
                    "weak_password" -> MOT_DE_PASSE_FAIBLE
                    "validation_failed" -> "Vérifiez l'adresse email."
                    else -> "Inscription impossible pour le moment. Réessayez plus tard."
                }, e
            )
        }
    }

    /**
     * Ne signale que les pannes de réseau. Un refus du serveur est seulement noté dans les logs :
     * une demande répétée trop vite, par exemple, n'est refusée que si le compte existe.
     */
    suspend fun envoyerCode(usage: UsageCode, email: String) {
        try {
            when (usage) {
                UsageCode.INSCRIPTION -> client.auth.resendEmail(usage.type, email)
                UsageCode.MOT_DE_PASSE -> {
                    recuperation.auth.clearSession() // Peut rester d'une demande abandonnée, pour un autre compte
                    recuperation.auth.resetPasswordForEmail(email)
                }
            }
        } catch (e: RestException) {
            journaliser("Envoi du code", e)
        }
    }

    /**
     * Continue si l'écran est recréé (rotation) : le code ne sert qu'une fois. Le résultat se lit
     * dans [suivreCode]. Compte inconnu, banni, code faux ou expiré : même message.
     */
    suspend fun verifierCode(usage: UsageCode, email: String, saisie: String): Unit = withContext(NonCancellable) {
        val code = saisie.filter { it in '0'..'9' } // Un code collé peut contenir des espaces
        if (code.length !in LONGUEURS_CODE) throw ErreurUtilisateur("Entrez le code reçu par email, en entier.")
        try {
            clientDe(usage).auth.verifyEmailOtp(usage.type, email = email, token = code)
        } catch (e: RestException) {
            throw ErreurUtilisateur(
                when (e.statusCode) {
                    429 -> "Trop de tentatives. Réessayez dans quelques minutes."
                    in 400..499 -> "Code incorrect ou expiré. Vérifiez-le ou demandez-en un nouveau."
                    else -> "Vérification impossible pour le moment. Réessayez plus tard."
                }, e
            )
        }
    }

    /** Vrai une fois le code accepté : le citoyen est connecté, ou peut choisir un nouveau mot de passe. */
    fun suivreCode(usage: UsageCode): Flow<Boolean> = suivreOuverture(clientDe(usage))

    /** Vrai quand le citoyen est connecté. */
    fun suivreConnexion(): Flow<Boolean> = suivreOuverture(client)

    private fun suivreOuverture(client: SupabaseClient) =
        client.auth.sessionStatus.map { it is SessionStatus.Authenticated }.distinctUntilChanged()

    private fun clientDe(usage: UsageCode) = when (usage) {
        UsageCode.INSCRIPTION -> client
        UsageCode.MOT_DE_PASSE -> recuperation
    }

    /** Faux sans code accepté, ou si l'app a été fermée depuis : il faut un nouveau code. */
    fun peutChangerMotDePasse(): Boolean = recuperation.auth.currentSessionOrNull() != null

    /** Demande un code accepté juste avant. Connecte ensuite le citoyen, même si l'écran est recréé entre-temps. */
    suspend fun changerMotDePasse(nouveau: String): Unit = withContext(NonCancellable) {
        exigerLongueur(nouveau)
        if (!peutChangerMotDePasse()) throw ErreurUtilisateur(NOUVEAU_CODE)
        try {
            recuperation.auth.updateUser { password = nouveau }
        } catch (e: RestException) {
            if (e.statusCode == 401 || e.statusCode == 403) recuperation.auth.clearSession() // Expirée
            throw ErreurUtilisateur(
                when {
                    e.error == "same_password" -> "Choisissez un mot de passe différent de l'ancien."
                    e.error == "weak_password" -> MOT_DE_PASSE_FAIBLE
                    !peutChangerMotDePasse() -> NOUVEAU_CODE
                    else -> "Modification impossible pour le moment. Réessayez plus tard."
                }, e
            )
        }
        recuperation.auth.currentSessionOrNull()?.let { client.auth.importSession(it) }
        recuperation.auth.clearSession()
    }

    /** Efface toujours la session du téléphone, même si le serveur ne répond pas. */
    suspend fun deconnecter(): Unit = withContext(NonCancellable) {
        // Au démarrage de l'app, la bibliothèque réécrirait la session qu'elle est en train de lire
        withTimeoutOrNull(2_000) { client.auth.awaitInitialization() }
        val fermee = client.auth.sessionManager.loadSession()
        // Sans jeton valide, la bibliothèque efface la session sans prévenir le serveur
        var serveurPrevenu = client.auth.currentSessionOrNull() != null
        try {
            client.auth.signOut()
        } catch (e: Exception) {
            serveurPrevenu = false
            journaliser("Déconnexion", e)
            client.auth.clearSession()
        }
        if (fermee != null) {
            portee.launch { empecherLeRetour(fermee) }
            if (!serveurPrevenu) portee.launch { fermerSurLeServeur(fermee) }
        }
    }

    /**
     * [gardeRenouvellement] arrête la boucle de renouvellement, sauf si elle a déjà reçu la nouvelle session et
     * l'enregistre juste après la déconnexion : dans ce cas, on déconnecte de nouveau.
     */
    private suspend fun empecherLeRetour(fermee: UserSession) {
        client.auth.sessionStatus.first { etat ->
            val source = (etat as? SessionStatus.Authenticated)?.source
            source is SessionSource.Refresh && source.oldSession.refreshToken == fermee.refreshToken
        }
        deconnecter()
    }

    /** Dès que le réseau revient, si l'app est encore ouverte. Un autre compte peut être connecté entre-temps. */
    private suspend fun fermerSurLeServeur(fermee: UserSession) {
        val temporaire = creerClientTemporaire()
        try {
            while (true) {
                try {
                    val renouvelee = temporaire.auth.refreshSession(fermee.refreshToken)
                    temporaire.auth.admin.signOut(renouvelee.accessToken)
                    return
                } catch (e: Exception) {
                    if (e is RestException && e.statusCode < 500) { // Refusée : elle est déjà fermée
                        journaliser("Fermeture de l'ancienne session", e)
                        return
                    }
                    delay(client.auth.config.retryDelay)
                }
            }
        } finally {
            temporaire.close()
        }
    }

    private fun exigerLongueur(motDePasse: String) {
        if (motDePasse.length < LONGUEUR_MIN_MOT_DE_PASSE) {
            throw ErreurUtilisateur(
                "Le mot de passe doit contenir au moins $LONGUEUR_MIN_MOT_DE_PASSE caractères."
            )
        }
        if (motDePasse.toByteArray().size > TAILLE_MAX_MOT_DE_PASSE) {
            throw ErreurUtilisateur("Ce mot de passe est trop long. Choisissez-en un plus court.")
        }
    }

    private companion object {
        const val MOT_DE_PASSE_FAIBLE = "Mot de passe trop facile à deviner. Choisissez-en un autre."
        const val NOUVEAU_CODE = "Votre code n'est plus valable. Demandez-en un nouveau."
    }
}
