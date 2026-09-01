package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountSection
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.AdjustmentResult
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.DefaultCategories
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountServiceTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var conti: AccountService
    private lateinit var movimenti: TransactionService
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        conti = AccountService(db, ledgerId, { now }, { oggi })
        movimenti = TransactionService(db, ledgerId) { now }
    }

    private fun tipo(slug: String) = Ids.scoped(ledgerId, slug)

    private fun creaConto(
        nome: String,
        tipoSlug: String = "bank",
        opening: OpeningBalance = OpeningBalance.Undecided,
    ): String {
        val esito = conti.create(
            AccountDraft(name = nome, typeId = tipo(tipoSlug)),
            opening,
        )
        assertTrue(esito is AccountResult.Saved, "creazione fallita: $esito")
        return esito.id
    }

    private fun spesa(contoId: String, centesimi: Long, data: LocalDate = oggi) {
        val esito = movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = data, note = "Spesa",
                lines = listOf(LineDraft(contoId, tipo("alimentari"), amount = -centesimi)),
            )
        )
        assertTrue(esito is SaveResult.Saved, "$esito")
    }

    // ------------------------------------------------------------ creazione

    @Test
    fun `un conto nuovo nasce segnato da sistemare finche' non si dichiara da dove parte`() {
        val id = creaConto("Contanti", "cash")

        val conto = conti.view(id)
        assertNotNull(conto)
        assertTrue(conto.needsOpeningBalance, "nessuno ha ancora detto quanto c'era")
        assertEquals(0, conto.balance)
        assertEquals(AccountSection.ACTIVE, conto.section)
    }

    @Test
    fun `le due spunte arrivano precompilate dal tipo ma restano quelle scelte`() {
        // Il credito negoziante vale nel patrimonio ma non e' denaro spendibile.
        val proposte = conti.defaultsFor(tipo("store"))
        assertFalse(proposte.liquidity, "un buono Amazon non si spende al supermercato")
        assertTrue(proposte.netWorth)

        // Chi non si esprime prende quelle del tipo, senza doverle ricopiare.
        val id = creaConto("Buono Amazon", "store")
        val conto = conti.view(id)!!
        assertFalse(conto.countsLiquidity)
        assertTrue(conto.countsNetWorth)

        // Ma restano modificabili conto per conto.
        conti.update(conto.asDraft().copy(countsLiquidity = true))
        assertTrue(conti.view(id)!!.countsLiquidity)
    }

    @Test
    fun `un conto senza nome viene rifiutato invece di nascere anonimo`() {
        val esito = conti.create(AccountDraft(name = "   ", typeId = tipo("bank")))

        assertTrue(esito is AccountResult.Invalid)
        assertTrue(esito.problems.any { it.contains("nome") }, "${esito.problems}")
    }

    // ------------------------------------------------- i tre modi del saldo iniziale

    @Test
    fun `primo modo, il saldo iniziale si dichiara con la sua data`() {
        val id = creaConto(
            "Intesa Sanpaolo",
            opening = OpeningBalance.Declared(150_000, LocalDate(2021, 1, 1)),
        )
        spesa(id, 30_000)

        val conto = conti.view(id)!!
        assertFalse(conto.needsOpeningBalance)
        assertEquals(150_000, conto.openingBalance)
        assertEquals(LocalDate(2021, 1, 1), conto.openingDate)
        assertEquals(120_000, conto.balance, "1500 meno 300")
    }

    @Test
    fun `secondo modo, si dichiara quanto c'e' oggi e l'iniziale si ricava all'indietro`() {
        // E' il caso dei venti conti importati: dello storico si sa tutto,
        // del punto di partenza niente.
        val id = creaConto("Intesa Sanpaolo")
        spesa(id, 297_000, LocalDate(2021, 3, 5))

        val esito = conti.setOpening(id, OpeningBalance.FromCurrent(84_250))
        assertTrue(esito is AccountResult.Saved, "$esito")

        val conto = conti.view(id)!!
        assertEquals(84_250, conto.balance, "il saldo di oggi e' quello dichiarato")
        assertEquals(381_250, conto.openingBalance, "84,25 + 2970 spesi")
        assertFalse(conto.needsOpeningBalance)
        assertEquals(
            LocalDate(2021, 3, 4), conto.openingDate,
            "il giorno prima del primo movimento, cosi' la data dice qualcosa di vero",
        )
    }

    @Test
    fun `il secondo modo funziona anche su un conto senza un solo movimento`() {
        val id = creaConto("Portafoglio", "cash")

        conti.setOpening(id, OpeningBalance.FromCurrent(4_500))

        val conto = conti.view(id)!!
        assertEquals(4_500, conto.balance)
        assertEquals(oggi, conto.openingDate)
    }

    @Test
    fun `terzo modo, lasciarlo com'e' non tocca niente e il conto resta in elenco`() {
        val id = creaConto("Da sistemare")
        spesa(id, 1_000)

        conti.setOpening(id, OpeningBalance.Undecided)

        val conto = conti.view(id)!!
        assertTrue(conto.needsOpeningBalance)
        assertEquals(0, conto.openingBalance)
        assertEquals(-1_000, conto.balance, "senza saldo iniziale il conto va tranquillamente sotto zero")
        assertTrue(conti.overview().needingOpeningBalance.any { it.id == id })
    }

    @Test
    fun `un saldo iniziale datato dopo un movimento viene rifiutato, non corretto in silenzio`() {
        // Accettandolo, la vista dei saldi conterebbe due volte quel movimento
        // e il totale sarebbe sbagliato senza che nessuno se ne accorga.
        val id = creaConto("Conto")
        spesa(id, 5_000, LocalDate(2024, 6, 10))

        val esito = conti.setOpening(id, OpeningBalance.Declared(100_000, LocalDate(2025, 1, 1)))

        assertTrue(esito is AccountResult.Invalid)
        assertTrue(esito.problems.single().contains("10 giugno 2024"), esito.problems.single())
        assertTrue(conti.view(id)!!.needsOpeningBalance, "il conto e' rimasto com'era")
    }

    @Test
    fun `il conto sa qual e' l'ultima data buona per il suo saldo iniziale`() {
        // Serve all'interfaccia per proporre una data che verra' accettata,
        // invece di far scoprire il vincolo con un errore. Sui conti importati
        // la data salvata non e' mai stata scelta e vale zero, cioe' il 1970.
        val vuoto = creaConto("Appena nato")
        assertNull(vuoto.let { conti.view(it)!!.latestValidOpeningDate })

        val id = creaConto("Con storico")
        spesa(id, 1_000, LocalDate(2023, 4, 2))
        spesa(id, 1_000, LocalDate(2021, 9, 30))
        spesa(id, 1_000, LocalDate(2024, 1, 15))

        assertEquals(LocalDate(2021, 9, 30), conti.view(id)!!.firstMovement, "il piu' vecchio dei tre")
        assertEquals(
            LocalDate(2021, 9, 30),
            conti.overview().all.first { it.id == id }.firstMovement,
            "l'elenco lo sa come la scheda: e' la stessa query",
        )
    }

    @Test
    fun `un saldo iniziale datato lo stesso giorno del primo movimento passa`() {
        val id = creaConto("Conto")
        spesa(id, 5_000, LocalDate(2024, 6, 10))

        val esito = conti.setOpening(id, OpeningBalance.Declared(100_000, LocalDate(2024, 6, 10)))

        assertTrue(esito is AccountResult.Saved, "$esito")
        assertEquals(95_000, conti.view(id)!!.balance)
    }

    // ------------------------------------------------------------ elenco

    @Test
    fun `l'elenco divide i conti nelle tre sezioni concordate`() {
        val attivo = creaConto("Contanti", "cash")
        val chiuso = creaConto("Vecchio Postepay", "prepaid")
        val esaurito = creaConto("Buono Amazon", "store")

        conti.setClosed(chiuso, true)
        conti.setArchived(esaurito, true)

        val elenco = conti.overview()
        assertEquals(listOf(attivo), elenco.active.flatMap { g -> g.accounts.map { it.id } })
        assertEquals(listOf(chiuso), elenco.closed.map { it.id })
        assertEquals(listOf(esaurito), elenco.exhausted.map { it.id })
    }

    @Test
    fun `archiviare e chiudere sono spunte indipendenti e reversibili`() {
        val id = creaConto("Postepay", "prepaid")

        conti.setArchived(id, true)
        assertTrue(conti.view(id)!!.archived)
        assertFalse(conti.view(id)!!.closed, "archiviare non chiude")

        conti.setClosed(id, true)
        val entrambe = conti.view(id)!!
        assertTrue(entrambe.archived && entrambe.closed)
        assertEquals(AccountSection.CLOSED, entrambe.section, "fra le due vince la piu' forte")

        conti.setArchived(id, false)
        conti.setClosed(id, false)
        val tornato = conti.view(id)!!
        assertFalse(tornato.archived)
        assertFalse(tornato.closed)
        assertNull(tornato.let { db.accountQueries.selectAccountById(id).executeAsOne().closed_at })
        assertEquals(AccountSection.ACTIVE, tornato.section)
    }

    @Test
    fun `gli attivi sono raggruppati per tipo, nell'ordine dei tipi`() {
        creaConto("Contanti", "cash")
        creaConto("Intesa", "bank")
        creaConto("Fineco", "bank")

        val gruppi = conti.overview().active
        assertEquals(listOf("Contante", "Conto bancario"), gruppi.map { it.typeName })
        assertEquals(2, gruppi.last().accounts.size)
    }

    @Test
    fun `un conto chiuso esce dalla liquidita' e dal patrimonio, uno archiviato no`() {
        val vivo = creaConto("Contanti", "cash", OpeningBalance.Declared(10_000, oggi))
        val buono = creaConto("Buono Amazon", "store", OpeningBalance.Declared(2_500, oggi))
        val chiuso = creaConto("Vecchio conto", "bank", OpeningBalance.Declared(99_900, oggi))
        conti.setArchived(buono, true)
        conti.setClosed(chiuso, true)

        val elenco = conti.overview()
        assertEquals(10_000, elenco.liquidity, "il buono non si spende, il conto chiuso non c'e' piu'")
        assertEquals(
            12_500, elenco.netWorth,
            "il residuo del buono archiviato e' comunque roba tua",
        )
        assertEquals(vivo, elenco.active.single().accounts.single().id)
    }

    @Test
    fun `i conti in valuta diversa restano fuori dai totali invece di essere sommati a caso`() {
        creaConto("Contanti", "cash", OpeningBalance.Declared(10_000, oggi))
        val esteri = conti.create(
            AccountDraft(name = "Franchi", typeId = tipo("foreign"), currency = "CHF"),
            OpeningBalance.Declared(50_000, oggi),
        ).let { (it as AccountResult.Saved).id }

        val elenco = conti.overview()
        assertEquals(10_000, elenco.liquidity, "senza tassi di cambio, i franchi non si sommano agli euro")
        assertEquals(listOf(esteri), elenco.outsideBaseCurrency.map { it.id })
    }

    @Test
    fun `i conti in valuta diversa vengono convertiti nel totale quando i tassi sono disponibili`() {
        creaConto("Contanti", "cash", OpeningBalance.Declared(10_000, oggi))
        conti.create(
            AccountDraft(name = "Dollari", typeId = tipo("bank"), currency = "USD"),
            OpeningBalance.Declared(10_000, oggi),
        )

        val exchangeRates = it.mybudget.core.currency.ExchangeRateService(db, it.mybudget.core.net.createHttpClient())
        db.currencyQueries.upsertRate(
            it.mybudget.core.db.Exchange_rate(
                rate_date = oggi.toEpochDays().toLong(),
                from_currency = "USD",
                to_currency = "EUR",
                rate = 0.90,
                source = "ECB",
                fetched_at = now,
            )
        )

        val contiConTassi = AccountService(db, ledgerId, { now }, { oggi }, exchangeRates)
        val elenco = contiConTassi.overview()
        assertEquals(19_000, elenco.liquidity, "100 EUR + (100 USD * 0.90 = 90 EUR) = 190 EUR")
        assertEquals(19_000, elenco.netWorth)
        assertTrue(elenco.outsideBaseCurrency.isEmpty())
    }

    @Test
    fun `il conteggio dei movimenti arriva insieme all'elenco`() {
        val id = creaConto("Contanti", "cash")
        spesa(id, 1_000)
        spesa(id, 2_000)

        assertEquals(2, conti.overview().all.single().movements)
    }

    // ------------------------------------------------------------ modifica

    @Test
    fun `modificare un conto ne cambia i campi senza toccare il saldo iniziale`() {
        val id = creaConto("Contati", "cash", OpeningBalance.Declared(7_000, LocalDate(2020, 1, 1)))

        val esito = conti.update(
            conti.view(id)!!.asDraft().copy(name = "Contanti", lowBalanceAlert = 2_000, notes = "In tasca"),
        )
        assertTrue(esito is AccountResult.Saved)

        val conto = conti.view(id)!!
        assertEquals("Contanti", conto.name)
        assertEquals(2_000, conto.lowBalanceAlert)
        assertEquals("In tasca", conto.notes)
        assertEquals(7_000, conto.openingBalance, "il punto di partenza non si tocca da qui")
        assertEquals(LocalDate(2020, 1, 1), conto.openingDate)
    }

    @Test
    fun `la soglia di avviso dice quando il conto e' sotto`() {
        val id = creaConto("Contanti", "cash", OpeningBalance.Declared(5_000, oggi))
        conti.update(conti.view(id)!!.asDraft().copy(lowBalanceAlert = 10_000))

        assertTrue(conti.view(id)!!.belowThreshold)

        conti.update(conti.view(id)!!.asDraft().copy(lowBalanceAlert = null))
        assertFalse(conti.view(id)!!.belowThreshold, "soglia spenta, nessun avviso")
    }

    // --------------------------------------------- il saldo mostrato in home

    @Test
    fun `con tutti i conti il saldo somma solo quelli scelti nelle impostazioni`() {
        val contanti = creaConto("Contanti", "cash", OpeningBalance.Declared(10_000, oggi))
        val hype = creaConto("Hype", "prepaid", OpeningBalance.Declared(5_000, oggi))
        val intesa = creaConto("Intesa", "bank", OpeningBalance.Declared(100_000, oggi))

        // Intesa e gli investimenti fuori dal saldo, come da esempio.
        conti.setCountsInBalance(intesa, false)

        val saldo = conti.balanceFor()
        assertEquals(15_000, saldo.total, "contanti e prepagata, non il conto bancario")
        assertEquals(2, saldo.accounts)
        assertEquals(1, saldo.excluded)
        assertTrue(saldo.isFiltered, "l'interfaccia deve poter dire che non e' tutto")
        assertEquals(setOf(contanti, hype).size, saldo.accounts)
    }

    @Test
    fun `scegliendo un conto preciso il suo saldo si vede comunque`() {
        val intesa = creaConto("Intesa", "bank", OpeningBalance.Declared(100_000, oggi))
        conti.setCountsInBalance(intesa, false)

        val saldo = conti.balanceFor(setOf(intesa))

        assertEquals(
            100_000, saldo.total,
            "l'hai chiesto tu: nasconderlo perche' non conta nel totale sarebbe solo confondente",
        )
        assertEquals(0, saldo.excluded)
    }

    @Test
    fun `il saldo della home non conta i conti chiusi`() {
        creaConto("Vivo", "cash", OpeningBalance.Declared(10_000, oggi))
        val chiuso = creaConto("Chiuso", "bank", OpeningBalance.Declared(99_900, oggi))
        conti.setClosed(chiuso, true)

        assertEquals(10_000, conti.balanceFor().total)
    }

    @Test
    fun `decidere chi conta nel saldo non tocca il resto del conto`() {
        val id = creaConto("Hype", "prepaid", OpeningBalance.Declared(5_000, oggi))
        conti.update(conti.view(id)!!.asDraft().copy(notes = "La carta gialla", lowBalanceAlert = 1_000))

        conti.setCountsInBalance(id, false)

        val dopo = conti.view(id)!!
        assertFalse(dopo.countsLiquidity)
        assertEquals("La carta gialla", dopo.notes, "una spunta non azzera le note")
        assertEquals(1_000, dopo.lowBalanceAlert)
        assertEquals(5_000, dopo.openingBalance)
    }

    // ------------------------------------------------------------ rettifica di cassa

    @Test
    fun `il riconteggio scrive la differenza come movimento invece di aggiustare l'inizio`() {
        val id = creaConto("Contanti", "cash", OpeningBalance.Declared(10_000, LocalDate(2026, 1, 1)))
        spesa(id, 2_500)
        // In tasca ce ne sono 70, non 75: cinque euro spesi e mai segnati.

        val esito = conti.adjustCash(id, counted = 7_000)

        assertTrue(esito is AdjustmentResult.Recorded, "$esito")
        assertEquals(-500, esito.difference)
        assertEquals(7_000, conti.view(id)!!.balance, "adesso il conto dice quello che c'e' davvero")

        val rettifica = movimenti.load(esito.txnId)!!
        assertEquals(TxnKind.ADJUSTMENT, rettifica.kind)
        assertEquals(
            DefaultCategories.cashAdjustmentId(ledgerId),
            rettifica.lines.single().categoryId,
            "sulla categoria di sistema, cosi' si ritrovano tutte insieme",
        )
        assertEquals(
            10_000, conti.view(id)!!.openingBalance,
            "i soldi non erano sbagliati all'inizio: sono spariti per strada",
        )
    }

    @Test
    fun `un riconteggio che torna non scrive un movimento da zero euro`() {
        val id = creaConto("Contanti", "cash", OpeningBalance.Declared(10_000, LocalDate(2026, 1, 1)))

        assertEquals(AdjustmentResult.AlreadyMatching, conti.adjustCash(id, counted = 10_000))
        assertEquals(0, conti.view(id)!!.movements)
    }

    @Test
    fun `il riconteggio funziona anche verso l'alto`() {
        val id = creaConto("Contanti", "cash", OpeningBalance.Declared(10_000, LocalDate(2026, 1, 1)))

        val esito = conti.adjustCash(id, counted = 12_000)

        assertTrue(esito is AdjustmentResult.Recorded)
        assertEquals(2_000, esito.difference, "un banconota ritrovata in un cappotto")
        assertEquals(12_000, conti.view(id)!!.balance)
    }

    // ------------------------------------------------------------- riordino

    @Test
    fun `l'ordine deciso trascinando e' quello che si ritrova`() {
        val intesa = creaConto("Intesa")
        val revolut = creaConto("Revolut")
        val n26 = creaConto("N26")

        conti.reorder(listOf(n26, intesa, revolut))

        val gruppo = conti.overview().active.single { it.typeId == tipo("bank") }
        assertEquals(listOf("N26", "Intesa", "Revolut"), gruppo.accounts.map { it.name })
    }

    @Test
    fun `l'ordine di un gruppo non tocca quello degli altri`() {
        val intesa = creaConto("Intesa")
        val revolut = creaConto("Revolut")
        val contanti = creaConto("Contanti", "cash")
        val salvadanaio = creaConto("Salvadanaio", "cash")

        conti.reorder(listOf(revolut, intesa))

        val elenco = conti.overview().active
        assertEquals(
            listOf("Revolut", "Intesa"),
            elenco.single { it.typeId == tipo("bank") }.accounts.map { it.name },
        )
        assertEquals(
            listOf("Contanti", "Salvadanaio"),
            elenco.single { it.typeId == tipo("cash") }.accounts.map { it.name },
            "i contanti sono rimasti dove stavano",
        )
        assertEquals(setOf(contanti, salvadanaio), elenco
            .single { it.typeId == tipo("cash") }.accounts.map { it.id }.toSet())
    }

    @Test
    fun `riordinare un conto solo non scrive niente`() {
        val id = creaConto("Intesa")
        val prima = db.accountQueries.selectAccountById(id).executeAsOne().updated_at

        conti.reorder(listOf(id))

        assertEquals(prima, db.accountQueries.selectAccountById(id).executeAsOne().updated_at)
    }

    // ------------------------------------------------ l'andamento nel tempo

    @Test
    fun `l'andamento dice quanto si aveva alla fine di ogni mese`() {
        val id = creaConto(
            "Intesa",
            opening = OpeningBalance.Declared(100_000, LocalDate(2026, 1, 1)),
        )
        spesa(id, 20_000, LocalDate(2026, 6, 15))
        spesa(id, 30_000, LocalDate(2026, 8, 10))

        val punti = conti.andamento(fino = oggi, mesi = 4)

        assertEquals(4, punti.size, "quattro mesi, quattro punti")
        assertEquals(
            listOf(LocalDate(2026, 5, 31), LocalDate(2026, 6, 30),
                LocalDate(2026, 7, 31), LocalDate(2026, 8, 31)),
            punti.map { it.fine },
            "e sono le fini di mese, dalla piu' vecchia",
        )
        assertEquals(100_000, punti[0].netWorth, "a maggio ancora tutto")
        assertEquals(80_000, punti[1].netWorth, "a giugno meno la spesa di giugno")
        assertEquals(80_000, punti[2].netWorth, "a luglio niente di nuovo")
        assertEquals(50_000, punti[3].netWorth, "ad agosto meno anche quella di agosto")
    }

    @Test
    fun `un conto non esiste prima della data del suo saldo iniziale`() {
        // Un conto aperto a luglio non deve comparire a maggio con dentro i
        // soldi di oggi: il grafico direbbe che c'erano e non c'erano.
        creaConto("Nuovo", opening = OpeningBalance.Declared(50_000, LocalDate(2026, 7, 1)))

        val punti = conti.andamento(fino = oggi, mesi = 4)

        assertEquals(0, punti[0].netWorth, "a maggio il conto non c'era")
        assertEquals(0, punti[1].netWorth, "a giugno nemmeno")
        assertEquals(50_000, punti[2].netWorth, "a luglio si'")
    }

    @Test
    fun `liquidita' e patrimonio sono due linee diverse`() {
        // Gli investimenti fanno patrimonio ma non sono soldi che si possono
        // spendere domani: vedere le due linee separate e' proprio il punto.
        creaConto("Contanti", "cash", OpeningBalance.Declared(20_000, LocalDate(2026, 1, 1)))
        val fondo = creaConto("Fondo", "investment", OpeningBalance.Declared(500_000, LocalDate(2026, 1, 1)))

        val ultimo = conti.andamento(fino = oggi, mesi = 2).last()

        assertEquals(20_000, ultimo.liquidity, "il fondo non e' liquidita'")
        assertEquals(520_000, ultimo.netWorth, "ma e' patrimonio")
        assertNotNull(fondo)
    }

    @Test
    fun `l'ultimo punto coincide con il patrimonio di oggi`() {
        // Se il numero grande e l'ultimo punto del grafico dicessero due cose
        // diverse, non ci si fiderebbe piu' di nessuno dei due.
        val id = creaConto("Intesa", opening = OpeningBalance.Declared(100_000, LocalDate(2026, 1, 1)))
        spesa(id, 25_000, LocalDate(2026, 8, 5))

        assertEquals(
            conti.overview().netWorth,
            conti.andamento(fino = oggi, mesi = 3).last().netWorth,
        )
    }

    @Test
    fun `senza conti l'andamento e' vuoto invece di essere una riga di zeri`() {
        assertTrue(conti.andamento(fino = oggi).isEmpty())
    }

    @Test
    fun `un solo tasso registrato basta a convertire il conto estero su tutti i mesi del grafico`() {
        // Il tasso in cache non e' per una data sola: [ExchangeRateService.cached]
        // ripiega gia' da sola sull'ultimo conosciuto quando non ce n'e' uno
        // esatto per il giorno chiesto. Un conto estero non deve quindi
        // comparire in un mese si' e nell'altro no a seconda di quando e'
        // stato registrato l'unico tasso che si ha.
        val esteri = conti.create(
            AccountDraft(name = "Franchi", typeId = tipo("foreign"), currency = "CHF"),
            OpeningBalance.Declared(10_000, LocalDate(2026, 1, 1)),
        )
        assertTrue(esteri is AccountResult.Saved, "$esteri")

        val exchangeRates = it.mybudget.core.currency.ExchangeRateService(db, it.mybudget.core.net.createHttpClient())
        db.currencyQueries.upsertRate(
            it.mybudget.core.db.Exchange_rate(
                rate_date = oggi.toEpochDays().toLong(),
                from_currency = "CHF",
                to_currency = "EUR",
                rate = 1.05,
                source = "ECB",
                fetched_at = now,
            )
        )
        val contiConTassi = AccountService(db, ledgerId, { now }, { oggi }, exchangeRates)

        val punti = contiConTassi.andamento(fino = oggi, mesi = 4)

        assertTrue(
            punti.all { it.netWorth == 10_500L },
            "tutti i mesi devono vedere il conto estero convertito, non solo quello vicino al tasso registrato: $punti",
        )
    }

    @Test
    fun `activeAccountViews e activeAccountGroups riflettono i saldi attualizzati con le transazioni`() {
        val id = creaConto("Conto Corrente", opening = OpeningBalance.Declared(100_000, LocalDate(2026, 1, 1)))
        spesa(id, 25_000, LocalDate(2026, 8, 5))

        val views = conti.activeAccountViews()
        val cView = views.first { it.id == id }
        assertEquals(75_000, cView.balance, "il saldo in activeAccountViews deve riflettere la spesa di 25.000")

        val groups = conti.activeAccountGroups()
        val cGroup = groups.flatMap { it.accounts }.first { it.id == id }
        assertEquals(75_000, cGroup.balance, "il saldo in activeAccountGroups deve riflettere la spesa di 25.000")
    }
}
