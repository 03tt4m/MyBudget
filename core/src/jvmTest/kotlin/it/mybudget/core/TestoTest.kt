package it.mybudget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestoTest {

    @Test
    fun `le maiuscole non contano`() {
        assertEquals("farmacia", perCercare("Farmacia"))
        assertEquals("bar e ristoranti", perCercare("Bar E Ristoranti"))
    }

    @Test
    fun `gli accenti si tolgono, in tutte le vocali`() {
        assertEquals("attivita sportiva", perCercare("Attività sportiva"))
        assertEquals("perche", perCercare("perché"))
        assertEquals("piu", perCercare("più"))
        assertEquals("cosi", perCercare("così"))
        assertEquals("puo", perCercare("può"))
    }

    @Test
    fun `chi l'accento lo scrive trova lo stesso`() {
        // Si normalizzano tutti e due i lati: chi cerca "attività" e chi cerca
        // "attivita" devono arrivare alla stessa categoria.
        assertTrue(perCercare("Attività sportiva").contains(perCercare("attivita")))
        assertTrue(perCercare("Attivita sportiva").contains(perCercare("attività")))
    }

    @Test
    fun `quello che non ha accenti resta com'era`() {
        assertEquals("spesa supermercato", perCercare("Spesa supermercato"))
        assertEquals("in-rimborsi", perCercare("in-rimborsi"))
        assertEquals("", perCercare(""))
    }

    @Test
    fun `le due tabelle delle lettere corrispondono una a una`() {
        // Se non corrispondessero, ogni accento dopo l'errore verrebbe tradotto
        // nella lettera sbagliata: "però" diventerebbe "perç" senza che nessun
        // altro test se ne accorga.
        val accentate = "àáâäãåèéêëìíîïòóôöõùúûüçñ"
        val attese = "aaaaaaeeeeiiiiooooouuuucn"
        assertEquals(attese, perCercare(accentate))
    }
}
