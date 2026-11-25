package it.mybudget.next

import it.mybudget.ui.*

import it.mybudget.core.Ids
import it.mybudget.core.account.AccountService
import it.mybudget.core.home.TxnRow
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.core.db.openDatabase
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.HomeSummary
import it.mybudget.core.home.Period
import it.mybudget.core.model.LineDirection
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.next.dati.LedgerStore
import it.mybudget.next.dati.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * La fotografia in memoria deve dare gli stessi numeri del database: è la
 * garanzia che riscrivere le viste non cambia nessuna cifra.
 */
class SnapshotTest {
    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var home: HomeRepository
    private lateinit var store: LedgerStore
    private val scope = CoroutineScope(Job())
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        home = HomeRepository(db, ledgerId)
        store = LedgerStore(db, ledgerId, scope)
        conto("A_BANCA", "Conto Principale", "bank")
        conto("A_CONTANTI", "Contanti", "cash")
    }

    @AfterTest
    fun tearDown() = scope.cancel()

    @Test
    fun `il riepilogo in memoria coincide con quello del database`() {
        spesa("2026-08-03", "Spesa Conad", 3_420, "alimentari-spesa-supermercato")
        spesa("2026-08-12", "Frutta", 800, "alimentari-altro-cibo")
        spesa("2026-08-14", "Caffè", 120, "bar-e-ristoranti-caffetteria", conto = "A_CONTANTI")
        spesa("2026-07-20", "Cena", 4_500, "bar-e-ristoranti-ristorante")
        entrata("2026-08-27", "Stipendio", 150_000, "in-contributi-famiglia")
        rettifica("2026-08-15", "Contati meno", 500)
        giroconto("2026-08-10", "Prelievo", 20_000)
        // Una spesa divisa fra due famiglie: due righe, una transazione.
        diviso("2026-08-18", "Spesa e bar", "alimentari-spesa-supermercato" to 2_000, "bar-e-ristoranti-caffetteria" to 700)

        val snapshot = runBlocking { store.leggiOra() }
        val periodi = Period.entries.map { it.range(oggi) } +
            DateRange(LocalDate(2026, 8, 5), LocalDate(2026, 8, 15))
        val filtri = listOf(emptySet(), setOf("A_BANCA"), setOf("A_CONTANTI"), setOf("A_BANCA", "A_CONTANTI"))

        val servizioConti = AccountService(db, ledgerId)
        for (periodo in periodi) for (filtro in filtri) {
            assertUguali(home.summary(periodo, filtro), snapshot.riepilogo(periodo, filtro), "$periodo $filtro")
            assertViste(home, servizioConti, snapshot, periodo, filtro, "$periodo $filtro")
        }
    }

    @Test
    fun `i movimenti di una famiglia comprendono le sottocategorie e le voci divise`() {
        spesa("2026-08-03", "Spesa Conad", 3_420, "alimentari-spesa-supermercato")
        spesa("2026-08-12", "Frutta", 800, "alimentari-altro-cibo")
        diviso("2026-08-18", "Spesa e bar", "alimentari-spesa-supermercato" to 2_000, "bar-e-ristoranti-caffetteria" to 700)

        val snapshot = runBlocking { store.leggiOra() }
        val alimentari = Ids.scoped(ledgerId, "alimentari")
        val righe = snapshot.movimenti(Period.MONTH.range(oggi), alimentari)

        assertEquals(setOf("Spesa Conad", "Frutta", "Spesa e bar"), righe.map { it.note }.toSet())
        // Dentro la famiglia, la spesa divisa porta solo la sua voce: 20 euro, non 27.
        assertEquals(-2_000, righe.first { it.note == "Spesa e bar" }.amountBase)
        // E nella vista per famiglia compare in tutte e due, ognuna con la sua parte.
        val perFamiglia = snapshot.movimentiPerFamiglia(Period.MONTH.range(oggi))
        val bar = perFamiglia[Ids.scoped(ledgerId, "bar-e-ristoranti")]!!
        assertEquals(-700, bar.single { it.note == "Spesa e bar" }.amountBase)
    }

    @Test
    fun `un registro vuoto non salta`() {
        val snapshot = runBlocking { store.leggiOra() }
        val r = snapshot.riepilogo(Period.MONTH.range(oggi))
        assertEquals(0, r.expense)
        assertTrue(r.expenseByCategory.isEmpty())
        assertEquals(0, Snapshot.Vuoto.riepilogo(Period.MONTH.range(oggi)).movements)
    }

    @Test
    fun `una scrittura seguita da invalida arriva nella fotografia`() {
        spesa("2026-08-03", "Spesa", 1_000, "alimentari-spesa-supermercato")
        store.invalida()
        val atteso = 1_000L
        val inizio = System.currentTimeMillis()
        // La ricarica parte da sola fuori dal thread: si aspetta che arrivi.
        while (store.snapshot.value.riepilogo(Period.MONTH.range(oggi)).expense != atteso) {
            check(System.currentTimeMillis() - inizio < 5_000) { "la fotografia non si è aggiornata" }
            Thread.sleep(10)
        }
    }

    /** Opzionale: il confronto sul database reale, su una copia (variabile `MYBUDGET_DB_COPIA`). */
    @Test
    fun `sul database reale i numeri coincidono per ogni periodo`() {
        val copia = System.getenv("MYBUDGET_DB_COPIA") ?: return
        val reale = openDatabase(DriverFactory(), copia)
        val id = reale.ledgerQueries.selectLedgers().executeAsList().first().id
        val repo = HomeRepository(reale, id)
        val snapshot = runBlocking { LedgerStore(reale, id, scope).leggiOra() }
        var confronti = 0
        val servizioConti = AccountService(reale, id)
        val conti = reale.accountQueries.selectAllAccounts(id).executeAsList().map { it.id }
        val filtri = listOf(emptySet(), setOf(conti.first()), conti.take(3).toSet())
        for (p in Period.entries) for (offset in 0 downTo -24) {
            val range = p.range(oggi, offset)
            assertUguali(repo.summary(range), snapshot.riepilogo(range), "$p/$offset")
            // Le viste più pesanti si confrontano su un campione di periodi.
            if (offset % 6 == 0) for (filtro in filtri) {
                assertViste(repo, servizioConti, snapshot, range, filtro, "$p/$offset $filtro")
            }
            confronti++
        }
        println("CONFRONTI sul database reale: $confronti, righe=${snapshot.righe.size}")

        // Quanto costa la stessa domanda, dal database e dalla fotografia.
        val range = Period.YEAR.range(oggi)
        repeat(5) { repo.summary(range); snapshot.riepilogo(range) } // riscaldamento
        val n = 50
        var t = System.nanoTime(); repeat(n) { repo.summary(range) }
        val dalDatabase = (System.nanoTime() - t) / n / 1_000
        t = System.nanoTime(); repeat(n) { snapshot.riepilogo(range) }
        val dallaMemoria = (System.nanoTime() - t) / n / 1_000
        println("CONFRONTI riepilogo dell'anno: database=$dalDatabase µs, memoria=$dallaMemoria µs")
    }

    /** Movimenti, giroconti e saldo della fotografia contro quelli del database. */
    private fun assertViste(
        repo: HomeRepository, conti: AccountService, snapshot: Snapshot,
        periodo: DateRange, filtro: Set<String>, dove: String,
    ) {
        // A parità di giorno l'ordine può cambiare con le righe senza ora:
        // si confronta il contenuto per movimento e, a parte, che l'ordine
        // resti dal più recente.
        fun List<TxnRow>.perId() = associateBy { it.txnId }

        val attesi = repo.transactions(periodo, accountIds = filtro)
        val trovati = snapshot.movimenti(periodo, accountIds = filtro)
        assertEquals(attesi.perId(), trovati.perId(), "movimenti $dove")
        assertEquals(attesi.size, trovati.size, "numero di movimenti $dove")
        assertTrue(trovati.zipWithNext().all { (a, b) -> a.date >= b.date }, "ordine dal più recente $dove")

        val perFamigliaAttese = repo.transactionsByFamily(periodo, filtro)
        val perFamigliaTrovate = snapshot.movimentiPerFamiglia(periodo, filtro)
        assertEquals(perFamigliaAttese.keys, perFamigliaTrovate.keys, "famiglie $dove")
        for ((k, v) in perFamigliaAttese) assertEquals(v.perId(), perFamigliaTrovate[k]!!.perId(), "famiglia $k $dove")

        assertEquals(
            repo.transfers(periodo, filtro).associateBy { it.txnId },
            snapshot.giroconti(periodo, filtro).associateBy { it.txnId },
            "giroconti $dove",
        )

        val saldoAtteso = conti.balanceFor(filtro)
        val saldoTrovato = snapshot.saldo(filtro)
        assertEquals(saldoAtteso.total, saldoTrovato.total, "saldo $dove")
        assertEquals(saldoAtteso.excluded, saldoTrovato.excluded, "conti esclusi $dove")
    }

    private fun assertUguali(atteso: HomeSummary, trovato: HomeSummary, dove: String) {
        assertEquals(atteso.income, trovato.income, "entrate $dove")
        assertEquals(atteso.expense, trovato.expense, "uscite $dove")
        assertEquals(atteso.movements, trovato.movements, "movimenti $dove")
        // Il confronto è sull'insieme: a parità di importo l'ordine fra due
        // famiglie non è definito, e non è una differenza di numeri.
        assertEquals(
            atteso.expenseByCategory.toSet(), trovato.expenseByCategory.toSet(), "fette uscite $dove",
        )
        assertEquals(
            atteso.incomeByCategory.toSet(), trovato.incomeByCategory.toSet(), "fette entrate $dove",
        )
        assertEquals(
            atteso.expenseByCategory.map { it.amount }, trovato.expenseByCategory.map { it.amount },
            "ordine per importo, uscite $dove",
        )
    }

    // ------------------------------------------------------------ impalcatura

    private fun conto(id: String, nome: String, tipo: String) {
        db.accountQueries.insertAccount(
            it.mybudget.core.db.Account(
                id = id, ledger_id = ledgerId, name = nome,
                type_id = Ids.scoped(ledgerId, tipo), currency = "EUR",
                opening_balance = 0, opening_date = 0, needs_opening_balance = 1,
                counts_liquidity = 1, counts_net_worth = 1,
                archived = 0, archived_at = null, closed = 0, closed_at = null,
                low_balance_alert = null, color = null, icon = null, notes = null,
                sort_order = 0, cached_balance = 0, cached_at = null,
                updated_at = now, deleted_at = null, modified_by = null,
            )
        )
    }

    private fun spesa(data: String, nota: String, centesimi: Long, categoria: String, conto: String = "A_BANCA") =
        movimento(TxnKind.EXPENSE, data, nota, listOf(Triple(conto, categoria, -centesimi)))

    private fun entrata(data: String, nota: String, centesimi: Long, categoria: String) =
        movimento(TxnKind.INCOME, data, nota, listOf(Triple("A_BANCA", categoria, centesimi)))

    private fun rettifica(data: String, nota: String, centesimi: Long) =
        movimento(
            TxnKind.ADJUSTMENT, data, nota,
            listOf(Triple("A_CONTANTI", "altro-rettifiche-di-cassa", -centesimi)),
        )

    private fun diviso(data: String, nota: String, a: Pair<String, Long>, b: Pair<String, Long>) =
        movimento(
            TxnKind.EXPENSE, data, nota,
            listOf(Triple("A_BANCA", a.first, -a.second), Triple("A_BANCA", b.first, -b.second)),
        )

    private fun giroconto(data: String, nota: String, centesimi: Long) =
        movimento(
            TxnKind.TRANSFER, data, nota,
            listOf(Triple("A_BANCA", null, -centesimi), Triple("A_CONTANTI", null, centesimi)),
        )

    private fun movimento(kind: TxnKind, data: String, nota: String, righe: List<Triple<String, String?, Long>>) {
        val id = Ids.new()
        db.txnQueries.insertTxn(
            Txn(id, ledgerId, kind.code, LocalDate.parse(data).toEpochDays().toLong(), null, nota, null, null, null, now, now, null, null)
        )
        righe.forEachIndexed { i, (conto, categoria, importo) ->
            db.txnQueries.insertTxnLine(
                Txn_line(
                    id = Ids.new(), txn_id = id, ledger_id = ledgerId, account_id = conto,
                    category_id = categoria?.let { Ids.scoped(ledgerId, it) },
                    amount = importo, currency = "EUR",
                    amount_base = importo, base_currency = "EUR",
                    applied_rate = null, reference_rate = null,
                    entered_amount = null, entered_currency = null,
                    direction = if (importo < 0) LineDirection.OUT.code else LineDirection.IN.code,
                    line_note = null, sort_order = i.toLong(),
                    updated_at = now, deleted_at = null, modified_by = null,
                )
            )
        }
    }
}
