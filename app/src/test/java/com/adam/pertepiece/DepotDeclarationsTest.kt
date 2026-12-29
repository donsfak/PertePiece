package com.adam.pertepiece

import com.adam.pertepiece.FauxSupabase.Panne
import io.github.jan.supabase.exceptions.RestException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DepotDeclarationsTest {

    private val serveur = FauxSupabase()
    private val depot = DepotDeclarations(serveur.client, PhotosDeclarations(serveur.client) { 0 })

    private val awa = "11111111-1111-4111-8111-111111111111"
    private val ancienne = "$awa/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa.jpg"
    private val photo = byteArrayOf(1, 2, 3)
    private val nouvelleDeclaration = Declaration(
        userId = awa, documentTypeId = 1, incidentDate = "2026-01-05", incidentLocation = "Cocody"
    )
    private val existante = nouvelleDeclaration.copy(id = "d1")

    private fun declarationAvecAnciennePhoto() {
        serveur.photos[ancienne] = byteArrayOf(9)
        serveur.declaration = "d1" to ancienne
    }

    private inline fun <reified T : Exception> erreurDe(crossinline action: suspend () -> Unit): T {
        try {
            runBlocking { action() }
        } catch (e: Exception) {
            assertTrue("Erreur inattendue : $e", e is T)
            return e as T
        }
        fail("Une erreur était attendue")
        throw IllegalStateException()
    }

    // --- Enregistrement ---

    @Test
    fun `la photo est rangee dans le dossier du citoyen et la declaration garde son chemin`() = runBlocking {
        assertTrue(depot.enregistrer(nouvelleDeclaration, photo))

        val (chemin, contenu) = serveur.photos.entries.single()
        assertTrue(chemin, Regex("$awa/[0-9a-f-]{36}\\.jpg").matches(chemin))
        assertArrayEquals(photo, contenu)
        assertEquals(listOf<String?>("image/jpeg"), serveur.typesEnvoyes)
        assertEquals(chemin, serveur.declaration?.second)
    }

    @Test
    fun `une declaration sans photo n'envoie rien au stockage`() = runBlocking {
        assertTrue(depot.enregistrer(nouvelleDeclaration, null))

        assertNotNull(serveur.declaration)
        assertTrue(serveur.typesEnvoyes.isEmpty())
    }

    @Test
    fun `si la base refuse la declaration, la photo envoyee est effacee`() {
        serveur.panneEcriture = Panne.REFUS

        erreurDe<RestException> { depot.enregistrer(nouvelleDeclaration, photo) }

        assertEquals(1, serveur.typesEnvoyes.size)
        assertTrue(serveur.photos.isEmpty())
    }

    @Test
    fun `si la connexion coupe avant l'enregistrement, la photo envoyee est effacee`() {
        serveur.panneEcriture = Panne.COUPURE

        erreurDe<Exception> { depot.enregistrer(nouvelleDeclaration, photo) }

        assertEquals(1, serveur.typesEnvoyes.size)
        assertTrue(serveur.photos.isEmpty())
    }

    @Test
    fun `si seule la reponse de la base est perdue, la photo enregistree est gardee`() = runBlocking {
        serveur.panneEcriture = Panne.REPONSE_PERDUE

        assertTrue(depot.enregistrer(nouvelleDeclaration, photo))

        assertEquals(serveur.photos.keys.single(), serveur.declaration?.second)
    }

    @Test
    fun `apres une erreur 504, la photo d'une declaration enregistree est gardee`() = runBlocking {
        serveur.panneEcriture = Panne.ERREUR_504

        assertTrue(depot.enregistrer(nouvelleDeclaration, photo))

        assertEquals(serveur.photos.keys.single(), serveur.declaration?.second)
    }

    /** Lance [action], l'annule au moment où elle écrit en base, puis laisse le serveur répondre. */
    private fun quitterPendantLEcriture(action: suspend () -> Unit) = runBlocking {
        val ecritureCommencee = CompletableDeferred<Unit>()
        val reponse = CompletableDeferred<Unit>()
        serveur.avantEcriture = {
            ecritureCommencee.complete(Unit)
            reponse.await()
        }
        val operation = launch(Dispatchers.Default) { action() }
        withTimeout(5_000) { ecritureCommencee.await() }
        operation.cancel()
        reponse.complete(Unit)
        operation.join()
    }

    @Test
    fun `quitter l'ecran pendant l'enregistrement ne separe pas la photo de sa declaration`() {
        quitterPendantLEcriture { depot.enregistrer(nouvelleDeclaration, photo) }

        assertNotNull(serveur.declaration)
        assertEquals(serveur.photos.keys.single(), serveur.declaration?.second)
    }

    @Test
    fun `quitter l'ecran pendant un remplacement efface quand meme l'ancienne photo`() {
        declarationAvecAnciennePhoto()

        quitterPendantLEcriture { depot.enregistrer(existante, photo) }

        assertEquals(serveur.photos.keys.single(), serveur.declaration?.second)
        assertFalse(ancienne in serveur.photos)
    }

    @Test
    fun `quitter l'ecran pendant une suppression la termine`() {
        declarationAvecAnciennePhoto()

        quitterPendantLEcriture { depot.supprimer("d1") }

        assertTrue(serveur.photos.isEmpty())
        assertNull(serveur.declaration)
    }

    @Test
    fun `si la reponse a l'envoi de la photo est perdue, la photo est effacee`() {
        serveur.panneEnvoi = Panne.REPONSE_PERDUE

        erreurDe<Exception> { depot.enregistrer(nouvelleDeclaration, photo) }

        assertTrue(serveur.photos.isEmpty())
        assertNull(serveur.declaration)
    }

    @Test
    fun `si la connexion reste coupee, le message demande de verifier la liste`() {
        serveur.panneEcriture = Panne.COUPURE
        serveur.coupureLecture = true

        val erreur = erreurDe<ErreurUtilisateur> { depot.enregistrer(nouvelleDeclaration, photo) }

        assertTrue(erreur.message!!.contains("Vérifiez votre liste"))
    }

    @Test
    fun `si la photo envoyee ne peut pas etre effacee, le message le dit`() {
        serveur.panneEcriture = Panne.REFUS
        serveur.effacementIgnore = true

        val erreur = erreurDe<ErreurUtilisateur> { depot.enregistrer(nouvelleDeclaration, photo) }

        assertTrue(erreur.message!!.contains("n'a pas pu être effacée"))
    }

    // --- Remplacement ---

    @Test
    fun `remplacer une photo efface l'ancienne`() = runBlocking {
        declarationAvecAnciennePhoto()

        assertTrue(depot.enregistrer(existante, photo))

        assertEquals(serveur.photos.keys.single(), serveur.declaration?.second)
        assertFalse(ancienne in serveur.photos)
    }

    @Test
    fun `modifier sans nouvelle photo garde l'ancienne`() = runBlocking {
        declarationAvecAnciennePhoto()

        assertTrue(depot.enregistrer(existante, null))

        assertEquals(setOf(ancienne), serveur.photos.keys)
        assertEquals(ancienne, serveur.declaration?.second)
    }

    @Test
    fun `si la modification est refusee, l'ancienne photo reste et la nouvelle est effacee`() {
        declarationAvecAnciennePhoto()
        serveur.panneEcriture = Panne.REFUS

        val erreur = erreurDe<ErreurUtilisateur> { depot.enregistrer(existante, photo) }

        assertEquals("Cette déclaration ne peut plus être modifiée.", erreur.message)

        assertEquals(setOf(ancienne), serveur.photos.keys)
        assertEquals(ancienne, serveur.declaration?.second)
    }

    @Test
    fun `si l'ancienne photo ne peut pas etre effacee, l'enregistrement reussit et le signale`() = runBlocking {
        declarationAvecAnciennePhoto()
        serveur.effacementIgnore = true

        assertFalse(depot.enregistrer(existante, photo))

        assertTrue(serveur.declaration?.second != ancienne)
    }

    @Test
    fun `modifier une declaration supprimee entre-temps n'abandonne pas la photo`() {
        val erreur = erreurDe<ErreurUtilisateur> { depot.enregistrer(existante, photo) }

        assertEquals("Cette déclaration n'existe plus.", erreur.message)
        assertTrue(serveur.photos.isEmpty())
    }

    // --- Suppression ---

    @Test
    fun `supprimer une declaration efface aussi sa photo`() = runBlocking {
        declarationAvecAnciennePhoto()

        depot.supprimer("d1")

        assertTrue(serveur.photos.isEmpty())
        assertNull(serveur.declaration)
    }

    @Test
    fun `si la photo ne s'efface pas, la declaration est gardee avec un message clair`() {
        declarationAvecAnciennePhoto()
        serveur.effacementIgnore = true

        val erreur = erreurDe<ErreurUtilisateur> { depot.supprimer("d1") }

        assertTrue(erreur.message!!.contains("déclaration conservée"))
        assertEquals("d1" to ancienne, serveur.declaration)
    }

    @Test
    fun `apres une photo effacee mais une declaration restante, un nouvel essai reussit`() = runBlocking {
        declarationAvecAnciennePhoto()
        serveur.suppressionIgnoree = true
        erreurDe<ErreurUtilisateur> { depot.supprimer("d1") }
        assertNotNull(serveur.declaration)

        serveur.suppressionIgnoree = false
        depot.supprimer("d1")

        assertNull(serveur.declaration)
    }

    @Test
    fun `une declaration avec une ancienne adresse web se supprime sans toucher au stockage`() = runBlocking {
        serveur.declaration = "d1" to "https://exemple.invalid/img-1.jpg"
        serveur.effacementIgnore = true

        depot.supprimer("d1")

        assertNull(serveur.declaration)
    }

    @Test
    fun `une declaration traitee garde sa photo et le refus est explique`() {
        listOf("EN_TRAITEMENT", "VALIDEE", "REJETEE").forEach { statut ->
            declarationAvecAnciennePhoto()
            serveur.statut = statut

            val erreur = erreurDe<ErreurUtilisateur> { depot.supprimer("d1") }

            assertEquals("Cette déclaration est traitée et ne peut plus être supprimée.", erreur.message)
            assertEquals(statut, setOf(ancienne), serveur.photos.keys)
            assertEquals(statut, "d1" to ancienne, serveur.declaration)
        }
    }

    @Test
    fun `une declaration retrouvee se supprime avec sa photo`() = runBlocking {
        declarationAvecAnciennePhoto()
        serveur.statut = "RETROUVE"

        depot.supprimer("d1")

        assertTrue(serveur.photos.isEmpty())
        assertNull(serveur.declaration)
    }

    // --- Marquer comme retrouvé ---

    @Test
    fun `marquer retrouve change seulement le statut`() = runBlocking {
        declarationAvecAnciennePhoto()
        serveur.statut = "VALIDEE"

        depot.marquerRetrouvee("d1")

        assertEquals("RETROUVE", serveur.statut)
        assertEquals("""{"status":"RETROUVE"}""", serveur.derniereModification.toString())
        assertEquals("d1" to ancienne, serveur.declaration)
    }

    @Test
    fun `marquer retrouvee une declaration supprimee entre-temps est signale`() {
        val erreur = erreurDe<ErreurUtilisateur> { depot.marquerRetrouvee("d1") }

        assertEquals("Cette déclaration n'existe plus.", erreur.message)
    }

    @Test
    fun `si marquer retrouve echoue, l'erreur remonte et le statut ne change pas`() {
        declarationAvecAnciennePhoto()
        serveur.panneEcriture = Panne.COUPURE

        erreurDe<Exception> { depot.marquerRetrouvee("d1") }

        assertEquals("EN_ATTENTE", serveur.statut)
    }

    // --- Messages ---

    @Test
    fun `une erreur technique n'est jamais affichee telle quelle`() {
        serveur.panneEcriture = Panne.REFUS

        val erreur = erreurDe<RestException> { depot.enregistrer(nouvelleDeclaration, null) }

        assertTrue(erreur.message!!.contains("Headers")) // Le message technique contient les en-têtes
        assertEquals("Message clair", messagePour(erreur, "Message clair"))
    }
}
