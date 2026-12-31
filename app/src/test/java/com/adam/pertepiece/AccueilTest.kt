package com.adam.pertepiece

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Les listes vont de la plus récente à la plus ancienne, comme la requête de l'accueil. */
class AccueilTest {

    private fun declaration(type: Long, statut: String, lieu: String? = "Cocody", date: String = "2026-12-20") =
        Declaration(documentTypeId = type, status = statut, incidentLocation = lieu, incidentDate = date)

    private fun titre(vararg declarations: Declaration) = titreAccueil(lignesAccueil(declarations.toList()))

    // --- Titre ---

    @Test
    fun `chaque statut donne son titre et sa piece`() {
        assertEquals(TitreAccueil(TypePiece.PASSEPORT, "Votre déclaration est à refaire."), titre(declaration(2, "REJETEE")))
        assertEquals(
            TitreAccueil(TypePiece.CARTE_IDENTITE, "Votre déclaration est en cours d'examen."),
            titre(declaration(1, "EN_TRAITEMENT"))
        )
        assertEquals(TitreAccueil(TypePiece.PERMIS, "Votre déclaration est bien reçue."), titre(declaration(3, "EN_ATTENTE")))
        listOf("VALIDEE", "RETROUVE").forEach {
            assertEquals(it, TitreAccueil(null, "Tout est à jour."), titre(declaration(4, it)))
        }
    }

    @Test
    fun `une rejetee passe avant une en traitement, puis une en attente, meme plus anciennes`() {
        val attente = declaration(1, "EN_ATTENTE")
        val traitement = declaration(2, "EN_TRAITEMENT")
        val rejetee = declaration(3, "REJETEE")
        val validee = declaration(4, "VALIDEE")

        assertEquals(TypePiece.PERMIS, titre(validee, attente, traitement, rejetee).piece)
        assertEquals(TypePiece.PASSEPORT, titre(validee, attente, traitement).piece)
        assertEquals(TypePiece.CARTE_IDENTITE, titre(validee, attente).piece)
    }

    @Test
    fun `a situation egale, la plus recente gagne`() {
        assertEquals(TypePiece.PASSEPORT, titre(declaration(2, "REJETEE"), declaration(1, "REJETEE")).piece)
        assertEquals(TypePiece.PERMIS, titre(declaration(3, "EN_ATTENTE"), declaration(2, "EN_ATTENTE")).piece)
    }

    @Test
    fun `une rejetee ne compte plus des qu'une plus recente existe pour la meme piece`() {
        val rejetee = declaration(2, "REJETEE")

        assertEquals("Votre déclaration est bien reçue.", titre(declaration(2, "EN_ATTENTE"), rejetee).titre)
        assertEquals("Votre déclaration est en cours d'examen.", titre(declaration(2, "EN_TRAITEMENT"), rejetee).titre)
        assertEquals("Tout est à jour.", titre(declaration(2, "VALIDEE"), rejetee).titre)
        assertEquals("Tout est à jour.", titre(declaration(2, "RETROUVE"), rejetee).titre)
    }

    @Test
    fun `une rejetee compte encore si la plus recente est une autre piece, ou est rejetee aussi`() {
        val rejetee = declaration(2, "REJETEE")

        assertEquals(TitreAccueil(TypePiece.PASSEPORT, "Votre déclaration est à refaire."), titre(declaration(1, "EN_ATTENTE"), rejetee))
        assertEquals("Votre déclaration est à refaire.", titre(rejetee, rejetee).titre)
        // Une déclaration plus ancienne ne remplace rien
        assertEquals("Votre déclaration est à refaire.", titre(rejetee, declaration(2, "VALIDEE")).titre)
    }

    @Test
    fun `chaque piece a son nom, sa vignette et son dessin`() {
        val attendues = mapOf(
            1L to listOf("Carte d'identité", R.drawable.vignette_carte, R.drawable.dessin_carte_accueil),
            2L to listOf("Passeport", R.drawable.vignette_passeport, R.drawable.dessin_passeport),
            3L to listOf("Permis de conduire", R.drawable.vignette_permis, R.drawable.dessin_permis),
            4L to listOf("Extrait de naissance", R.drawable.vignette_extrait, R.drawable.dessin_extrait),
            5L to listOf("Autre pièce", R.drawable.vignette_autre, null)
        )

        assertEquals(attendues, attendues.mapValues { (id, _) -> TypePiece.depuis(id).run { listOf(nom, vignette, dessin) } })
    }

    @Test
    fun `« Autre » et un type inconnu se nomment « Autre piece », avec les pieces ensemble`() {
        listOf(5L, 99L).forEach { type ->
            val piece = titre(declaration(type, "EN_ATTENTE")).piece!!
            assertEquals("Autre pièce", piece.nom)
            assertNull(piece.dessin)
        }
        // Un seul type pour toutes les autres pièces : la plus récente remplace le rejet
        assertEquals("Tout est à jour.", titre(declaration(5, "VALIDEE"), declaration(5, "REJETEE")).titre)
    }

    @Test
    fun `sans declaration, le titre le dit`() {
        assertEquals(TitreAccueil(null, "Vous n'avez aucune déclaration."), titre())
    }

    // --- Lignes ---

    @Test
    fun `un rejet remplace n'est plus « a refaire » dans la liste`() {
        val lignes = lignesAccueil(listOf(declaration(2, "REJETEE"), declaration(2, "REJETEE"), declaration(1, "REJETEE")))

        assertEquals(listOf("Rejetée, à refaire", "Rejetée", "Rejetée, à refaire"), lignes.map { it.phraseStatut })
    }

    @Test
    fun `la ligne donne la date, puis le lieu`() {
        fun texte(lieu: String?, date: String) = LigneAccueil(declaration(1, "EN_ATTENTE", lieu, date), false).dateEtLieu

        assertEquals("20/12/2026 · Cocody", texte("Cocody", "2026-12-20"))
        assertEquals("20/12/2026 · Lieu non précisé", texte(null, "2026-12-20"))
        assertEquals("Cocody", texte("Cocody", ""))
    }

    // --- Recherche ---

    private val liste = listOf(declaration(1, "EN_ATTENTE", "Cocody"), declaration(2, "EN_TRAITEMENT", "Plateau"))

    private fun EtatAccueil.lieux() = visibles.map { it.lieu }

    @Test
    fun `la recherche reste active quand la liste est relue`() {
        val accueil = EtatAccueil()
        accueil.charger(liste)
        accueil.recherche = "plateau"
        assertEquals(listOf("Plateau"), accueil.lieux())

        accueil.charger(listOf(declaration(3, "EN_ATTENTE", "Yopougon"), declaration(3, "VALIDEE", "Plateau")) + liste)

        assertEquals(listOf("Plateau", "Plateau"), accueil.lieux())
    }

    @Test
    fun `une recherche deja saisie s'applique au premier chargement`() {
        val accueil = EtatAccueil()
        accueil.recherche = "cocody" // Champ restauré par Android après une rotation

        accueil.charger(liste)

        assertEquals(listOf("Cocody"), accueil.lieux())
    }

    @Test
    fun `la recherche porte sur le nom affiche et le lieu, sans tenir compte des majuscules`() {
        val accueil = EtatAccueil()
        accueil.charger(liste)

        mapOf(
            "carte d'identité" to listOf("Cocody"), " PASSEPORT " to listOf("Plateau"), "coco" to listOf("Cocody"),
            "Abobo" to emptyList(), "" to listOf("Cocody", "Plateau"), "  " to listOf("Cocody", "Plateau")
        ).forEach { (texte, attendus) ->
            accueil.recherche = texte
            assertEquals("« $texte »", attendus, accueil.lieux())
        }
    }

    @Test
    fun `la recherche ignore les accents, dans les deux sens`() {
        val accueil = EtatAccueil()
        accueil.charger(
            listOf(
                declaration(1, "EN_ATTENTE", "Cocody"), declaration(2, "EN_ATTENTE", "Angré"),
                declaration(3, "EN_ATTENTE", "angre"), declaration(5, "EN_ATTENTE", "Bouaké")
            )
        )

        mapOf(
            "identite" to listOf("Cocody"), "IDENTITÉ" to listOf("Cocody"), "piece" to listOf("Bouaké"),
            "Angré" to listOf("Angré", "angre"), "angre" to listOf("Angré", "angre"),
            "Angre\u0301" to listOf("Angré", "angre"), // Accent saisi à part, comme le font certains claviers
            "Bouake" to listOf("Bouaké"), "Angrz" to emptyList()
        ).forEach { (texte, attendus) ->
            accueil.recherche = texte
            assertEquals("« $texte »", attendus, accueil.lieux())
        }
    }

    @Test
    fun `chercher ne change ni le titre, ni les rejets a refaire`() {
        val accueil = EtatAccueil()
        accueil.charger(listOf(declaration(2, "EN_ATTENTE", "Cocody"), declaration(2, "REJETEE", "Plateau")))

        accueil.recherche = "Plateau"

        // La déclaration qui remplace le rejet est masquée, mais elle existe toujours
        assertEquals(listOf("Rejetée"), accueil.visibles.map { it.phraseStatut })
        assertEquals("Votre déclaration est bien reçue.", accueil.titre?.titre)
    }

    @Test
    fun `avant la premiere lecture, aucun titre`() {
        val accueil = EtatAccueil()
        assertNull(accueil.titre)

        accueil.charger(emptyList())
        assertEquals("Vous n'avez aucune déclaration.", accueil.titre?.titre)
    }
}
