package it.mybudget.next.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import it.mybudget.next.PreferenzeDesktop
import it.mybudget.next.TemaDesktop

private val Semente = Color(0xFF0078D4)

/** Il colore scelto per gli accenti, per chi deve costruirsi uno schema proprio (la griglia, che resta chiara). */
val LocalSemeColore = androidx.compose.runtime.staticCompositionLocalOf { Semente }

/**
 * Quello che Windows dice del suo aspetto. Si rileva **una volta, fuori dal
 * thread dell'interfaccia**: per saperlo si lancia `reg.exe`, e la vecchia app
 * lo faceva dentro la composizione del tema, bloccando la finestra a ogni avvio
 * e a ogni cambio di preferenza.
 */
data class AspettoSistema(val scuro: Boolean = false, val accento: Color? = null) {
    companion object {
        fun rileva() = AspettoSistema(
            scuro = PreferenzeDesktop.rilevaTemaScuroWindows(),
            accento = PreferenzeDesktop.rilevaColoreAccentoWindows(),
        )
    }
}

/**
 * Lo schema dei colori: **grigi neutri** per sfondi, schede e bordi, e il solo
 * colore scelto per gli accenti.
 *
 * Va definito per intero. Material, per ogni colore che non si dice, usa il
 * proprio viola predefinito: tenendo solo qualche valore (primario e
 * contenitori) sfondo, schede, bordi e testi secondari restavano lilla.
 */
fun schemaDa(seme: Color, scuro: Boolean): ColorScheme =
    if (scuro) {
        val chiaro = lerp(seme, Color.White, 0.38f)
        darkColorScheme(
            primary = chiaro,
            onPrimary = lerp(seme, Color.Black, 0.72f),
            primaryContainer = lerp(seme, Color.Black, 0.48f),
            onPrimaryContainer = lerp(seme, Color.White, 0.78f),
            secondary = lerp(chiaro, Color.Gray, 0.35f),
            onSecondary = Color(0xFF1B1B1B),
            secondaryContainer = lerp(seme, Color.Black, 0.58f),
            onSecondaryContainer = lerp(seme, Color.White, 0.74f),
            tertiary = chiaro,
            onTertiary = Color(0xFF1B1B1B),
            tertiaryContainer = lerp(seme, Color.Black, 0.58f),
            onTertiaryContainer = lerp(seme, Color.White, 0.74f),
            inversePrimary = seme,
            background = Color(0xFF1C1C1C),
            onBackground = Color(0xFFE6E6E6),
            surface = Color(0xFF1C1C1C),
            onSurface = Color(0xFFE6E6E6),
            surfaceVariant = Color(0xFF2E2E2E),
            onSurfaceVariant = Color(0xFFC4C4C4),
            surfaceTint = chiaro,
            surfaceDim = Color(0xFF161616),
            surfaceBright = Color(0xFF383838),
            surfaceContainerLowest = Color(0xFF141414),
            surfaceContainerLow = Color(0xFF222222),
            surfaceContainer = Color(0xFF262626),
            surfaceContainerHigh = Color(0xFF2C2C2C),
            surfaceContainerHighest = Color(0xFF323232),
            outline = Color(0xFF8C8C8C),
            outlineVariant = Color(0xFF464646),
            inverseSurface = Color(0xFFE6E6E6),
            inverseOnSurface = Color(0xFF2E2E2E),
        )
    } else {
        lightColorScheme(
            primary = seme,
            onPrimary = Color.White,
            primaryContainer = lerp(seme, Color.White, 0.82f),
            onPrimaryContainer = lerp(seme, Color.Black, 0.55f),
            secondary = lerp(seme, Color.Gray, 0.35f),
            onSecondary = Color.White,
            secondaryContainer = lerp(seme, Color.White, 0.86f),
            onSecondaryContainer = lerp(seme, Color.Black, 0.6f),
            tertiary = seme,
            onTertiary = Color.White,
            tertiaryContainer = lerp(seme, Color.White, 0.86f),
            onTertiaryContainer = lerp(seme, Color.Black, 0.6f),
            inversePrimary = lerp(seme, Color.White, 0.5f),
            // Lo sfondo è un grigio chiaro; le schede, più chiare, ci stanno sopra.
            background = Color(0xFFEDEDED),
            onBackground = Color(0xFF1C1C1C),
            surface = Color(0xFFEDEDED),
            onSurface = Color(0xFF1C1C1C),
            surfaceVariant = Color(0xFFE0E0E0),
            onSurfaceVariant = Color(0xFF4A4A4A),
            surfaceTint = seme,
            surfaceDim = Color(0xFFD9D9D9),
            surfaceBright = Color(0xFFF7F7F7),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF5F5F5),
            surfaceContainer = Color(0xFFF1F1F1),
            surfaceContainerHigh = Color(0xFFEAEAEA),
            surfaceContainerHighest = Color(0xFFF8F8F8),
            outline = Color(0xFF7A7A7A),
            outlineVariant = Color(0xFFC8C8C8),
            inverseSurface = Color(0xFF2E2E2E),
            inverseOnSurface = Color(0xFFF0F0F0),
        )
    }

/**
 * Il tema dell'app: chiaro, scuro, automatico o AMOLED, con il colore di
 * Windows o uno scelto. Senza argomenti segue il sistema con il blu di Windows.
 */
@Composable
fun TemaMyBudget(
    tema: TemaDesktop = TemaDesktop.AUTOMATICO,
    coloreDiSistema: Boolean = false,
    colore: String = "#0078D4",
    sistema: AspettoSistema = AspettoSistema(),
    content: @Composable () -> Unit,
) {
    val scuro = when (tema) {
        TemaDesktop.AUTOMATICO -> sistema.scuro || isSystemInDarkTheme()
        TemaDesktop.CHIARO -> false
        else -> true
    }
    val seme = when {
        coloreDiSistema -> sistema.accento ?: coloreDaHex(colore) ?: Semente
        else -> coloreDaHex(colore) ?: Semente
    }
    var colori = schemaDa(seme, scuro)
    if (tema == TemaDesktop.AMOLED) colori = colori.copy(background = Color.Black, surface = Color.Black)
    androidx.compose.runtime.CompositionLocalProvider(LocalSemeColore provides seme) {
        MaterialTheme(colorScheme = colori, content = content)
    }
}


