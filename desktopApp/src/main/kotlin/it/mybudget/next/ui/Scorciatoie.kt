package it.mybudget.next.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import it.mybudget.ui.SezioneMenu

/**
 * Il ponte fra la finestra, che riceve i tasti, e il guscio, che sa cosa
 * farne. La finestra chiama [gestisci]; il guscio imposta [gestore] quando
 * è sullo schermo e lo lascia vuoto quando c'è l'editor.
 */
class ComandiTastiera {
    var gestore: ((KeyEvent) -> Boolean)? = null

    fun gestisci(evento: KeyEvent): Boolean =
        evento.type == KeyEventType.KeyDown && gestore?.invoke(evento) == true
}

/**
 * Le scorciatoie da tastiera, in un posto solo: Ctrl+N movimento nuovo,
 * Ctrl+F cerca, F5 sincronizza, Ctrl+1…9 le prime nove sezioni del menu.
 */
sealed interface Scorciatoia {
    data object Nuovo : Scorciatoia
    data object Cerca : Scorciatoia
    data object Sincronizza : Scorciatoia
    data class VaiA(val sezione: SezioneMenu) : Scorciatoia

    companion object {
        private val CIFRE = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)

        fun da(evento: KeyEvent): Scorciatoia? = when {
            evento.key == Key.F5 -> Sincronizza
            !evento.isCtrlPressed -> null
            evento.key == Key.N -> Nuovo
            evento.key == Key.F -> Cerca
            evento.key in CIFRE -> SezioneMenu.entries.getOrNull(CIFRE.indexOf(evento.key))?.let(::VaiA)
            else -> null
        }
    }
}
