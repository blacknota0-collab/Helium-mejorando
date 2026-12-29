package com.example

import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.data.image.ImagePixelCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImagePixelCodecTest {

    @Test
    fun `raw RGB24 frame converts to valid PNG preserving pixel colors`() {
        val w = 4
        val h = 4
        val rgb = ByteArray(w * h * 3)
        // Pixel (0,0) = pure red, pixel (1,0) = pure green, pixel (2,0) = pure blue
        rgb[0] = 255.toByte(); rgb[1] = 0; rgb[2] = 0
        rgb[3] = 0; rgb[4] = 255.toByte(); rgb[5] = 0
        rgb[6] = 0; rgb[7] = 0; rgb[8] = 255.toByte()

        assertFalse(ImagePixelCodec.isEncodedImage(rgb))

        val png = ImagePixelCodec.toPngBytes(rgb, widthHint = w, heightHint = h, channelsHint = 3)
        assertNotNull(png)
        assertTrue(ImagePixelCodec.isEncodedImage(png!!))

        val decoded = BitmapFactory.decodeByteArray(png, 0, png.size)
        assertNotNull(decoded)
        assertEquals(w, decoded.width)
        assertEquals(h, decoded.height)
        assertEquals(Color.rgb(255, 0, 0), decoded.getPixel(0, 0))
        assertEquals(Color.rgb(0, 255, 0), decoded.getPixel(1, 0))
        assertEquals(Color.rgb(0, 0, 255), decoded.getPixel(2, 0))
        decoded.recycle()
    }

    @Test
    fun `raw square RGB24 frame resolves dimensions when hints omitted`() {
        val side = 8
        val rgb = ByteArray(side * side * 3) { 120.toByte() }

        val png = ImagePixelCodec.toPngBytes(rgb)
        assertNotNull(png)
        val decoded = BitmapFactory.decodeByteArray(png!!, 0, png.size)
        assertNotNull(decoded)
        assertEquals(side, decoded.width)
        assertEquals(side, decoded.height)
        decoded.recycle()
    }

    @Test
    fun `already encoded PNG passes through without re-encoding`() {
        val rgb = ByteArray(4 * 4 * 3) { 64.toByte() }
        val png = ImagePixelCodec.toPngBytes(rgb, 4, 4, 3)!!
        val secondPass = ImagePixelCodec.toPngBytes(png)
        assertSame(png, secondPass)
    }

    @Test
    fun `empty or malformed non-square byte array returns null safely`() {
        assertNull(ImagePixelCodec.toPngBytes(ByteArray(0)))
        assertNull(ImagePixelCodec.toPngBytes(byteArrayOf(1, 2, 3, 4, 5)))
        assertFalse(ImagePixelCodec.isEncodedImage(byteArrayOf(1, 2, 3)))
    }
}
