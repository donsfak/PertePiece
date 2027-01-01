package com.adam.pertepiece

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * La déclaration affichée et l'action en cours. [memoire] part de celle reçue à l'ouverture, puis garde la dernière
 * connue : si Android ferme l'app, l'intent du retour contient encore l'ancienne.
 */
class EtatDossier(private val memoire: SavedStateHandle) : ViewModel() {

    /**
     * [photoRemplacee] : une nouvelle photo est enregistrée, mais son chemin n'a pas encore pu être relu. Celui de
     * [declaration] est l'ancien. [message] : à montrer une fois. [supprimee] : l'écran peut se fermer.
     */
    data class Affichage(
        val declaration: Declaration,
        val photoRemplacee: Boolean = false,
        val relecture: Boolean = false,
        val action: ActionDossier? = null,
        val message: String? = null,
        val supprimee: Boolean = false
    )

    private val _affichage = MutableStateFlow(
        Affichage(
            Json.decodeFromString(memoire[DECLARATION] ?: "{}"),
            photoRemplacee = memoire[PHOTO_REMPLACEE] ?: false
        )
    )
    val affichage: StateFlow<Affichage> = _affichage.asStateFlow()

    private val id: String get() = _affichage.value.declaration.id.orEmpty()

    // Remplacés dans les tests, qui n'appellent jamais la vraie base
    internal var lire: suspend (String) -> Declaration? = ::lireSurSupabase
    internal var marquer: suspend (String) -> Unit = { SupabaseClient.declarations.marquerRetrouvee(it) }
    internal var verifierSession: suspend (String) -> Unit = { SupabaseClient.citoyenConnecte(it) }
    internal var effacer: suspend (String) -> Unit = { SupabaseClient.declarations.supprimer(it) }

    private var relecture: Job? = null

    private fun retenir(declaration: Declaration, photoRemplacee: Boolean = false) {
        memoire[DECLARATION] = Json.encodeToString(declaration)
        memoire[PHOTO_REMPLACEE] = photoRemplacee
        _affichage.update { it.copy(declaration = declaration, photoRemplacee = photoRemplacee) }
    }

    /**
     * Au retour du formulaire. [enregistree] : ce qui vient d'être enregistré, ou `null` s'il a été quitté.
     * La ligne est relue dans les deux cas : elle seule donne le chemin d'une nouvelle photo, et un agent a pu
     * la prendre en traitement entre-temps.
     */
    fun revenirDuFormulaire(enregistree: Declaration?, photoChangee: Boolean) {
        relecture?.cancel()
        _affichage.update { it.copy(relecture = true) }
        if (enregistree != null) {
            val avant = _affichage.value
            retenir(
                avant.declaration.copy(
                    documentTypeId = enregistree.documentTypeId,
                    incidentDate = enregistree.incidentDate,
                    incidentLocation = enregistree.incidentLocation,
                    description = enregistree.description
                ),
                photoRemplacee = photoChangee || avant.photoRemplacee
            )
        }
        relecture = viewModelScope.launch {
            relire()?.let { retenir(it) }
            _affichage.update { it.copy(relecture = false) }
        }
    }

    /** Tant que le chemin d'une nouvelle photo n'est pas connu, le dossier ne peut pas la montrer : le redemande. */
    fun relirePhoto() {
        if (_affichage.value.run { photoRemplacee && !relecture && action == null && !supprimee }) revenirDuFormulaire(null, photoChangee = false)
    }

    fun marquerRetrouvee() = agir(ActionDossier.RETROUVER) {
        val avant = _affichage.value.declaration
        val reussite = "C'est noté, vous l'avez ${avant.piece.accorder("retrouvé")}."
        try {
            marquer(id)
            retenir(avant.copy(status = StatutDeclaration.RETROUVE.name), _affichage.value.photoRemplacee)
            reussite
        } catch (e: CancellationException) {
            throw e // Écran quitté : rien à afficher
        } catch (e: Exception) {
            journaliser("Déclaration marquée comme retrouvée", e)
            val lue = relire()?.also { retenir(it) }
            when (lue?.statut) {
                StatutDeclaration.RETROUVE -> reussite // Seule la réponse était perdue
                null -> "Mise à jour non confirmée. Vérifiez votre connexion puis réessayez."
                else -> "Mise à jour impossible. Vérifiez votre connexion puis réessayez."
            }
        }
    }

    fun supprimer() = agir(ActionDossier.SUPPRIMER) {
        try {
            // Sans session, le dépôt ne trouve aucune ligne et croit la déclaration effacée. Elle peut aussi se fermer en
            // cours de route, si l'app passe en arrière-plan
            verifierSession(SUPPRESSION_IMPOSSIBLE)
            effacer(id)
            verifierSession(SUPPRESSION_NON_CONFIRMEE)
            _affichage.update { it.copy(supprimee = true) }
            "Déclaration supprimée avec succès"
        } catch (e: CancellationException) {
            throw e // Écran quitté : rien à afficher
        } catch (e: Exception) {
            journaliser("Suppression d'une déclaration", e)
            val lue = relire()?.also { retenir(it) }
            messagePour(
                e,
                if (lue == null) SUPPRESSION_NON_CONFIRMEE else SUPPRESSION_IMPOSSIBLE
            )
        }
    }

    fun messageMontre() = _affichage.update { it.copy(message = null) }

    /** Une seule action à la fois : un second appui n'envoie rien. [faire] renvoie le message à montrer. */
    private fun agir(action: ActionDossier, faire: suspend () -> String) {
        if (_affichage.value.run { this.action != null || supprimee }) return
        relecture?.cancel() // Partie avant l'action, elle pourrait ramener l'ancien statut après elle
        _affichage.update { it.copy(action = action, relecture = false) }
        viewModelScope.launch {
            val message = faire()
            _affichage.update { it.copy(action = null, message = message) }
            relirePhoto() // L'action a pu arrêter cette relecture
        }
    }

    /**
     * La déclaration telle que la base la montre, ou `null` si on n'en sait rien. Une réponse vide ne prouve pas une
     * suppression : sans session valide, la base ne montre aucune ligne.
     */
    private suspend fun relire(): Declaration? = try {
        lire(id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        journaliser("Relecture d'une déclaration", e)
        null
    }

    private suspend fun lireSurSupabase(id: String): Declaration? {
        // Au retour dans l'app, la session est encore en cours de lecture : la base ne montrerait aucune ligne
        withTimeoutOrNull(5_000) { SupabaseClient.client.auth.awaitInitialization() }
        return SupabaseClient.client.from("declarations")
            .select { filter { eq("id", id) } }
            .decodeList<Declaration>().firstOrNull()
    }

    companion object {
        /** Aussi la clé de l'intent : c'est lui qui remplit la mémoire à la première ouverture. */
        const val DECLARATION = "DECLARATION_JSON"
        private const val PHOTO_REMPLACEE = "photo_remplacee"
        private const val SUPPRESSION_NON_CONFIRMEE = "Suppression non confirmée. Vérifiez votre connexion puis réessayez."
        private const val SUPPRESSION_IMPOSSIBLE = "Suppression impossible. Vérifiez votre connexion puis réessayez."
    }
}
