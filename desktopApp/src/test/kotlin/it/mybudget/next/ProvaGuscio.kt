package it.mybudget.next

import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import it.mybudget.core.auth.InMemorySessionStore
import it.mybudget.next.sync.StatoSync
import it.mybudget.next.ui.AspettoSistema
import it.mybudget.next.ui.Guscio
import java.io.File

/**
 * Un contenitore per le prove: sessione in memoria e cartella dati temporanea,
 * così nessuna prova tocca l'accesso o le preferenze di chi la lancia, e la
 * sincronizzazione resta spenta (senza accesso non è configurata).
 */
fun contenitoreDiProva(database: File): Contenitore {
    val cartella = File(database.parentFile, database.nameWithoutExtension + "-dati").apply { mkdirs() }
    return Contenitore(database.absolutePath, InMemorySessionStore(), cartella)
}

/** La cornice dell'app come la monta `Main`, ma senza finestra e senza account. */
@Composable
fun GuscioDiProva(c: Contenitore) {
    val scope = rememberCoroutineScope()
    val sync = remember { StatoSync(c, scope) }
    val preferenze = remember { PreferenzeDesktop(c.cartellaDati) }
    Guscio(
        contenitore = c, sync = sync, email = null, preferenze = preferenze, sistema = AspettoSistema(),
        onPreferenzeCambiate = {}, onAccedi = {}, onEsci = {},
    )
}

/**
 * Una voce della barra laterale, per nome: per esteso è testo, nella barra
 * compatta (finestra stretta, come quella delle prove) è l'etichetta dell'icona.
 */
fun androidx.compose.ui.test.SemanticsNodeInteractionsProvider.voce(nome: String) =
    onAllNodes(androidx.compose.ui.test.hasText(nome) or androidx.compose.ui.test.hasContentDescription(nome))[0]
        .also { runCatching { it.performScrollTo() } }
