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
import it.mybudget.core.importer.ParsedRow
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * L'import provato sul campione inventato, che contiene di proposito tutte le
 * insidie trovate nel file vero.
 */
class ImportTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private val now = 1_756_000_000_000L

    private val campione = File("src/jvmTest/resources/storico-campione.xlsx")

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
    }

    private fun leggi() = LegacyXlsxParser().parse(campione)

    private fun importa(plan: ImportPlan? = null): it.mybudget.core.importer.ImportOutcome {
        val parsed = leggi()
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(parsed)
        val piano = plan ?: ImportPlan(
            accountTypes = anteprima.accounts.associate { it.name to it.suggestedType }
        )
        return ImportRunner(db, ledgerId) { now }.run(parsed, piano, campione.name)
    }

    @Test
    fun `il file viene letto senza librerie esterne`() {
        val parsed = leggi()

        assertEquals(listOf("Spese", "Entrate", "Bonifici"), parsed.sheetsFound)
        assertEquals(12, parsed.movements.count { !it.income })
        assertEquals(5, parsed.movements.count { it.income })
        assertEquals(4, parsed.transfers.size)
        assertTrue(parsed.skipped.isEmpty(), "nessuna riga doveva essere scartata: ${parsed.skipped}")
    }

    @Test
    fun `le date formattate da Excel tornano come date e non come numeri seriali`() {
        val parsed = leggi()
        val prima = parsed.movements.first()

        assertEquals("2024-01-05", prima.date)
        assertTrue(parsed.rows.all { Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(it.date) })
    }

    @Test
    fun `gli importi arrivano in centesimi senza perdere niente`() {
        val parsed = leggi()
        val spesa = parsed.movements.first { it.note == "Spesa Eurospin" }

        assertEquals(3_420, spesa.amountBase)
        assertEquals("EUR", spesa.accountCurrency)

        val estera = parsed.movements.first { it.note == "Cena in viaggio" }
        assertEquals(958, estera.amountBase, "9,58 euro")
        assertEquals(973, estera.amountAccount, "9,73 dollari")
        assertEquals("USD", estera.accountCurrency)
    }

    @Test
    fun `l'anteprima trova i conti e propone un tipo sensato`() {
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(leggi())
        val perNome = anteprima.accounts.associateBy { it.name }

        assertEquals("cash", perNome.getValue("Contanti").suggestedType)
        assertEquals("savings", perNome.getValue("Risparmi").suggestedType)
        assertEquals("foreign", perNome.getValue("Conto Estero").suggestedType)
        assertEquals("store", perNome.getValue("Credito Negozio").suggestedType)
        assertEquals("bank", perNome.getValue("Conto Principale").suggestedType)
    }

    @Test
    fun `l'anteprima segnala i conti che vanno sotto zero`() {
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(leggi())
        val avviso = anteprima.warnings.firstOrNull {
            it.kind == ImportWarning.Kind.MISSING_OPENING_BALANCE
        }

        assertNotNull(avviso, "senza saldo iniziale qualche conto deve risultare negativo")
        assertTrue(avviso.details.isNotEmpty())
    }

    @Test
    fun `l'anteprima riconosce lo spazio finale nel nome di un conto`() {
        // Nel file vero c'e' "PayPal " con lo spazio: due conti che sembrano
        // uno solo, e nessuno se ne accorge guardando l'elenco.
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(leggi())
        val nomi = anteprima.accounts.map { it.name }
        assertTrue(nomi.any { it != it.trim() }, "il campione contiene \"PayPal \" con spazio")
    }

    @Test
    fun `l'anteprima riconosce gli acquisti spezzati a mano`() {
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(leggi())
        val avviso = anteprima.warnings.firstOrNull { it.kind == ImportWarning.Kind.MANUAL_SPLIT }

        assertNotNull(avviso, "il campione contiene un acquisto (1/2) + (2/2)")
    }

    @Test
    fun `l'anteprima segnala i movimenti in valuta estera`() {
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(leggi())
        val avviso = anteprima.warnings.firstOrNull { it.kind == ImportWarning.Kind.FOREIGN_CURRENCY }

        assertNotNull(avviso)
        assertTrue(avviso.message.contains("USD"))
    }

    @Test
    fun `l'import scrive tutto e unisce lo split in una transazione sola`() {
        val esito = importa()

        // 17 movimenti meno una coppia unita, piu' 4 giroconti.
        assertEquals(16 + 4, esito.transactions)
        assertEquals(1, esito.splitsMerged)
        assertEquals(0, esito.skipped)

        val tutte = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList()
        assertEquals(20, tutte.size)

        val router = tutte.first { it.note?.contains("Router") == true }
        val righe = db.txnQueries.selectLinesOfTxn(router.id).executeAsList()
        assertEquals(2, righe.size, "l'acquisto spezzato diventa una transazione a due righe")
        assertEquals(-8_499, righe.sumOf { it.amount_base }, "84,99 euro in tutto")
        assertEquals(2, righe.map { it.account_id }.toSet().size, "su due conti diversi")
    }

    @Test
    fun `i giroconti fanno somma zero e non creano denaro dal nulla`() {
        importa()
        val giroconti = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList().filter { it.kind == TxnKind.TRANSFER.code }

        assertEquals(4, giroconti.size)
        giroconti.forEach { g ->
            val righe = db.txnQueries.selectLinesOfTxn(g.id).executeAsList()
            assertEquals(2, righe.size)
            assertEquals(0, righe.sumOf { it.amount_base }, "giroconto ${g.id} non a somma zero")
        }
    }

    @Test
    fun `il cambio valuta conserva sia l'importo estero sia quello in euro`() {
        importa()
        val cambio = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList().first { it.note?.contains("Cambio euro dollari") == true }
        val righe = db.txnQueries.selectLinesOfTxn(cambio.id).executeAsList()

        val entrata = righe.first { it.amount > 0 }
        assertEquals(5_000, entrata.amount, "50 dollari sul conto estero")
        assertEquals("USD", entrata.currency)
        assertEquals(5_037, entrata.amount_base, "50,37 euro in valuta base")
        assertNotNull(entrata.applied_rate, "il tasso applicato va conservato")
    }

    @Test
    fun `la perdita di cassa finisce nella categoria di sistema`() {
        importa()
        val perdita = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList().first { it.note == "Perdita non registrata" }
        val riga = db.txnQueries.selectLinesOfTxn(perdita.id).executeAsList().single()

        assertEquals(Ids.scoped(ledgerId, CategoryMapping.CASH_ADJUSTMENT), riga.category_id)
    }

    @Test
    fun `gli acquisti online prendono il tag del negozio`() {
        importa()
        val amazon = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList().first { it.note?.contains("Router") == true }

        val tag = db.txnQueries.tagsOfTxn(amazon.id).executeAsList().map { it.name }
        assertTrue("amazon" in tag, "il negozio diventa un tag, non una categoria")

        val temu = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList().first { it.note == "Acquisto Temu" }
        assertTrue("temu" in db.txnQueries.tagsOfTxn(temu.id).executeAsList().map { it.name })
    }

    @Test
    fun `un acquisto online senza dettaglio finisce nella lista di lavoro`() {
        importa()
        val temu = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList().first { it.note == "Acquisto Temu" }
        val riga = db.txnQueries.selectLinesOfTxn(temu.id).executeAsList().single()

        assertEquals(
            Ids.scoped(ledgerId, CategoryMapping.UNCATEGORISED),
            riga.category_id,
            "\"Acquisto Temu\" non dice cosa sia stato comprato: non va indovinato",
        )
    }

    @Test
    fun `il commento indirizza la spesa nella sottocategoria giusta`() {
        importa()
        val tutte = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE).executeAsList()

        fun categoriaDi(nota: String): String? = tutte.first { it.note == nota }
            .let { db.txnQueries.selectLinesOfTxn(it.id).executeAsList().first().category_id }

        assertEquals(Ids.scoped(ledgerId, "alimentari-spesa-supermercato"), categoriaDi("Spesa Eurospin"))
        assertEquals(Ids.scoped(ledgerId, "bar-e-ristoranti-caffetteria"), categoriaDi("Caffè al bar"))
        assertEquals(Ids.scoped(ledgerId, "trasporti-treno"), categoriaDi("Biglietto treno"))
        assertEquals(Ids.scoped(ledgerId, "mezzi-di-trasporto-carburante"), categoriaDi("Pieno benzina"))
    }

    @Test
    fun `i saldi dei conti tornano dopo l'import`() {
        importa()
        val saldi = db.viewsQueries.accountBalance(ledgerId).executeAsList()
        val conti = db.accountQueries.selectAllAccounts(ledgerId).executeAsList().associateBy { it.id }

        val perNome = saldi.associate { conti.getValue(it.account_id).name to it.balance }

        // Contanti: +100 dal prelievo, -1,20 caffè, -5,00 perdita = 93,80
        assertEquals(9_380, perNome.getValue("Contanti"))
        // Risparmi: +250 giroconto, +1,35 interessi, -80 rientro = 171,35
        assertEquals(17_135, perNome.getValue("Risparmi"))

        // I saldi stanno ognuno nella valuta del proprio conto, e sommarli
        // fra loro sarebbe addizionare euro e dollari. Il totale confrontabile
        // si ottiene dagli importi in valuta base.
        assertEquals(
            setOf("EUR", "USD"),
            conti.values.map { it.currency }.toSet(),
            "il conto estero deve nascere in dollari",
        )

        val righe = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList()
            .flatMap { db.txnQueries.selectLinesOfTxn(it.id).executeAsList() }

        val entrate = 30_000L + 4_000 + 30_000 + 135 + 1_299
        val uscite = 3_420L + 120 + 2_994 + 5_505 + 1_250 + 958 + 3_044 + 1_800 + 500 + 2_210 + 1_500 + 6_200
        assertEquals(
            entrate - uscite,
            righe.sumOf { it.amount_base },
            "in valuta base il totale e' entrate meno uscite: i giroconti non spostano niente",
        )

        assertEquals(
            5_000 - 973 - 3_125, perNome.getValue("Conto Estero"),
            "il conto in dollari tiene i suoi dollari, non il controvalore in euro",
        )
    }

    @Test
    fun `annullare un import lo toglie tutto, e lo storico resta a testimoniarlo`() {
        val esito = importa()
        val runner = ImportRunner(db, ledgerId) { now }

        val prima = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList().size
        assertEquals(20, prima)

        val rimosse = runner.revert(esito.batchId)
        assertEquals(20, rimosse)

        val dopo = db.txnQueries.selectTxnsBetween(ledgerId, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList().size
        assertEquals(0, dopo, "nessuna transazione viva")

        db.viewsQueries.accountBalance(ledgerId).executeAsList().forEach {
            assertEquals(0, it.balance, "i saldi tornano a zero")
        }

        val lotto = db.importBatchQueries.selectBatches(ledgerId).executeAsList().single()
        assertNotNull(lotto.reverted_at, "il lotto resta, marcato come annullato")
    }

    @Test
    fun `un secondo import identico viene segnalato come probabile duplicato`() {
        importa()
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(leggi())

        assertNotNull(
            anteprima.warnings.firstOrNull { it.kind == ImportWarning.Kind.POSSIBLE_DUPLICATES },
            "reimportare lo stesso file deve far scattare un avviso",
        )
    }

    @Test
    fun `un file che non e' un export riconosciuto non fa danni`() {
        val vuoto = File.createTempFile("finto", ".xlsx").apply { writeText("non sono un foglio") }
        try {
            val parsed = runCatching { LegacyXlsxParser().parse(vuoto) }
            assertTrue(
                parsed.isFailure || parsed.getOrNull()?.rows?.isEmpty() == true,
                "un file non valido non deve produrre righe inventate",
            )
        } finally {
            vuoto.delete()
        }
    }

    @Test
    fun `le date italiane e i formati numerici misti si leggono lo stesso`() {
        val parser = LegacyXlsxParser()

        assertEquals("2024-03-09", parser.normalizzaData("09/03/2024"))
        assertEquals("2024-03-09", parser.normalizzaData("9-3-24"))
        assertEquals("2024-03-09", parser.normalizzaData("2024-03-09T10:30"))
        assertNull(parser.normalizzaData("non una data"))

        assertEquals(123_456, parser.leggiImporto("1.234,56"))
        assertEquals(123_456, parser.leggiImporto("1234.56"))
        assertEquals(480, parser.leggiImporto("4.8"))
        assertEquals(5, parser.leggiImporto("0,05"))
        assertNull(parser.leggiImporto(""))
    }
}
