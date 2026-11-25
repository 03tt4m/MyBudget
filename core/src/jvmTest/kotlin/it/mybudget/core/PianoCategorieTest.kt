package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountService
import it.mybudget.core.category.CategoryService
import it.mybudget.core.category.Obiettivo
import it.mybudget.core.category.PianoCategoria
import it.mybudget.core.category.PianoCategorieService
import it.mybudget.core.category.TipoSpesa
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.openDatabase
import it.mybudget.core.home.DateRange
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.sync.AdattatorePianiCategoria
import it.mybudget.core.sync.Posizione
import it.mybudget.core.sync.SeMancaRiferimento
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PianoCategorieTest {
    private val db = openDatabase(DriverFactory())
    private val ledger = LedgerService(db).currentLedger(1_756_000_000_000L).id
    private val piani = PianoCategorieService(db, ledger)
    private val categorie = CategoryService(db, ledger)
    private val famiglie = categorie.tree(CategoryKind.EXPENSE, includeArchived = false)
    private val conto = AccountService(db, ledger).let { s ->
        s.create(AccountDraft(name = "Banca", typeId = s.types().first().id, currency = "EUR"))
        s.overview().all.single { it.name == "Banca" }.id
    }
    private val txn = TransactionService(db, ledger)

    private fun spesa(categoria: String, centesimi: Long, giorno: LocalDate) =
        txn.save(TransactionDraft(kind = TxnKind.EXPENSE, date = giorno, lines = listOf(LineDraft(conto, categoria, amount = -centesimi))))

    @Test
    fun `una figlia senza tipo prende quello della famiglia`() {
        val famiglia = famiglie.first { it.children.isNotEmpty() }
        assertTrue(piani.salva(PianoCategoria(famiglia.id, TipoSpesa.NECESSARIA)).isEmpty())
        assertEquals(TipoSpesa.NECESSARIA, piani.tipiEffettivi()[famiglia.children.first().id])
    }

    @Test
    fun `le uscite si dividono per tipo e le non classificate restano a parte`() {
        val (a, b) = famiglie.take(2)
        piani.salva(PianoCategoria(a.id, TipoSpesa.NECESSARIA))
        val giorno = LocalDate(2026, 11, 10)
        spesa(a.id, 10_000, giorno)
        spesa(b.id, 2_500, giorno)
        val r = piani.ripartizione(DateRange(LocalDate(2026, 11, 1), LocalDate(2026, 11, 30)))
        assertEquals(10_000, r[TipoSpesa.NECESSARIA])
        assertEquals(2_500, r[null])
    }

    @Test
    fun `un tetto e' in linea finche' si spende meno del passo, un risparmio il contrario`() {
        val f = famiglie.first()
        val obiettivo = Obiettivo(30_000, LocalDate(2026, 11, 1), LocalDate(2026, 11, 30))
        piani.salva(PianoCategoria(f.id, TipoSpesa.DISCREZIONALE, obiettivo))
        spesa(f.id, 5_000, LocalDate(2026, 11, 5))
        spesa(f.id, 5_000, LocalDate(2026, 10, 30)) // prima dell'inizio: non conta
        val a = piani.avanzamento(f.id, LocalDate(2026, 11, 15))!!
        assertEquals(5_000, a.fatto)
        assertTrue(a.inLinea)
        assertFalse(a.daRaggiungere)

        piani.salva(PianoCategoria(f.id, TipoSpesa.RISPARMIO, obiettivo))
        val r = piani.avanzamento(f.id, LocalDate(2026, 11, 15))!!
        assertTrue(r.daRaggiungere)
        assertFalse(r.inLinea, "a meta' mese servirebbe circa la meta'")
    }

    @Test
    fun `gli obiettivi si elencano per scadenza, con il nome e senza i piani che non ne hanno`() {
        val (a, b, c) = famiglie.take(3)
        piani.salva(PianoCategoria(a.id, TipoSpesa.NECESSARIA, Obiettivo(10_000, LocalDate(2026, 11, 1), LocalDate(2026, 12, 31))))
        piani.salva(PianoCategoria(b.id, TipoSpesa.DISCREZIONALE, Obiettivo(5_000, LocalDate(2026, 11, 1), LocalDate(2026, 11, 30))))
        piani.salva(PianoCategoria(c.id, TipoSpesa.NECESSARIA))
        val elenco = piani.obiettivi(LocalDate(2026, 11, 15))
        assertEquals(listOf(b.id, a.id), elenco.map { it.categoryId })
        assertEquals(b.name, elenco.first().nome)
    }

    @Test
    fun `un piano svuotato diventa un tombstone che si sincronizza`() {
        val f = famiglie.first()
        piani.salva(PianoCategoria(f.id, TipoSpesa.RISPARMIO))
        piani.salva(PianoCategoria(f.id))
        assertNull(piani.piani()[f.id])
        val record = AdattatorePianiCategoria(db, ledger).leggi(f.id)!!
        assertTrue(record.deleted)
    }

    @Test
    fun `un piano arrivato prima della sua categoria aspetta`() {
        val f = famiglie.first()
        piani.salva(PianoCategoria(f.id, TipoSpesa.NECESSARIA, Obiettivo(1_000, LocalDate(2026, 1, 1), LocalDate(2026, 12, 31))))
        val adattatore = AdattatorePianiCategoria(db, ledger)
        val record = adattatore.leggi(f.id)!!
        // Lo stesso documento verso un'altra categoria che qui non c'e'.
        val altro = record.copy(id = "X", fields = record.fields + ("category_id" to it.mybudget.core.sync.SyncValue.Testo("non-esiste")))
        assertFalse(adattatore.scrivi(altro, SeMancaRiferimento.ASPETTA))
        // Andata e ritorno identici.
        assertTrue(adattatore.scrivi(record, SeMancaRiferimento.ASPETTA))
        assertEquals(record.fields, adattatore.leggi(f.id)!!.fields)
        assertEquals(1, adattatore.cambiate(Posizione(0, ""), 10).size)
    }
}
