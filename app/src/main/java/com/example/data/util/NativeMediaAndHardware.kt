package com.example.data.util

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaCodecList
import android.os.Build
import android.os.PowerManager
import android.view.Display
import android.hardware.display.DisplayManager
import com.example.data.security.AppSecurityGuard
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Native Android 10–16 image decoder backed by `android.graphics.ImageDecoder` (API 29+).
 * Single-pass decoding with `MEMORY_POLICY_LOW_RAM` automatically chooses RGB_565 for opaque
 * images (~50% less RAM than ARGB_8888) and avoids double disk reads from BitmapFactory bounds checks.
 */
object NativeImageCodec {

    fun decodeSampled(file: File, maxDimension: Int): Bitmap? {
        if (!file.exists() || !file.isFile || maxDimension <= 0) return null
        return runCatching {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
                val srcW = info.size.width
                val srcH = info.size.height
                val largest = max(srcW, srcH)
                if (largest > maxDimension) {
                    val scale = maxDimension.toFloat() / largest.toFloat()
                    val dstW = (srcW * scale).roundToInt().coerceAtLeast(1)
                    val dstH = (srcH * scale).roundToInt().coerceAtLeast(1)
                    decoder.setTargetSize(dstW, dstH)
                }
            }
        }.getOrElse {
            decodeWithBitmapFactoryFallback(file, maxDimension)
        }
    }

    private fun decodeWithBitmapFactoryFallback(file: File, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDimension) {
            sample *= 2
        }
        return runCatching {
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                },
            )
        }.getOrNull()
    }
}

data class DeviceNativeProfile(
    val totalRamGb: Int,
    val availableRamMb: Long,
    val maxRefreshHz: Int,
    val hasStrongBox: Boolean,
    val hasHardwareAv1: Boolean,
    val hasHardwareHevc: Boolean,
    val thermalStatusLabel: String,
    val coilMemoryBudgetMb: Long,
) {
    /** Recommended Coil RAM budget capped cleanly so local AI engines keep maximum KV-cache headroom. */
    val summaryLine: String
        get() = buildString {
            append("${totalRamGb} GB RAM")
            if (maxRefreshHz >= 90) append(" · ${maxRefreshHz} Hz")
            if (hasStrongBox) append(" · StrongBox")
            if (hasHardwareAv1) append(" · AV1 HW")
            else if (hasHardwareHevc) append(" · HEVC HW")
        }
}

/**
 * Inspects native Android & flagship hardware capabilities (e.g., Galaxy S24 Ultra
 * Snapdragon 8 Gen 3, 120 Hz LTPO, Knox StrongBox, AV1/HEVC hardware decoders, thermal API)
 * without third-party dependencies.
 */
object DeviceCapabilityHelper {

    @Volatile
    private var cachedCodecs: Pair<Boolean, Boolean>? = null

    fun inspect(context: Context): DeviceNativeProfile {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }

        val totalRamBytes = memInfo.totalMem.coerceAtLeast(0L)
        val totalRamGb = ((totalRamBytes + 536_870_912L) / 1_073_741_824L).toInt().coerceAtLeast(1)
        val availableRamMb = (memInfo.availMem / 1_048_576L).coerceAtLeast(0L)

        val maxRefreshHz = runCatching {
            val dm = appCtx.getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            display?.supportedModes?.maxOfOrNull { it.refreshRate }?.roundToInt() ?: 60
        }.getOrDefault(60)

        val (hasAv1, hasHevc) = detectHardwareVideoDecoders()
        val thermalLabel = readThermalStatusLabel(appCtx)
        val coilBudgetMb = computeCoilBudgetMb(totalRamGb, isLowRam = am?.isLowRamDevice == true)

        return DeviceNativeProfile(
            totalRamGb = totalRamGb,
            availableRamMb = availableRamMb,
            maxRefreshHz = maxRefreshHz,
            hasStrongBox = AppSecurityGuard.hasStrongBoxHardware(appCtx),
            hasHardwareAv1 = hasAv1,
            hasHardwareHevc = hasHevc,
            thermalStatusLabel = thermalLabel,
            coilMemoryBudgetMb = coilBudgetMb,
        )
    }

    /** Caps Coil RAM cache strictly so local LLMs and TDLib always retain generous headroom. */
    fun computeCoilBudgetMb(totalRamGb: Int, isLowRam: Boolean): Long = when {
        isLowRam || totalRamGb <= 4 -> 24L
        totalRamGb <= 8 -> 40L
        else -> 56L // Galaxy S24 Ultra (12 GB): crisp previews while keeping GBs free for local AI
    }

    private fun detectHardwareVideoDecoders(): Pair<Boolean, Boolean> {
        cachedCodecs?.let { return it }
        val result = runCatching {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            var av1 = false
            var hevc = false
            for (info in list) {
                if (info.isEncoder) continue
                val isHardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isHardwareAccelerated
                } else {
                    !info.name.startsWith("OMX.google.", ignoreCase = true)
                }
                if (!isHardware) continue
                for (type in info.supportedTypes) {
                    when {
                        type.equals("video/av01", ignoreCase = true) -> av1 = true
                        type.equals("video/hevc", ignoreCase = true) -> hevc = true
                    }
                }
                if (av1 && hevc) break
            }
            av1 to hevc
        }.getOrDefault(false to false)
        cachedCodecs = result
        return result
    }

    private fun readThermalStatusLabel(context: Context): String = runCatching {
        val pm = context.getSystemService(PowerManager::class.java) ?: return@runCatching "Normal"
        when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Óptima"
            PowerManager.THERMAL_STATUS_LIGHT -> "Templada"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderada"
            PowerManager.THERMAL_STATUS_SEVERE -> "Alta"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Crítica"
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Límite térmico"
            else -> "Normal"
        }
    }.getOrDefault("Normal")
}
