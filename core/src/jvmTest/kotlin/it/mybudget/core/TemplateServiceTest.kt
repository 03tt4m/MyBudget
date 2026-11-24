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
}
