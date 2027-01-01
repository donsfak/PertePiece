package com.adam.pertepiece

import android.os.SystemClock
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth // <-- C'est ici que ça change !
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.gotrue.minimalSettings
import io.github.jan.supabase.gotrue.user.UserInfo
import io.github.jan.supabase.logging.LogLevel
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage

object SupabaseClient {

    private const val SUPABASE_URL = "https://nvwigxaexrxwolezvmsl.supabase.co"
    private const val SUPABASE_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Im52d2lneGFleHJ4d29sZXp2bXNsIiwicm9sZSI6ImFub24iLCJpYXQiOjE3NjU3NDY0MzIsImV4cCI6MjA4MTMyMjQzMn0.0H2fW2CN9C-AxWSMNmZy87BKv7WvSuDk2yfM5M61WC4"

    @OptIn(SupabaseInternal::class) // Seul moyen de surveiller les renouvellements de session
    val client: io.github.jan.supabase.SupabaseClient = createSupabaseClient(
        supabaseUrl = SUPABASE_URL,
        supabaseKey = SUPABASE_KEY
    ) {
        // Les erreurs que la bibliothèque note elle-même contiennent l'URL et les en-têtes de la requête
        defaultLogLevel = LogLevel.NONE
        install(Postgrest)
        install(Auth)
        install(Storage)
        httpConfig { install(gardeRenouvellement { client.auth.sessionManager }) }
    }

    /** Ni enregistrement, ni renouvellement : sa session ne touche jamais celle du citoyen. */
    private fun creerClientTemporaire() = createSupabaseClient(SUPABASE_URL, SUPABASE_KEY) {
        defaultLogLevel = LogLevel.NONE
        install(Auth) { minimalSettings() }
    }

    val declarations = DepotDeclarations(client, PhotosDeclarations(client, SystemClock::elapsedRealtime))

    val comptes = Comptes(client, ::creerClientTemporaire)

    /**
     * À vérifier avant d'écrire : sans session, la base répond « aucune ligne » au lieu d'une erreur.
     * [pasRenouvelee] : le message si la session a expiré mais n'a pas encore pu être renouvelée, faute de réseau.
     */
    suspend fun citoyenConnecte(pasRenouvelee: String): UserInfo = client.auth.currentUserOrNull()
        ?: throw ErreurUtilisateur(
            if (comptes.utilisateur() == null) "Votre session a expiré. Reconnectez-vous." else pasRenouvelee
        )
}