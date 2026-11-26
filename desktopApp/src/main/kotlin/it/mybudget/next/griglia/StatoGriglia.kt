package it.mybudget.next.griglia

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection

/**
 * Come si sta usando la griglia. Sta nel guscio e non dentro la schermata:
 * passando a un'altra sezione le correzioni a metà non si perdono.
 *
 * Il punto che rende la griglia leggera: **solo le righe in modifica hanno
 * campi di testo**. Tutte le altre sono testo semplice. [modifiche] tiene le
 * righe aperte (di solito una o due, più quella nuova in fondo) e per tutto il
 * resto la griglia disegna direttamente la fotografia del registro.
 */
class StatoGriglia(val comune: it.mybudget.next.ui.PeriodoComune = it.mybudget.next.ui.PeriodoComune()) {
    var periodo: PeriodSelection
        get() = comune.selezione
        set(v) { comune.selezione = v }

    var colonneVisibili by mutableStateOf(
        setOf(Colonna.DATA, Colonna.TIPO, Colonna.CONTO, Colonna.CATEGORIA, Colonna.IMPORTO, Colonna.RIMBORSO, Colonna.NOTA)
    )
    val larghezze = mutableStateMapOf<Colonna, Dp>().apply { Colonna.entries.forEach { put(it, it.larghezzaIniziale) } }

    var ordinamento by mutableStateOf<Colonna?>(null)
    var discendente by mutableStateOf(true)
    val filtri = mutableStateMapOf<Colonna, String>()

    /** Le righe aperte in modifica, per chiave. Quella nuova ha [RigaGriglia.CHIAVE_NUOVA]. */
    val modifiche = mutableStateMapOf<String, RigaGriglia>()

    /**
     * Le righe appena scritte, mostrate com'erano finché la fotografia non
     * si aggiorna: senza, per un attimo si rivedrebbero i valori di prima.
     */
    val appenaSalvate = mutableStateMapOf<String, RigaGriglia>()

    var selezione by mutableStateOf(emptySet<String>())
    var ultimoComando by mutableStateOf<ComandoGriglia?>(null)

    /** Cresce a ogni riga nuova scritta: dice alla riga vuota di riprendersi il focus. */
    var generazioneNuova by mutableStateOf(0)

    var messaggio by mutableStateOf<String?>(null)

    fun scegliPeriodo(nuovo: PeriodSelection) {
        periodo = nuovo
        selezione = emptySet()
    }

    /**
     * Cosa c'è da perdere: una riga esistente cambiata rispetto a com'era, o
     * la riga nuova con qualcosa dentro.
     */
    fun modificate(base: Map<String, RigaGriglia>): Boolean = modifiche.any { (chiave, riga) ->
        if (chiave == RigaGriglia.CHIAVE_NUOVA) {
            riga.importoTesto.isNotBlank() || riga.nota.isNotBlank() || riga.contoId != null ||
                riga.categoriaId != null || riga.contoArrivoId != null || riga.tagIds.isNotEmpty() ||
                riga.rimborsoPersonaId != null
        } else base[chiave]?.let { it != riga } ?: false
    }
}
