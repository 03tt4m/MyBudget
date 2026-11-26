package it.mybudget.next.dati

import it.mybudget.ui.*

import it.mybudget.core.account.AccountService
import it.mybudget.core.currency.ExchangeRateService
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.home.TagLabel
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * La copia in memoria del registro, e il modo di tenerla aggiornata.
 *
 * Il database resta l'unica fonte di verità; qui si legge, mai si scrive.
 * Le scritture passano dai servizi del core, e chi le fa chiama [invalida]:
 * la ricarica parte fuori dal thread dell'interfaccia, e più richieste
 * ravvicinate - una sincronizzazione che scrive cento righe - diventano una
 * lettura sola.
 *
 * Mentre si rilegge, [snapshot] continua a dare la versione di prima: le
 * schermate non vanno mai in attesa, e non vedono mai metà dei dati.
 */
class LedgerStore(
    private val db: MyBudgetDb,
    val ledgerId: String,
    scope: CoroutineScope,
    private val conti: AccountService = AccountService(db, ledgerId),
    private val tassi: ExchangeRateService? = null,
    private val orologio: () -> Long = System::currentTimeMillis,
) {
    private val _snapshot = MutableStateFlow(Snapshot.Vuoto)

    /** La versione più recente letta. Vuota finché non finisce la prima lettura. */
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    private val _caricato = MutableStateFlow(false)

    /** Vero dopo la prima lettura: prima, le schermate mostrano un indicatore. */
    val caricato: StateFlow<Boolean> = _caricato.asStateFlow()

    // CONFLATED: se arrivano dieci richieste mentre se ne sta servendo una,
    // ne basta un'altra sola dopo, non dieci.
    private val richieste = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch(Dispatchers.IO) {
            for (r in richieste) {
                try {
                    _snapshot.value = leggi()
                    _caricato.value = true
                } catch (e: Exception) {
                    // Una lettura andata male lascia la versione di prima: meglio
                    // dati vecchi che una schermata vuota.
                    System.err.println("LedgerStore: lettura fallita: $e")
                }
            }
        }
        invalida(daScrittura = false)
    }

    /**
     * Chi deve sapere che il registro è stato scritto: la sincronizzazione
     * automatica. Si imposta una volta, dal contenitore.
     */
    var dopoScrittura: (() -> Unit)? = null

    /**
     * Qualcosa è cambiato nel database: rileggi.
     *
     * @param daScrittura vero (il caso normale) quando a cambiare è stato
     *   l'utente: avvisa anche [dopoScrittura]. Falso quando la modifica
     *   arriva da fuori - la sincronizzazione stessa, i tassi - e rimandarla
     *   indietro farebbe ripartire un giro dietro l'altro.
     */
    fun invalida(daScrittura: Boolean = true) {
        richieste.trySend(Unit)
        if (daScrittura) dopoScrittura?.invoke()
    }

    /** Legge tutto il registro subito, senza passare dal canale: serve ai test e al benchmark. */
    suspend fun leggiOra(): Snapshot = withContext(Dispatchers.IO) { leggi() }

    /**
     * Liquidità e patrimonio alla fine degli ultimi [mesi] mesi. Resta una
     * lettura a parte e non entra nella fotografia: serve a una sola sezione,
     * e vuole i tassi di cambio di ogni fine mese.
     */
    suspend fun andamento(fino: kotlinx.datetime.LocalDate = oggi(), mesi: Int = 12) =
        withContext(Dispatchers.IO) { conti.andamentoConTassi(fino, mesi) }

    /**
     * Scarica i tassi di cambio mancanti per i conti in valuta estera e, se è
     * arrivato qualcosa, ricarica. Una volta all'avvio, mai nel percorso di
     * una schermata: prima partiva a ogni cambio di revisione.
     */
    suspend fun aggiornaTassi() = withContext(Dispatchers.IO) {
        val servizio = tassi ?: return@withContext
        val panoramica = conti.overview()
        val esteri = panoramica.all.filter { it.currency != panoramica.baseCurrency }.map { it.currency }.toSet()
        if (esteri.isNotEmpty()) {
            servizio.aggiornaTassiValute(esteri, panoramica.baseCurrency)
            invalida(daScrittura = false)
        }
    }

    private fun leggi(): Snapshot {
        val inizio = orologio()
        // Stesso ordine di `linesBetween`: data, poi ora, poi creazione. La
        // query dà già data e creazione; l'ora si sistema qui con un
        // ordinamento stabile, e i movimenti senza ora vanno in fondo al giorno
        // come fa SQLite con i NULL in ordine decrescente.
        val righe = db.txnQueries.allLines(ledgerId).executeAsList()
            .sortedWith(
                compareByDescending<it.mybudget.core.db.AllLines> { it.txnDate }
                    .thenComparator { a, b -> compareOra(b.txnTime, a.txnTime) }
            )
            .map {
                Riga(
                    lineId = it.lineId,
                    txnId = it.txnId,
                    accountId = it.accountId,
                    categoryId = it.categoryId,
                    amount = it.amount,
                    currency = it.currency,
                    amountBase = it.amountBase,
                    kind = TxnKind.from(it.kind),
                    date = it.txnDate,
                    note = it.note,
                )
            }
        val elencoConti = db.accountQueries.selectAllAccounts(ledgerId).executeAsList()
        val categorie = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()

        val panoramica = conti.overview()
        val oggi = oggi()
        val base = panoramica.baseCurrency
        val saldoInBase = panoramica.all.associate { conto ->
            conto.id to when {
                conto.currency == base -> conto.balance
                else -> tassi?.cached(oggi, conto.currency, base)
                    ?.let { tassi.convert(conto.balance, it, conto.currency, base) }
            }
        }
        val simboli = conti.currencies().associate { it.code to (it.symbol ?: it.code) }
        val tag = db.txnQueries.tagsOfTxnsBetween(ledgerId, 0L, 10_000_000L).executeAsList()
            .groupBy({ it.txnId }, { TagLabel(it.tagId, it.name, it.color) })

        val fine = orologio()
        return Snapshot(
            righe = righe,
            conti = elencoConti,
            categorie = categorie,
            panoramica = panoramica,
            saldoInBase = saldoInBase,
            simboli = simboli,
            tagPerTxn = tag,
            letta = fine,
            costoLettura = fine - inizio,
        )
    }

    /** Confronto crescente fra due ore, con l'assenza di un'ora come valore più piccolo (come SQLite). */
    private fun compareOra(a: Long?, b: Long?): Int = when {
        a == null && b == null -> 0
        a == null -> -1
        b == null -> 1
        else -> a.compareTo(b)
    }
}
