package com.adam.pertepiece

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

// La base écrit 2026-01-05, l'app affiche et saisit 05/01/2026.
// STRICT refuse une date impossible comme 31/02/2026, au lieu de la déplacer.
private val FORMAT_AFFICHE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

fun dateAffichee(date: LocalDate): String = date.format(FORMAT_AFFICHE)

/** Une date illisible est montrée telle quelle plutôt que masquée. */
fun dateAffichee(dateBase: String?): String {
    if (dateBase.isNullOrBlank()) return ""
    return try {
        dateAffichee(LocalDate.parse(dateBase))
    } catch (_: DateTimeParseException) {
        dateBase
    }
}

/** Renvoie null si la date affichée est vide, mal écrite ou impossible. */
fun lireDateAffichee(dateAffichee: String): LocalDate? = try {
    LocalDate.parse(dateAffichee, FORMAT_AFFICHE)
} catch (_: DateTimeParseException) {
    null
}

fun datePourBase(dateAffichee: String): String? = lireDateAffichee(dateAffichee)?.toString()
