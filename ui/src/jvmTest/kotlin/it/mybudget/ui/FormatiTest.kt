package it.mybudget.ui

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Le due copie di Formati, Android e Windows, erano diverse: qui c'e' quella che vale per entrambe. */
class FormatiTest {

    @Test
    fun `le date si leggono intere, senza anno o solo col giorno`() {
        assertEquals(LocalDate(2026, 8, 26), leggiData("26/08/2026"))
        assertEquals(LocalDate(2026, 8, 26), leggiData("26-8-26"))
        assertEquals(LocalDate(2025, 8, 26), leggiData("26/08", annoDefault = 2025))
        assertEquals(LocalDate(2025, 3, 7), leggiData("7", annoDefault = 2025, meseDefault = 3))
        assertNull(leggiData("32/12/2026"))
        assertNull(leggiData("1/2/3/4"))
        assertNull(leggiData("ieri"))
        assertNull(leggiData(""))
    }

    @Test
    fun `gli importi accettano virgola, punto e semplici conti`() {
        assertEquals(1_250L, leggiImporto("12,50"))
        assertEquals(1_250L, leggiImporto("12.50"))
        assertEquals(1_250L, leggiImporto("10+2,50"))
        assertNull(leggiImporto(""))
        assertNull(leggiImporto("abc"))
    }

    @Test
    fun `importi e date si scrivono all'italiana`() {
        assertEquals("1.234,56 €", importo(123_456))
        assertEquals("+12,00 €", importoConSegno(1_200))
        assertEquals("26 ago 2026", dataItaliana(LocalDate(2026, 8, 26)))
        assertEquals("26/08/2026", dataDigitata(LocalDate(2026, 8, 26)))
        assertEquals("1 movimento", movimenti(1))
    }

    @Test
    fun `entrata e uscita restano riconoscibili su chiaro e scuro`() {
        for (c in listOf(ColoriSoldi.Chiaro, ColoriSoldi.Scuro)) {
            assertTrue(c.entrata.green > c.entrata.red, "l'entrata deve essere verde")
            assertTrue(c.uscita.red > c.uscita.green, "l'uscita deve essere rossa")
        }
    }

    @Test
    fun `il colore di sistema tiene l'accento ma non tinge gli sfondi`() {
        val viola = androidx.compose.ui.graphics.Color(0xFF7B1FA2)
        val s = conSfondiGrigi(schemaDa(viola, scuro = false), scuro = false)
        assertEquals(viola, s.primary)
        assertEquals(schemaDa(SEME_PREDEFINITO, false).background, s.background)
    }
}
