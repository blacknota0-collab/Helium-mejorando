package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Immutable
data class ChatLocalColors(
    val myBubble: Color,
    val otherBubble: Color,
    val codeBackground: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val mutedText: Color,
    val border: Color,
    val isDark: Boolean,
)

val LocalChatColors = staticCompositionLocalOf {
    ChatLocalColors(
        myBubble = AccentEmeraldBubbleDark,
        otherBubble = DarkSurface,
        codeBackground = CodeBlockDarkBg,
        accent = AccentEmerald,
        onAccent = Color(0xFF041A14),
        accentSoft = AccentEmerald.copy(alpha = 0.16f),
        mutedText = DarkOnSurfaceMuted,
        border = DarkOutline,
        isDark = true,
    )
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun ChatLocalTheme(
    themeMode: Int = 0, // 0 system, 1 light, 2 dark
    accentIndex: Int = 0, // 0 emerald, 1 cobalt, 2 amethyst, 3 amber
    fontScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val useDynamic = accentIndex == 4 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    // Memoizamos el ColorScheme: antes se construía en cada recomposición del tema
    // (~30 Color + 1 ColorScheme allocation por recomposición). Como el tema está
    // en la raíz de la app, cualquier invalidación propaga a toda la UI.
    val colorScheme: ColorScheme = remember(themeMode, accentIndex, isDark, useDynamic) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && accentIndex == 4) {
            return@remember if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        val (primary, primaryDark, bubbleDark, bubbleLight) = when (accentIndex.coerceIn(0, 3)) {
            1 -> Quad(AccentCobalt, AccentCobaltDark, AccentCobaltBubbleDark, AccentCobaltBubbleLight)
            2 -> Quad(AccentAmethyst, AccentAmethystDark, AccentAmethystBubbleDark, AccentAmethystBubbleLight)
            3 -> Quad(AccentAmber, AccentAmberDark, AccentAmberBubbleDark, AccentAmberBubbleLight)
            else -> Quad(AccentEmerald, AccentEmeraldDark, AccentEmeraldBubbleDark, AccentEmeraldBubbleLight)
        }
        val onAccent = when (accentIndex.coerceIn(0, 3)) {
            0 -> Color(0xFF041A14) // Emerald is bright -> dark text gives strong WCAG contrast
            3 -> Color(0xFF1F1202) // Amber is bright -> dark text gives strong WCAG contrast
            else -> Color.White    // Cobalt & Amethyst -> crisp white text
        }
        if (isDark) {
            darkColorScheme(
                primary = primary,
                onPrimary = onAccent,
                primaryContainer = bubbleDark,
                onPrimaryContainer = DarkOnSurface,
                secondary = primary,
                onSecondary = onAccent,
                secondaryContainer = DarkSurfaceVariant,
                onSecondaryContainer = DarkOnSurface,
                tertiary = StatusSuccess,
                background = DarkBackground,
                onBackground = DarkOnSurface,
                surface = DarkSurface,
                onSurface = DarkOnSurface,
                surfaceVariant = DarkSurfaceVariant,
                onSurfaceVariant = DarkOnSurfaceMuted,
                surfaceContainerLowest = DarkBackground,
                surfaceContainerLow = DarkSurface,
                surfaceContainer = DarkSurfaceVariant,
                surfaceContainerHigh = DarkSurfaceHigh,
                surfaceContainerHighest = DarkSurfaceHigh,
                outline = DarkOutline,
                outlineVariant = DarkOutline.copy(alpha = 0.6f),
                error = StatusError,
            )
        } else {
            lightColorScheme(
                primary = primaryDark,
                onPrimary = Color.White,
                primaryContainer = bubbleLight,
                onPrimaryContainer = LightOnSurface,
                secondary = primary,
                onSecondary = Color.White,
                secondaryContainer = LightSurfaceVariant,
                onSecondaryContainer = LightOnSurface,
                tertiary = StatusSuccess,
                background = LightBackground,
                onBackground = LightOnSurface,
                surface = LightSurface,
                onSurface = LightOnSurface,
                surfaceVariant = LightSurfaceVariant,
                onSurfaceVariant = LightOnSurfaceMuted,
                surfaceContainerLowest = LightSurface,
                surfaceContainerLow = LightBackground,
                surfaceContainer = LightSurfaceVariant,
                surfaceContainerHigh = LightSurfaceHigh,
                surfaceContainerHighest = LightSurfaceHigh,
                outline = LightOutline,
                outlineVariant = LightOutline.copy(alpha = 0.65f),
                error = StatusError,
            )
        }
    }

    // Memoizamos ChatLocalColors: antes se construía en cada recomposición del tema.
    val extraColors: ChatLocalColors = remember(themeMode, accentIndex, isDark, colorScheme, useDynamic) {
        if (useDynamic) {
            return@remember ChatLocalColors(
                myBubble = colorScheme.primaryContainer,
                otherBubble = colorScheme.surfaceContainer,
                codeBackground = if (isDark) CodeBlockDarkBg else CodeBlockLightBg,
                accent = colorScheme.primary,
                onAccent = colorScheme.onPrimary,
                accentSoft = colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.12f),
                mutedText = colorScheme.onSurfaceVariant,
                border = colorScheme.outlineVariant,
                isDark = isDark,
            )
        }
        val (primary, primaryDark, bubbleDark, bubbleLight) = when (accentIndex.coerceIn(0, 3)) {
            1 -> Quad(AccentCobalt, AccentCobaltDark, AccentCobaltBubbleDark, AccentCobaltBubbleLight)
            2 -> Quad(AccentAmethyst, AccentAmethystDark, AccentAmethystBubbleDark, AccentAmethystBubbleLight)
            3 -> Quad(AccentAmber, AccentAmberDark, AccentAmberBubbleDark, AccentAmberBubbleLight)
            else -> Quad(AccentEmerald, AccentEmeraldDark, AccentEmeraldBubbleDark, AccentEmeraldBubbleLight)
        }
        val onAccent = when (accentIndex.coerceIn(0, 3)) {
            0 -> Color(0xFF041A14)
            3 -> Color(0xFF1F1202)
            else -> Color.White
        }
        ChatLocalColors(
            myBubble = if (isDark) bubbleDark else bubbleLight,
            otherBubble = if (isDark) DarkSurface else LightSurface,
            codeBackground = if (isDark) CodeBlockDarkBg else CodeBlockLightBg,
            accent = if (isDark) primary else primaryDark,
            onAccent = if (isDark) onAccent else Color.White,
            accentSoft = (if (isDark) primary else primaryDark).copy(alpha = if (isDark) 0.16f else 0.12f),
            mutedText = if (isDark) DarkOnSurfaceMuted else LightOnSurfaceMuted,
            border = if (isDark) DarkOutline else LightOutline,
            isDark = isDark,
        )
    }

    // Memoizamos la tipografía: buildChatLocalTypography crea ~15 TextStyle con
    // sp calculados. Solo se recalcula si fontScale cambia.
    val typography = remember(fontScale) {
        buildChatLocalTypography(fontScale.coerceIn(0.85f, 1.35f))
    }

    CompositionLocalProvider(LocalChatColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = AppShapes,
            content = content,
        )
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
