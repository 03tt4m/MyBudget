package it.mybudget.next.ui

import it.mybudget.ui.*

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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
    androidx.compose.runtime.CompositionLocalProvider(LocalSemeColore provides seme) {
        TemaBase(scuro = scuro, seme = seme, amoled = tema == TemaDesktop.AMOLED, content = content)
    }
}


