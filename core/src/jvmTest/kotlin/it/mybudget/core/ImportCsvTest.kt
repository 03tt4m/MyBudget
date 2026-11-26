package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountService
import it.mybudget.core.category.CategoryService
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.openDatabase
import it.mybudget.core.importer.FormatoData
import it.mybudget.core.importer.ImportCsvService
import it.mybudget.core.importer.MappaturaCsv
import it.mybudget.core.importer.indovinaMappatura
import it.mybudget.core.importer.leggiCsv
import it.mybudget.core.importer.leggiImportoCsv
import it.mybudget.core.importer.righeDa
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SuggestionService
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImportCsvTest {

    @Test
    fun `gli importi si leggono come li scrivono le banche`() {
        assertEquals(123456, leggiImportoCsv("1.234,56"))
        assertEquals(-1250, leggiImportoCsv("-12.50"))
        assertEquals(1200, leggiImportoCsv("€ 12,00"))
        assertEquals(-1200, leggiImportoCsv("12,00-"))
        assertEquals(500000, leggiImportoCsv("5.000"))
        assertEquals(null, leggiImportoCsv("abc"))
        assertEquals(null, leggiImportoCsv(""))
    }

    @Test
    fun `separatore, virgolette e intestazione all'italiana`() {
        val testo = "﻿Data contabile;Descrizione;Addebiti;Accrediti\r\n" +
            "03/11/2026;\"PAGAMENTO POS; ESSELUNGA\";45,30;\r\n" +
            "10/11/2026;STIPENDIO NOVEMBRE;;1.850,00\r\n" +
            "xx/11/2026;RIGA ROTTA;1,00;\r\n"
        val celle = leggiCsv(testo)
        assertEquals("PAGAMENTO POS; ESSELUNGA", celle[1][1])
        val m = indovinaMappatura(celle)
        assertEquals(MappaturaCsv(data = 0, descrizione = 1, entrate = 3, uscite = 2, formato = FormatoData.GIORNO_MESE_ANNO, intestazione = true), m)
        val l = righeDa(celle, m)
        assertEquals(listOf(-4530L, 185000L), l.righe.map { it.importo })
        assertEquals(LocalDate(2026, 11, 3), l.righe.first().data)
        assertEquals(listOf(4), l.scartate.map { it.first })
    }

    @Test
    fun `date iso e importo con segno in una colonna`() {
        val celle = leggiCsv("Date,Amount,Description\n2026-11-03,-45.30,Coffee\n")
        val m = indovinaMappatura(celle)
        assertEquals(FormatoData.ANNO_MESE_GIORNO, m.formato)
        assertEquals(1, m.importo)
        assertEquals(-4530L, righeDa(celle, m).righe.single().importo)
    }

    @Test
    fun `i doppioni si riconoscono uno per uno e la categoria viene dalle note gia' usate`() {
        val db = openDatabase(DriverFactory())
        val ledger = LedgerService(db).currentLedger(1_756_000_000_000L).id
        val conti = AccountService(db, ledger)
        conti.create(AccountDraft(name = "Banca", typeId = conti.types().first().id, currency = "EUR"))
        val conto = conti.overview().all.single { it.name == "Banca" }.id
        val spesa = CategoryService(db, ledger).tree(CategoryKind.EXPENSE, includeArchived = false).first().id
        val txn = TransactionService(db, ledger)
        txn.save(TransactionDraft(kind = TxnKind.EXPENSE, date = LocalDate(2026, 11, 2), note = "Esselunga", lines = listOf(LineDraft(conto, spesa, amount = -4530))))

        val celle = leggiCsv("Data;Descrizione;Importo\n03/11/2026;POS ESSELUNGA MILANO;-45,30\n03/11/2026;POS ESSELUNGA MILANO;-45,30\n")
        val righe = righeDa(celle, indovinaMappatura(celle)).righe
        val servizio = ImportCsvService(db, ledger, txn, SuggestionService(db, ledger))
        val voci = servizio.anteprima(righe, conto)
        // Il movimento gia' registrato (con la data del giorno prima) copre una sola delle due righe uguali.
        assertEquals(listOf(true, false), voci.map { it.doppione })
        assertTrue(voci.all { it.categoryId == spesa })

        val esito = servizio.importa(voci.filterNot { it.doppione }, conto, "EUR", ripiegoUscite = null, ripiegoEntrate = null)
        assertEquals(1, esito.importati)
        assertTrue(esito.problemi.isEmpty())
        assertFalse(servizio.anteprima(righe, conto).any { !it.doppione }, "reimportando lo stesso file, ora sono tutti doppioni")
    }
}
