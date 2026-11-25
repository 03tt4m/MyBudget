package it.mybudget.next.ui

import it.mybudget.ui.*

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var colori = schemaCruscotto(seme, scuro)
    if (tema == TemaDesktop.AMOLED) colori = colori.copy(background = Color.Black, surface = Color.Black)
    androidx.compose.runtime.CompositionLocalProvider(
        LocalSemeColore provides seme,
        LocalColoriSoldi provides if (scuro) SoldiCruscottoScuro else SoldiCruscottoChiaro,
    ) {
        MaterialTheme(colorScheme = colori, shapes = FormeCruscotto, typography = TipografiaCruscotto, content = content)
    }
}

// ------------------------------------------------------------ "Cruscotto"
//
// La grafica di Windows scelta da Matteo per la 2.0 (direzione A delle bozze):
// pagina quasi nera, schede un tono sopra, un accento solo e le cifre grandi
// in Space Grotesk. Il chiaro e' lo stesso disegno con le superfici invertite.

/** Il menta della direzione A: l'accento predefinito su Windows. */
val MENTA = Color(0xFF7BE0B0)

private val SoldiCruscottoScuro = ColoriSoldi(
    entrata = Color(0xFF7BE0B0), uscita = Color(0xFFFFAA6B), giroconto = Color(0xFF9AB0CC), avviso = Color(0xFFFFD36B),
)
private val SoldiCruscottoChiaro = ColoriSoldi(
    entrata = Color(0xFF127A55), uscita = Color(0xFFB4441B), giroconto = Color(0xFF4F6B8F), avviso = Color(0xFF9A6A00),
)

/**
 * Lo schema dei colori della direzione A. L'accento si adatta allo sfondo:
 * un colore chiaro (il menta) sul bianco si schiarisce in un verde leggibile,
 * uno scuro sul nero si schiarisce, come nello schema comune.
 */
fun schemaCruscotto(seme: Color, scuro: Boolean): ColorScheme {
    val chiaroDiSuo = seme.luminance() > 0.45f
    return if (scuro) {
        val accento = if (chiaroDiSuo) seme else lerp(seme, Color.White, 0.38f)
        darkColorScheme(
            primary = accento, onPrimary = Color(0xFF0E1116),
            primaryContainer = lerp(accento, Color(0xFF0E1116), 0.72f), onPrimaryContainer = lerp(accento, Color.White, 0.55f),
            secondary = lerp(accento, Color.Gray, 0.35f), onSecondary = Color(0xFF0E1116),
            secondaryContainer = Color(0xFF222832), onSecondaryContainer = Color(0xFFE8EAED),
            tertiary = accento, onTertiary = Color(0xFF0E1116),
            tertiaryContainer = lerp(accento, Color(0xFF0E1116), 0.72f), onTertiaryContainer = lerp(accento, Color.White, 0.55f),
            inversePrimary = lerp(seme, Color.Black, 0.4f),
            background = Color(0xFF0E1116), onBackground = Color(0xFFE8EAED),
            surface = Color(0xFF0E1116), onSurface = Color(0xFFE8EAED),
            surfaceVariant = Color(0xFF252C36), onSurfaceVariant = Color(0xFF9AA3AE),
            surfaceTint = accento,
            surfaceDim = Color(0xFF0B0D11), surfaceBright = Color(0xFF2A313C),
            surfaceContainerLowest = Color(0xFF0B0D11), surfaceContainerLow = Color(0xFF171B22),
            surfaceContainer = Color(0xFF1C222B), surfaceContainerHigh = Color(0xFF222832),
            // Le Card di Material prendono questo: uguale alle schede della Panoramica,
            // cosi' tutte le schermate hanno le stesse schede.
            surfaceContainerHighest = Color(0xFF171B22),
            outline = Color(0xFF5C6672), outlineVariant = Color(0xFF2A313C),
            inverseSurface = Color(0xFFE8EAED), inverseOnSurface = Color(0xFF171B22),
        )
    } else {
        val accento = if (chiaroDiSuo) lerp(seme, Color.Black, 0.5f) else seme
        lightColorScheme(
            primary = accento, onPrimary = Color.White,
            primaryContainer = lerp(accento, Color.White, 0.84f), onPrimaryContainer = lerp(accento, Color.Black, 0.55f),
            secondary = lerp(accento, Color.Gray, 0.35f), onSecondary = Color.White,
            secondaryContainer = Color(0xFFE6E9EE), onSecondaryContainer = Color(0xFF121417),
            tertiary = accento, onTertiary = Color.White,
            tertiaryContainer = lerp(accento, Color.White, 0.84f), onTertiaryContainer = lerp(accento, Color.Black, 0.55f),
            inversePrimary = lerp(seme, Color.White, 0.4f),
            background = Color(0xFFF3F5F8), onBackground = Color(0xFF121417),
            surface = Color(0xFFF3F5F8), onSurface = Color(0xFF121417),
            surfaceVariant = Color(0xFFE6E9EE), onSurfaceVariant = Color(0xFF4A5260),
            surfaceTint = accento,
            surfaceDim = Color(0xFFE2E5EA), surfaceBright = Color.White,
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
            surfaceContainer = Color(0xFFF8F9FB), surfaceContainerHigh = Color(0xFFEDEFF3),
            surfaceContainerHighest = Color.White,
            outline = Color(0xFF7A828E), outlineVariant = Color(0xFFD5D9DF),
            inverseSurface = Color(0xFF171B22), inverseOnSurface = Color(0xFFE8EAED),
        )
    }
}

/** Space Grotesk, nelle risorse con la sua licenza OFL accanto. */
val SpaceGrotesk = FontFamily(
    Font(resource = "font/SpaceGrotesk-500.ttf", weight = FontWeight.Medium),
    Font(resource = "font/SpaceGrotesk-700.ttf", weight = FontWeight.Bold),
)

/** Titoli e cifre grandi in Space Grotesk, il resto come nello schema comune (cifre a larghezza fissa). */
val TipografiaCruscotto: Typography = TipografiaMyBudget.let { t ->
    fun TextStyle.grottesco(peso: FontWeight = FontWeight.Bold) = copy(fontFamily = SpaceGrotesk, fontWeight = peso, letterSpacing = (-0.5).sp)
    t.copy(
        displayLarge = t.displayLarge.grottesco(), displayMedium = t.displayMedium.grottesco(), displaySmall = t.displaySmall.grottesco(),
        headlineLarge = t.headlineLarge.grottesco(), headlineMedium = t.headlineMedium.grottesco(), headlineSmall = t.headlineSmall.grottesco(),
        titleLarge = t.titleLarge.grottesco(),
    )
}

/** Schede piu' morbide: 18 punti come nelle bozze. */
val FormeCruscotto = FormeMyBudget.copy(medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(18.dp))
