package it.mybudget.core

import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.importer.CategoryMapping
import it.mybudget.core.importer.ImportAnalyzer
import it.mybudget.core.importer.ImportPlan
import it.mybudget.core.importer.ImportRunner
import it.mybudget.core.importer.ImportWarning
import it.mybudget.core.importer.LegacyXlsxParser
import it.mybudget.core.setup.LedgerService
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * L'import fatto girare sul file vero, quando c'e'.
 *
 * Il file contiene cinque anni di movimenti personali e non puo' stare nella
 * repository: se manca, questi controlli si saltano invece di fallire. Il
 * campione inventato copre gli stessi meccanismi ed e' quello che gira sempre.
 */
class ImportStoricoRealeTest {

    private val storico = File("src/jvmTest/resources/storico-esempio.xlsx")
    private val disponibile get() = storico.isFile

    private fun prepara(): Pair<MyBudgetDb, String> {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(NOW).id
        return db to ledgerId
    }

    @Test
    fun `i 2421 movimenti veri entrano tutti, e i conti sono venti`() {
        if (!disponibile) return
        val parsed = LegacyXlsxParser().parse(storico)

        assertEquals(1_503, parsed.movements.count { !it.income }, "spese")
        assertEquals(596, parsed.movements.count { it.income }, "entrate")
        assertEquals(322, parsed.transfers.size, "bonifici")
        assertEquals(
            emptyList(), parsed.skipped,
            "nessuna riga del file vero deve risultare illeggibile",
        )

        val (db, ledgerId) = prepara()
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(parsed)
        assertEquals(20, anteprima.accounts.size, "venti conti distinti")
        assertEquals("2021-08-15", anteprima.firstDate)
        assertEquals("2026-08-01", anteprima.lastDate)

        // Al centesimo, ricontati sul foglio con aritmetica esatta.
        assertEquals(3_784_206, anteprima.totalExpenses, "37.842,06 EUR di uscite")
        assertEquals(3_834_999, anteprima.totalIncomes, "38.349,99 EUR di entrate")
    }

    @Test
    fun `l'anteprima trova tutte le insidie note del file vero`() {
        if (!disponibile) return
        val parsed = LegacyXlsxParser().parse(storico)
        val (db, ledgerId) = prepara()
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(parsed)
        val tipi = anteprima.warnings.map { it.kind }.toSet()

        listOf(
            ImportWarning.Kind.MISSING_OPENING_BALANCE,
            ImportWarning.Kind.MANUAL_SPLIT,
            ImportWarning.Kind.ORPHAN_ACCOUNT,
            ImportWarning.Kind.FOREIGN_CURRENCY,
        ).forEach { atteso ->
            assertTrue(atteso in tipi, "manca l'avviso $atteso")
        }

        // Intesa Sanpaolo e' il caso da manuale: senza saldo iniziale chiude a
        // meno 2.970 euro.
        val saldi = anteprima.warnings.first { a ->
            a.kind == ImportWarning.Kind.MISSING_OPENING_BALANCE
        }
        assertTrue(
            saldi.details.any { it.contains("Intesa Sanpaolo") },
            "Intesa Sanpaolo doveva risultare fra i conti senza saldo iniziale",
        )

        // Il conto "Dollari" compare in sei spese e mai in entrata.
        val orfani = anteprima.warnings.first { a ->
            a.kind == ImportWarning.Kind.ORPHAN_ACCOUNT
        }
        assertTrue(orfani.details.any { it.trim() == "Dollari" })
    }

    @Test
    fun `l'import completo scrive tutto e i totali reggono`() {
        if (!disponibile) return
        val parsed = LegacyXlsxParser().parse(storico)
        val (db, ledgerId) = prepara()
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(parsed)

        val piano = ImportPlan(
            accountTypes = anteprima.accounts.associate { it.name to it.suggestedType }
        )
        val esito = ImportRunner(db, ledgerId) { NOW }.run(parsed, piano, storico.name)

        assertEquals(20, esito.accountsCreated)
        assertEquals(0, esito.skipped)
        assertTrue(esito.splitsMerged > 0, "gli acquisti spezzati a mano vanno uniti")

        val transazioni = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList()
        // I 2.099 movimenti diventano 2.074 transazioni perche' 25 coppie
        // spezzate a mano si uniscono; i 322 giroconti restano tali.
        assertEquals(25, esito.splitsMerged)
        assertEquals(2_099 - 25 + 322, transazioni.size)

        // L'invariante che conta: nessuna riga del foglio si perde per strada.
        val righe = transazioni.flatMap { db.txnQueries.selectLinesOfTxn(it.id).executeAsList() }
        assertEquals(
            2_099 + parsed.transfers.size * 2, righe.size,
            "ogni movimento una riga, ogni giroconto due",
        )

        // Uscite meno entrate, al centesimo, come calcolato sul foglio.
        val totale = righe.sumOf { it.amount_base }
        assertEquals(
            anteprima.totalIncomes - anteprima.totalExpenses, totale,
            "in valuta base i giroconti non spostano il totale",
        )
    }

    @Test
    fun `gli acquisti online finiscono nelle categorie vere col tag del negozio`() {
        if (!disponibile) return
        val parsed = LegacyXlsxParser().parse(storico)
        val (db, ledgerId) = prepara()
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(parsed)
        ImportRunner(db, ledgerId) { NOW }.run(
            parsed,
            ImportPlan(anteprima.accounts.associate { it.name to it.suggestedType }),
            storico.name,
        )

        val conTag = db.categoryQueries.selectAllTags(ledgerId).executeAsList()
            .first { it.name == "amazon" }
        val transazioni = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList()
        val conAmazon = transazioni.count { txn ->
            db.txnQueries.tagsOfTxn(txn.id).executeAsList().any { it.id == conTag.id }
        }
        assertTrue(conAmazon > 150, "quasi duecento acquisti Amazon devono avere il tag: $conAmazon")

        // Quelli senza dettaglio nel commento restano nella lista di lavoro
        // invece di essere indovinati.
        val daFare = Ids.scoped(ledgerId, CategoryMapping.UNCATEGORISED)
        val nonCategorizzati = transazioni.count { txn ->
            db.txnQueries.selectLinesOfTxn(txn.id).executeAsList().any { it.category_id == daFare }
        }
        assertTrue(
            nonCategorizzati in 40..90,
            "attesi una sessantina di acquisti senza dettaglio, trovati $nonCategorizzati",
        )
    }

    @Test
    fun `annullare l'import completo riporta il database a com'era`() {
        if (!disponibile) return
        val parsed = LegacyXlsxParser().parse(storico)
        val (db, ledgerId) = prepara()
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(parsed)
        val runner = ImportRunner(db, ledgerId) { NOW }
        val esito = runner.run(
            parsed,
            ImportPlan(anteprima.accounts.associate { it.name to it.suggestedType }),
            storico.name,
        )

        val rimosse = runner.revert(esito.batchId)
        assertEquals(esito.transactions, rimosse)

        assertEquals(
            0,
            db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
                .executeAsList().size,
        )
        db.viewsQueries.accountBalance(ledgerId).executeAsList().forEach {
            assertEquals(0, it.balance, "il saldo di ${it.account_id} doveva tornare a zero")
        }
    }

    private companion object {
        const val NOW = 1_756_000_000_000L
    }
}
