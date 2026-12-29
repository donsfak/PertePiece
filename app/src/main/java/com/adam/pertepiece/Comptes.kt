package com.adam.pertepiece

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.gotrue.SessionSource
import io.github.jan.supabase.gotrue.SessionStatus
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.gotrue.providers.builtin.Email
import io.github.jan.supabase.gotrue.user.UserSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Exigée à la création et au changement, jamais à la connexion : d'anciens comptes ont moins. */
const val LONGUEUR_MIN_MOT_DE_PASSE = 8

/** Limite du serveur, en octets : une lettre accentuée en compte deux. */
private const val TAILLE_MAX_MOT_DE_PASSE = 72

/**
 * Les opérations sur le compte du citoyen. Quand la réponse du serveur dépend de l'existence
 * d'un compte, l'app ne le montre pas. Une exception est notée dans [inscrire].
 */
class Comptes(private val client: SupabaseClient) {

    /** Survit aux écrans : la session peut revenir après la fermeture du profil. */
    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    suspend fun connecter(email: String, motDePasse: String) {
        try {
            client.auth.signInWith(Email) {
                this.email = email
                this.password = motDePasse
            }
        } catch (e: RestException) {
            throw ErreurUtilisateur(
                when {
                    // Le serveur ne le dit qu'après avoir vérifié le mot de passe : cela ne révèle rien
                    e.error == "email_not_confirmed" -> "Votre adresse email n'est pas encore confirmée."
                    // Email inconnu, mot de passe faux et compte banni : même réponse
                    e.statusCode == 400 -> "Email ou mot de passe incorrect."
                    e.statusCode == 429 -> "Trop de tentatives. Réessayez dans quelques minutes."
                    else -> "Connexion impossible pour le moment. Réessayez plus tard."
                }, e
            )
        }
    }

    /**
     * Se termine normalement aussi quand l'email a déjà un compte. Un email de confirmation qui ne part
     * pas reste signalé, alors qu'il n'est envoyé qu'à un compte nouveau ou non confirmé : sans cela,
     * un citoyen attendrait un compte qui n'a pas été créé.
     */
    suspend fun inscrire(nom: String, email: String, motDePasse: String) {
        exigerLongueur(motDePasse)
        try {
            client.auth.signUpWith(Email) {
                this.email = email
                this.password = motDePasse
                // Un trigger SQL lit « full_name » pour créer le profil
                this.data = buildJsonObject { put("full_name", nom) }
            }
        } catch (e: RestException) {
            if (e.error == "user_already_exists") return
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
    suspend fun demanderReinitialisation(email: String) {
        try {
            client.auth.resetPasswordForEmail(email, redirectUrl = "pertepiece://login-callback")
        } catch (e: RestException) {
            journaliser("Demande de réinitialisation", e)
        }
    }

    suspend fun changerMotDePasse(nouveau: String) {
        exigerLongueur(nouveau)
        try {
            client.auth.updateUser { password = nouveau }
        } catch (e: RestException) {
            throw ErreurUtilisateur(
                when (e.error) {
                    "same_password" -> "Choisissez un mot de passe différent de l'ancien."
                    "weak_password" -> MOT_DE_PASSE_FAIBLE
                    else -> "Modification impossible pour le moment. Réessayez plus tard."
                }, e
            )
        }
    }

    /** Efface toujours la session du téléphone, même si le serveur ne répond pas. */
    suspend fun deconnecter(): Unit = withContext(NonCancellable) {
        val fermee = client.auth.sessionManager.loadSession()
        try {
            client.auth.signOut()
        } catch (e: Exception) {
            journaliser("Déconnexion", e)
            client.auth.clearSession()
        }
        if (fermee != null) portee.launch { empecherLeRetour(fermee) }
    }

    /**
     * Hors ligne, la bibliothèque réessaie en boucle de renouveler une session expirée. Effacer la session
     * n'arrête pas cette boucle : au retour du réseau, elle reconnecterait le citoyen.
     */
    private suspend fun empecherLeRetour(fermee: UserSession) {
        client.auth.sessionStatus.first { etat ->
            val source = (etat as? SessionStatus.Authenticated)?.source
            source is SessionSource.Refresh && source.oldSession.refreshToken == fermee.refreshToken
        }
        deconnecter()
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
    }
}
