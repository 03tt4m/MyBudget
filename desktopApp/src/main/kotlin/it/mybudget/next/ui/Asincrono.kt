package it.mybudget.next.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Legge qualcosa dal database **fuori dal thread dell'interfaccia** e lo rende
 * disponibile alla composizione. Finché la lettura non finisce vale [iniziale];
 * cambiando una delle [chiavi] riparte.
 *
 * È il rimedio al difetto che rendeva lente le schermate della vecchia app:
 * leggere dentro `remember { ... }` blocca la finestra per tutta la durata
 * della lettura, a ogni apertura e a ogni aggiornamento.
 */
@Composable
fun <T> rememberCaricato(vararg chiavi: Any?, iniziale: T, carica: () -> T): T {
    val valore by produceState(iniziale, *chiavi) { value = withContext(Dispatchers.IO) { carica() } }
    return valore
}
