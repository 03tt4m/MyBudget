package it.mybudget.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

fun schemaDa(seed: Color, scuro: Boolean): ColorScheme =
    if (scuro) {
        val chiaro = lerp(seed, Color.White, 0.38f)
        darkColorScheme(
            primary = chiaro,
            onPrimary = lerp(seed, Color.Black, 0.72f),
            primaryContainer = lerp(seed, Color.Black, 0.48f),
            onPrimaryContainer = lerp(seed, Color.White, 0.78f),
            secondary = lerp(chiaro, Color.Gray, 0.35f),
            secondaryContainer = lerp(seed, Color.Black, 0.58f),
            onSecondaryContainer = lerp(seed, Color.White, 0.74f),
            tertiary = chiaro,
            inversePrimary = seed,
        )
    } else {
        lightColorScheme(
            primary = seed,
            onPrimary = Color.White,
            primaryContainer = lerp(seed, Color.White, 0.82f),
            onPrimaryContainer = lerp(seed, Color.Black, 0.55f),
            secondary = lerp(seed, Color.Gray, 0.35f),
            secondaryContainer = lerp(seed, Color.White, 0.86f),
            onSecondaryContainer = lerp(seed, Color.Black, 0.6f),
            tertiary = seed,
            inversePrimary = lerp(seed, Color.White, 0.5f),
        )
    }

@Composable
fun MyBudgetDesktopTheme(
    tema: TemaDesktop,
    coloreDiSistema: Boolean,
    colore: String,
    content: @Composable () -> Unit,
) {
    val scuro = when (tema) {
        TemaDesktop.AUTOMATICO -> PreferenzeDesktop.rilevaTemaScuroWindows() || isSystemInDarkTheme()
        TemaDesktop.CHIARO -> false
        else -> true
    }

    val coloreBase = when {
        coloreDiSistema -> PreferenzeDesktop.rilevaColoreAccentoWindows() ?: (coloreDaHex(colore) ?: Color(0xFF0078D4))
        else -> coloreDaHex(colore) ?: Color(0xFF0078D4)
    }

    var colors = schemaDa(coloreBase, scuro = scuro)

    if (tema == TemaDesktop.AMOLED) {
        colors = colors.copy(background = Color.Black, surface = Color.Black)
    }

    MaterialTheme(colorScheme = colors, content = content)
}
