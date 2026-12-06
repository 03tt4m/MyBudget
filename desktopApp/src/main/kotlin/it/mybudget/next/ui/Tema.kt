package it.mybudget.next.ui

import it.mybudget.ui.*

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import it.mybudget.next.PreferenzeDesktop
import it.mybudget.next.TemaDesktop

private val Semente = COBALTO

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
 * Windows o uno scelto, nello stile scelto (dalla 2.1 il predefinito e'
 * "Nordic Mist & Cobalt Ink" di Stitch; il Cruscotto 2.0 resta un'opzione).
 */
@Composable
fun TemaMyBudget(
    tema: TemaDesktop = TemaDesktop.AUTOMATICO,
    coloreDiSistema: Boolean = false,
    colore: String = "#1E3A8A",
    sistema: AspettoSistema = AspettoSistema(),
    palette: PaletteSoldi = PaletteSoldi.NORDICO,
    stile: StileGrafico = StileGrafico.NORDICO,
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
    androidx.compose.runtime.CompositionLocalProvider(LocalSemeColore provides seme) {
        TemaBase(
            scuro = scuro,
            seme = seme,
            amoled = tema == TemaDesktop.AMOLED,
            palette = palette,
            stile = stile,
            caratteri = caratteriDesktop(stile),
            content = content,
        )
    }
}

/** Il menta del Cruscotto 2.0: resta fra i colori da scegliere. */
val MENTA = Color(0xFF7BE0B0)

/** Space Grotesk, nelle risorse con la sua licenza OFL accanto (stile Cruscotto). */
val SpaceGrotesk = FontFamily(
    Font(resource = "font/SpaceGrotesk-500.ttf", weight = FontWeight.Medium),
    Font(resource = "font/SpaceGrotesk-700.ttf", weight = FontWeight.Bold),
)

/** Bricolage Grotesque, titoli e cifre grandi del 2.1 (licenza OFL accanto). */
val BricolageGrotesque = FontFamily(
    Font(resource = "font/BricolageGrotesque-600.ttf", weight = FontWeight.SemiBold),
    Font(resource = "font/BricolageGrotesque-700.ttf", weight = FontWeight.Bold),
)

/** Inter, tutto il testo del 2.1 (licenza OFL accanto). */
val Inter = FontFamily(
    Font(resource = "font/Inter-400.ttf", weight = FontWeight.Normal),
    Font(resource = "font/Inter-500.ttf", weight = FontWeight.Medium),
    Font(resource = "font/Inter-600.ttf", weight = FontWeight.SemiBold),
    Font(resource = "font/Inter-700.ttf", weight = FontWeight.Bold),
)

fun caratteriDesktop(stile: StileGrafico) = when (stile) {
    StileGrafico.NORDICO -> CaratteriStile(titoli = BricolageGrotesque, testo = Inter)
    StileGrafico.CRUSCOTTO -> CaratteriStile(titoli = SpaceGrotesk)
    StileGrafico.GRIGIO -> CaratteriStile()
}
