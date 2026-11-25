package it.mybudget.core

import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.setup.ResetService
import it.mybudget.core.txn.TemplateDraft
import it.mybudget.core.txn.TemplateService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TemplateServiceTest {
    private val now = 1_756_000_000_000L

    @Test
    fun `si salvano, i piu' usati vengono prima, si eliminano`() {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val modelli = TemplateService(db, ledgerId) { now }
        val categoria = Ids.scoped(ledgerId, "bar-e-ristoranti-ristorante")

        assertNull(modelli.salva(TemplateDraft(name = " ", kind = TxnKind.EXPENSE)))
        val affitto = modelli.salva(TemplateDraft(name = "Affitto", kind = TxnKind.EXPENSE, amount = 50_000))!!
        val caffe = modelli.salva(TemplateDraft(name = "Caffè", kind = TxnKind.EXPENSE, categoryId = categoria, amount = 120))!!
        modelli.usa(caffe); modelli.usa(caffe)

        assertEquals(listOf("Caffè", "Affitto"), modelli.modelli().map { it.name })
        assertEquals(categoria, modelli.modelli().first().categoryId)

        modelli.elimina(affitto)
        assertEquals(listOf("Caffè"), modelli.modelli().map { it.name })
    }

    @Test
    fun `svuotare il registro porta via anche i modelli senza violare le chiavi esterne`() {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        TemplateService(db, ledgerId) { now }.salva(
            TemplateDraft(name = "Caffè", kind = TxnKind.EXPENSE, categoryId = Ids.scoped(ledgerId, "bar-e-ristoranti-ristorante"))
        )
        ResetService(db) { now }.svuotaTutto(sessione = null)
        assertEquals(0L, db.templateQueries.selectTemplates(ledgerId).executeAsList().size.toLong())
    }

    @Test
    fun `un modello viaggia, l'adattatore lo legge e lo riscrive identico su un altro registro`() {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val categoria = Ids.scoped(ledgerId, "bar-e-ristoranti-ristorante")
        val id = TemplateService(db, ledgerId) { now }.salva(
            TemplateDraft(name = "Caffè", kind = TxnKind.EXPENSE, categoryId = categoria, amount = 120)
        )!!
        val adattatore = it.mybudget.core.sync.AdattatoreModelli(db, ledgerId)
        val record = adattatore.leggi(id)!!

        // Un modello che punta a una categoria non ancora arrivata aspetta.
        val altro = openDatabase(DriverFactory())
        val altroLedger = LedgerService(altro).currentLedger(now).id
        val ricevuto = record.copy(fields = record.fields + ("category_id" to it.mybudget.core.sync.SyncValue.Testo("non-ancora")))
        kotlin.test.assertFalse(it.mybudget.core.sync.AdattatoreModelli(altro, altroLedger).scrivi(ricevuto))

        kotlin.test.assertTrue(adattatore.scrivi(record))
        assertEquals(record, adattatore.leggi(id))
    }

    @Test
    fun `il ripristino da backup con dei modelli non viola le chiavi esterne e li riporta`() {
        val db1 = openDatabase(DriverFactory())
        val ledger1 = LedgerService(db1).currentLedger(now).id
        TemplateService(db1, ledger1) { now }.salva(
            TemplateDraft(name = "Caffè", kind = TxnKind.EXPENSE, categoryId = Ids.scoped(ledger1, "bar-e-ristoranti-ristorante"))
        )
        val json = it.mybudget.core.export.BackupService(db1, ledger1) { now }.generaBackup()

        // Il dispositivo che ripristina ha gia' un suo modello su una sua categoria.
        val db2 = openDatabase(DriverFactory())
        val ledger2 = LedgerService(db2).currentLedger(now).id
        TemplateService(db2, ledger2) { now }.salva(
            TemplateDraft(name = "Vecchio", kind = TxnKind.EXPENSE, categoryId = Ids.scoped(ledger2, "bar-e-ristoranti-ristorante"))
        )
        it.mybudget.core.export.BackupService(db2, ledger2) { now }.ripristinaDaJson(json)

        assertEquals(listOf("Caffè"), TemplateService(db2, ledger2) { now }.modelli().map { it.name })
    }

    @Test
    fun `un modello con un tipo sconosciuto si salta invece di far cadere l'editor`() {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val modelli = TemplateService(db, ledgerId) { now }
        val id = modelli.salva(TemplateDraft(name = "Dal futuro", kind = TxnKind.EXPENSE))!!
        // Come arriverebbe dalla sincronizzazione, scritto da una versione futura.
        val adattatore = it.mybudget.core.sync.AdattatoreModelli(db, ledgerId)
        val record = adattatore.leggi(id)!!
        adattatore.scrivi(record.copy(fields = record.fields + ("kind" to it.mybudget.core.sync.SyncValue.Testo("futuro"))))

        assertEquals(emptyList(), modelli.modelli())
    }
}

