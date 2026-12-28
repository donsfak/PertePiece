package com.adam.pertepiece

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotosDeclarationsTest {

    private val serveur = FauxSupabase()
    private var minutes = 0L
    private val photos = PhotosDeclarations(serveur.client) { minutes * 60_000 }

    private val chemin = "11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa.jpg"
    private val photo = PhotoPrivee(chemin)

    @Test
    fun `le lien est temporaire, valable 10 minutes`() = runBlocking {
        val lien = photos.lien(photo)

        assertTrue(lien, lien.startsWith("https://exemple.invalid/storage/v1/object/sign/declarations/$chemin?token="))
        assertEquals(600, serveur.dureeDemandee)
    }

    @Test
    fun `un lien encore valable est reutilise, un lien expire est redemande`() = runBlocking {
        val premier = photos.lien(photo)

        minutes = 8
        assertEquals(premier, photos.lien(photo))
        minutes = 10
        assertNotEquals(premier, photos.lien(photo))
        assertEquals(2, serveur.liensCrees)
    }

    @Test
    fun `un lien refuse par le serveur peut etre renouvele avant son heure`() = runBlocking {
        val premier = photos.lien(photo)

        assertNotEquals(premier, photos.lien(photo, renouveler = true))
    }

    @Test
    fun `deux photos du meme citoyen ont des chemins differents`() {
        assertNotEquals(photos.nouveauChemin("awa"), photos.nouveauChemin("awa"))
    }

    @Test
    fun `seul un chemin du stockage prive est une photo`() {
        assertEquals(photo, Declaration(imageUrl = chemin).photo)
        assertNull(Declaration(imageUrl = null).photo)
        assertNull(Declaration(imageUrl = "").photo)
        assertNull(Declaration(imageUrl = "https://exemple.invalid/object/public/declarations/img-1.jpg").photo)
    }
}
