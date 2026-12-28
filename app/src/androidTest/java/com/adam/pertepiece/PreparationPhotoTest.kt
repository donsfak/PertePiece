package com.adam.pertepiece

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Images dessinées par le test : aucune vraie pièce d'identité. */
@RunWith(AndroidJUnit4::class)
class PreparationPhotoTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fichier = File(context.cacheDir, "photo-test")

    @After
    fun nettoyer() {
        fichier.delete()
    }

    /** Moitié gauche rouge, moitié droite bleue. */
    private fun ecrireImage(largeur: Int, hauteur: Int, format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG) {
        val image = Bitmap.createBitmap(largeur, hauteur, Bitmap.Config.ARGB_8888)
        Canvas(image).apply {
            drawColor(Color.BLUE)
            drawRect(0f, 0f, largeur / 2f, hauteur.toFloat(), Paint().apply { color = Color.RED })
        }
        fichier.outputStream().use { image.compress(format, 90, it) }
    }

    private fun preparer(tailleMax: Int = TAILLE_MAX_PHOTO) =
        runBlocking { preparerPhoto(context, Uri.fromFile(fichier), tailleMax) }

    private fun messageDeRefus(tailleMax: Int = TAILLE_MAX_PHOTO): String {
        try {
            preparer(tailleMax)
        } catch (e: ErreurUtilisateur) {
            return e.message!!
        }
        fail("La photo aurait dû être refusée")
        return ""
    }

    private fun decoder(jpeg: ByteArray) = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)

    @Test
    fun photoDeTelephone_reduite_redressee_et_sansMetadonnees() {
        ecrireImage(4000, 3000)
        ExifInterface(fichier.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "5/1,20/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "4/1,1/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "W")
            setAttribute(ExifInterface.TAG_MODEL, "Telephone fictif")
            saveAttributes()
        }
        assertTrue("L'image de départ doit avoir un GPS", ExifInterface(fichier.path).getLatLong(FloatArray(2)))

        val jpeg = preparer()

        val image = decoder(jpeg)
        assertEquals(1536 to 2048, image.width to image.height)
        // Tournée d'un quart de tour à droite : la gauche (rouge) passe en haut
        assertTrue(Color.red(image.getPixel(768, 200)) > 200)
        assertTrue(Color.blue(image.getPixel(768, 1800)) > 200)
        val exif = ExifInterface(jpeg.inputStream())
        assertFalse(exif.getLatLong(FloatArray(2)))
        assertNull(exif.getAttribute(ExifInterface.TAG_MODEL))
        assertFalse(String(jpeg, Charsets.ISO_8859_1).contains("Exif"))
    }

    @Test
    fun petiteImage_pasAgrandie() {
        ecrireImage(300, 200)

        val image = decoder(preparer())

        assertEquals(300 to 200, image.width to image.height)
    }

    @Test
    fun webp_convertiEnJpeg() {
        @Suppress("DEPRECATION")
        ecrireImage(300, 200, Bitmap.CompressFormat.WEBP)

        val jpeg = preparer()

        assertEquals(listOf(0xFF, 0xD8), jpeg.take(2).map { it.toInt() and 0xFF })
    }

    @Test
    fun pngTransparent_surFondBlanc() {
        val vide = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        fichier.outputStream().use { vide.compress(Bitmap.CompressFormat.PNG, 100, it) }

        assertEquals(Color.WHITE, decoder(preparer()).getPixel(50, 50))
    }

    @Test
    fun fichierIllisible_refuseAvecMessage() {
        fichier.writeText("ceci n'est pas une image")
        assertTrue(messageDeRefus().contains("illisible"))
    }

    @Test
    fun fichierVide_refuseAvecMessage() {
        fichier.writeBytes(ByteArray(0))
        assertTrue(messageDeRefus().contains("illisible"))
    }

    @Test
    fun svg_refuseAvecMessage() {
        fichier.writeText("""<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"><rect width="10" height="10"/></svg>""")
        assertTrue(messageDeRefus().contains("illisible"))
    }

    @Test
    fun photoEncoreTropLourde_refuseeAvecMessage() {
        ecrireImage(300, 200)
        assertTrue(messageDeRefus(tailleMax = 100).contains("trop lourde"))
    }
}
