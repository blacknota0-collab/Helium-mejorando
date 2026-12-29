package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.image.ImageEditCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageEditCodecTest {

    @Test
    fun upscaleBilinear_doublesDimensions() {
        val src = Bitmap.createBitmap(24, 32, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.GREEN)

        val up = ImageEditCodec.upscaleBilinear(src, factor = 2)
        assertEquals(48, up.width)
        assertEquals(64, up.height)
    }

    @Test
    fun applyQuickAdjustments_rotates90Degrees() {
        val src = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.RED)

        val rotated = ImageEditCodec.applyQuickAdjustments(
            source = src,
            rotationDeg = 90,
        )
        assertEquals(20, rotated.width)
        assertEquals(40, rotated.height)
    }

    @Test
    fun buildContactSheet_stitchesTilesWithHeaderAndLabels() {
        val a = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val c = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }

        val sheet = ImageEditCodec.buildContactSheet(
            tiles = listOf(a to "CFG 5", b to "CFG 7.5", c to "CFG 10"),
            columns = 3,
            tileSize = 160,
            title = "Matriz CFG",
        )
        assertTrue("Expected wide 3-column sheet, got ${sheet.width}x${sheet.height}", sheet.width > sheet.height)
        assertEquals(12 + 3 * (160 + 12), sheet.width)
        assertEquals(44 + 12 + (160 + 34 + 12), sheet.height)
    }
}
