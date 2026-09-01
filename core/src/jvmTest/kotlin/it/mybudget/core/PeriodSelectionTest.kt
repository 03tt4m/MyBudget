package it.mybudget.core

import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.variazione
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PeriodSelectionTest {

    // Un mercoledi', cosi' la settimana ha giorni prima e dopo.
    private val oggi = LocalDate(2026, 8, 26)

    private fun calendario(period: Period, offset: Int = 0) =
        PeriodSelection.Calendar(period, offset)

    // ------------------------------------------------- quali stanno in vista

    @Test
    fun `i periodi sempre in vista sono i quattro che si usano ogni giorno`() {
        assertEquals(
            listOf(Period.DAY, Period.WEEK, Period.MONTH, Period.YEAR),
            Period.primary,
        )
        assertEquals(
            listOf(Period.QUARTER, Period.FOUR_MONTHS, Period.HALF_YEAR, Period.ALL),
            Period.secondary,
            "gli altri stanno dietro alla voce Periodo",
        )
    }

    // ------------------------------------------- la data proposta a chi aggiunge

    @Test
    fun `guardando il periodo corrente la data proposta e' oggi`() {
        listOf(Period.DAY, Period.WEEK, Period.MONTH, Period.QUARTER, Period.YEAR).forEach { p ->
            assertEquals(
                oggi, calendario(p).suggestedDate(oggi),
                "con ${p.label} corrente ci si aspetta oggi",
            )
        }
    }

    @Test
    fun `guardando un periodo passato la data proposta e' il suo ultimo giorno`() {
        // Guardando luglio a fine agosto, un movimento nuovo appartiene a luglio.
        assertEquals(
            LocalDate(2026, 7, 31),
            calendario(Period.MONTH, offset = -1).suggestedDate(oggi),
        )
        // La settimana prima finisce di domenica.
        assertEquals(
            LocalDate(2026, 8, 23),
            calendario(Period.WEEK, offset = -1).suggestedDate(oggi),
        )
        assertEquals(
            LocalDate(2025, 12, 31),
            calendario(Period.YEAR, offset = -1).suggestedDate(oggi),
        )
    }

    @Test
    fun `guardando un giorno preciso la data proposta e' quel giorno`() {
        // E' il caso raccontato: sto guardando il 10 agosto e premo il piu'.
        val dieciAgosto = calendario(Period.DAY, offset = -16)
        assertEquals(LocalDate(2026, 8, 10), dieciAgosto.range(oggi).from)
        assertEquals(LocalDate(2026, 8, 10), dieciAgosto.suggestedDate(oggi))
    }

    @Test
    fun `su un intervallo scelto a mano vale la stessa regola`() {
        val passato = PeriodSelection.Custom(LocalDate(2026, 3, 1), LocalDate(2026, 3, 15))
        assertEquals(LocalDate(2026, 3, 15), passato.suggestedDate(oggi))

        val aCavallo = PeriodSelection.Custom(LocalDate(2026, 8, 1), LocalDate(2026, 9, 30))
        assertEquals(oggi, aCavallo.suggestedDate(oggi), "contiene oggi, quindi oggi")
    }

    @Test
    fun `su tutti i tempi la data proposta resta oggi`() {
        assertEquals(oggi, calendario(Period.ALL).suggestedDate(oggi))
    }

    // ------------------------------------------------------ intervallo a mano

    @Test
    fun `un intervallo con gli estremi al contrario si raddrizza invece di lamentarsi`() {
        val storto = PeriodSelection.Custom(LocalDate(2026, 5, 20), LocalDate(2026, 5, 1))

        assertEquals(LocalDate(2026, 5, 1), storto.range(oggi).from)
        assertEquals(LocalDate(2026, 5, 20), storto.range(oggi).to)
    }

    @Test
    fun `un intervallo a mano si racconta con le due date`() {
        assertEquals(
            "1 mag - 20 mag 2026",
            PeriodSelection.Custom(LocalDate(2026, 5, 1), LocalDate(2026, 5, 20)).describe(oggi),
        )
        assertEquals(
            "28 dic 2025 - 3 gen 2026",
            PeriodSelection.Custom(LocalDate(2025, 12, 28), LocalDate(2026, 1, 3)).describe(oggi),
            "a cavallo d'anno serve anche l'anno di partenza",
        )
    }

    @Test
    fun `un intervallo a mano non si scorre avanti e indietro`() {
        // Due date scelte a mano non hanno un "precedente": la freccia non ha
        // niente da mostrare, e va nascosta invece di inventare un intervallo.
        assertFalse(PeriodSelection.Custom(oggi, oggi).supportsNavigation)
        assertTrue(calendario(Period.MONTH).supportsNavigation)
        assertFalse(calendario(Period.ALL).supportsNavigation)
    }

    // ------------------------------------------------ non si va nel futuro

    @Test
    fun `dal periodo corrente non si va avanti, perche' non e' ancora successo`() {
        listOf(Period.DAY, Period.WEEK, Period.MONTH, Period.QUARTER, Period.YEAR).forEach { p ->
            assertFalse(
                calendario(p).canGoForward(oggi),
                "con ${p.label} corrente, il periodo dopo comincia dopo oggi",
            )
        }
    }

    @Test
    fun `da un periodo passato si torna avanti fino a quello corrente`() {
        assertTrue(calendario(Period.MONTH, offset = -1).canGoForward(oggi), "da luglio ad agosto")
        assertTrue(calendario(Period.MONTH, offset = -12).canGoForward(oggi))
        assertFalse(calendario(Period.MONTH).canGoForward(oggi), "e li' ci si ferma")
    }

    @Test
    fun `avanzare oltre oggi non fa niente invece di portare a settembre`() {
        val agosto = calendario(Period.MONTH)

        assertEquals(agosto, agosto.shifted(1, oggi), "resta dov'era")
        assertEquals(
            LocalDate(2026, 7, 1),
            agosto.shifted(-1, oggi).range(oggi).from,
            "indietro invece si va sempre",
        )
    }

    @Test
    fun `l'ultimo giorno del mese si puo' ancora guardare il mese`() {
        // Il 31 agosto, settembre comincia domani: avanti no, ma il mese
        // corrente deve restare guardabile senza sorprese.
        val ultimoGiorno = LocalDate(2026, 8, 31)
        val agosto = calendario(Period.MONTH)

        assertFalse(agosto.canGoForward(ultimoGiorno))
        assertTrue(agosto.isCurrent(ultimoGiorno))
        assertEquals(ultimoGiorno, agosto.suggestedDate(ultimoGiorno))
    }

    @Test
    fun `il primo giorno di un mese si puo' tornare indietro e poi riavanti`() {
        val primoSettembre = LocalDate(2026, 9, 1)
        val agosto = calendario(Period.MONTH).shifted(-1, primoSettembre)

        assertEquals(LocalDate(2026, 8, 1), agosto.range(primoSettembre).from)
        assertTrue(agosto.canGoForward(primoSettembre), "settembre e' gia' cominciato")
        assertEquals(0, agosto.shifted(1, primoSettembre).offset)
    }

    @Test
    fun `su un intervallo a mano non c'e' un avanti`() {
        assertFalse(PeriodSelection.Custom(LocalDate(2026, 1, 1), LocalDate(2026, 1, 31)).canGoForward(oggi))
    }

    @Test
    fun `su tutti i tempi non c'e' un avanti`() {
        assertFalse(calendario(Period.ALL).canGoForward(oggi))
    }

    @Test
    fun `scorrere un periodo cambia lo scostamento e non il periodo`() {
        val agosto = calendario(Period.MONTH)
        val luglio = agosto.shifted(-1, oggi)

        assertEquals(Period.MONTH, luglio.period)
        assertEquals(LocalDate(2026, 7, 1), luglio.range(oggi).from)
        assertTrue(agosto.isCurrent(oggi))
        assertFalse(luglio.isCurrent(oggi))
    }

    // -------------------------------------------------- il periodo di prima

    @Test
    fun `il mese prima e' il mese prima`() {
        val prima = calendario(Period.MONTH).previous(oggi)

        assertEquals(PeriodSelection.Calendar(Period.MONTH, -1), prima)
        assertEquals(LocalDate(2026, 7, 1), prima!!.range(oggi).from)
        assertEquals(LocalDate(2026, 7, 31), prima.range(oggi).to)
        assertEquals("Luglio 2026", prima.describe(oggi))
    }

    @Test
    fun `guardando gia' indietro, il prima e' ancora piu' indietro`() {
        // Guardando luglio, il confronto deve essere con giugno e non con
        // luglio stesso: lo scostamento conta.
        val prima = calendario(Period.MONTH, offset = -1).previous(oggi)

        assertEquals(LocalDate(2026, 6, 1), prima!!.range(oggi).from)
    }

    @Test
    fun `tutti i tempi non hanno un prima`() {
        // Contengono gia' tutto: un confronto con "quello che c'era prima di
        // tutto" non vuol dire niente.
        assertNull(calendario(Period.ALL).previous(oggi))
    }

    @Test
    fun `l'anno prima attraversa il capodanno senza inciampare`() {
        val prima = calendario(Period.YEAR).previous(oggi)

        assertEquals(LocalDate(2025, 1, 1), prima!!.range(oggi).from)
        assertEquals(LocalDate(2025, 12, 31), prima.range(oggi).to)
    }

    @Test
    fun `di un intervallo a mano il prima sono gli stessi giorni, subito prima`() {
        // Due date scelte non hanno un precedente di calendario, ma "i quindici
        // giorni prima di questi quindici" e' un confronto che ha senso.
        val prima = PeriodSelection
            .Custom(LocalDate(2026, 1, 10), LocalDate(2026, 1, 19))
            .previous(oggi)!!

        assertEquals(LocalDate(2025, 12, 31), prima.range(oggi).from)
        assertEquals(LocalDate(2026, 1, 9), prima.range(oggi).to)
    }

    // ------------------------------------------------ di quanto e' cambiato

    @Test
    fun `la variazione dice di quanto si e' speso di piu' o di meno`() {
        assertEquals(-12, variazione(adesso = 8_800, prima = 10_000))
        assertEquals(25, variazione(adesso = 12_500, prima = 10_000))
        assertEquals(0, variazione(adesso = 10_000, prima = 10_000))
    }

    @Test
    fun `se prima non c'era niente la variazione non esiste`() {
        // Qualunque cifra sarebbe un aumento infinito, e "+∞%" non dice niente
        // a nessuno: la frase giusta la compone chi mostra il numero.
        assertNull(variazione(adesso = 5_000, prima = 0))
        assertNull(variazione(adesso = 0, prima = 0))
    }

    @Test
    fun `una differenza minima si legge zero in tutti e due i versi`() {
        assertEquals(0, variazione(adesso = 10_040, prima = 10_000))
        assertEquals(0, variazione(adesso = 9_960, prima = 10_000))
    }

    // ------------------------------------------ selezione diretta mese e anno

    @Test
    fun `ofMonth punta esattamente al mese e anno richiesti`() {
        val maggio2024 = PeriodSelection.ofMonth(2024, 5, oggi)
        assertEquals(LocalDate(2024, 5, 1), maggio2024.range(oggi).from)
        assertEquals(LocalDate(2024, 5, 31), maggio2024.range(oggi).to)
        assertEquals("Maggio 2024", maggio2024.describe(oggi))

        val prima = maggio2024.previous(oggi)
        assertEquals(LocalDate(2024, 4, 1), prima!!.range(oggi).from)
        assertEquals(LocalDate(2024, 4, 30), prima.range(oggi).to)
        assertEquals("Aprile 2024", prima.describe(oggi))

        // Spostamento di un mese avanti e indietro
        assertEquals("Giugno 2024", maggio2024.shifted(1, oggi).describe(oggi))
        assertEquals("Aprile 2024", maggio2024.shifted(-1, oggi).describe(oggi))
    }

    @Test
    fun `ofYear punta esattamente all'anno richiesto`() {
        val anno2023 = PeriodSelection.ofYear(2023, oggi)
        assertEquals(LocalDate(2023, 1, 1), anno2023.range(oggi).from)
        assertEquals(LocalDate(2023, 12, 31), anno2023.range(oggi).to)
        assertEquals("2023", anno2023.describe(oggi))

        val prima = anno2023.previous(oggi)
        assertEquals(LocalDate(2022, 1, 1), prima!!.range(oggi).from)
        assertEquals(LocalDate(2022, 12, 31), prima.range(oggi).to)
        assertEquals("2022", prima.describe(oggi))
    }

    @Test
    fun `nomiMesi espone tutti i 12 mesi corretti in italiano`() {
        assertEquals(12, Period.nomiMesi.size)
        assertEquals("gennaio", Period.nomiMesi.first())
        assertEquals("dicembre", Period.nomiMesi.last())
        assertEquals("maggio", Period.mese(5))
    }
}
