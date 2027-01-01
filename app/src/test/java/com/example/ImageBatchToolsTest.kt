package com.example

import com.example.data.image.ImageBackendType
import com.example.data.image.ImageBatchTools
import com.example.data.image.LocalImageModel
import com.example.data.image.MatrixAxisType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ImageBatchToolsTest {

    private val modelA = LocalImageModel("m1", "Realism", File("/tmp/m1"), ImageBackendType.SD15_NPU, 100L, true, emptyList())
    private val modelB = LocalImageModel("m2", "Anime", File("/tmp/m2"), ImageBackendType.SD15_NPU, 100L, false, emptyList())

    @Test
    fun wildcards_detectAndCountCombinations() {
        val prompt = "{red|blue|gold} jacket on a {beach|city}"
        assertTrue(ImageBatchTools.hasWildcards(prompt))
        assertEquals(6, ImageBatchTools.countCombinations(prompt))
        assertFalse(ImageBatchTools.hasWildcards("simple portrait"))
        assertEquals(1, ImageBatchTools.countCombinations("simple portrait"))
    }

    @Test
    fun wildcards_deterministicExpansionRotatesCleanly() {
        val prompt = "{red|blue} hat, {day|night}"
        val r0 = ImageBatchTools.expandWildcards(prompt, index = 0)
        val r1 = ImageBatchTools.expandWildcards(prompt, index = 1)
        val r2 = ImageBatchTools.expandWildcards(prompt, index = 2)
        val r3 = ImageBatchTools.expandWildcards(prompt, index = 3)

        assertEquals("red hat, day", r0)
        assertEquals("blue hat, day", r1)
        assertEquals("red hat, night", r2)
        assertEquals("blue hat, night", r3)
    }

    @Test
    fun buildBatchJobs_incrementsLockedSeedWithoutWildcards() {
        val jobs = ImageBatchTools.buildBatchJobs(
            model = modelA,
            prompt = "sunset mountains",
            negativePrompt = "blurry",
            width = 512,
            height = 512,
            steps = 20,
            cfg = 7.5f,
            baseSeed = 100L,
            count = 4,
        )
        assertEquals(4, jobs.size)
        assertEquals(listOf(100L, 101L, 102L, 103L), jobs.map { it.seed })
    }

    @Test
    fun buildBatchJobs_keepsSameSeedWhenComparingWildcards() {
        val jobs = ImageBatchTools.buildBatchJobs(
            model = modelA,
            prompt = "{coffee|tea} cup",
            negativePrompt = "",
            width = 512,
            height = 512,
            steps = 20,
            cfg = 7.5f,
            baseSeed = 777L,
            count = 2,
        )
        assertEquals(listOf(777L, 777L), jobs.map { it.seed })
        assertEquals(listOf("coffee cup", "tea cup"), jobs.map { it.prompt })
    }

    @Test
    fun buildXYMatrixJobs_createsLabeledGridSharingLockedSeed() {
        val jobs = ImageBatchTools.buildXYMatrixJobs(
            xAxis = MatrixAxisType.CFG,
            yAxis = MatrixAxisType.MODEL,
            cfgValues = listOf(5f, 8f),
            stepValues = listOf(20),
            selectedModels = listOf(modelA, modelB),
            defaultModel = modelA,
            prompt = "portrait",
            negativePrompt = "",
            width = 512,
            height = 512,
            defaultSteps = 20,
            defaultCfg = 7.5f,
            lockedSeed = 4242L,
        )
        assertEquals(4, jobs.size)
        assertTrue(jobs.all { it.seed == 4242L })
        assertNotNull(jobs.first().matrixGroupId)
        assertEquals(2, jobs.first().matrixColumns)
        assertEquals(listOf("m1", "m1", "m2", "m2"), jobs.map { it.modelId })
    }
}
