package it.mybudget.core.txn

import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.model.TxnKind
import kotlinx.datetime.LocalDate

/**
 * Una nota gia' usata in passato, con quello che le stava intorno.
 * Serve a compilare in un tocco quello che di solito richiede tre scelte.
 */
data class NoteSuggestion(
    val note: String,
    val categoryId: String?,
    val accountId: String?,
    /** L'importo dell'ultima volta, in centesimi. Spesso e' lo stesso. */
    val lastAmount: Long,
    val uses: Int,
)

/** Conto e categoria da preselezionare aprendo il modulo. */
data class Defaults(val accountId: String?, val categoryId: String?)

/**
 * Suggerimenti ricavati dallo storico.
 *
 * Con cinque anni di movimenti dentro, l'applicazione sa gia' quasi sempre
 * cosa si sta per scrivere: "Spesa Eurospin" e' comparso decine di volte,
 * sempre sulla stessa categoria e quasi sempre sullo stesso conto. Sfruttarlo
 * e' la differenza fra inserire una spesa in tre tocchi o in dieci.
 */
class SuggestionService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) {

    /**
     * Le note gia' usate che cominciano con [prefisso], le piu' frequenti
     * per prime.
     *
     * @param prefisso vuoto restituisce comunque le piu' usate, che e' cio'
     *   che serve appena si apre il modulo.
     */
    fun notes(prefisso: String, kind: TxnKind, limite: Int = 8): List<NoteSuggestion> {
        val cercato = prefisso.trim().lowercase()
        // Si prende un blocco largo e si filtra qui: SQLite non ha una ricerca
        // per prefisso insensibile agli accenti, e su qualche migliaio di note
        // filtrare in memoria costa meno di quanto costi accorgersene.
        return db.txnQueries.recentNotes(ledgerId, kind.code, 400).executeAsList()
            .asSequence()
            .mapNotNull { r ->
                val nota = r.note ?: return@mapNotNull null
                NoteSuggestion(
                    note = nota,
                    categoryId = r.categoryId,
                    accountId = r.accountId,
                    lastAmount = kotlin.math.abs(r.amount),
                    uses = r.uses.toInt(),
                )
            }
            .filter { cercato.isEmpty() || it.note.lowercase().contains(cercato) }
            .sortedWith(
                compareByDescending<NoteSuggestion> {
                    // Chi comincia con quello che si sta scrivendo viene prima
                    // di chi lo contiene a meta'.
                    if (cercato.isNotEmpty() && it.note.lowercase().startsWith(cercato)) 1 else 0
                }.thenByDescending { it.uses }
            )
            .take(limite)
            .toList()
    }

    /** Conto e categoria dell'ultimo movimento dello stesso tipo. */
    fun defaults(kind: TxnKind): Defaults {
        val ultimo = db.txnQueries.lastUsedFor(ledgerId, kind.code).executeAsOneOrNull()
        if (ultimo != null) return Defaults(ultimo.accountId, ultimo.categoryId)

        // Registro nuovo: si parte dal primo conto disponibile e senza categoria.
        val primoConto = db.accountQueries.selectActiveAccounts(ledgerId).executeAsList().firstOrNull()
        return Defaults(primoConto?.id, null)
    }

    /**
     * La data dell'ultimo movimento inserito.
     *
     * Serve al tasto "come l'ultima": inserendo a mano una serie di scontrini
     * vecchi, la data giusta e' quasi sempre quella appena usata.
     */
    fun lastEnteredDate(): LocalDate? =
        db.txnQueries.lastEnteredDate(ledgerId).executeAsOneOrNull()
            ?.let { LocalDate.fromEpochDays(it.toInt()) }

    /** Le categorie piu' usate per questo tipo, per metterle in cima al selettore. */
    fun frequentCategories(kind: TxnKind, limite: Int = 6): List<String> =
        db.txnQueries.recentNotes(ledgerId, kind.code, 400).executeAsList()
            .mapNotNull { it.categoryId }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(limite)
            .map { it.key }
}
