package it.mybudget.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

/**
 * Una selezione multipla che sopravvive ai ricaricamenti dell'elenco.
 *
 * Gli elenchi si rileggono da soli a ogni scrittura (anche della
 * sincronizzazione): una selezione legata all'elenco con `remember(elenco)`
 * si svuotava a meta' di un'operazione in blocco. Qui resta, e perde solo le
 * righe che nell'elenco nuovo non ci sono piu'.
 */
@Composable
fun <T> rememberSelezione(elenco: T, idsPresenti: (T) -> Collection<String>): MutableState<Set<String>> {
    val stato = remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(elenco) {
        if (stato.value.isNotEmpty()) {
            val presenti = idsPresenti(elenco).toHashSet()
            stato.value = stato.value.filterTo(HashSet()) { it in presenti }
        }
    }
    return stato
}
