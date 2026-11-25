package it.mybudget.core.db

import app.cash.sqldelight.Query
import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Un contatore che sale a ogni scrittura nel database, da chiunque venga.
 *
 * Le schermate rileggevano i dati solo quando qualcuno si ricordava di dirglielo
 * (`revisione++` dopo ogni salvataggio). La sincronizzazione automatica, che
 * scrive da sola in sottofondo, non lo diceva a nessuno: arrivavano movimenti
 * dall'altro dispositivo e la home restava sui totali di prima finche' non si
 * cambiava schermata. Qui ascolta SQLDelight, che a ogni scrittura fatta con le
 * query generate avvisa i listener delle tabelle toccate.
 *
 * Ascolta solo le tabelle dei dati ([TABELLE_DATI]): quelle della
 * sincronizzazione scrivono a ogni giro anche quando non arriva niente, e
 * farebbero rileggere tutte le schermate (e azzerare le selezioni) per nulla.
 *
 * Durante una sincronizzazione arrivano migliaia di avvisi: chi lo usa per
 * rileggere deve rallentarlo (`debounce`), non rileggere a ogni passo.
 */
class Modifiche(driver: SqlDriver, tabelle: Array<String> = TABELLE_DATI) {
    private val stato = MutableStateFlow(0L)
    val versione: StateFlow<Long> = stato.asStateFlow()

    private val listener = Query.Listener { stato.value = stato.value + 1 }

    init {
        driver.addListener(*tabelle, listener = listener)
    }
}
