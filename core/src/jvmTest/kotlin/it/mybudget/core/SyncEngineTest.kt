package it.mybudget.core

import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.sync.SeMancaRiferimento
import it.mybudget.core.sync.SyncAdapter
import it.mybudget.core.sync.CursoreServer
import it.mybudget.core.sync.Posizione
import it.mybudget.core.sync.SyncCall
import it.mybudget.core.sync.SyncEngine
import it.mybudget.core.sync.SyncEntity
import it.mybudget.core.sync.SyncRecord
import it.mybudget.core.sync.SyncTransport
import it.mybudget.core.sync.SyncValue
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Il motore della sincronizzazione, senza rete e senza tabelle vere.
 *
 * Le domande che decidono se una sincronizzazione perde dei dati non sono
 * "l'HTTP funziona" ma "chi vince", "fin dove avanza il segnalibro", "cosa
 * succede se la rete cade a meta'". Sono domande sulla logica, e con un
 * trasporto finto si possono chiedere tutte, comprese quelle che su un server
 * vero capitano una volta all'anno.
 */
class SyncEngineTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private val now = 1_756_000_000_000L

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
    }

    // ------------------------------------------------------------- i doppi

    /** Un archivio in memoria che si comporta come una tabella. */
    private class Tavolo(
        override val entity: SyncEntity = SyncEntity.CATEGORY,
        /** Come un prerequisito mancante: finche' dice falso, scrivi() rifiuta senza scrivere. */
        var accetta: (SyncRecord) -> Boolean = { true },
    ) : SyncAdapter {
        val righe = linkedMapOf<String, SyncRecord>()
        var scritture = 0

        fun metti(id: String, quando: Long, nome: String = "riga $id", cancellata: Boolean = false) {
            righe[id] = SyncRecord(entity, id, quando, cancellata, mapOf("name" to SyncValue.Testo(nome)))
        }

        // Lo stesso scorrimento della query generata: a parita' di istante
        // decide l'identificatore. Un doppio che ordinasse solo per istante
        // farebbe passare le prove su un motore che nella realta' salta righe.
        override fun cambiate(dopo: Posizione, limite: Int) =
            righe.values
                .filter {
                    it.updatedAt > dopo.quando ||
                        (it.updatedAt == dopo.quando && it.id > dopo.quale)
                }
                .sortedWith(compareBy({ it.updatedAt }, { it.id }))
                .take(limite)

        override fun quandoLocale(id: String) = righe[id]?.updatedAt
        override fun leggi(id: String) = righe[id]
        override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
            if (seManca == SeMancaRiferimento.ASPETTA && !accetta(record)) return false
            righe[record.id] = record
            scritture++
            return true
        }
    }

    /** Un server finto: tiene i documenti e sa fallire su richiesta. */
    private class Server(
        var erroreLettura: SyncCall.Errore? = null,
        var erroreScrittura: SyncCall.Errore? = null,
        var errorePerId: Pair<String, SyncCall.Errore>? = null,
    ) : SyncTransport {
        val documenti = linkedMapOf<String, SyncRecord>()
        val scritti = mutableListOf<String>()

        private var orologio = 0L

        // Come lo mette il server vero: con il suo timestamp gia' sopra, non
        // nullo. Senza, il cursore di lettura - che si basa su quel timestamp -
        // non avrebbe niente su cui avanzare, e ogni giro rileggerebbe da capo
        // tutto quello che si e' seminato con questo aiutante.
        fun metti(entity: SyncEntity, id: String, quando: Long, nome: String) {
            documenti[id] = SyncRecord(
                entity, id, quando, false, mapOf("name" to SyncValue.Testo(nome)),
                serverAt = etichetta(++orologio),
            )
        }

        override suspend fun scrivi(ledgerId: String, record: SyncRecord): SyncCall<Unit> {
            erroreScrittura?.let { return it }
            errorePerId?.let { (id, guasto) -> if (id == record.id) return guasto }
            // L'istante lo mette il server, come fa Firestore con
            // `setToServerValue`: e' quello su cui si scorre.
            documenti[record.id] = record.copy(serverAt = etichetta(++orologio))
            scritti += record.id
            return SyncCall.Ok(Unit)
        }

        override suspend fun cambiate(
            ledgerId: String,
            entity: SyncEntity,
            dopo: CursoreServer?,
            limite: Int,
        ): SyncCall<List<SyncRecord>> {
            erroreLettura?.let { return it }
            return SyncCall.Ok(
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
        }

        /** Un istante ordinabile come stringa, come lo da' Firestore. */
        private fun etichetta(tick: Long) =
            "2026-08-28T00:00:${tick.toString().padStart(9, '0')}Z"
    }

    private fun motore(server: Server, vararg tavoli: Tavolo, wipedAt: Long = 0L) =
        SyncEngine(db, ledgerId, server, tavoli.toList(), wipedAt) { now }

    // ------------------------------------------------------------ in uscita

    @Test
    fun `quello che e' cambiato in locale parte`() = runTest {
        val tavolo = Tavolo().apply { metti("a", 100); metti("b", 200) }
        val server = Server()

        val esito = motore(server, tavolo).sincronizza()

        assertTrue(esito.riuscita, "${esito.errore}")
        assertEquals(2, esito.spedite)
        assertEquals(setOf("a", "b"), server.documenti.keys)
    }

    @Test
    fun `quello che e' gia' partito non riparte`() = runTest {
        val tavolo = Tavolo().apply { metti("a", 100) }
        val server = Server()
        val motore = motore(server, tavolo)

        motore.sincronizza()
        val secondo = motore.sincronizza()

        assertEquals(0, secondo.spedite, "il segnalibro deve reggere fra un giro e l'altro")
        assertEquals(listOf("a"), server.scritti, "una scrittura sola, non due")
    }

    @Test
    fun `una riga corretta dopo essere entrata in coda parte nella versione nuova`() = runTest {
        // Fra il momento in cui una spesa entra in coda e quello in cui parte
        // puo' essere stata corretta: spedire la versione vecchia vorrebbe dire
        // vederla tornare indietro dal server e sovrascrivere quella giusta.
        val tavolo = Tavolo().apply { metti("a", 100, nome = "vecchio") }
        val server = Server(
            erroreScrittura = SyncCall.Errore("niente rete", recuperabile = true)
        )
        val motore = motore(server, tavolo)

        motore.sincronizza()
        assertEquals(1, motore.inCoda())

        tavolo.metti("a", 300, nome = "nuovo")
        server.erroreScrittura = null
        motore.sincronizza()

        assertEquals(
            "nuovo",
            (server.documenti["a"]!!.fields["name"] as SyncValue.Testo).value,
        )
    }

    @Test
    fun `senza rete la coda resta piena e si riprova dopo`() = runTest {
        val tavolo = Tavolo().apply { metti("a", 100); metti("b", 200) }
        val server = Server(
            erroreScrittura = SyncCall.Errore("niente rete", recuperabile = true)
        )
        val motore = motore(server, tavolo)

        val primo = motore.sincronizza()

        assertFalse(primo.riuscita)
        assertEquals(2, primo.inCoda, "niente e' partito, e si vede")

        server.erroreScrittura = null
        val secondo = motore.sincronizza()

        assertEquals(2, secondo.spedite)
        assertEquals(0, motore.inCoda())
    }

    @Test
    fun `un rifiuto definitivo non ferma le altre righe`() = runTest {
        // Un documento che le regole rifiutano non migliora riprovando, ma non
        // e' un buon motivo per non spedire le altre venti.
        val tavolo = Tavolo().apply { metti("a", 100); metti("b", 200) }
        val server = Server(
            errorePerId = "a" to SyncCall.Errore("rifiutato", recuperabile = false)
        )

        val esito = motore(server, tavolo).sincronizza()

        assertEquals(1, esito.spedite)
        assertEquals(setOf("b"), server.documenti.keys)
        assertEquals(1, esito.inCoda, "quella rifiutata resta in coda, e si vede che e' ferma")
    }

    @Test
    fun `una riga rifiutata sempre finisce fra le bloccate, e si puo' scartare`() = runTest {
        // E' il "111 che non scende mai" segnalato da chi usa l'app: un
        // documento che il server rifiuta in modo definitivo resta in coda,
        // ma [inCoda] la esclude dal conteggio delle "ancora da mandare" -
        // non partira' mai piu' da sola, e contarla lo stesso e' quello che
        // teneva il numero fermo nonostante ogni giro dicesse "riuscito".
        val tavolo = Tavolo().apply { metti("a", 100) }
        val server = Server(
            errorePerId = "a" to SyncCall.Errore("rifiutato", recuperabile = false)
        )
        val motore = motore(server, tavolo)

        assertTrue(motore.bloccate().isEmpty(), "sotto soglia non e' ancora bloccata")

        repeat(5) { motore.sincronizza() }

        assertEquals(0, motore.inCoda(), "bloccata, non conta piu' come ancora da mandare")
        val bloccate = motore.bloccate()
        assertEquals(1, bloccate.size)
        assertEquals("a", bloccate.single().entity_id)

        motore.scartaBloccata(bloccate.single().id)

        assertEquals(0, motore.inCoda())
        assertTrue(motore.bloccate().isEmpty())
    }

    @Test
    fun `dopo uno svuotamento i documenti di prima restano invisibili`() = runTest {
        // Il bug segnalato: "cancella tutto ovunque" non cancella i documenti
        // sul server - resta cosi' per scelta, vedi FirestoreClient.segnaSvuotato
        // - ma senza questo confronto la sincronizzazione successiva li
        // riprende comunque, perche' lo svuotamento riporta il segnalibro di
        // lettura all'inizio e per il motore sono "arrivati adesso".
        val server = Server().apply { metti(SyncEntity.CATEGORY, "vecchia", 100, "Da prima dello svuotamento") }
        val tavolo = Tavolo() // vuoto: come dopo uno svuotamento locale vero
        val motore = motore(server, tavolo, wipedAt = 500)

        val esito = motore.sincronizza()

        assertEquals(0, esito.ricevute, "il documento vecchio non deve contare come ricevuto")
        assertTrue(tavolo.righe.isEmpty(), "e non deve tornare in locale")
    }

    @Test
    fun `uno svuotamento non nasconde quello che arriva dopo`() = runTest {
        val server = Server().apply {
            metti(SyncEntity.CATEGORY, "vecchia", 100, "Da prima")
            metti(SyncEntity.CATEGORY, "nuova", 900, "Da dopo lo svuotamento")
        }
        val tavolo = Tavolo()
        val motore = motore(server, tavolo, wipedAt = 500)

        motore.sincronizza()

        assertEquals(setOf("nuova"), tavolo.righe.keys, "solo quella successiva allo svuotamento arriva")
    }

    @Test
    fun `uno svuotamento resta invisibile anche se in locale esiste gia' una riga con lo stesso id`() = runTest {
        // Le categorie di default hanno un id deterministico e il bootstrap le
        // ricrea identiche subito dopo lo svuotamento: il documento vecchio sul
        // server ha lo stesso id di quella appena ricreata in locale. Un
        // confronto per id (invece che per "e' precedente allo svuotamento e
        // basta") lascerebbe passare il vecchio contro quella nuova, come un
        // falso conflitto proprio nel momento in cui lo svuotamento dovrebbe
        // dare una schermata pulita.
        val server = Server().apply { metti(SyncEntity.CATEGORY, "alimentari", 100, "Da prima dello svuotamento") }
        val tavolo = Tavolo().apply { metti("alimentari", 900, nome = "Alimentari appena ricreata") }
        val motore = motore(server, tavolo, wipedAt = 500)

        val esito = motore.sincronizza()

        assertEquals(0, esito.ricevute)
        assertEquals(0, esito.conflitti, "non deve nemmeno segnalarsi come conflitto")
        assertEquals(
            "Alimentari appena ricreata",
            (tavolo.righe["alimentari"]!!.fields["name"] as SyncValue.Testo).value,
            "quella locale non deve toccarsi",
        )
        assertTrue(motore.conflitti().isEmpty())
    }

    @Test
    fun `una cancellazione logica viaggia come tutto il resto`() = runTest {
        val tavolo = Tavolo().apply { metti("a", 100, cancellata = true) }
        val server = Server()

        motore(server, tavolo).sincronizza()

        assertTrue(server.documenti["a"]!!.deleted, "il documento resta e dice di essere cancellato")
    }

    @Test
    fun `senza rete del tutto non si accoda niente, e non si perde niente`() = runTest {
        // Non potendo nemmeno ascoltare, non si parla: la riga resta oltre il
        // segnalibro e verra' ripresa al primo giro che riesce.
        val tavolo = Tavolo().apply { metti("a", 100) }
        val server = Server(
            erroreLettura = SyncCall.Errore("niente rete", recuperabile = true)
        )
        val motore = motore(server, tavolo)

        assertFalse(motore.sincronizza().riuscita)
        assertEquals(0, motore.inCoda(), "non si accoda lavoro che non si puo' fare")

        server.erroreLettura = null
        assertEquals(1, motore.sincronizza().spedite, "ma la riga non si e' persa")
    }

    // ------------------------------------------------------------ in entrata

    @Test
    fun `quello che arriva dal server si scrive in locale`() = runTest {
        val tavolo = Tavolo()
        val server = Server().apply { metti(SyncEntity.CATEGORY, "z", 500, "dall'altro telefono") }

        val esito = motore(server, tavolo).sincronizza()

        assertEquals(1, esito.ricevute)
        assertEquals("z", tavolo.righe.keys.single())
    }

    // -------------------------------------------------------- i differiti

    @Test
    fun `un record che manca di un prerequisito non si perde, si mette da parte`() = runTest {
        val tavolo = Tavolo(accetta = { false }) // come un credito senza la sua riga
        val server = Server().apply { metti(SyncEntity.CATEGORY, "z", 500, "credito orfano") }
        val motore = motore(server, tavolo)

        val esito = motore.sincronizza()

        assertEquals(0, esito.ricevute, "non e' stato scritto, non conta come ricevuto")
        assertTrue(tavolo.righe.isEmpty(), "non deve essere in tavola")
        assertEquals(1, motore.differiti(), "ma deve essere da qualche parte, non sparito")
    }

    @Test
    fun `un differito si scrive da solo appena il prerequisito arriva`() = runTest {
        val tavolo = Tavolo(accetta = { false })
        val server = Server().apply { metti(SyncEntity.CATEGORY, "z", 500, "credito orfano") }
        val motore = motore(server, tavolo)

        motore.sincronizza()
        assertEquals(1, motore.differiti())

        // Il prerequisito e' arrivato nel frattempo (la riga, la persona): il
        // prossimo giro deve ritrovare da solo il record messo da parte,
        // senza doverlo richiedere di nuovo al server.
        tavolo.accetta = { true }
        val secondo = motore.sincronizza()

        assertEquals("z", tavolo.righe.keys.singleOrNull())
        assertEquals(0, motore.differiti(), "risolto, non deve restare in coda")
        assertEquals(0, secondo.ricevute, "non e' arrivato di nuovo dal server: e' stato ritentato in locale")
    }

    @Test
    fun `un differito che aspetta troppo si scrive azzerando, e l'originale resta fra i conflitti`() = runTest {
        val tavolo = Tavolo(accetta = { false }) // un riferimento facoltativo che non arrivera' mai
        val server = Server().apply { metti(SyncEntity.CATEGORY, "z", 500, "orfano") }
        val motore = motore(server, tavolo)

        // Ogni giro lo ritenta una volta (anche il primo, subito dopo averlo
        // messo da parte): diciannove giri a vuoto, al ventesimo si arrende.
        repeat(19) { motore.sincronizza() }
        assertEquals(1, motore.differiti(), "prima del tetto aspetta ancora")

        motore.sincronizza()

        assertEquals("z", tavolo.righe.keys.singleOrNull(), "dopo il tetto si scrive")
        assertEquals(0, motore.differiti())
        assertEquals(1, db.syncQueries.countConflicts(ledgerId).executeAsOne().toInt(), "il documento originale si conserva")
    }

    @Test
    fun `quello che si conosce gia' non si riscrive`() = runTest {
        val tavolo = Tavolo()
        val server = Server().apply { metti(SyncEntity.CATEGORY, "z", 500, "x") }
        val motore = motore(server, tavolo)

        motore.sincronizza()
        val scrittureDopoIlPrimo = tavolo.scritture
        motore.sincronizza()

        assertEquals(scrittureDopoIlPrimo, tavolo.scritture, "il segnalibro deve reggere")
    }

    // ------------------------------------------------------------ i conflitti

    @Test
    fun `se ha scritto uno solo dei due non c'e' nessun conflitto`() = runTest {
        // Il caso normale: si e' modificato qualcosa sul computer e il telefono
        // non l'aveva toccato. Non c'e' niente da risolvere, si prende.
        val tavolo = Tavolo().apply { metti("a", 100) }
        val server = Server()
        val motore = motore(server, tavolo)
        motore.sincronizza()

        server.metti(SyncEntity.CATEGORY, "a", 900, "corretto sul computer")
        val esito = motore.sincronizza()

        assertEquals(0, esito.conflitti)
        assertEquals(1, esito.ricevute)
        assertEquals(0, motore.conflittiAperti())
    }

    @Test
    fun `se hanno scritto tutti e due vince il piu' recente e l'altro si conserva`() = runTest {
        val tavolo = Tavolo().apply { metti("a", 100) }
        val server = Server()
        val motore = motore(server, tavolo)
        motore.sincronizza()

        // Da qui in poi scrivono tutti e due, senza essersi parlati.
        tavolo.metti("a", 500, nome = "scritto sul telefono")
        server.metti(SyncEntity.CATEGORY, "a", 900, "scritto sul computer")

        val esito = motore.sincronizza()

        assertEquals(1, esito.conflitti)
        assertEquals(
            "scritto sul computer",
            (tavolo.righe["a"]!!.fields["name"] as SyncValue.Testo).value,
            "vince il piu' recente",
        )
        assertEquals(1, motore.conflittiAperti(), "ma la versione scartata resta")

        val conservato = db.syncQueries.selectConflicts(ledgerId).executeAsList().single()
        assertTrue(
            conservato.losing_json.contains("scritto sul telefono"),
            "e dentro c'e' quello che si era scritto: ${conservato.losing_json}",
        )
    }

    @Test
    fun `quando vince il locale il remoto si conserva e il locale riparte`() = runTest {
        val tavolo = Tavolo().apply { metti("a", 100) }
        val server = Server()
        val motore = motore(server, tavolo)
        motore.sincronizza()

        server.metti(SyncEntity.CATEGORY, "a", 500, "vecchia dal computer")
        tavolo.metti("a", 900, nome = "piu' recente sul telefono")

        val esito = motore.sincronizza()

        assertEquals(1, esito.conflitti)
        assertEquals(
            "piu' recente sul telefono",
            (tavolo.righe["a"]!!.fields["name"] as SyncValue.Testo).value,
            "il locale non si tocca",
        )
        assertEquals(
            "piu' recente sul telefono",
            (server.documenti["a"]!!.fields["name"] as SyncValue.Testo).value,
            "e nello stesso giro e' anche ripartito, perche' era oltre il segnalibro",
        )
    }

    // ---------------------------------------------------------- i dispositivi

    @Test
    fun `il dispositivo si registra e si ritrova`() = runTest {
        motore(Server()).registraDispositivo("telefono-1", "android", "Pixel")

        val salvato = db.syncQueries.selectDevices().executeAsList().single()
        assertEquals("android", salvato.platform)
        assertEquals("Pixel", salvato.label)
        assertEquals(now, salvato.last_seen_at)
    }

    // ------------------------------------------------------------- l'ordine

    @Test
    fun `i tipi si spediscono nell'ordine in cui si puntano`() = runTest {
        // Un movimento che arriva prima del conto su cui sta e' un movimento
        // che l'altro dispositivo non sa dove mettere.
        val conti = Tavolo(SyncEntity.ACCOUNT).apply { metti("conto", 900) }
        val movimenti = Tavolo(SyncEntity.TRANSACTION).apply { metti("spesa", 100) }
        val server = Server()

        motore(server, conti, movimenti).sincronizza()

        assertEquals(
            listOf("conto", "spesa"),
            server.scritti,
            "prima il conto, anche se e' stato toccato dopo",
        )
    }
}
