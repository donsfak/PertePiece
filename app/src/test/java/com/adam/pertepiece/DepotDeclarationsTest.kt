package com.adam.pertepiece

import com.adam.pertepiece.FauxSupabase.Panne
import io.github.jan.supabase.exceptions.RestException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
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
        id = "d0", userId = awa, documentTypeId = 1, incidentDate = "2026-01-05", incidentLocation = "Cocody"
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
        assertTrue(depot.creer(nouvelleDeclaration, photo))

        val (chemin, contenu) = serveur.photos.entries.single()
        assertTrue(chemin, Regex("$awa/[0-9a-f-]{36}\\.jpg").matches(chemin))
        assertArrayEquals(photo, contenu)
        assertEquals(listOf<String?>("image/jpeg"), serveur.typesEnvoyes)
        assertEquals(chemin, serveur.declaration?.second)
    }

    @Test
    fun `une declaration sans photo n'envoie rien au stockage`() = runBlocking {
        assertTrue(depot.creer(nouvelleDeclaration, null))

        assertNotNull(serveur.declaration)
        assertTrue(serveur.typesEnvoyes.isEmpty())
    }

    @Test
    fun `si la base refuse la declaration, la photo envoyee est effacee`() {
        serveur.panneEcriture = Panne.REFUS

        erreurDe<RestException> { depot.creer(nouvelleDeclaration, photo) }

        assertEquals(1, serveur.typesEnvoyes.size)
        assertTrue(serveur.photos.isEmpty())
    }

    @Test
    fun `si la connexion coupe avant l'enregistrement, la photo envoyee est effacee`() {
        serveur.panneEcriture = Panne.COUPURE

        erreurDe<Exception> { depot.creer(nouvelleDeclaration, photo) }

        assertEquals(1, serveur.typesEnvoyes.size)
        assertTrue(serveur.photos.isEmpty())
    }

    @Test
    fun `si seule la reponse de la base est perdue, la photo enregistree est gardee`() = runBlocking {
        serveur.panneEcriture = Panne.REPONSE_PERDUE

        assertTrue(depot.creer(nouvelleDeclaration, photo))

        assertEquals(serveur.photos.keys.single(), serveur.declaration?.second)
    }

    @Test
    fun `apres une erreur 504, la photo d'une declaration enregistree est gardee`() = runBlocking {
        serveur.panneEcriture = Panne.ERREUR_504

        assertTrue(depot.creer(nouvelleDeclaration, photo))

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
        quitterPendantLEcriture { depot.creer(nouvelleDeclaration, photo) }

        assertNotNull(serveur.declaration)
        assertEquals(serveur.photos.keys.single(), serveur.declaration?.second)
    }

    @Test
    fun `quitter l'ecran pendant un remplacement efface quand meme l'ancienne photo`() {
        declarationAvecAnciennePhoto()

        quitterPendantLEcriture { depot.modifier(existante, photo) }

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

        erreurDe<Exception> { depot.creer(nouvelleDeclaration, photo) }

        assertTrue(serveur.photos.isEmpty())
        assertNull(serveur.declaration)
    }

    @Test
    fun `si la connexion reste coupee, le message propose de reessayer ou de verifier la liste`() {
        serveur.panneEcriture = Panne.COUPURE
        serveur.coupureLecture = true

        val erreur = erreurDe<ErreurUtilisateur> { depot.creer(nouvelleDeclaration, photo) }

        assertEquals("Enregistrement non confirmé. Réessayez, ou vérifiez votre liste.", erreur.message)
    }

    @Test
    fun `si la photo envoyee ne peut pas etre effacee, le message le dit`() {
        serveur.panneEcriture = Panne.REFUS
        serveur.effacementIgnore = true

        val erreur = erreurDe<ErreurUtilisateur> { depot.creer(nouvelleDeclaration, photo) }

        assertTrue(erreur.message!!.contains("n'a pas pu être effacée"))
    }

    // --- Nouvel essai d'une création ---

    private val corrigee = nouvelleDeclaration.copy(
        documentTypeId = 2, incidentDate = "2026-01-06", incidentLocation = "Plateau", description = "Dans un taxi"
    )
    private val autrePhoto = byteArrayOf(4, 5, 6)
    private val premiereVersion = "Votre première version est enregistrée et en cours d'examen."

    /** Un premier essai enregistré par la base, mais que le citoyen a cru échoué. */
    private fun premierEssaiNonConfirme(photo: ByteArray?) {
        serveur.panneEcriture = Panne.REPONSE_PERDUE
        serveur.coupureLecture = true
        erreurDe<Exception> { depot.creer(nouvelleDeclaration, photo) }
        serveur.panneEcriture = Panne.AUCUNE
        serveur.coupureLecture = false
        assertEquals("Le premier essai n'est pas enregistré", "d0", serveur.declaration?.first)
    }

    /** Une panne par écriture en base, dans l'ordre, puis aucune. */
    private fun pannesSuccessives(vararg pannes: Panne) {
        val suite = pannes.iterator()
        serveur.avantEcriture = { serveur.panneEcriture = if (suite.hasNext()) suite.next() else Panne.AUCUNE }
    }

    private fun verifierLaDerniereSaisie(photoAttendue: ByteArray?) {
        assertEquals("Déclarations créées", 1, serveur.creations)
        val colonnes = listOf("document_type_id", "incident_date", "incident_location", "description")
        assertEquals(
            listOf("2", "2026-01-06", "Plateau", "Dans un taxi"),
            colonnes.map { serveur.contenu.getValue(it).jsonPrimitive.content }
        )
        assertEquals("d0", serveur.declaration?.first)
        assertEquals("Photos gardées", listOfNotNull(serveur.declaration?.second), serveur.photos.keys.toList())
        assertArrayEquals(photoAttendue, serveur.photos.values.singleOrNull())
    }

    @Test
    fun `une creation avec un id choisi par l'app reste une creation`() = runBlocking {
        listOf(photo, null).forEach { photo ->
            val serveur = FauxSupabase()
            val depot = DepotDeclarations(serveur.client, PhotosDeclarations(serveur.client) { 0 })

            assertTrue(depot.creer(nouvelleDeclaration, photo))

            assertEquals(1, serveur.creations)
            assertNull("Aucune modification", serveur.derniereModification)
            assertEquals("d0", serveur.declaration?.first)
        }
    }

    @Test
    fun `modifier ne cree jamais de declaration`() {
        listOf(photo, null).forEach { photo ->
            val erreur = erreurDe<ErreurUtilisateur> { depot.modifier(existante, photo) }

            assertEquals("Cette déclaration n'existe plus.", erreur.message)
            assertEquals(0, serveur.creations)
        }
    }

    @Test
    fun `sans photo, une reponse perdue est rattrapee sans nouvel essai`() = runBlocking {
        pannesSuccessives(Panne.REPONSE_PERDUE)

        assertTrue(depot.creer(corrigee, null))

        verifierLaDerniereSaisie(photoAttendue = null)
    }

    @Test
    fun `sans photo, un nouvel essai prend la derniere saisie sans doublon`() = runBlocking {
        premierEssaiNonConfirme(photo = null)

        assertTrue(depot.creer(corrigee, null))

        verifierLaDerniereSaisie(photoAttendue = null)
    }

    @Test
    fun `un nouvel essai avec une autre photo remplace la premiere et l'efface`() = runBlocking {
        premierEssaiNonConfirme(photo)

        assertTrue(depot.creer(corrigee, autrePhoto))

        verifierLaDerniereSaisie(autrePhoto)
    }

    @Test
    fun `un nouvel essai peut ajouter une photo`() = runBlocking {
        premierEssaiNonConfirme(photo = null)

        assertTrue(depot.creer(corrigee, photo))

        verifierLaDerniereSaisie(photo)
    }

    @Test
    fun `un nouvel essai sans la photo du premier la retire et l'efface`() = runBlocking {
        premierEssaiNonConfirme(photo)

        assertTrue(depot.creer(corrigee, null))

        verifierLaDerniereSaisie(photoAttendue = null)
    }

    /** Repart d'un serveur vide, pour un cas de plus dans le même test. */
    private fun repartirDeZero() {
        serveur.declaration = null
        serveur.photos.clear()
        serveur.creations = 0
        serveur.statut = "EN_ATTENTE"
        serveur.avantEcriture = {}
    }

    @Test
    fun `si la reponse du nouvel essai est perdue aussi, la premiere photo finit par etre effacee`() {
        listOf(autrePhoto, null).forEach { nouvelle ->
            repartirDeZero()
            premierEssaiNonConfirme(photo)
            pannesSuccessives(Panne.AUCUNE, Panne.REPONSE_PERDUE) // La création refusée, puis la modification

            // Sans photo, rien ne confirme la modification : le citoyen réessaie
            if (nouvelle == null) erreurDe<Exception> { depot.creer(corrigee, null) }
            assertTrue(runBlocking { depot.creer(corrigee, nouvelle) })

            verifierLaDerniereSaisie(nouvelle)
        }
    }

    @Test
    fun `un nouvel essai coupe avant la base laisse la premiere version et sa photo`() {
        listOf(autrePhoto, null).forEach { nouvelle ->
            repartirDeZero()
            premierEssaiNonConfirme(photo)
            val (avant, contenuAvant) = serveur.declaration to serveur.contenu
            pannesSuccessives(Panne.AUCUNE, Panne.COUPURE)

            erreurDe<Exception> { depot.creer(corrigee, nouvelle) }

            assertEquals(avant, serveur.declaration)
            assertEquals(contenuAvant, serveur.contenu)
            assertEquals(listOf(avant?.second), serveur.photos.keys.toList())

            assertTrue(runBlocking { depot.creer(corrigee, nouvelle) })
            verifierLaDerniereSaisie(nouvelle)
        }
    }

    @Test
    fun `une photo envoyee juste avant une coupure n'est pas oubliee sur le serveur`() {
        listOf(autrePhoto, null).forEach { nouvelle ->
            repartirDeZero()
            serveur.panneEcriture = Panne.COUPURE
            serveur.coupureLecture = true
            erreurDe<ErreurUtilisateur> { depot.creer(nouvelleDeclaration, photo) }
            assertEquals("La première photo est envoyée, sans déclaration", 1, serveur.photos.size)
            serveur.panneEcriture = Panne.AUCUNE
            serveur.coupureLecture = false

            assertTrue(runBlocking { depot.creer(corrigee, nouvelle) })

            verifierLaDerniereSaisie(nouvelle)
        }
    }

    @Test
    fun `si deux essais se chevauchent, le second attend et l'emporte`() = runBlocking {
        val premierEcrit = CompletableDeferred<Unit>()
        val reponse = CompletableDeferred<Unit>()
        var ecritures = 0
        serveur.avantEcriture = {
            if (++ecritures == 1) {
                premierEcrit.complete(Unit)
                reponse.await()
            }
        }
        val premier = launch(Dispatchers.Default) { depot.creer(nouvelleDeclaration, photo) }
        withTimeout(5_000) { premierEcrit.await() }
        val second = launch(Dispatchers.Default) { depot.creer(corrigee, autrePhoto) }
        delay(200) // Sans attente, le second passerait devant
        assertEquals("Le second n'a pas attendu", 1, ecritures)

        reponse.complete(Unit)
        withTimeout(5_000) { joinAll(premier, second) }

        verifierLaDerniereSaisie(autrePhoto)
    }

    @Test
    fun `une modification attend la fin de la creation et l'emporte`() = runBlocking {
        val repriseCommencee = CompletableDeferred<Unit>()
        val suite = CompletableDeferred<Unit>()
        var ecritures = 0
        serveur.avantEcriture = {
            ecritures++
            serveur.panneEcriture = if (ecritures == 1) Panne.REPONSE_PERDUE else Panne.AUCUNE
            if (ecritures == 2) { // La déclaration est dans la liste, mais la création n'est pas finie
                repriseCommencee.complete(Unit)
                suite.await()
            }
        }
        val creation = launch(Dispatchers.Default) { depot.creer(nouvelleDeclaration, null) }
        withTimeout(5_000) { repriseCommencee.await() }
        val modification = launch(Dispatchers.Default) { depot.modifier(corrigee, null) }
        delay(200) // Sans attente, la modification passerait devant
        suite.complete(Unit)
        withTimeout(5_000) { joinAll(creation, modification) }

        verifierLaDerniereSaisie(photoAttendue = null)
    }

    @Test
    fun `si la premiere photo ne peut pas etre effacee, le nouvel essai reussit et le signale`() = runBlocking {
        premierEssaiNonConfirme(photo)
        serveur.effacementIgnore = true

        assertFalse(depot.creer(corrigee, autrePhoto))

        assertArrayEquals(autrePhoto, serveur.photos[serveur.declaration?.second])
    }

    @Test
    fun `un premier essai pris en traitement n'est pas modifie et garde sa photo`() {
        listOf(photo, null).forEach { premiere ->
            listOf(autrePhoto, null).forEach { nouvelle ->
                listOf(
                    "EN_TRAITEMENT" to premiereVersion,
                    "VALIDEE" to "Votre première version est enregistrée et n'est plus modifiable."
                ).forEach { (statut, message) ->
                    val cas = "$statut, photo ${premiere != null} puis ${nouvelle != null}"
                    repartirDeZero()
                    premierEssaiNonConfirme(premiere)
                    val (avant, contenuAvant) = serveur.declaration to serveur.contenu
                    serveur.statut = statut

                    val erreur = erreurDe<ErreurUtilisateur> { depot.creer(corrigee, nouvelle) }

                    assertEquals(cas, message, erreur.message)
                    assertEquals(cas, avant, serveur.declaration)
                    assertEquals(cas, contenuAvant, serveur.contenu)
                    // La photo du nouvel essai, jamais liée à un dossier, ne reste pas sur le serveur
                    assertEquals(cas, listOfNotNull(avant?.second), serveur.photos.keys.toList())
                    assertArrayEquals(cas, premiere, serveur.photos.values.singleOrNull())
                }
            }
        }
    }

    @Test
    fun `un agent qui prend le dossier pendant le nouvel essai donne le meme message`() {
        listOf(autrePhoto, null).forEach { nouvelle ->
            repartirDeZero()
            premierEssaiNonConfirme(photo)
            val avant = serveur.declaration
            var ecritures = 0
            serveur.avantEcriture = { if (++ecritures == 2) serveur.statut = "EN_TRAITEMENT" } // Après la lecture

            val erreur = erreurDe<ErreurUtilisateur> { depot.creer(corrigee, nouvelle) }

            assertEquals(premiereVersion, erreur.message)
            assertEquals(avant, serveur.declaration)
            assertEquals(listOf(avant?.second), serveur.photos.keys.toList())
        }
    }

    @Test
    fun `un id deja pris par quelqu'un d'autre donne un refus ordinaire`() {
        listOf(photo, null).forEach { photo ->
            serveur.aQuelquUnDAutre = false
            serveur.photos.clear()
            serveur.photos[ancienne] = byteArrayOf(9)
            serveur.declaration = "d0" to ancienne
            serveur.aQuelquUnDAutre = true

            val erreur = erreurDe<RestException> { depot.creer(nouvelleDeclaration, photo) }

            assertEquals("Message ordinaire", messagePour(erreur, "Message ordinaire"))
            assertNull("Aucune modification tentée", serveur.derniereModification)
            assertEquals("d0" to ancienne, serveur.declaration)
            assertEquals(setOf(ancienne), serveur.photos.keys)
        }
    }

    // --- Remplacement ---

    @Test
    fun `remplacer une photo efface l'ancienne`() = runBlocking {
        declarationAvecAnciennePhoto()

        assertTrue(depot.modifier(existante, photo))

        assertEquals(serveur.photos.keys.single(), serveur.declaration?.second)
        assertFalse(ancienne in serveur.photos)
    }

    @Test
    fun `modifier sans nouvelle photo garde l'ancienne`() = runBlocking {
        declarationAvecAnciennePhoto()

        assertTrue(depot.modifier(existante, null))

        assertEquals(setOf(ancienne), serveur.photos.keys)
        assertEquals(ancienne, serveur.declaration?.second)
    }

    @Test
    fun `si la modification est refusee, l'ancienne photo reste et la nouvelle est effacee`() {
        declarationAvecAnciennePhoto()
        serveur.panneEcriture = Panne.REFUS

        val erreur = erreurDe<ErreurUtilisateur> { depot.modifier(existante, photo) }

        assertEquals("Cette déclaration ne peut plus être modifiée.", erreur.message)

        assertEquals(setOf(ancienne), serveur.photos.keys)
        assertEquals(ancienne, serveur.declaration?.second)
    }

    @Test
    fun `si l'ancienne photo ne peut pas etre effacee, l'enregistrement reussit et le signale`() = runBlocking {
        declarationAvecAnciennePhoto()
        serveur.effacementIgnore = true

        assertFalse(depot.modifier(existante, photo))

        assertTrue(serveur.declaration?.second != ancienne)
    }

    @Test
    fun `modifier une declaration supprimee entre-temps n'abandonne pas la photo`() {
        val erreur = erreurDe<ErreurUtilisateur> { depot.modifier(existante, photo) }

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

        val erreur = erreurDe<RestException> { depot.creer(nouvelleDeclaration, null) }

        assertTrue(erreur.message!!.contains("Headers")) // Le message technique contient les en-têtes
        assertEquals("Message clair", messagePour(erreur, "Message clair"))
    }
}
