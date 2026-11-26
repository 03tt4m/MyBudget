package it.mybudget.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class ComposizioneTest {
    private enum class R { A, B, C }

    @Test
    fun `senza scelta valgono i predefiniti, il vuoto e' una scelta`() {
        assertEquals(listOf(R.A), leggiComposizione(null, R.entries, listOf(R.A)))
        assertEquals(emptyList(), leggiComposizione("", R.entries, listOf(R.A)))
    }

    @Test
    fun `i nomi sconosciuti e i doppioni si saltano, l'ordine resta`() {
        assertEquals(listOf(R.C, R.A), leggiComposizione("C,VECCHIO,A,C", R.entries))
        assertEquals("C,A", scriviComposizione(listOf(R.C, R.A)))
    }

    @Test
    fun `spostare oltre i bordi non cambia niente`() {
        assertEquals(listOf(R.B, R.A, R.C), sposta(listOf(R.A, R.B, R.C), R.B, -1))
        assertEquals(listOf(R.A, R.B), sposta(listOf(R.A, R.B), R.A, -1))
        assertEquals(listOf(R.A, R.B), sposta(listOf(R.A, R.B), R.B, 1))
    }
}
