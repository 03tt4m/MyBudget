package it.mybudget.next

import it.mybudget.core.db.Account
import it.mybudget.core.model.TxnKind
import it.mybudget.next.dati.Riga
import it.mybudget.next.dati.Snapshot
import it.mybudget.next.ui.DatiPanoramica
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
        assertEquals(5_000, d.mese.expense)
        assertEquals(4_000, d.mesePrimaStessoPunto.expense)
        assertEquals(25, d.variazioneUscite)
        assertEquals(97, d.tassoRisparmio)
        assertNull(d.variazioneEntrate, "a ottobre non c'erano entrate")
        assertEquals("ottobre", d.nomeMesePrima)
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
}
