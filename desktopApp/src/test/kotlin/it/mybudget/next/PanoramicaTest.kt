package it.mybudget.next

import it.mybudget.core.db.Account
import it.mybudget.core.model.TxnKind
import it.mybudget.next.dati.Riga
import it.mybudget.next.dati.Snapshot
import it.mybudget.next.ui.DatiPanoramica
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PanoramicaTest {
    private fun giorno(a: Int, m: Int, g: Int) = LocalDate(a, m, g).toEpochDays().toLong()

    private fun riga(id: String, data: Long, importo: Long, tipo: TxnKind = if (importo < 0) TxnKind.EXPENSE else TxnKind.INCOME) =
        Riga("L$id", id, "A", null, importo, "EUR", importo, tipo, data, id)

    @Test
    fun `il confronto col mese scorso si ferma allo stesso giorno`() {
        val righe = listOf(
            riga("nov", giorno(2026, 11, 10), -5_000),
            riga("ott-presto", giorno(2026, 10, 5), -4_000),
            riga("ott-tardi", giorno(2026, 10, 28), -90_000), // dopo il 15 ottobre: fuori dal confronto
            riga("stip", giorno(2026, 11, 1), 200_000),
        ).sortedByDescending { it.date }
        val d = DatiPanoramica.da(Snapshot(righe, emptyList<Account>(), emptyList()), LocalDate(2026, 11, 15))
        assertEquals(5_000, d.periodo.expense)
        assertEquals(4_000, d.primaStessoPunto!!.expense)
        assertEquals(25, d.variazioneUscite)
        assertEquals(97, d.tassoRisparmio)
        assertNull(d.variazioneEntrate, "a ottobre non c'erano entrate")
        assertEquals("Ottobre 2026", d.nomePrima)
        assertEquals("Novembre 2026", d.nomePeriodo)
    }

    @Test
    fun `il grafico ha sei mesi in ordine e gli ultimi movimenti non guardano al futuro`() {
        val righe = listOf(
            riga("futuro", giorno(2026, 11, 30), -1_000),
            riga("oggi", giorno(2026, 11, 15), -2_000),
            riga("giugno", giorno(2026, 6, 3), -3_000),
        ).sortedByDescending { it.date }
        val d = DatiPanoramica.da(Snapshot(righe, emptyList<Account>(), emptyList()), LocalDate(2026, 11, 15))
        assertEquals(listOf(6, 7, 8, 9, 10, 11), d.mesi.map { it.primo.month.ordinal + 1 })
        assertEquals(3_000, d.mesi.first().uscite)
        assertEquals(listOf("oggi"), d.ultimi.map { it.txnId })
    }

    @Test
    fun `un periodo passato si guarda intero e si confronta col precedente intero`() {
        val righe = listOf(
            riga("ott-tardi", giorno(2026, 10, 28), -9_000),
            riga("set", giorno(2026, 9, 29), -3_000),
            riga("nov", giorno(2026, 11, 2), -1_000),
        ).sortedByDescending { it.date }
        val ottobre = PeriodSelection.Calendar(Period.MONTH, offset = -1)
        val d = DatiPanoramica.da(Snapshot(righe, emptyList<Account>(), emptyList()), LocalDate(2026, 11, 15), ottobre)
        assertEquals(9_000, d.periodo.expense)
        assertEquals(3_000, d.primaStessoPunto!!.expense)
        assertEquals(listOf("ott-tardi"), d.ultimi.map { it.txnId })
    }

    @Test
    fun `l'anno si confronta con lo stesso giorno dell'anno prima, tutti i tempi con niente`() {
        val righe = listOf(
            riga("2026", giorno(2026, 3, 1), -2_000),
            riga("2025-presto", giorno(2025, 2, 1), -1_000),
            riga("2025-tardi", giorno(2025, 12, 1), -7_000),
        ).sortedByDescending { it.date }
        val s = Snapshot(righe, emptyList<Account>(), emptyList())
        val anno = DatiPanoramica.da(s, LocalDate(2026, 11, 15), PeriodSelection.Calendar(Period.YEAR))
        assertEquals(1_000, anno.primaStessoPunto!!.expense)
        val tutto = DatiPanoramica.da(s, LocalDate(2026, 11, 15), PeriodSelection.Calendar(Period.ALL))
        assertNull(tutto.primaStessoPunto)
        assertNull(tutto.variazioneUscite)
    }
}
