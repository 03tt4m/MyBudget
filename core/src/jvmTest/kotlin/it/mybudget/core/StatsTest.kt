package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.currency.ExchangeRateService
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.Exchange_rate
import it.mybudget.core.db.openDatabase
import it.mybudget.core.home.DateRange
import it.mybudget.core.model.TxnKind
import it.mybudget.core.net.createHttpClient
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.stats.StatsService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StatsTest {

    private var now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 31)

    @Test
    fun `StatsService calcola correttamente kpis, andamento mensile e ripartizione per categoria`() {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val accountService = AccountService(db, ledgerId, { now }, { oggi })
        val txnService = TransactionService(db, ledgerId) { now }
        val statsService = StatsService(db, ledgerId)

        val resConto = accountService.create(
            AccountDraft(
                name = "Conto Corrente",
                typeId = Ids.scoped(ledgerId, "bank"),
            ),
            OpeningBalance.Declared(100_000, LocalDate(2026, 8, 1)),
        )
        assertTrue(resConto is AccountResult.Saved)
        val contoId = resConto.id

        val categories = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
        val catAlimentari = categories.first { it.kind == "expense" }.id
        val catStipendio = categories.first { it.kind == "income" }.id

        // Spesa 1: -50.00
        val spesa1 = txnService.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE,
                date = LocalDate(2026, 8, 10),
                lines = listOf(LineDraft(accountId = contoId, categoryId = catAlimentari, amount = -5000, note = "Spesa Conad")),
            )
        )
        assertTrue(spesa1 is SaveResult.Saved)

        // Spesa 2: -30.00
        val spesa2 = txnService.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE,
                date = LocalDate(2026, 8, 15),
                lines = listOf(LineDraft(accountId = contoId, categoryId = catAlimentari, amount = -3000, note = "Spesa Coop")),
            )
        )
        assertTrue(spesa2 is SaveResult.Saved)

        // Entrata 1: +1200.00
        val entrata = txnService.save(
            TransactionDraft(
                kind = TxnKind.INCOME,
                date = LocalDate(2026, 8, 27),
                lines = listOf(LineDraft(accountId = contoId, categoryId = catStipendio, amount = 120_000, note = "Stipendio")),
            )
        )
        assertTrue(entrata is SaveResult.Saved)

        val rangeAgosto = DateRange(LocalDate(2026, 8, 1), LocalDate(2026, 8, 31))
        val kpis = statsService.kpis(rangeAgosto)

        assertEquals(120_000L, kpis.totalIncome)
        assertEquals(8_000L, kpis.totalExpense)
        assertEquals(112_000L, kpis.netSavings)
        assertTrue(kpis.savingsRate > 90.0)
        assertEquals(3, kpis.transactionCount)

        // Ripartizione Categorie
        val breakdown = statsService.categoryBreakdown(rangeAgosto, TxnKind.EXPENSE)
        assertEquals(1, breakdown.size)
        assertEquals(8_000L, breakdown[0].amount)
        assertEquals(100.0, breakdown[0].percentage)
        assertEquals(2, breakdown[0].txnCount)

        // Top Transazioni
        val top = statsService.topTransactions(rangeAgosto, TxnKind.EXPENSE, limit = 5)
        assertEquals(2, top.size)
        assertEquals(5_000L, top[0].amount)
        assertEquals("Spesa Conad", top[0].description)

        // Trend mensile
        val trends = statsService.monthlyTrends(months = 6, toDate = oggi)
        assertEquals(6, trends.size)
        val puntoAgosto = trends.last()
        assertEquals(120_000L, puntoAgosto.income)
        assertEquals(8_000L, puntoAgosto.expense)
    }

    @Test
    fun `StatsService non considera i giroconti che falserebbero entrate e uscite`() {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val accountService = AccountService(db, ledgerId, { now }, { oggi })
        val txnService = TransactionService(db, ledgerId) { now }
        val statsService = StatsService(db, ledgerId)

        val conto1 = (accountService.create(
            AccountDraft(name = "Conto Corrente", typeId = Ids.scoped(ledgerId, "bank")),
            OpeningBalance.Declared(100_000, LocalDate(2026, 8, 1)),
        ) as AccountResult.Saved).id

        val conto2 = (accountService.create(
            AccountDraft(name = "Conto Risparmio", typeId = Ids.scoped(ledgerId, "savings")),
            OpeningBalance.Declared(50_000, LocalDate(2026, 8, 1)),
        ) as AccountResult.Saved).id

        val categories = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
        val catAlimentari = categories.first { it.kind == "expense" }.id
        val catStipendio = categories.first { it.kind == "income" }.id

        // 1 spesa reale: -50.00
        txnService.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE,
                date = LocalDate(2026, 8, 10),
                lines = listOf(LineDraft(accountId = conto1, categoryId = catAlimentari, amount = -5000, note = "Cena")),
            )
        )

        // 1 entrata reale: +1000.00
        txnService.save(
            TransactionDraft(
                kind = TxnKind.INCOME,
                date = LocalDate(2026, 8, 20),
                lines = listOf(LineDraft(accountId = conto1, categoryId = catStipendio, amount = 100_000, note = "Stipendio")),
            )
        )

        // 1 GIROCONTO interno consistente: sposta 800.00 da conto1 a conto2 (-800.00 e +800.00)
        txnService.save(
            TransactionDraft(
                kind = TxnKind.TRANSFER,
                date = LocalDate(2026, 8, 25),
                lines = listOf(
                    LineDraft(accountId = conto1, amount = -80_000, note = "Giroconto verso risparmio"),
                    LineDraft(accountId = conto2, amount = 80_000, note = "Giroconto da corrente"),
                ),
            )
        )

        val range = DateRange(LocalDate(2026, 8, 1), LocalDate(2026, 8, 31))
        val kpis = statsService.kpis(range)

        // I giroconti NON devono alterare entrate, uscite o conteggio transazioni:
        // Entrate: 1000.00 esatte (non 1800.00!)
        assertEquals(100_000L, kpis.totalIncome)
        // Uscite: 50.00 esatte (non 850.00!)
        assertEquals(5_000L, kpis.totalExpense)
        // Risparmio netto: 950.00
        assertEquals(95_000L, kpis.netSavings)
        // Conteggio movimenti: 2 (solo la spesa e l'entrata reali, non le righe di giroconto)
        assertEquals(2, kpis.transactionCount)

        // Top spese non deve includere la gamba di uscita del giroconto (800.00)
        val topSpese = statsService.topTransactions(range, TxnKind.EXPENSE)
        assertEquals(1, topSpese.size)
        assertEquals(5_000L, topSpese[0].amount)
        assertEquals("Cena", topSpese[0].description)

        // Trend mensile non deve includere i giroconti
        val trends = statsService.monthlyTrends(months = 1, toDate = LocalDate(2026, 8, 31))
        assertEquals(100_000L, trends.single().income)
        assertEquals(5_000L, trends.single().expense)
    }

    @Test
    fun `un conto in yen si converte tenendo conto dei decimali, non moltiplicando e basta`() {
        // Lo yen non ha decimali: 10000 nella colonna vuol dire diecimila yen
        // veri, non cento. Moltiplicare l'intero per il tasso senza
        // normalizzare prima sbaglierebbe il totale di un fattore cento.
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val accountService = AccountService(db, ledgerId, { now }, { oggi })
        val txnService = TransactionService(db, ledgerId) { now }

        val contoYen = accountService.create(
            AccountDraft(name = "Conto Giappone", typeId = Ids.scoped(ledgerId, "bank"), currency = "JPY"),
            OpeningBalance.Declared(1_000_000, oggi),
        )
        assertTrue(contoYen is AccountResult.Saved)

        db.currencyQueries.upsertRate(
            Exchange_rate(
                rate_date = oggi.toEpochDays().toLong(),
                from_currency = "JPY",
                to_currency = "EUR",
                rate = 0.0061,
                source = "ECB",
                fetched_at = now,
            )
        )
        val exchangeRates = ExchangeRateService(db, createHttpClient())
        val statsService = StatsService(db, ledgerId, exchangeRates)

        val categorie = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
        val catAlimentari = categorie.first { it.kind == "expense" }.id

        val spesa = txnService.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE,
                date = oggi,
                lines = listOf(LineDraft(accountId = contoYen.id, categoryId = catAlimentari, amount = -10_000)),
            )
        )
        assertTrue(spesa is SaveResult.Saved)

        val kpis = statsService.kpis(DateRange(oggi, oggi))

        // 10.000 JPY * 0,0061 = 61,00 EUR = 6100 centesimi. Il bug dava 61
        // (61 centesimi, cento volte meno) moltiplicando l'intero grezzo.
        assertEquals(6_100L, kpis.totalExpense)
    }
}
