package it.mybudget.core

import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.Modifiche
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.setup.LedgerService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModificheTest {

    @Test
    fun `una scrittura qualsiasi fa salire la versione, una lettura no`() {
        val driver = DriverFactory().create(null)
        val db = MyBudgetDb(driver)
        val modifiche = Modifiche(driver)

        val prima = modifiche.versione.value
        val ledgerId = LedgerService(db).currentLedger(1_756_000_000_000L).id
        val dopoScrittura = modifiche.versione.value
        assertTrue(dopoScrittura > prima, "creare il registro e' una scrittura")

        db.ledgerQueries.selectLedgers().executeAsList()
        db.categoryQueries.selectAllTags(ledgerId).executeAsList()
        assertEquals(dopoScrittura, modifiche.versione.value)
    }

    @Test
    fun `le tabelle della sincronizzazione non fanno rileggere le schermate`() {
        val driver = DriverFactory().create(null)
        val db = MyBudgetDb(driver)
        val modifiche = Modifiche(driver)

        val prima = modifiche.versione.value
        db.ledgerQueries.svuotaSyncOutbox()
        db.ledgerQueries.svuotaSyncAck()
        db.ledgerQueries.svuotaDevice()
        assertEquals(prima, modifiche.versione.value)
    }
}
