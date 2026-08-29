package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.LineDirection
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.Bootstrap
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.sync.CursoreServer
import it.mybudget.core.sync.SyncCall
import it.mybudget.core.sync.SyncEngine
import it.mybudget.core.sync.SyncEntity
import it.mybudget.core.sync.SyncRecord
import it.mybudget.core.sync.SyncTransport
import it.mybudget.core.sync.tuttiGliAdattatori
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

/**
 * Il segnalibro della sincronizzazione, messo alle strette.
 *
 * Queste prove sono nate rotte, il 28 agosto 2026, e raccontano il difetto che
 * hanno trovato: il segnalibro era **un istante**, e veniva usato come se fosse
 * un numero di sequenza. Un istante non e' unico e non cresce allo stesso modo
 * su due dispositivi, e da li' venivano due modi di perdere dati senza che
 * niente sembrasse rotto.
 *
 * Adesso il segnalibro e' una posizione: in spedizione la coppia (istante,
 * identificatore), in lettura l'ordine che detta il server. Le prove restano
 * qui perche' sono il genere di cosa che si rompe di nuovo la prossima volta
 * che qualcuno tocca il motore, e la seconda volta nessuno la cerchera'.
 */
class SegnalibroTest {

    private lateinit var computer: MyBudgetDb
    private lateinit var telefono: MyBudgetDb
    private lateinit var ledgerId: String
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 28)

    private val server = ServerFinto()

    @BeforeTest
    fun setUp() {
        computer = openDatabase(DriverFactory())
        ledgerId = LedgerService(computer).currentLedger(now).id
        telefono = openDatabase(DriverFactory())
        Bootstrap(telefono).createLedgerIfMissing(
            ledgerId = ledgerId, name = "Personale", ownerUid = "uid", now = now,
        )
    }

    /**
     * Un server in memoria che scorre come quello vero.
     *
     * Le due cose che contano: l'istante lo mette **lui** su ogni documento che
     * riceve, come fa Firestore con `setToServerValue`, e la fila e' ordinata
     * per `(server_at, id)` a partire da un cursore. Sono le stesse due cose che
     * `FirestoreClient` chiede nella query: se il motore regge qui, regge la'.
     */
    private class ServerFinto : SyncTransport {
        val documenti = linkedMapOf<Pair<SyncEntity, String>, SyncRecord>()

        /** Quante scritture sono arrivate: e' quello che si paga sul piano gratuito. */
        var scritture = 0
            private set

        private var orologio = 0L

        override suspend fun scrivi(ledgerId: String, record: SyncRecord): SyncCall<Unit> {
            scritture++
            documenti[record.entity to record.id] =
                record.copy(serverAt = etichetta(++orologio))
            return SyncCall.Ok(Unit)
        }

        override suspend fun cambiate(
            ledgerId: String,
            entity: SyncEntity,
            dopo: CursoreServer?,
            limite: Int,
        ): SyncCall<List<SyncRecord>> = SyncCall.Ok(
            documenti.values
                .filter { it.entity == entity }
                .sortedWith(compareBy({ it.serverAt }, { it.id }))
                .let { fila ->
                    if (dopo == null) fila
                    else fila.dropWhile {
                        val suo = it.serverAt.orEmpty()
                        suo < dopo.serverAt || (suo == dopo.serverAt && it.id <= dopo.id)
                    }
                }
                .take(limite)
        )

        private fun etichetta(tick: Long) =
            "2026-08-28T00:00:${tick.toString().padStart(9, '0')}Z"
    }

    private fun motore(db: MyBudgetDb) =
        SyncEngine(db, ledgerId, server, tuttiGliAdattatori(db, ledgerId)) { now }

    /**
     * Sincronizza finche' non c'e' piu' niente da dire.
     *
     * Un giro solo sposta duecento documenti: e' voluto, ed e' il motivo per
     * cui il report dice quanti ne restano in coda. Quello che conta e' che
     * ogni giro **avanzi**: il limite ai giri sta qui apposta, perche' con il
     * segnalibro fermo questo ciclo non finirebbe mai, e una prova che non
     * finisce e' peggio di una che fallisce.
     */
    private suspend fun fino(db: MyBudgetDb, giriMassimi: Int = 40): Int {
        var giri = 0
        while (giri < giriMassimi) {
            giri++
            val esito = motore(db).sincronizza()
            assertEquals(null, esito.errore, "il giro $giri e' fallito")
            if (esito.inCoda == 0 && !esito.qualcosaEFatto) return giri
        }
        return giri
    }

    /**
     * Il caso dell'import: tanti movimenti, tutti con lo stesso istante.
     *
     * L'importatore prende l'ora una volta sola e la scrive su tutte le righe,
     * quindi i duemilaquattrocento movimenti dello storico hanno lo stesso
     * `updated_at` al millisecondo. Con il segnalibro a istante, appena il primo
     * partiva il segnalibro andava a quel millisecondo e gli altri non erano
     * piu' "dopo" niente: **ne partivano 88 su 500**, e la sincronizzazione
     * diceva che era andata bene.
     */
    @Test
    fun `un import con un solo istante arriva tutto dall'altra parte`() = runTest {
        val quanti = 500
        val conto = conto("Conto Principale")
        repeat(quanti) { spesa(it) }

        val giri = fino(computer)
        assertEquals(
            quanti,
            server.documenti.count { it.key.first == SyncEntity.TRANSACTION },
            "il computer deve aver spedito tutti i movimenti, non un lotto",
        )
        assertTrue(giri < 40, "e deve averci messo un numero finito di giri: $giri")

        fino(telefono)

        assertEquals(
            computer.txnQueries.selectTxnsBetween(ledgerId, 0, Long.MAX_VALUE).executeAsList().size,
            telefono.txnQueries.selectTxnsBetween(ledgerId, 0, Long.MAX_VALUE).executeAsList().size,
            "e il telefono deve riceverli tutti",
        )
        assertEquals(
            AccountService(computer, ledgerId, { now }, { oggi }).view(conto)!!.balance,
            AccountService(telefono, ledgerId, { now }, { oggi }).view(conto)!!.balance,
            "con i due saldi che coincidono",
        )
    }

    /**
     * Due dispositivi con l'orologio che non concorda.
     *
     * Il telefono e' avanti di tre minuti. Con il segnalibro a istante, appena
     * il computer riceveva qualcosa scritto dal telefono il proprio segnalibro
     * finiva nel futuro, e da quel momento tutto quello che arrivava con l'ora
     * del computer era "prima" del segnalibro: non lo leggeva piu' nessuno.
     *
     * Adesso il segnalibro delle letture e' l'ordine del server, che e' lo
     * stesso per tutti e due a prescindere da che ora segnino i loro orologi.
     */
    @Test
    fun `un orologio indietro di tre minuti non fa sparire un movimento`() = runTest {
        val avanti = now + 3 * 60 * 1000
        conto("Conto Principale")
        val motoreTelefono = SyncEngine(
            telefono, ledgerId, server, tuttiGliAdattatori(telefono, ledgerId),
        ) { avanti }

        // 1. Il computer scrive con la sua ora e spedisce.
        spesa(1)
        motore(computer).sincronizza()

        // 2. Il telefono - avanti di tre minuti - riceve, e scrive una sua spesa.
        motoreTelefono.sincronizza()
        spesaSu(telefono, avanti)
        motoreTelefono.sincronizza()

        // 3. Il computer riceve quella del telefono: con il vecchio segnalibro,
        //    da qui in avanti era cieco a tutto quello che passava con un'ora
        //    piu' indietro di quella.
        motore(computer).sincronizza()
        assertEquals(
            2,
            computer.txnQueries.selectTxnsBetween(ledgerId, 0, Long.MAX_VALUE).executeAsList().size,
            "fin qui i due si sono capiti",
        )

        // 4. Il computer scrive ancora, sempre con la sua ora, che resta
        //    indietro di tre minuti rispetto a quella del telefono.
        spesaSu(computer, now + 1_000)
        motore(computer).sincronizza()
        assertEquals(
            3,
            server.documenti.count { it.key.first == SyncEntity.TRANSACTION },
            "la spesa nuova deve arrivare sul server",
        )

        // 5. E il telefono la deve vedere, benche' il suo orologio segni un'ora
        //    piu' avanti di quella scritta sopra.
        motoreTelefono.sincronizza()
        assertEquals(
            3,
            telefono.txnQueries.selectTxnsBetween(ledgerId, 0, Long.MAX_VALUE).executeAsList().size,
            "la spesa scritta dal dispositivo con l'orologio indietro deve arrivare lo stesso",
        )
    }

    /**
     * Due righe scritte nello stesso millisecondo, in due giri diversi.
     *
     * E' la forma piu' piccola del primo difetto, e si guarda senza cinquecento
     * movimenti: si spedisce, poi si scrive un'altra riga con lo stesso identico
     * istante. Con il segnalibro a istante la seconda non partiva mai; con la
     * coppia parte, perche' a parita' di istante decide l'identificatore.
     *
     * Gli identificatori si scelgono a mano e in ordine, e non e' per comodita':
     * e' per provare quello che il motore garantisce davvero. **Se la seconda
     * riga avesse un identificatore piu' piccolo resterebbe indietro**, ed e' il
     * buco che rimane - scritto in 3.1, con la cura che richiede.
     */
    @Test
    fun `due righe nello stesso millisecondo partono tutte e due`() = runTest {
        conto("Conto Principale")
        spesaSu(computer, now, id = "aaa-prima")
        motore(computer).sincronizza()

        spesaSu(computer, now, id = "bbb-dopo")
        motore(computer).sincronizza()

        assertEquals(
            2,
            server.documenti.count { it.key.first == SyncEntity.TRANSACTION },
            "la seconda riga dello stesso millisecondo deve partire",
        )
    }

    /**
     * Quello che arriva non riparte indietro.
     *
     * Era il prezzo dichiarato del "prima si ascolta, poi si parla": una riga
     * ricevuta viene scritta in locale, quindi risulta cambiata, e ripartiva
     * identica verso il server. Una scrittura sprecata per ogni riga ricevuta,
     * duemilaquattrocento sul primo travaso dello storico.
     *
     * Adesso c'e' una ricevuta per riga, e non riparte. Non e' solo risparmio:
     * e' anche quello che teneva il segnalibro delle spedizioni ancorato
     * all'orologio di **questo** dispositivo invece che a quello dell'altro.
     */
    @Test
    fun `una riga ricevuta non torna indietro al server`() = runTest {
        conto("Conto Principale")
        spesa(1)
        fino(computer)

        val scrittureIniziali = server.scritture
        fino(telefono)
        val dopoLaRicezione = server.scritture

        // Il telefono ha ricevuto tutto; quello che ha scritto sul server e'
        // solo il proprio conto e le proprie categorie di partenza, mai una
        // riga che gli era appena arrivata.
        fino(telefono)
        assertEquals(
            dopoLaRicezione,
            server.scritture,
            "un secondo giro a vuoto non deve scrivere niente: ricevute $scrittureIniziali",
        )
    }

    // ----------------------------------------------------------- l'apparecchio

    private fun conto(nome: String): String {
        val esito = AccountService(computer, ledgerId, { now }, { oggi }).create(
            AccountDraft(name = nome, typeId = Ids.scoped(ledgerId, "bank")),
            OpeningBalance.Declared(100_000, LocalDate(2020, 1, 1)),
        )
        return (esito as AccountResult.Saved).id
    }

    /** Una spesa scritta come le scrive l'importatore: tutte con lo stesso istante. */
    private fun spesa(indice: Int) = spesaSu(computer, now, indice)

    private fun spesaSu(
        db: MyBudgetDb,
        istante: Long,
        indice: Int = 0,
        id: String = Ids.new(),
    ) {
        val contoId = db.accountQueries.selectAllAccounts(ledgerId).executeAsList().first().id
        db.txnQueries.insertTxn(
            Txn(
                id, ledgerId, TxnKind.EXPENSE.code,
                LocalDate(2026, 1, 1).toEpochDays().toLong(), null,
                "Spesa $indice", null, null, null, istante, istante, null, null,
            )
        )
        db.txnQueries.insertTxnLine(
            Txn_line(
                id = Ids.new(), txn_id = id, ledger_id = ledgerId, account_id = contoId,
                category_id = Ids.scoped(ledgerId, "alimentari"),
                amount = -1_000, currency = "EUR",
                amount_base = -1_000, base_currency = "EUR",
                applied_rate = null, reference_rate = null,
                entered_amount = null, entered_currency = null,
                direction = LineDirection.OUT.code,
                line_note = null, sort_order = 0,
                updated_at = istante, deleted_at = null, modified_by = null,
            )
        )
    }
}
