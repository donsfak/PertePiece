package com.adam.pertepiece

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * La photo choisie et l'envoi en cours. Un ViewModel survit quand Android recrée l'écran : rien n'est perdu.
 * Si Android ferme l'app, il ne reste que l'id et l'adresse de la photo, relue au retour. Aucune copie de la
 * photo n'est faite sur le téléphone.
 */
class EtatFormulaire(
    application: Application,
    private val memoire: SavedStateHandle
) : AndroidViewModel(application) {

    enum class Occupation { PHOTO, ENVOI }

    /**
     * [photoPerdue] : la photo choisie n'a pas pu être relue. Envoyer sans elle effacerait celle d'un premier essai
     * déjà enregistré : le citoyen doit d'abord en choisir une autre ou y renoncer.
     * [erreur] : à montrer une fois. [reussite] : tout est enregistré, l'écran peut se fermer.
     */
    data class Affichage(
        val photo: ByteArray? = null,
        val photoPerdue: Boolean = false,
        val occupation: Occupation? = null,
        val erreur: String? = null,
        val reussite: String? = null
    )

    /** Un seul id par formulaire, gardé d'un essai à l'autre : un nouvel essai ne crée pas de doublon. */
    val idCreation: String = memoire[ID_CREATION] ?: UUID.randomUUID().toString().also { memoire[ID_CREATION] = it }

    private val _affichage = MutableStateFlow(Affichage())
    val affichage: StateFlow<Affichage> = _affichage.asStateFlow()

    /** Remplacé dans les tests, qui n'appellent jamais la vraie base. */
    internal var enregistrer: suspend (Declaration, ByteArray?, Boolean) -> Boolean = ::enregistrerSurSupabase

    private var preparation: Job? = null

    init {
        // Android a fermé puis rouvert l'app : l'accès à la photo n'est pas garanti
        memoire.get<Uri>(PHOTO)?.let { adresse ->
            preparer(adresse) { _affichage.value = Affichage(photoPerdue = true) }
        }
    }

    /** Prépare la photo tout de suite : une photo refusée est signalée avant l'envoi, et la précédente reste. */
    fun choisirPhoto(adresse: Uri) {
        if (_affichage.value.occupation == Occupation.ENVOI) return
        // Au retour de la galerie, la photo précédente est peut-être encore en cours de relecture
        preparation?.cancel()
        val precedente = memoire.get<Uri>(PHOTO)
        memoire[PHOTO] = adresse
        preparer(adresse) { erreur ->
            memoire[PHOTO] = precedente
            _affichage.update {
                it.copy(
                    photoPerdue = it.photo == null && precedente != null,
                    occupation = null,
                    erreur = messagePour(erreur, "Cette photo est illisible. Choisissez-en une autre.")
                )
            }
        }
    }

    private fun preparer(adresse: Uri, siEchec: (Exception) -> Unit) {
        _affichage.update { it.copy(occupation = Occupation.PHOTO) }
        preparation = viewModelScope.launch {
            try {
                _affichage.value = Affichage(preparerPhoto(getApplication(), adresse))
            } catch (e: CancellationException) {
                throw e // Écran quitté, ou autre photo choisie
            } catch (e: Exception) {
                journaliser("Préparation d'une photo", e)
                siEchec(e)
            }
        }
    }

    /** Oublie la photo choisie. Celle d'une déclaration déjà enregistrée ne change pas. */
    fun retirerPhoto() {
        if (_affichage.value.occupation != null) return
        memoire.remove<Uri>(PHOTO)
        _affichage.value = Affichage()
    }

    /** Un second appui pendant l'envoi n'envoie rien. */
    fun envoyer(declaration: Declaration, creation: Boolean) {
        val photo = _affichage.value.photo
        if (_affichage.value.occupation != null || _affichage.value.photoPerdue) return
        _affichage.value = Affichage(photo, occupation = Occupation.ENVOI)
        viewModelScope.launch {
            try {
                val ancienneEffacee = enregistrer(declaration, photo, creation)
                val message = when {
                    !ancienneEffacee -> "Déclaration mise à jour, mais l'ancienne photo n'a pas pu être effacée."
                    !creation -> "Déclaration mise à jour !"
                    else -> "Déclaration enregistrée !"
                }
                _affichage.update { it.copy(reussite = message) } // Toujours occupé : l'écran va se fermer
            } catch (e: CancellationException) {
                throw e // Écran quitté : rien à afficher
            } catch (e: Exception) {
                journaliser("Enregistrement d'une déclaration", e)
                _affichage.value = Affichage(photo, erreur = messagePour(e, ENREGISTREMENT_IMPOSSIBLE))
            }
        }
    }

    fun erreurMontree() = _affichage.update { it.copy(erreur = null) }

    private suspend fun enregistrerSurSupabase(declaration: Declaration, photo: ByteArray?, creation: Boolean): Boolean {
        val citoyen = SupabaseClient.client.auth.currentUserOrNull() ?: throw ErreurUtilisateur(
            if (SupabaseClient.comptes.utilisateur() == null) "Votre session a expiré. Reconnectez-vous."
            else ENREGISTREMENT_IMPOSSIBLE // Session expirée pas encore renouvelée, faute de réseau
        )
        val complete = declaration.copy(userId = citoyen.id)
        return if (creation) SupabaseClient.declarations.creer(complete, photo)
        else SupabaseClient.declarations.modifier(complete, photo)
    }

    private companion object {
        const val ID_CREATION = "id_creation"
        const val PHOTO = "photo"
        const val ENREGISTREMENT_IMPOSSIBLE = "Enregistrement impossible. Vérifiez votre connexion puis réessayez."
    }
}
