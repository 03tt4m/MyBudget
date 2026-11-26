package it.mybudget.next.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.model.TxnKind

enum class SezioneHome(val etichetta: String, val tipo: TxnKind) {
    USCITE("Uscite", TxnKind.EXPENSE),
    ENTRATE("Entrate", TxnKind.INCOME),
    GIROCONTI("Giroconti", TxnKind.TRANSFER),

    // Il patrimonio non è un tipo di movimento: il + da qui apre una spesa.
    PATRIMONIO("Patrimonio", TxnKind.EXPENSE),
}

sealed interface FiltroConti {
    val etichetta: String
    val ids: Set<String>

    data object Tutti : FiltroConti {
        override val etichetta get() = "Tutti i conti"
        override val ids get() = emptySet<String>()
    }

    data class Tipo(val nome: String, override val ids: Set<String>) : FiltroConti {
        override val etichetta get() = nome
    }

    data class Uno(val nome: String, val id: String) : FiltroConti {
        override val etichetta get() = nome
        override val ids get() = setOf(id)
    }
}

/**
 * Il periodo che si sta guardando, uno solo per Home, Movimenti e
 * inserimento rapido: passando da una sezione all'altra si resta sullo
 * stesso mese invece di ritrovarsi ognuna sul suo.
 */
class PeriodoComune(iniziale: PeriodSelection = PeriodSelection.Calendar(Period.MONTH)) {
    var selezione by mutableStateOf(iniziale)
}

/**
 * Come si sta guardando la home. Sta nel guscio e non dentro la schermata:
 * passando a un'altra sezione e tornando, o aprendo l'editor, la home deve
 * ritrovarsi com'era (periodo, conti, sezione, categoria aperta).
 */
class StatoHome(val comune: PeriodoComune = PeriodoComune()) {
    var periodo: PeriodSelection
        get() = comune.selezione
        set(v) { comune.selezione = v }
    var filtro by mutableStateOf<FiltroConti>(FiltroConti.Tutti)
    var sezione by mutableStateOf(SezioneHome.USCITE)
    var categoriaAperta by mutableStateOf<CategorySlice?>(null)

    /** L'esito dell'ultima operazione (spostamento, eliminazione), finché non si cambia vista. */
    var esito by mutableStateOf<String?>(null)

    fun scegliPeriodo(nuovo: PeriodSelection) {
        periodo = nuovo
        categoriaAperta = null
        esito = null
    }

    fun scegliFiltro(nuovo: FiltroConti) {
        filtro = nuovo
        categoriaAperta = null
        esito = null
    }

    fun scegliSezione(nuova: SezioneHome) {
        sezione = nuova
        categoriaAperta = null
        esito = null
    }
}
