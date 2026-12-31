package com.adam.pertepiece

import io.github.jan.supabase.gotrue.user.UserInfo
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class Profile(
    val id: String, // L'ID unique qui vient de l'Authentification
    @SerialName("full_name") val fullName: String, // Le nom tapé dans le formulaire
    val role: String = "CITOYEN" // Par défaut
)

/** Le nom donné à l'inscription, ou `null` : à l'appelant de choisir quoi montrer sans lui. */
val UserInfo.nomComplet: String?
    get() = (userMetadata?.get("full_name") as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

/** Première lettre du premier et du dernier mot : « Awa Marie Fictive » donne « AF ». */
fun initiales(nom: String): String {
    val lettres = nom.split(' ').mapNotNull { mot -> mot.firstOrNull { it.isLetterOrDigit() } }
    return listOfNotNull(lettres.firstOrNull(), lettres.drop(1).lastOrNull()).joinToString("").uppercase()
}
