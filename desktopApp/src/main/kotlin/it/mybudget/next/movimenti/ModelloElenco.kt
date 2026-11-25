package it.mybudget.next.movimenti

import it.mybudget.ui.titolo
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.Period
import it.mybudget.core.home.TxnRow
import it.mybudget.core.search.SearchFilters
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate

/**
 * Il periodo dell'elenco movimenti. Uno c'e' sempre: un elenco senza periodo
 * vorrebbe dire disegnare tutto lo storico a ogni apertura, e chi lo vuole
 * davvero sceglie "Tutto lo storico".
 */
enum class PeriodoElenco(val etichetta: String) {
    QUESTO_MESE("Questo mese"),
    MESE_SCORSO("Mese scorso"),
    ULTIMI_TRE_MESI("Ultimi 3 mesi"),
    QUEST_ANNO("Quest'anno"),
    ANNO_SCORSO("Anno scorso"),
    TUTTO("Tutto lo storico");

    fun range(oggi: LocalDate): DateRange = when (this) {
        QUESTO_MESE -> Period.MONTH.range(oggi)
        MESE_SCORSO -> Period.MONTH.range(oggi, -1)
        ULTIMI_TRE_MESI -> DateRange(Period.MONTH.range(oggi, -2).from, Period.MONTH.range(oggi).to)
        QUEST_ANNO -> Period.YEAR.range(oggi)
        ANNO_SCORSO -> Period.YEAR.range(oggi, -1)
        TUTTO -> Period.ALL.range(oggi)
    }
}

/** Le colonne della tabella, nell'ordine in cui si vedono. */
enum class Colonna(val titolo: String) {
    DATA("Data"),
    DESCRIZIONE("Descrizione"),
    CATEGORIA("Categoria"),
    CONTO("Conto"),
    IMPORTO("Importo"),
}

/**
 * Su quale colonna e in che verso. Il primo clic su una colonna di testo la
 * mette dalla A alla Z; su data e importo parte dal piu' grande, che e' quello
 * che si cerca (l'ultimo movimento, la spesa piu' alta).
 */
data class Ordinamento(val colonna: Colonna = Colonna.DATA, val crescente: Boolean = false) {
    fun cliccando(c: Colonna): Ordinamento =
        if (c == colonna) copy(crescente = !crescente)
        else Ordinamento(c, crescente = c != Colonna.DATA && c != Colonna.IMPORTO)
}

/**
 * Ordina le righe. A parita' si tiene la data piu' recente prima, cosi' due
 * spese uguali al supermercato restano in un ordine che si capisce.
 */
fun ordina(righe: List<TxnRow>, o: Ordinamento): List<TxnRow> {
    val perColonna: Comparator<TxnRow> = when (o.colonna) {
        Colonna.DATA -> compareBy { it.date }
        Colonna.DESCRIZIONE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.titolo(it.categoryName) }
        Colonna.CATEGORIA -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.categoryName.orEmpty() }
        Colonna.CONTO -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.accountName }
        Colonna.IMPORTO -> compareBy { it.amountBase }
    }
    val verso = if (o.crescente) perColonna else perColonna.reversed()
    return righe.sortedWith(verso.thenByDescending { it.date })
}

/** I filtri dell'elenco come li capisce la ricerca del core: il periodo diventa un intervallo. */
fun filtriDiRicerca(filtri: SearchFilters, periodo: PeriodoElenco, oggi: LocalDate): SearchFilters =
    filtri.copy(range = periodo.range(oggi))

/**
 * Cosa si puo' fare dai movimenti scelti nella tabella. Separato dalla
 * schermata perche' si possa provare senza disegnarla.
 */
class OperazioniElenco(private val transazioni: TransactionService) {

    fun elimina(ids: Collection<String>) = ids.forEach { transazioni.delete(it) }

    /**
     * Una copia con la data di [oggi]: la spesa che si ripete senza essere
     * ricorrente (il pieno, la spesa al solito negozio). I crediti verso altre
     * persone non si copiano, perche' riguardano quella volta e non questa.
     */
    fun duplica(id: String, oggi: LocalDate): SaveResult? {
        val originale = transazioni.load(id) ?: return null
        return transazioni.save(originale.copy(id = null, date = oggi, time = null))
    }
}
