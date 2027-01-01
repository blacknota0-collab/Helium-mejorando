package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageEditCodec
import com.example.data.image.ImageGalleryTools
import com.example.data.image.PngMetadataCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageStudioTanda4Test {

    @Test
    fun pngMetadata_embedReadParseAndStripRoundTrip() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
        val basePng = ImageEditCodec.encodePng(bmp)

        val rawParams = PngMetadataCodec.formatParameters(
            prompt = "cyberpunk street, neon rain",
            negativePrompt = "blurry, watermark",
            steps = 24,
            cfg = 8.0f,
            seed = 123456L,
            width = 512,
            height = 512,
            modelName = "AbsoluteReality",
        )

        val embedded = PngMetadataCodec.embedParameters(basePng, rawParams)
        assertTrue(PngMetadataCodec.isPng(embedded))
        val readBack = PngMetadataCodec.readParameters(embedded)
        assertNotNull(readBack)

        val parsed = PngMetadataCodec.parseParameters(readBack!!)
        assertEquals("cyberpunk street, neon rain", parsed.prompt)
        assertEquals("blurry, watermark", parsed.negativePrompt)
        assertEquals(24, parsed.steps)
        assertEquals(8.0f, parsed.cfg)
        assertEquals(123456L, parsed.seed)
        assertEquals(512, parsed.width)
        assertEquals(512, parsed.height)
        assertEquals("AbsoluteReality", parsed.modelName)

        val stripped = PngMetadataCodec.stripTextMetadata(embedded)
        assertTrue(PngMetadataCodec.isPng(stripped))
        assertNull(PngMetadataCodec.readParameters(stripped))
    }

    @Test
    fun galleryTools_autoTagsAndSearchWorkCleanly() {
        val rec = GeneratedImageRecord(
            id = "r1",
            file = File("/tmp/r1.png"),
            prompt = "cinematic portrait at night with neon lights",
            negativePrompt = "blurry",
            modelName = "Realism v2",
            seed = 999L,
            steps = 20,
            cfg = 7.5f,
            width = 1024,
            height = 1024,
            durationMs = 5000L,
            timestamp = 100L,
        )
        val tags = ImageGalleryTools.extractAutoTags(rec.prompt, rec.modelName, rec.width, rec.height)
        assertTrue("retrato" in tags)
        assertTrue("noche" in tags)
        assertTrue("hd" in tags)

        assertTrue(ImageGalleryTools.matchesSearch(rec, "999 #noche", tagFilter = null, albumFilter = null, showVaultOnly = false))
        assertFalse(ImageGalleryTools.matchesSearch(rec, "beach", tagFilter = null, albumFilter = null, showVaultOnly = false))
        assertFalse(ImageGalleryTools.matchesSearch(rec.copy(isInVault = true), "", tagFilter = null, albumFilter = null, showVaultOnly = false))
        assertTrue(ImageGalleryTools.matchesSearch(rec.copy(isInVault = true), "", tagFilter = null, albumFilter = null, showVaultOnly = true))
    }

    @Test
    fun galleryTools_resolveLineageTracksAncestorsAndForks() {
        val root = GeneratedImageRecord("root", File("/tmp/0.png"), "base", "", "M", 1, 20, 7f, 512, 512, 0, 1)
        val mid = root.copy(id = "mid", parentRecordId = "root")
        val leafA = mid.copy(id = "leafA", parentRecordId = "mid")
        val leafB = mid.copy(id = "leafB", parentRecordId = "mid")

        val (ancestors, children) = ImageGalleryTools.resolveLineage(mid, listOf(root, mid, leafA, leafB))
        assertEquals(listOf("root"), ancestors.map { it.id })
        assertEquals(listOf("leafA", "leafB"), children.map { it.id })
    }

    @Test
    fun galleryTools_storyboardAndStudyCardAndVaultPin() {
        val scenes = ImageGalleryTools.splitStoryIntoScenes("A ship leaves harbor. Storm waves rise high. Sunrise calms the sea.")
        assertEquals(3, scenes.size)
        assertTrue(scenes.first().startsWith("A ship leaves harbor"))

        val card = ImageGalleryTools.buildStudyCardPrompt("mitochondria", "ATP production")
        assertTrue(card.contains("mitochondria"))
        assertTrue(card.contains("ATP production"))

        val hash = ImageGalleryTools.hashPin("2468")
        assertTrue(ImageGalleryTools.verifyPin("2468", hash))
        assertFalse(ImageGalleryTools.verifyPin("9999", hash))
    }
}
