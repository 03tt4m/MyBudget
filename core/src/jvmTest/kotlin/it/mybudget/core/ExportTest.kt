package it.mybudget.core

import it.mybudget.core.account.AccountService
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.export.EsitoExport
import it.mybudget.core.export.ExportRepository
import it.mybudget.core.export.ExportService
import it.mybudget.core.export.ModalitaGiroconti
import it.mybudget.core.export.RaggruppamentoConti
import it.mybudget.core.export.TipoExport
import it.mybudget.core.home.DateRange
import it.mybudget.core.importer.ImportAnalyzer
import it.mybudget.core.importer.ImportPlan
import it.mybudget.core.importer.ImportRunner
import it.mybudget.core.importer.LegacyXlsxParser
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/**
 * L'export, provato dove puo' sbagliare davvero.
 *
 * La prova che conta e' il giro completo: si importa il campione, si riesporta
 * nel formato compatibile, e si rilegge il file prodotto con lo stesso lettore
 * dell'import. E' l'unica verifica che dice davvero se "compatibile" e' vero -
 * un confronto fra i nomi delle colonne passerebbe anche con le date scritte
 * come numeri o gli importi come testo, cioe' con un file che si apre e non
 * significa niente.
 */
class ExportTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private val now = 1_756_000_000_000L

    private val campione = File("src/jvmTest/resources/storico-campione.xlsx")
    private lateinit var cartella: File

    /** Abbastanza largo da contenere il campione, che parte dal 2023. */
    private val tuttoIlTempo = DateRange(LocalDate(2000, 1, 1), LocalDate(2099, 12, 31))

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        cartella = File.createTempFile("mybudget-export", "").let {
            it.delete(); it.mkdirs(); it
        }

        val parsed = LegacyXlsxParser().parse(campione)
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(parsed)
        ImportRunner(db, ledgerId) { now }.run(
            parsed,
            ImportPlan(accountTypes = anteprima.accounts.associate { it.name to it.suggestedType }),
            campione.name,
        )
    }

    @AfterTest
    fun tearDown() {
        cartella.deleteRecursively()
    }

    private fun servizio() = ExportService(db, ledgerId)

    private fun esporta(tipo: TipoExport, conti: Set<String> = emptySet()): EsitoExport =
        servizio().esporta(
            tipo = tipo,
            destinazione = File(cartella, "prova.${tipo.estensione}"),
            periodo = tuttoIlTempo,
            nomePeriodo = "Tutti i tempi",
            accountIds = conti,
            titoloConti = "Prova",
        )

    // ------------------------------------------------- il giro completo

    @Test
    fun `quello che esce dall'export compatibile rientra dall'import`() {
        val esito = esporta(TipoExport.EXCEL_COMPATIBILE)
        assertTrue(esito is EsitoExport.Fatto, "l'export doveva riuscire: $esito")

        val riletto = LegacyXlsxParser().parse(esito.file)

        assertTrue(
            riletto.skipped.isEmpty(),
            "il lettore non doveva scartare niente di quello che abbiamo scritto: ${riletto.skipped}",
        )
        assertEquals(listOf("Spese", "Entrate", "Bonifici"), riletto.sheetsFound)

        val originale = LegacyXlsxParser().parse(campione)
        assertEquals(
            originale.movements.count { !it.income },
            riletto.movements.count { !it.income },
            "le spese devono essere le stesse di quelle importate",
        )
        assertEquals(
            originale.movements.count { it.income },
            riletto.movements.count { it.income },
        )
        assertEquals(originale.transfers.size, riletto.transfers.size)
    }

    @Test
    fun `gli importi e le date sopravvivono al giro`() {
        val esito = esporta(TipoExport.EXCEL_COMPATIBILE) as EsitoExport.Fatto
        val originale = LegacyXlsxParser().parse(campione)
        val riletto = LegacyXlsxParser().parse(esito.file)

        // La somma di tutte le spese e' il controllo che scopre un separatore
        // decimale sbagliato, una divisione per cento in virgola mobile o una
        // riga persa: tre modi diversi di rompere un export, un numero solo.
        assertEquals(
            originale.movements.filter { !it.income }.sumOf { it.amountBase },
            riletto.movements.filter { !it.income }.sumOf { it.amountBase },
        )
        assertEquals(
            originale.movements.filter { it.income }.sumOf { it.amountBase },
            riletto.movements.filter { it.income }.sumOf { it.amountBase },
        )
        assertEquals(
            originale.transfers.sumOf { it.amountOut },
            riletto.transfers.sumOf { it.amountOut },
        )

        // Le date sono la parte che si rompe in silenzio: scritte senza il
        // formato giusto tornerebbero indietro come "46261" e il lettore le
        // scarterebbe, oppure - peggio - le leggerebbe spostate di un giorno.
        assertEquals(
            originale.movements.map { it.date }.sorted(),
            riletto.movements.map { it.date }.sorted(),
        )
    }

    @Test
    fun `le note e i caratteri accentati arrivano dall'altra parte`() {
        val esito = esporta(TipoExport.EXCEL_COMPATIBILE) as EsitoExport.Fatto
        val note = LegacyXlsxParser().parse(esito.file).movements.map { it.note }

        assertContains(note, "Caffè al bar")
    }

    // ------------------------------------------------------- l'estratto conto

    @Test
    fun `il saldo progressivo dell'estratto conto finisce sul saldo del conto`() {
        val conti = AccountService(db, ledgerId).overview().all
        val conto = conti.first { it.movements > 0 }

        val estratto = ExportRepository(db, ledgerId).estrattoConto(setOf(conto.id), tuttoIlTempo, conto.name)
        assertNotNull(estratto)

        // L'ultima riga dell'estratto dice quanto restava dopo l'ultimo
        // movimento: guardando tutto il tempo, e' il saldo del conto. Se le due
        // cose non coincidono, o l'estratto salta delle righe o il saldo
        // iniziale viene contato due volte.
        assertEquals(conto.balance, estratto.saldoFinale)
        assertEquals(conto.movements, estratto.righe.size)

        // E ogni riga deve reggere da sola: il saldo dopo e' quello prima piu'
        // l'importo, senza scorciatoie.
        var atteso = estratto.saldoIniziale
        estratto.righe.forEach { riga ->
            atteso += riga.importo
            assertEquals(atteso, riga.saldoDopo, "il progressivo si è perso su ${riga.descrizione}")
        }
    }

    @Test
    fun `l'estratto conto comincia dal saldo della sera prima`() {
        val conti = AccountService(db, ledgerId).overview().all
        val conto = conti.first { it.movements > 1 }

        val completo = ExportRepository(db, ledgerId).estrattoConto(setOf(conto.id), tuttoIlTempo, conto.name)!!
        val meta = completo.righe[completo.righe.size / 2].data

        val secondaMeta = ExportRepository(db, ledgerId)
            .estrattoConto(setOf(conto.id), DateRange(meta, tuttoIlTempo.to), conto.name)!!

        // Un periodo che comincia a meta' deve partire da quanto c'era prima,
        // non da zero: il saldo finale non cambia solo per aver guardato un
        // pezzo piu' corto.
        assertEquals(completo.saldoFinale, secondaMeta.saldoFinale)
    }

    @Test
    fun `un estratto su piu conti somma i saldi e non perde nessun movimento`() {
        val conti = AccountService(db, ledgerId).overview().all.filter { it.currency == "EUR" }
        val dati = ExportRepository(db, ledgerId)

        val insieme = dati.estrattoConto(emptySet(), tuttoIlTempo, "Tutti")!!

        // Il saldo finale di tutti insieme e' la somma dei saldi: se non lo e',
        // o si contano dei movimenti due volte o se ne perde qualcuno.
        assertEquals(conti.sumOf { it.balance }, insieme.saldoFinale)
        assertEquals(conti.sumOf { it.movements }, insieme.righe.size)

        // E il progressivo deve reggere anche mescolando conti diversi.
        var atteso = insieme.saldoIniziale
        insieme.righe.forEach { riga ->
            atteso += riga.importo
            assertEquals(atteso, riga.saldoDopo, "il progressivo si e' perso su ${riga.descrizione}")
        }
    }

    @Test
    fun `un estratto su due conti e la somma dei due presi da soli`() {
        val conti = AccountService(db, ledgerId).overview().all
            .filter { it.currency == "EUR" && it.movements > 0 }
            .take(2)
        val dati = ExportRepository(db, ledgerId)

        val insieme = dati.estrattoConto(conti.map { it.id }.toSet(), tuttoIlTempo, "Due")!!
        val separati = conti.map { dati.estrattoConto(setOf(it.id), tuttoIlTempo, it.name)!! }

        assertEquals(separati.sumOf { it.saldoIniziale }, insieme.saldoIniziale)
        assertEquals(separati.sumOf { it.saldoFinale }, insieme.saldoFinale)
        assertEquals(separati.sumOf { it.righe.size }, insieme.righe.size)
        assertTrue(insieme.piuDiUnConto, "con due conti la colonna del conto deve comparire")
    }

    @Test
    fun `i conti in un'altra valuta restano fuori dal totale, ma si dicono`() {
        val dati = ExportRepository(db, ledgerId)
        val tutti = AccountService(db, ledgerId).overview().all
        val stranieri = tutti.filter { it.currency != "EUR" }
        // Il campione ne contiene uno apposta: se un giorno sparisse, questa
        // prova non verificherebbe piu' niente e va saputo.
        assertTrue(stranieri.isNotEmpty(), "il campione doveva avere un conto in valuta")

        val insieme = dati.estrattoConto(emptySet(), tuttoIlTempo, "Tutti")!!

        assertEquals("EUR", insieme.valuta)
        assertEquals(
            stranieri.map { it.id }.toSet(),
            insieme.esclusi.map { it.id }.toSet(),
            "i conti in valuta diversa vanno nominati, non fatti sparire",
        )
        assertTrue(insieme.conti.none { it.currency != "EUR" })
    }

    @Test
    fun `un solo conto in valuta straniera si legge nella sua valuta`() {
        val straniero = AccountService(db, ledgerId).overview().all.first { it.currency != "EUR" }
        val estratto = ExportRepository(db, ledgerId)
            .estrattoConto(setOf(straniero.id), tuttoIlTempo, straniero.name)!!

        // Da solo non c'e' niente da mescolare: si usa la sua valuta e non si
        // esclude proprio il conto che si e' chiesto di vedere.
        assertEquals(straniero.currency, estratto.valuta)
        assertTrue(estratto.esclusi.isEmpty())
        assertEquals(straniero.balance, estratto.saldoFinale)
    }

    @Test
    fun `l estratto conto con piu valute crea sezioni separate per ciascuna valuta`() {
        val dati = ExportRepository(db, ledgerId)
        val estratto = dati.estrattoConto(emptySet(), tuttoIlTempo, "Tutti")!!
        assertTrue(estratto.sezioniValuta.size >= 2, "deve contenere almeno 2 sezioni valuta (es. EUR e USD)")
        val eur = estratto.sezioniValuta.first { it.valuta == "EUR" }
        assertEquals("EUR", eur.valuta)
        val nonEur = estratto.sezioniValuta.filter { it.valuta != "EUR" }
        assertTrue(nonEur.isNotEmpty(), "devono esserci sezioni per le valute non-EUR")
        nonEur.forEach { sez ->
            assertTrue(sez.conti.all { it.currency == sez.valuta })
            assertEquals(sez.saldoIniziale + sez.righe.sumOf { it.importo }, sez.saldoFinale)
        }
    }

    @Test
    fun `l opzione escludi giroconti rimuove tutti i transfer dal flusso dell estratto`() {
        val dati = ExportRepository(db, ledgerId)
        val estrattoStandard = dati.estrattoConto(emptySet(), tuttoIlTempo, "Tutti", ModalitaGiroconti.INCLUDI)!!
        val haGiroconti = estrattoStandard.righe.any { it.tipo == TxnKind.TRANSFER }
        assertTrue(haGiroconti, "il dataset di prova deve contenere almeno un giroconto")

        val estrattoSenzaGiro = dati.estrattoConto(emptySet(), tuttoIlTempo, "Tutti", ModalitaGiroconti.ESCLUDI)!!
        assertTrue(estrattoSenzaGiro.righe.none { it.tipo == TxnKind.TRANSFER }, "nessun giroconto deve essere presente")
        assertTrue(estrattoSenzaGiro.girocontiSeparati.isEmpty())
        assertTrue(estrattoSenzaGiro.righe.size < estrattoStandard.righe.size)
    }

    @Test
    fun `l opzione sezione separata isola i giroconti in una tabella dedicata`() {
        val dati = ExportRepository(db, ledgerId)
        val estrattoSeparati = dati.estrattoConto(emptySet(), tuttoIlTempo, "Tutti", ModalitaGiroconti.SEZIONE_SEPARATA)!!
        assertTrue(estrattoSeparati.righe.none { it.tipo == TxnKind.TRANSFER }, "le righe principali non devono contenere giroconti")
        assertTrue(estrattoSeparati.girocontiSeparati.isNotEmpty(), "i giroconti devono essere nella sezione dedicata")
        assertTrue(estrattoSeparati.girocontiSeparati.all { it.tipo == TxnKind.TRANSFER })
    }

    @Test
    fun `l opzione dividi per conto crea sottosezioni per ciascun conto con saldi coerenti`() {
        val dati = ExportRepository(db, ledgerId)
        val estrattoDiviso = dati.estrattoConto(emptySet(), tuttoIlTempo, "Tutti", raggruppamento = RaggruppamentoConti.DIVISI_PER_CONTO)!!
        val sezioneEur = estrattoDiviso.sezioniValuta.first { it.valuta == "EUR" }
        assertTrue(sezioneEur.sottoSezioniConto.size > 1, "deve avere sottosezioni per ciascun conto EUR")
        sezioneEur.sottoSezioniConto.forEach { sotto ->
            assertEquals(sotto.saldoIniziale + sotto.righe.sumOf { it.importo }, sotto.saldoFinale)
            assertEquals(sotto.conto.balance, sotto.saldoFinale)
        }
    }

    // --------------------------------------------------- l'estratto per debitore

    /**
     * Due debitori con dei crediti sopra le spese gia' importate.
     *
     * L'import del campione non produce crediti da solo - i rimborsi storici
     * diventano crediti solo se glielo si chiede, ed e' un altro modulo - e
     * costruirli qui e' anche meglio: le cifre attese sono scritte, invece di
     * dipendere da cosa capita di esserci nel campione.
     *
     * @return l'identificatore delle due persone.
     */
    private fun creaDeiCrediti(): Pair<String, String> {
        val crediti = ClaimService(db, ledgerId) { now }
        val sabrina = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id
        val marco = (crediti.createPerson(PersonDraft(name = "Marco")) as ClaimResult.Saved).id

        // Le righe di spesa gia' importate, una per data e dalla piu' vecchia.
        // `distinctBy` non e' un vezzo: nel campione le prime spese cadono
        // tutte lo stesso giorno, e senza date diverse un estratto ritagliato
        // a meta' conterrebbe comunque tutto - la prova passerebbe senza
        // verificare quello per cui esiste.
        val righe = ExportRepository(db, ledgerId).voci(tuttoIlTempo)
            .filter { it.esce && it.tipo != TxnKind.TRANSFER }
            .sortedBy { it.data }
            .distinctBy { it.data }

        // Sabrina: due anticipi, il primo rientrato del tutto e il secondo no.
        val primo = righe[0]
        val secondo = righe[1]
        val unoSabrina = (crediti.setClaimOnLine(primo.lineId, sabrina, 1_000, primo.data)
            as ClaimResult.Saved).id
        crediti.setClaimOnLine(secondo.lineId, sabrina, 2_000, secondo.data)
        crediti.settle(unoSabrina, 1_000, secondo.data)

        // Marco: un anticipo solo, rientrato a meta'.
        val terzo = righe[2]
        val unoMarco = (crediti.setClaimOnLine(terzo.lineId, marco, 5_000, terzo.data)
            as ClaimResult.Saved).id
        crediti.settle(unoMarco, 2_000, righe[3].data)

        return sabrina to marco
    }


    @Test
    fun `l'estratto di un debitore mette in fila anticipi e rimborsi`() {
        creaDeiCrediti()
        val dati = ExportRepository(db, ledgerId)

        val estratti = dati.estrattiPersone(tuttoIlTempo)
        assertEquals(2, dati.debitori().size)
        assertEquals(2, estratti.size)

        // Sabrina: trenta anticipati, dieci rientrati, venti ancora da avere.
        val sabrina = estratti.first { it.persona == "Sabrina" }
        assertEquals(3_000, sabrina.anticipato)
        assertEquals(1_000, sabrina.rientrato)
        assertEquals(2_000, sabrina.dovutoDopo)
        assertEquals(3, sabrina.righe.size, "due anticipi e un rimborso")

        // Le spese gia' rimborsate ci sono, ed e' il punto del documento: una
        // sola delle due righe di anticipo risulta chiusa.
        assertEquals(1, sabrina.righe.count { it.importo > 0 && it.rimborsato })
        assertEquals(1, sabrina.righe.count { it.importo > 0 && !it.rimborsato })

        estratti.forEach { estratto ->
            // Guardando tutto il tempo non c'e' niente che venga da prima, e
            // quello che deve alla fine e' anticipato meno rientrato.
            assertEquals(0L, estratto.dovutoPrima)
            assertEquals(estratto.anticipato - estratto.rientrato, estratto.dovutoDopo)

            // Il progressivo deve reggere riga per riga, come nell'estratto conto.
            var atteso = estratto.dovutoPrima
            estratto.righe.forEach { riga ->
                atteso += riga.importo
                assertEquals(atteso, riga.dovutoDopo, "il progressivo si e' perso su ${riga.descrizione}")
            }
        }
    }

    @Test
    fun `quello che resta da avere e' quello che dice la schermata Crediti`() {
        creaDeiCrediti()
        val dati = ExportRepository(db, ledgerId)
        val crediti = ClaimService(db, ledgerId) { now }

        dati.estrattiPersone(tuttoIlTempo).forEach { estratto ->
            val secondoICrediti = crediti.claims()
                .filter { it.personId == estratto.personaId && it.isOpen }
                .sumOf { it.remaining }

            // Due strade diverse per lo stesso numero: l'estratto lo ricava
            // mettendo in fila i fatti, la schermata lo somma dai crediti
            // aperti. Se non coincidono, una delle due sta mentendo.
            assertEquals(secondoICrediti, estratto.dovutoDopo)
            assertEquals(secondoICrediti, estratto.ancoraAperti.sumOf { it.remaining })
        }
    }

    @Test
    fun `un periodo che comincia dopo si porta dietro quello che era gia' dovuto`() {
        creaDeiCrediti()
        val dati = ExportRepository(db, ledgerId)
        val completo = dati.estrattiPersone(tuttoIlTempo).first { it.righe.size > 1 }

        val meta = completo.righe[completo.righe.size / 2].data
        val secondaMeta = dati
            .estrattiPersone(DateRange(meta, tuttoIlTempo.to), completo.personaId)
            .single()

        // Guardare un pezzo piu' corto non cambia quanto deve alla fine: quello
        // che non si vede sta in "doveva gia' prima".
        assertEquals(completo.dovutoDopo, secondaMeta.dovutoDopo)
        assertTrue(secondaMeta.righe.size < completo.righe.size)
    }

    @Test
    fun `il totale dovuto somma le spese del periodo e quello rimasto aperto di prima`() {
        creaDeiCrediti()
        val dati = ExportRepository(db, ledgerId)
        val completo = dati.estrattiPersone(tuttoIlTempo).first { it.righe.size > 1 }
        val meta = completo.righe[completo.righe.size / 2].data
        val pezzo = dati.estrattiPersone(DateRange(meta, tuttoIlTempo.to), completo.personaId).single()

        // Le due strade - i fatti in fila e i crediti fotografati a fine
        // periodo - devono arrivare allo stesso numero.
        assertEquals(pezzo.dovutoDopo, pezzo.totaleDovuto)
        assertTrue(pezzo.delPeriodo.all { it.credito.date >= meta })
        assertTrue(pezzo.apertiDiPrima.all { it.credito.date < meta && it.resta > 0 })
        assertTrue(pezzo.rimborsiDiPrima.all { it.dataSpesa < meta && it.dataRimborso >= meta })
        // I rimborsi di spese precedenti sono rientri del periodo: tutti
        // insieme a quelli delle spese nuove fanno il rientrato del periodo.
        assertEquals(
            pezzo.rientrato,
            pezzo.rimborsiDiPrima.sumOf { it.importo } + pezzo.delPeriodo.sumOf { it.rientrato },
        )
    }

    /** Solo a mano: con MYBUDGET_ESEMPI_EXPORT=<cartella> scrive un file per formato, per guardarli. */
    @Test
    fun `esempi di ogni formato da guardare`() {
        val dove = System.getenv("MYBUDGET_ESEMPI_EXPORT") ?: return
        creaDeiCrediti()
        val anno = DateRange(LocalDate(2024, 1, 1), LocalDate(2024, 12, 31))
        TipoExport.entries.forEach { tipo ->
            servizio().esporta(
                tipo = tipo, destinazione = File(dove, "${tipo.name.lowercase()}.${tipo.estensione}"),
                periodo = anno, nomePeriodo = "2024",
                periodoPrima = DateRange(LocalDate(2023, 1, 1), LocalDate(2023, 12, 31)), nomePeriodoPrima = "2023",
            )
        }
    }

    @Test
    fun `l'estratto per debitore esce in PDF e in Excel`() {
        creaDeiCrediti()
        listOf(TipoExport.PDF_PERSONE, TipoExport.EXCEL_PERSONE).forEach { tipo ->
            val esito = servizio().esporta(
                tipo = tipo,
                destinazione = File(cartella, "debitori.${tipo.estensione}"),
                periodo = tuttoIlTempo,
                nomePeriodo = "Tutti i tempi",
            )
            assertTrue(esito is EsitoExport.Fatto, "$tipo doveva riuscire: $esito")
            assertTrue(esito.file.length() > 500, "$tipo e' venuto vuoto")
        }
    }

    @Test
    fun `nel PDF dei debitori ognuno ha la sua pagina`() {
        creaDeiCrediti()
        val esito = servizio().esporta(
            tipo = TipoExport.PDF_PERSONE,
            destinazione = File(cartella, "tutti.pdf"),
            periodo = tuttoIlTempo,
            nomePeriodo = "Tutti i tempi",
        ) as EsitoExport.Fatto

        // Una pagina per persona: e' un documento che si manda, e si condivide
        // la pagina di chi deve i soldi, non quella di tutti gli altri insieme.
        val testo = String(esito.file.readBytes(), Charsets.ISO_8859_1)
        assertEquals(2, Regex("/Type /Page[^s]").findAll(testo).count())
        assertEquals(2, Regex("""/Count (\d+)""").find(testo)!!.groupValues[1].toInt())
        assertContains(testo, "(Sabrina) Tj")
        assertContains(testo, "(Marco) Tj")

        // Con un debitore solo la pagina e' una: e' il caso in cui il documento
        // si manda davvero a qualcuno.
        val soloUno = servizio().esporta(
            tipo = TipoExport.PDF_PERSONE,
            destinazione = File(cartella, "uno.pdf"),
            periodo = tuttoIlTempo,
            nomePeriodo = "Tutti i tempi",
            personId = ExportRepository(db, ledgerId).debitori().first { it.second == "Marco" }.first,
        ) as EsitoExport.Fatto
        val unaSola = String(soloUno.file.readBytes(), Charsets.ISO_8859_1)
        assertEquals(1, Regex("/Type /Page[^s]").findAll(unaSola).count())
        assertContains(unaSola, "(Marco) Tj")
        assertTrue(!unaSola.contains("(Sabrina) Tj"), "non doveva esserci l'altra persona")
    }

    @Test
    fun `un debitore che non c'entra niente col periodo non finisce nel documento`() {
        creaDeiCrediti()
        val esito = servizio().esporta(
            tipo = TipoExport.PDF_PERSONE,
            destinazione = File(cartella, "nessuno.pdf"),
            periodo = DateRange(LocalDate(1990, 1, 1), LocalDate(1990, 12, 31)),
            nomePeriodo = "1990",
        )
        assertTrue(esito is EsitoExport.Vuoto, "doveva dire che non c'e' niente: $esito")
    }

    // ------------------------------------------------------------- i PDF

    @Test
    fun `i due PDF si scrivono e sono PDF`() {
        val conto = AccountService(db, ledgerId)
            .overview().all.first { it.movements > 0 }

        listOf(
            esporta(TipoExport.PDF_REPORT),
            servizio().esporta(
                tipo = TipoExport.PDF_ESTRATTO,
                destinazione = File(cartella, "estratto.pdf"),
                periodo = tuttoIlTempo,
                nomePeriodo = "Tutti i tempi",
                accountIds = setOf(conto.id),
                titoloConti = conto.name,
            ),
        ).forEach { esito ->
            val fatto = esito as? EsitoExport.Fatto
                ?: throw AssertionError("il PDF doveva riuscire: $esito")
            val byte = fatto.file.readBytes()

            assertTrue(byte.size > 500, "un PDF di ${byte.size} byte è vuoto")
            assertEquals("%PDF-1.4", String(byte.copyOfRange(0, 8), Charsets.ISO_8859_1))
            // La tabella xref e il trailer sono le due cose senza le quali un
            // lettore non apre il file, e sono anche le due che si scrivono per
            // ultime: se manca il finale, manca tutto quello che c'era dopo.
            val coda = String(byte.copyOfRange(byte.size - 64, byte.size), Charsets.ISO_8859_1)
            assertContains(coda, "startxref")
            assertContains(coda, "%%EOF")
        }
    }

    /**
     * Il punto delicato di un PDF scritto a mano.
     *
     * Ogni pagina sono due oggetti in piu' - la pagina e il suo contenuto - e i
     * numeri con cui si citano a vicenda si assegnano contando: un errore di
     * uno produce un file che comincia bene e si apre vuoto dalla seconda
     * pagina in poi. Qui si costruisce una tabella abbastanza lunga da
     * spezzarsi, e si controlla che ogni offset della tabella xref cada
     * davvero sull'inizio dell'oggetto che dichiara.
     */
    @Test
    fun `un PDF di piu pagine tiene i riferimenti fra le pagine`() {
        val pdf = it.mybudget.core.export.PdfWriter()
        pdf.documento { pdf.titolo("Prova lunga") }
        pdf.tabella(
            colonne = listOf(
                it.mybudget.core.export.ColonnaPdf("Voce", 300f),
                it.mybudget.core.export.ColonnaPdf("Importo", 100f, numerica = true),
            ),
            righe = (1..200).map { listOf("Riga numero $it con una descrizione lunga", "$it,00") },
        )
        val byte = pdf.costruisci()
        val testo = String(byte, Charsets.ISO_8859_1)

        val pagine = Regex("/Type /Page[^s]").findAll(testo).count()
        assertTrue(pagine > 1, "duecento righe dovevano occupare più di una pagina")
        assertEquals(pagine, Regex("/Count (\\d+)").find(testo)!!.groupValues[1].toInt())

        val partenza = Regex("startxref\\s+(\\d+)").find(testo)!!.groupValues[1].toInt()
        val voci = Regex("(\\d{10}) \\d{5} n").findAll(testo.substring(partenza)).toList()
        voci.forEachIndexed { indice, voce ->
            val posizione = voce.groupValues[1].toInt()
            assertTrue(
                testo.startsWith("${indice + 1} 0 obj", posizione),
                "l'oggetto ${indice + 1} non comincia dove la tabella xref dice",
            )
        }
    }

    @Test
    fun `l'estratto conto di un conto senza movimenti lo dice invece di scrivere un foglio vuoto`() {
        val conto = AccountService(db, ledgerId).overview().all.first()
        val esito = servizio().esporta(
            tipo = TipoExport.PDF_ESTRATTO,
            destinazione = File(cartella, "vuoto.pdf"),
            periodo = DateRange(LocalDate(1990, 1, 1), LocalDate(1990, 12, 31)),
            nomePeriodo = "1990",
            accountIds = setOf(conto.id),
            titoloConti = conto.name,
        )
        assertTrue(esito is EsitoExport.Vuoto, "doveva dire che non c'è niente: $esito")
    }

    // ------------------------------------------------------- l'export completo

    @Test
    fun `l'export completo tiene una riga per voce e sa rimetterle insieme`() {
        val voci = ExportRepository(db, ledgerId).voci(tuttoIlTempo)

        assertTrue(voci.isNotEmpty())
        // Ogni movimento numera le sue voci da uno fino a quante sono: e' quello
        // che permette di ricomporre uno split leggendo il foglio.
        voci.groupBy { it.txnId }.forEach { (txnId, righe) ->
            assertEquals(
                (1..righe.size).toList(),
                righe.map { it.voce }.sorted(),
                "le voci di $txnId non sono numerate di seguito",
            )
            assertTrue(righe.all { it.voci == righe.size })
        }

        val esito = esporta(TipoExport.EXCEL_COMPLETO)
        assertTrue(esito is EsitoExport.Fatto, "l'export completo doveva riuscire: $esito")
        assertEquals(voci.size, (esito as EsitoExport.Fatto).righe)
    }

    @Test
    fun `un periodo senza movimenti non produce un file da aprire per scoprire che è vuoto`() {
        val esito = servizio().esporta(
            tipo = TipoExport.EXCEL_COMPATIBILE,
            destinazione = File(cartella, "niente.xlsx"),
            periodo = DateRange(LocalDate(1990, 1, 1), LocalDate(1990, 12, 31)),
            nomePeriodo = "1990",
        )
        assertTrue(esito is EsitoExport.Vuoto, "doveva dire che non c'è niente: $esito")
    }

    @Test
    fun `il nome del file mette la data davanti, così una cartella si ordina da sola`() {
        val nome = servizio().nomeFile(
            TipoExport.PDF_ESTRATTO, LocalDate(2026, 8, 28), "Conto Principale",
        )
        assertEquals("mybudget-2026-08-28-estratto-conto-principale.pdf", nome)
    }
}
