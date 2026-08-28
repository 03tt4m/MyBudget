package it.mybudget.core

import it.mybudget.core.model.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MoneyTest {

    @Test
    fun `legge il formato italiano e quello inglese`() {
        assertEquals(123_456, Money.parse("1.234,56", "EUR").minor)
        assertEquals(123_456, Money.parse("1234.56", "EUR").minor)
        assertEquals(1_210, Money.parse("12,10", "EUR").minor)
        assertEquals(1_210, Money.parse("12.1", "EUR").minor)
        assertEquals(-5_505, Money.parse("-55,05", "EUR").minor)
        assertEquals(5, Money.parse("0.05", "EUR").minor)
        assertEquals(0, Money.parse("0", "EUR").minor)
    }

    @Test
    fun `legge gli importi come li scrive l'export`() {
        // Nel foglio Excel gli importi arrivano come "54.45", "4.8", "224.07".
        assertEquals(5_445, Money.parse("54.45", "EUR").minor)
        assertEquals(480, Money.parse("4.8", "EUR").minor)
        assertEquals(22_407, Money.parse("224.07", "EUR").minor)
    }

    @Test
    fun `scrive gli importi alla italiana`() {
        assertEquals("1.234,56", Money(123_456, "EUR").format())
        assertEquals("12,10", Money(1_210, "EUR").format())
        assertEquals("-55,05", Money(-5_505, "EUR").format())
        assertEquals("0,00", Money(0, "EUR").format())
        assertEquals("37.842,00", Money(3_784_200, "EUR").format())
    }

    @Test
    fun `somma senza perdere centesimi`() {
        // Le 1503 spese storiche sommate una a una devono dare l'importo esatto.
        val cents = listOf(5_445L, 449L, 2_000L, 2_994L, 5_505L, 480L, 1_200L, 13_500L)
        val total = cents.fold(Money.zero("EUR")) { acc, c -> acc + Money(c, "EUR") }
        assertEquals(31_573, total.minor)
        assertEquals("315,73", total.format())
    }

    @Test
    fun `rifiuta di sommare valute diverse`() {
        assertFailsWith<IllegalArgumentException> {
            Money(1_000, "EUR") + Money(1_000, "USD")
        }
    }

    @Test
    fun `rifiuta importi che non sono numeri`() {
        assertFailsWith<IllegalArgumentException> { Money.parse("dodici euro", "EUR") }

        // Due separatori decimali: prima "8,0020,00" passava come 8,00 e
        // "1.234.567" come 1,23, buttando via il resto senza dirlo.
        assertFailsWith<IllegalArgumentException> { Money.parse("8,0020,00", "EUR") }
        assertFailsWith<IllegalArgumentException> { Money.parse("1.234.567", "EUR") }
    }

    @Test
    fun `una valuta senza decimali non ha un punto decimale`() {
        // Bug reale: "1.234" yen si leggeva come "1,234" e poi, troncando a
        // zero decimali, restava 1 - i tre quarti dell'importo sparivano.
        assertEquals(1_234, Money.parse("1.234", "JPY", decimals = 0).minor)
        assertEquals(1_234_567, Money.parse("1.234.567", "JPY", decimals = 0).minor)
        assertEquals(1234, Money.parse("1234", "JPY", decimals = 0).minor)
        assertEquals(-1_234, Money.parse("-1.234", "JPY", decimals = 0).minor)
        assertEquals(0, Money.parse("0", "JPY", decimals = 0).minor)
        assertFailsWith<IllegalArgumentException> { Money.parse("", "JPY", decimals = 0) }
        assertFailsWith<IllegalArgumentException> { Money.parse("dodici", "JPY", decimals = 0) }
    }

    @Test
    fun `format e parse tornano sullo stesso numero, senza decimali`() {
        val importi = listOf(0L, 5L, 999L, 1_000L, 1_234_567L, -42_000L)
        importi.forEach { minor ->
            val testo = Money(minor, "JPY").format(decimals = 0)
            assertEquals(minor, Money.parse(testo, "JPY", decimals = 0).minor, "round-trip di $testo")
        }
    }

    @Test
    fun `legge una valuta a tre decimali, come il dinaro kuwaitiano`() {
        assertEquals(1_234_567, Money.parse("1.234,567", "KWD", decimals = 3).minor)
        assertEquals(12_500, Money.parse("12,5", "KWD", decimals = 3).minor)
    }
}
