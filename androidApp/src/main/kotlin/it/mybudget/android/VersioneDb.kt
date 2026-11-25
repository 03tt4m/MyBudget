package it.mybudget.android

import androidx.compose.runtime.compositionLocalOf

/**
 * La versione del database, gia' rallentata, per le schermate che rileggono i
 * dati con `remember(revisione)` / `produceState(revisione)`: sommata al loro
 * contatore locale le fa rileggere anche quando a scrivere e' stata la
 * sincronizzazione in sottofondo. Gli editor non la usano apposta: un giro di
 * sincronizzazione non deve azzerare un movimento a meta'.
 */
val LocalVersioneDb = compositionLocalOf { 0 }
