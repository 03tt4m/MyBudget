package it.mybudget.ui

import it.mybudget.core.home.TxnRow
import it.mybudget.core.model.TxnKind
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class CalendarioTest {

    private val oggi = LocalDate(2026, 11, 25)

    @Test
    fun `cambiando mese il giorno scelto va a oggi se ci cade, se no al primo`() {
        val novembre = MeseCalendario.di(oggi).scegli(LocalDate(2026, 11, 3))
        val dicembre = novembre.sposta(1, oggi)
        assertEquals(MeseCalendario(LocalDate(2026, 12, 1), LocalDate(2026, 12, 1)), dicembre)
        assertEquals(MeseCalendario(LocalDate(2026, 11, 1), oggi), dicembre.sposta(-1, oggi))
        assertEquals(LocalDate(2027, 2, 28), MeseCalendario.di(LocalDate(2027, 2, 10)).ultimo)
    }

    @Test
    fun `i movimenti del giorno si prendono da quelli del mese`() {
        fun riga(id: String, giorno: LocalDate) = TxnRow(
            lineIds = listOf(id), txnId = id, date = giorno.toEpochDays(), note = null,
            accountId = "a", accountName = "Conto", categoryId = null, categoryName = null,
            amount = -100, currency = "EUR", amountBase = -100, kind = TxnKind.EXPENSE,
        )
        val mese = listOf(riga("1", oggi), riga("2", LocalDate(2026, 11, 24)), riga("3", oggi))
        assertEquals(listOf("1", "3"), mese.delGiorno(oggi).map { it.txnId })
    }
}

class ScorrimentoMeseTest {
    @kotlin.test.Test
    fun `a sinistra il mese dopo, a destra quello prima, poco non conta`() {
        kotlin.test.assertEquals(1, direzioneScorrimento(-200f, 100f))
        kotlin.test.assertEquals(-1, direzioneScorrimento(150f, 100f))
        kotlin.test.assertEquals(0, direzioneScorrimento(-40f, 100f))
    }
}

class TitoloMovimentoTest {
    @kotlin.test.Test
    fun `un giroconto dice sempre di esserlo`() {
        val g = it.mybudget.core.model.TxnKind.TRANSFER
        kotlin.test.assertEquals("Giroconto", titoloMovimento(null, g))
        kotlin.test.assertEquals("Giroconto", titoloMovimento("  ", g))
        kotlin.test.assertEquals("Giroconto: ricarica carta", titoloMovimento("ricarica carta", g))
        kotlin.test.assertEquals("(senza nota)", titoloMovimento("", it.mybudget.core.model.TxnKind.EXPENSE))
        kotlin.test.assertEquals("Alimentari", titoloMovimento(null, it.mybudget.core.model.TxnKind.EXPENSE, "Alimentari"))
    }
}
