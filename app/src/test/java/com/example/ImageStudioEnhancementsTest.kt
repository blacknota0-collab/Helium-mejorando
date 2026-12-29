package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.image.ImagePreset
import com.example.data.image.ImagePromptTools
import com.example.data.image.ImageStudioStore
import com.example.data.image.ModelProfileMeta
import com.example.data.image.SavedSeedEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImageStudioEnhancementsTest {

    @Test
    fun `splitClipOverflow splits tags beyond 77 tokens cleanly`() {
        val longPrompt = (1..50).joinToString(", ") { "extremely detailed cinematic lighting tag$it" }
        val split = ImagePromptTools.splitClipOverflow(longPrompt, limit = 25)
        assertTrue(split.totalTokens > 25)
        assertTrue(split.activeText.isNotBlank())
        assertTrue(split.overflowText.isNotBlank())
    }

    @Test
    fun `analyzePrompt detects contradictions duplicates and pos-neg conflicts`() {
        val issues = ImagePromptTools.analyzePrompt(
            prompt = "photorealistic, anime, portrait, portrait, beach",
            negativePrompt = "beach, blurry",
        )
        assertTrue(issues.any { "fotorrealismo" in it.message.lowercase() })
        assertTrue(issues.any { "repetidas" in it.message.lowercase() })
        assertTrue(issues.any { it.isError && "conflicto" in it.message.lowercase() })
    }

    @Test
    fun `adjustTagWeight and bumpLastTagWeight handle syntax cleanly`() {
        assertEquals("(detailed eyes:1.1)", ImagePromptTools.adjustTagWeight("detailed eyes", 0.1f))
        assertEquals("(detailed eyes:1.3)", ImagePromptTools.adjustTagWeight("(detailed eyes:1.2)", 0.1f))
        assertEquals("detailed eyes", ImagePromptTools.adjustTagWeight("(detailed eyes:1.1)", -0.1f))
        assertEquals(
            "portrait, (soft light:1.1)",
            ImagePromptTools.bumpLastTagWeight("portrait, soft light", 0.1f),
        )
    }

    @Test
    fun `blendPrompts merges proportional tags and deduplicates`() {
        val blended = ImagePromptTools.blendPrompts(
            promptA = "portrait, beach, sunset, warm light",
            promptB = "anime, vibrant colors, sharp focus, portrait",
            weightA = 0.5f,
        )
        assertTrue("portrait" in blended)
        assertTrue("beach" in blended)
        assertTrue("anime" in blended)
        assertEquals(1, blended.split(",").count { it.trim() == "portrait" })
    }

    @Test
    fun `suggestTags returns offline matching tags excluding existing ones`() {
        val suggestions = ImagePromptTools.suggestTags("portrait, gol")
        assertTrue("golden hour" in suggestions)
        assertTrue(ImagePromptTools.suggestTags("golden hour, gol").isEmpty())
    }

    @Test
    fun `generateRandomIdea returns deterministic multi-tag prompt`() {
        val idea = ImagePromptTools.generateRandomIdea(Random(42))
        assertTrue(idea.split(",").size >= 5)
    }

    @Test
    fun `ImageStudioStore round-trips presets saved seeds and model profiles`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ImageStudioStore(context)

        val presets = listOf(
            ImagePreset(
                id = "p1",
                name = "Retrato fijo",
                modelId = "real_qnn",
                prompt = "portrait, natural light",
                negativePrompt = "blurry",
                styles = setOf("Realismo", "Retrato"),
                steps = 22,
                cfg = 6.5f,
                width = 512,
                height = 768,
                seed = 849201L,
                createdAt = 100L,
            ),
            ImagePreset(
                id = "p2",
                name = "Aleatorio",
                modelId = null,
                prompt = "beach sunset",
                negativePrompt = "text",
                seed = null,
                createdAt = 200L,
            ),
        )
        store.savePresets(presets)
        val loadedPresets = store.loadPresets()
        assertEquals(2, loadedPresets.size)
        val p1 = loadedPresets.first { it.id == "p1" }
        assertEquals(849201L, p1.seed)
        assertEquals(setOf("Realismo", "Retrato"), p1.styles)
        assertEquals(768, p1.height)
        assertNull(loadedPresets.first { it.id == "p2" }.seed)

        val seeds = listOf(
            SavedSeedEntry("s1", "Ana", 123456L, "AbsoluteReality", "portrait beach", null, 50L),
        )
        store.saveSavedSeeds(seeds)
        val loadedSeeds = store.loadSavedSeeds()
        assertEquals(1, loadedSeeds.size)
        assertEquals(123456L, loadedSeeds[0].seed)
        assertEquals("Ana", loadedSeeds[0].name)

        val profiles = mapOf(
            "real_qnn" to ModelProfileMeta(
                modelId = "real_qnn",
                notes = "Ideal para retratos",
                recommendedSteps = 20,
                recommendedCfg = 7.0f,
                avgSecPerStep = 0.31f,
                sampleCount = 4,
                lastDurationMs = 6200L,
                previewFilePath = null,
            ),
        )
        store.saveModelProfiles(profiles)
        val loadedProfiles = store.loadModelProfiles()
        assertEquals("Ideal para retratos", loadedProfiles["real_qnn"]?.notes)
        assertEquals(4, loadedProfiles["real_qnn"]?.sampleCount)
        assertEquals(0.31f, loadedProfiles["real_qnn"]?.avgSecPerStep ?: 0f, 0.001f)
    }
}
