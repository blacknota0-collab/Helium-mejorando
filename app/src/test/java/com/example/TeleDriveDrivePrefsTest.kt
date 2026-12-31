package com.example

import com.example.data.teledrive.TeleDriveDrivePrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TeleDriveDrivePrefsTest {

    @Test
    fun starTrashAndMovePersistSafely() {
        val ctx = RuntimeEnvironment.getApplication()
        TeleDriveDrivePrefs.emptyTrash(ctx)

        val starred = TeleDriveDrivePrefs.toggleStar(ctx, "f1")
        assertTrue("f1" in starred)
        val unstarred = TeleDriveDrivePrefs.toggleStar(ctx, "f1")
        assertFalse("f1" in unstarred)

        val trashed = TeleDriveDrivePrefs.moveToTrash(ctx, "f2")
        assertTrue("f2" in trashed)
        val restored = TeleDriveDrivePrefs.restoreFromTrash(ctx, "f2")
        assertFalse("f2" in restored)

        val moved = TeleDriveDrivePrefs.setMovedPath(ctx, "f3", "Fotos/2026")
        assertEquals("Fotos/2026", moved["f3"])
        val reset = TeleDriveDrivePrefs.setMovedPath(ctx, "f3", "")
        assertFalse(reset.containsKey("f3"))
    }

    @Test
    fun codeAndCsvDetectionBlocksActiveHtmlAndSvg() {
        assertTrue(TeleDriveDrivePrefs.isCodeOrTextFile("Main.kt", "application/octet-stream"))
        assertTrue(TeleDriveDrivePrefs.isCodeOrTextFile("notas.txt", "text/plain"))
        assertTrue(TeleDriveDrivePrefs.isCsvFile("gastos.csv", "text/csv"))

        // Never treat HTML/SVG as rich code/text preview surfaces
        assertFalse(TeleDriveDrivePrefs.isCodeOrTextFile("evil.html", "text/html"))
        assertFalse(TeleDriveDrivePrefs.isCodeOrTextFile("icon.svg", "image/svg+xml"))
        assertFalse(TeleDriveDrivePrefs.isCodeOrTextFile("page.htm", "text/html"))
    }

    @Test
    fun parseCsvLineHandlesQuotedCommasAndEscapedQuotes() {
        val cols = TeleDriveDrivePrefs.parseCsvLine("1,\"Hola, mundo\",\"a \"\"b\"\"\",42")
        assertEquals(listOf("1", "Hola, mundo", "a \"b\"", "42"), cols)
    }
}
