package com.adam.pertepiece

import android.util.Log
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import java.io.IOException

/** Erreur dont le message, en français, peut être affiché tel quel dans un Toast (coupé après deux lignes). */
open class ErreurUtilisateur(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Le message à afficher : celui de l'erreur s'il est prévu pour l'utilisateur, sinon [parDefaut]. */
fun messagePour(erreur: Exception, parDefaut: String): String =
    (erreur as? ErreurUtilisateur)?.message ?: parDefaut

/** Vrai si le serveur n'a pas pu être joint, faux s'il a répondu par une erreur. */
fun estPanneReseau(erreur: Exception): Boolean =
    erreur is HttpRequestException || erreur is HttpRequestTimeoutException || erreur is IOException

/**
 * Note une erreur dans les logs sans son message : celui de [RestException] contient
 * les en-têtes de la requête, donc le jeton de session.
 */
fun journaliser(action: String, erreur: Exception) {
    val origine = erreur.cause ?: erreur
    val code = (origine as? RestException)?.let { " (HTTP ${it.statusCode})" } ?: ""
    Log.e("PertePiece", "$action : ${origine.javaClass.simpleName}$code")
}
