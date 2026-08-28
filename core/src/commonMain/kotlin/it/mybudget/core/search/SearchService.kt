package it.mybudget.core.search

import it.mybudget.core.claim.ClaimService
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.Period
import it.mybudget.core.home.TxnRow
import it.mybudget.core.model.TxnKind
import it.mybudget.core.perCercare
import kotlinx.datetime.LocalDate

/**
 * Che cosa si sta cercando.
 *
 * Tutti i filtri valgono insieme - sono una `E`, non una `O` - tranne dentro
 * ciascuno: due tag scelti vogliono dire "uno qualsiasi dei due", perche' chi
 * ne spunta due sta allargando la ricerca, non stringendola. Pretendere che un
 * movimento li abbia entrambi renderebbe la seconda spunta quasi sempre un modo
 * di svuotare l'elenco.
 *
 * [minAmount] e [maxAmount] guardano il valore assoluto: chi scrive "da 50 a
 * 100" sta pensando alla cifra, non al segno, e in un elenco che mette insieme
 * spese ed entrate il segno lo porta gia' il tipo.
 */
data class SearchFilters(
    val text: String = "",
    val accountIds: Set<String> = emptySet(),
    val tagIds: Set<String> = emptySet(),
    val personIds: Set<String> = emptySet(),
    val kinds: Set<TxnKind> = emptySet(),
    /** In centesimi, sul valore assoluto del movimento intero. */
    val minAmount: Long? = null,
    val maxAmount: Long? = null,
    /** Nullo vuol dire tutto lo storico, che e' il motivo per cui esiste questa schermata. */
    val range: DateRange? = null,
) {
    /**
     * Non c'e' niente da cercare.
     *
     * Serve a non rispondere "duemilaquattrocento movimenti" a chi non ha
     * ancora scritto niente: un elenco che parte pieno non e' un risultato, e
     * fa scorrere cinque anni di storico per sbaglio.
     */
    val vuoti: Boolean
        get() = text.isBlank() && accountIds.isEmpty() && tagIds.isEmpty() &&
            personIds.isEmpty() && kinds.isEmpty() && minAmount == null &&
            maxAmount == null && range == null

    /** Quanti filtri sono accesi oltre al testo, per dirlo su un pulsante. */
    val quantiFiltri: Int
        get() = listOf(
            accountIds.isNotEmpty(), tagIds.isNotEmpty(), personIds.isNotEmpty(),
            kinds.isNotEmpty(), minAmount != null || maxAmount != null, range != null,
        ).count { it }
}

/**
 * Quello che si e' trovato, con i totali di cosa si sta guardando.
 *
 * I totali stanno qui e non li rifa' la schermata: "quanto ho speso in
 * farmacia in cinque anni" e' la domanda vera dietro meta' delle ricerche, e
 * farla contare a chi disegna vorrebbe dire rifarla su Windows.
 */
data class SearchOutcome(
    val rows: List<TxnRow>,
    val entrate: Long,
    val uscite: Long,
    /** Quanti ne sono stati trovati in tutto, anche oltre quelli restituiti. */
    val quanti: Int,
) {
    val troncato: Boolean get() = quanti > rows.size
    val saldo: Long get() = entrate - uscite
}

/**
 * Cercare fra i movimenti, per testo e per filtri.
 *
 * Sta nel core e non nella schermata perche' e' la stessa domanda su telefono e
 * su computer, e perche' "questo movimento risponde a quello che ho chiesto?"
 * e' esattamente il genere di cosa che si puo' mettere sotto test - mentre un
 * elenco che si e' riempito male sullo schermo non lo nota nessuno.
 *
 * Il lavoro e' in memoria e non in SQL: i filtri sono sei, combinabili, e
 * alcuni - il tag, la persona - stanno su tabelle diverse. Una query che li
 * reggesse tutti sarebbe una stringa costruita a pezzi, cioe' la cosa che nel
 * resto di questo progetto si e' evitata apposta. Con duemila movimenti la
 * differenza non si sente; quando si sentira', sara' lo stesso spostamento su
 * coroutine che aspetta gia' tutto il resto.
 */
/**
 * Lo storico letto una volta, pronto da setacciare.
 *
 * Esiste per un motivo solo: scrivere in una casella di ricerca vuol dire
 * rifare la domanda a ogni lettera, e rileggere duemila movimenti otto volte
 * per scrivere "farmacia" si sente sotto le dita. Il testo, l'importo, il tag
 * e la persona si filtrano qui dentro senza toccare il database.
 *
 * Il conto no: quel filtro lavora sulle **righe** e non sui movimenti, perche'
 * una spesa divisa puo' avere righe su conti diversi, e sceglierlo dopo aver
 * rimesso insieme le voci vorrebbe dire perdere proprio i casi per cui lo
 * split esiste. Cambiare conto rilegge - ma si cambia conto una volta, non a
 * ogni lettera.
 */
class SearchIndex(
    val movimenti: List<TxnRow>,
    /** Da persona alle righe che la riguardano, gia' raccolte. */
    val righePerPersona: Map<String, Set<String>>,
)

class SearchService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) {

    private val home by lazy { HomeRepository(db, ledgerId) }
    private val crediti by lazy { ClaimService(db, ledgerId) }

    /**
     * Legge lo storico. Da rifare quando cambia **cosa** si legge - il conto,
     * il periodo - e non a ogni lettera scritta.
     */
    fun index(
        oggi: LocalDate,
        accountIds: Set<String> = emptySet(),
        range: DateRange? = null,
    ): SearchIndex = SearchIndex(
        movimenti = home.transactions(
            range = range ?: Period.ALL.range(oggi),
            accountIds = accountIds,
            includeTransfers = true,
        ),
        // La persona non sta sul movimento ma sul credito, che punta a una
        // riga: di una cena divisa e' marcata solo la parte degli altri, ed e'
        // quella che risponde a "cosa ho anticipato per Sabrina".
        righePerPersona = crediti.claims()
            .groupBy({ it.personId }, { it.lineId })
            .mapValues { (_, righe) -> righe.toSet() },
    )

    fun filtra(
        indice: SearchIndex,
        filtri: SearchFilters,
        limite: Int = LIMITE,
    ): SearchOutcome {
        if (filtri.vuoti) return SearchOutcome(emptyList(), 0, 0, 0)

        val righeDiPersona = filtri.personIds
            .flatMap { indice.righePerPersona[it].orEmpty() }
            .toSet()

        val chiave = perCercare(filtri.text.trim())
        val trovati = indice.movimenti.filter { riga ->
            corrisponde(riga, filtri, chiave, righeDiPersona)
        }

        return SearchOutcome(
            rows = trovati.take(limite),
            entrate = trovati.filter { it.amountBase > 0 && it.kind != TxnKind.TRANSFER }
                .sumOf { it.amountBase },
            uscite = trovati.filter { it.amountBase < 0 && it.kind != TxnKind.TRANSFER }
                .sumOf { -it.amountBase },
            quanti = trovati.size,
        )
    }

    /** Legge e setaccia in un colpo solo, per chi chiede una volta sola. */
    fun search(
        filtri: SearchFilters,
        oggi: LocalDate,
        limite: Int = LIMITE,
    ): SearchOutcome {
        if (filtri.vuoti) return SearchOutcome(emptyList(), 0, 0, 0)
        return filtra(index(oggi, filtri.accountIds, filtri.range), filtri, limite)
    }

    private fun corrisponde(
        riga: TxnRow,
        filtri: SearchFilters,
        chiave: String,
        righeDiPersona: Set<String>,
    ): Boolean {
        if (chiave.isNotEmpty() && !contiene(riga, chiave)) return false
        if (filtri.kinds.isNotEmpty() && riga.kind !in filtri.kinds) return false
        if (filtri.tagIds.isNotEmpty() && riga.tags.none { it.id in filtri.tagIds }) return false
        if (filtri.personIds.isNotEmpty() && riga.lineIds.none { it in righeDiPersona }) return false

        // Il giroconto ha due righe che si annullano: il suo importo e' quanto
        // si e' spostato, non zero, altrimenti "da 50 a 100" non ne troverebbe
        // mai nessuno.
        val importo = if (riga.amountBase < 0) -riga.amountBase else riga.amountBase
        if (filtri.minAmount != null && importo < filtri.minAmount) return false
        if (filtri.maxAmount != null && importo > filtri.maxAmount) return false
        return true
    }

    /**
     * Dove si cerca il testo: la nota, la categoria, il conto e i tag.
     *
     * Non solo la nota: cercando "farmacia" si vogliono anche le spese che
     * stanno nella categoria Farmacia e che come nota hanno il nome del
     * negozio, che sono la maggior parte.
     */
    private fun contiene(riga: TxnRow, chiave: String): Boolean =
        perCercare(riga.note.orEmpty()).contains(chiave) ||
            perCercare(riga.categoryName.orEmpty()).contains(chiave) ||
            perCercare(riga.accountName).contains(chiave) ||
            riga.tags.any { perCercare(it.name).contains(chiave) }

    private companion object {
        /**
         * Oltre questi non si disegna.
         *
         * Chi ha ottenuto milleduecento risultati non li sta leggendo: sta
         * cercando male, e va detto invece di fargli scorrere cinque anni.
         */
        const val LIMITE = 300
    }
}
