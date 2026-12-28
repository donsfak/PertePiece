package com.adam.pertepiece

import android.content.ContextWrapper
import coil.intercept.Interceptor
import coil.network.HttpException
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.ImageResult
import coil.size.Size
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.IOException

/** Une photo refusée (lien expiré) doit être rechargée une seule fois, avec un nouveau lien. */
class LienPhotoInterceptorTest {

    private val serveur = FauxSupabase()
    private val interceptor = LienPhotoInterceptor(PhotosDeclarations(serveur.client) { 0 })
    private val chemin = "11111111-1111-4111-8111-111111111111/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa.jpg"

    /** Remplace la suite de Coil : note chaque chargement et échoue comme demandé. */
    private class FausseChaine(
        override val request: ImageRequest,
        private val erreur: Throwable
    ) : Interceptor.Chain {
        val chargements = mutableListOf<ImageRequest>()
        override val size = Size.ORIGINAL
        override fun withRequest(request: ImageRequest) = this
        override fun withSize(size: Size) = this
        override suspend fun proceed(request: ImageRequest): ImageResult {
            chargements += request
            return ErrorResult(null, request, erreur)
        }
    }

    private fun charger(data: Any, erreur: Throwable): List<ImageRequest> = runBlocking {
        val requete = ImageRequest.Builder(ContextWrapper(null)).data(data).build()
        FausseChaine(requete, erreur).also { interceptor.intercept(it) }.chargements
    }

    private fun erreurHttp(code: Int) = HttpException(
        Response.Builder()
            .request(Request.Builder().url("https://exemple.invalid").build())
            .protocol(Protocol.HTTP_1_1).code(code).message("").build()
    )

    @Test
    fun `un lien expire est redemande une seule fois`() {
        val chargements = charger(PhotoPrivee(chemin), erreurHttp(400))

        assertEquals(2, chargements.size)
        assertNotEquals(chargements[0].data, chargements[1].data)
        assertEquals(chemin, chargements[1].memoryCacheKey?.key)
    }

    @Test
    fun `une coupure reseau ne redemande pas de lien`() {
        assertEquals(1, charger(PhotoPrivee(chemin), IOException("coupure")).size)
        assertEquals(1, serveur.liensCrees)
    }

    @Test
    fun `une image ordinaire ne demande aucun lien`() {
        assertEquals("autre", charger("autre", erreurHttp(400)).single().data)
        assertEquals(0, serveur.liensCrees)
    }
}
