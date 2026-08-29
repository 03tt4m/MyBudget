package it.mybudget.core.sync

import it.mybudget.core.Ids
import it.mybudget.core.oraDiSistema
import it.mybudget.core.db.Device
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Sync_conflict

/**
 * Com'e' andata una sincronizzazione.
 *
 * [errore] valorizzato non vuol dire che non e' successo niente: quello che era
 * gia' partito e' partito, e il numero lo dice. Una sincronizzazione che si
 * interrompe a meta' e riprende dal punto giusto e' il caso normale su un
 * telefono, non l'eccezione.
 */
data class SyncReport(
    val spedite: Int = 0,
    val ricevute: Int = 0,
    val conflitti: Int = 0,
    val inCoda: Int = 0,
    val errore: String? = null,
) {
    val riuscita: Boolean get() = errore == null
    val qualcosaEFatto: Boolean get() = spedite > 0 || ricevute > 0
}

/**
 * Il motore della sincronizzazione.
 *
 * **Offline-first.** L'applicazione scrive sempre e solo nel database locale e
 * non aspetta nessuno: qui si guarda cosa e' cambiato da quando si e' spedito
 * l'ultima volta e lo si manda. Una spesa segnata in metropolitana e' segnata,
 * punto; il server la conoscera' quando ci sara' campo.
 *
 * **La coda si riempie guardando `updated_at`, non intercettando le scritture.**
 * I punti in cui questa applicazione scrive sono una trentina sparsi in otto
 * servizi, e una sincronizzazione che dipende dal fatto che nessuno se ne sia
 * dimenticato uno e' una sincronizzazione che un giorno perde dei dati in
 * silenzio - il modo peggiore in cui possa rompersi. Un confronto di date non
 * si puo' dimenticare: se la riga e' cambiata, si vede.
 *
 * **Chi vince un conflitto.** La scrittura piu' recente, ma solo dopo aver
 * stabilito che un conflitto ci sia davvero: se dall'ultima volta che i due si
 * sono parlati ha scritto uno solo dei due, non c'e' niente da risolvere e
 * l'altro prende e basta. Quando invece hanno scritto tutti e due, la versione
 * scartata finisce in `sync_conflict` e si mostra. Una modifica non deve mai
 * sparire in silenzio: e' la differenza fra una sincronizzazione di cui ci si
 * fida e una che fa paura.
 *
 * **Il piano gratuito.** Ventimila scritture e cinquantamila letture al giorno.
 * Il primo giro dopo l'import sono duemilaquattrocento movimenti: si va a
 * lotti, il filtro "cosa e' cambiato" lo fa il server invece di scaricare tutto
 * e scartare in locale, e un errore che non migliora riprovando non si riprova.
 */
class SyncEngine(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val client: SyncTransport,
    private val adattatori: List<SyncAdapter>,
    /**
     * Fin quando risale l'ultimo "cancella dappertutto" onorato da questo
     * dispositivo, se c'e' stato.
     *
     * I documenti vecchi non si cancellano davvero dal server - costerebbe
     * migliaia di richieste e comunque non si propagherebbe, vedi
     * `FirestoreClient.segnaSvuotato` - restano li' e dovrebbero limitarsi a
     * "diventare invisibili". Senza questo confronto non lo diventano per
     * niente: uno svuotamento riporta i segnalibri di lettura all'inizio
     * apposta (`azzeraSyncState`, perche' il dispositivo appena svuotato deve
     * ripartire da zero coi *suoi* dati nuovi), e il giro successivo si
     * ritroverebbe a scaricare da capo tutti i documenti di prima - che per
     * definizione non esistono piu' in locale - e a ricrearli come se fossero
     * arrivati ora. E' esattamente il "lo svuotamento non svuota, la
     * sincronizzazione successiva riporta tutto indietro" segnalato da chi
     * usa l'app.
     */
    private val wipedAt: Long = 0L,
    private val now: () -> Long = ::oraDiSistema,
) {

    /**
     * **Prima si ascolta, poi si parla**, e l'ordine non e' un dettaglio.
     *
     * Spedendo per primi si sovrascriverebbe sul server una versione che non si
     * e' ancora guardata: il conflitto verrebbe distrutto prima che qualcuno
     * possa accorgersene, e la modifica fatta sull'altro dispositivo sparirebbe
     * in silenzio - esattamente la cosa che questo motore esiste per non fare.
     * Ricevendo prima, il confronto avviene mentre ci sono ancora tutte e due
     * le versioni, e quello che parte dopo e' il vincitore.
     *
     * Il prezzo e' un'eco: una riga arrivata dal server viene riscritta in
     * locale, quindi risulta "cambiata" e riparte verso il server identica a
     * com'era. E' una scrittura sprecata per ogni riga ricevuta, e si paga
     * volentieri: l'alternativa e' tenere traccia di quale versione il server
     * gia' conosce, cioe' una terza copia di tutto da tenere allineata.
     */
    suspend fun sincronizza(lotto: Int = LOTTO): SyncReport {
        val ricezione = ricevi(lotto)
        if (ricezione.errore != null) return ricezione.copy(inCoda = inCoda())

        riempiLaCoda(lotto)
        val spedizione = spedisci(lotto)

        return SyncReport(
            spedite = spedizione.spedite,
            ricevute = ricezione.ricevute,
            conflitti = ricezione.conflitti,
            inCoda = inCoda(),
            errore = spedizione.errore,
        )
    }

    fun inCoda(): Int = db.syncQueries.countPending(ledgerId).executeAsOne().toInt()

    fun conflittiAperti(): Int =
        db.syncQueries.countConflicts(ledgerId).executeAsOne().toInt()

    /** I conflitti non ancora guardati, dal piu' recente. */
    fun conflitti(): List<Sync_conflict> =
        db.syncQueries.selectConflicts(ledgerId).executeAsList()

    /** Segna un conflitto come guardato: resta nello storico, sparisce dall'elenco da rivedere. */
    fun risolviConflitto(id: String) = db.syncQueries.markConflictReviewed(now(), id)

    /**
     * Le righe che il server rifiuta in modo definitivo e nessun giro
     * successivo puo' portare via da solo: [spedisci] le lascia apposta in
     * coda quando l'errore non e' recuperabile, cosi' si vedano invece di
     * sparire, ma restando li' continuano a contare in [inCoda] per sempre -
     * il "111 che non scende mai" segnalato da chi usa l'app.
     */
    fun bloccate(): List<it.mybudget.core.db.Sync_outbox> =
        db.syncQueries.selectStuck(ledgerId, SOGLIA_BLOCCATA).executeAsList()

    /**
     * Toglie dalla coda una riga bloccata senza mai riuscire a spedirla.
     *
     * Non e' un "riprova": e' un "rinuncia", per una riga che ha gia' fallito
     * [SOGLIA_BLOCCATA] volte con lo stesso rifiuto definitivo. Chi la scarta
     * lo fa sapendo che quella modifica non arrivera' sul server - la si vede
     * ancora nel dato locale, solo non si tenta piu' di mandarla.
     */
    fun scartaBloccata(id: Long) = db.syncQueries.deleteFromOutbox(id)

    /**
     * Segna che questo dispositivo esiste ed e' vivo.
     *
     * Serve a dire "l'ultima volta dal telefono, tre giorni fa" quando qualcosa
     * non torna: senza, due dispositivi che si sincronizzano male sono
     * indistinguibili da un dispositivo solo che sbaglia.
     */
    fun registraDispositivo(id: String, piattaforma: String, etichetta: String?) {
        db.syncQueries.upsertDevice(
            Device(
                id = id,
                platform = piattaforma,
                label = etichetta,
                last_seen_at = now(),
            )
        )
    }

    // ------------------------------------------------------------ in uscita

    /**
     * Mette in coda quello che e' cambiato da quando si e' spedito l'ultima
     * volta, saltando cio' che ci sta gia'.
     *
     * Due voci per la stessa riga sarebbero due scritture identiche pagate due
     * volte: il documento e' lo stesso e la seconda non aggiungerebbe niente.
     */
    private fun riempiLaCoda(lotto: Int) {
        val adesso = now()
        adattatori.forEach { adattatore ->
            val segnalibro = statoDi(adattatore.entity).spedito
            val gia = db.syncQueries
                .pendingIdsOf(ledgerId, adattatore.entity.code)
                .executeAsList()
                .toSet()

            val candidati = adattatore.cambiate(dopo = segnalibro, limite = lotto)
                .filterNot { it.id in gia }

            // Quello che il server ha gia' in questa identica versione non
            // riparte. E' soprattutto **l'eco**: una riga appena ricevuta viene
            // scritta in locale, quindi risulta cambiata, e senza le ricevute
            // tornerebbe indietro identica. Una scrittura sprecata per ogni riga
            // ricevuta - duemilaquattrocento sul primo travaso - e, peggio, il
            // segnalibro delle spedizioni finirebbe sull'orologio dell'altro
            // dispositivo, che e' come un orologio indietro smetteva di spedire.
            val ricevute = ricevuteDi(adattatore.entity, candidati.map { it.id })

            candidati
                .filterNot { ricevute[it.id] == it.updatedAt }
                .forEach { record ->
                    db.syncQueries.enqueue(
                        ledgerId = ledgerId,
                        entity = record.entity.code,
                        entityId = record.id,
                        // Cancellare e' un aggiornamento come un altro: il
                        // documento resta e dice di essere cancellato.
                        operation = "upsert",
                        payload = null,
                        queuedAt = adesso,
                    )
                }
        }
    }

    /**
     * Svuota la coda.
     *
     * Il contenuto da spedire si rilegge **adesso** dalla riga locale, e non si
     * conserva nella coda: fra il momento in cui una spesa e' entrata in coda e
     * quello in cui parte puo' essere stata corretta, e spedire la versione
     * vecchia vorrebbe dire vederla tornare indietro dal server e sovrascrivere
     * quella giusta.
     */
    private suspend fun spedisci(lotto: Int): SyncReport {
        val perTipo = adattatori.associateBy { it.entity }
        var spedite = 0

        db.syncQueries.selectPending(ledgerId, lotto.toLong()).executeAsList().forEach { riga ->
            val entity = SyncEntity.from(riga.entity)
            val adattatore = entity?.let { perTipo[it] }
            if (adattatore == null) {
                // Un tipo che questa versione non sa spedire: si toglie invece
                // di riprovarlo per sempre.
                db.syncQueries.deleteFromOutbox(riga.id)
                return@forEach
            }

            val record = adattatore.leggi(riga.entity_id)
            if (record == null) {
                // Sparita davvero dal database: non c'e' niente da mandare.
                db.syncQueries.deleteFromOutbox(riga.id)
                return@forEach
            }

            when (val esito = client.scrivi(ledgerId, record)) {
                is SyncCall.Ok -> {
                    db.syncQueries.deleteFromOutbox(riga.id)
                    segnaRicevuta(record)
                    avanzaSpedito(record.entity, Posizione(record.updatedAt, record.id))
                    spedite++
                }

                is SyncCall.Errore -> {
                    db.syncQueries.markAttempt(esito.messaggio, riga.id)
                    // Se non c'e' rete, non ce l'ha nemmeno la riga dopo: ci si
                    // ferma invece di collezionare venti volte lo stesso errore.
                    if (esito.recuperabile) {
                        return SyncReport(spedite = spedite, errore = esito.messaggio)
                    }
                    // Un rifiuto definitivo riguarda quella riga: si va avanti,
                    // ma la si lascia in coda perche' si veda che e' ferma.
                }
            }
        }
        return SyncReport(spedite = spedite)
    }

    // ------------------------------------------------------------ in entrata

    private suspend fun ricevi(lotto: Int): SyncReport {
        var ricevute = 0
        var conflitti = 0

        adattatori.forEach { adattatore ->
            var pagine = 0
            while (pagine < PAGINE_MASSIME) {
                pagine++
                val stato = statoDi(adattatore.entity)
                // Fin dove i due si sono gia' capiti: e' il piu' avanti fra
                // l'ultima cosa letta e l'ultima spedita. Guardare solo il
                // letto direbbe "conflitto" anche su una riga che abbiamo
                // scritto noi e che il server conosce gia' perche' gliel'abbiamo
                // appena mandata - e un conflitto inventato e' fastidioso
                // quanto uno vero non visto.
                //
                // Sono `updated_at` del client tutti e due, e devono restarlo:
                // e' l'ora in cui **l'utente** ha cambiato la cosa, cioe' quella
                // su cui ha senso dire chi vince. Il cursore delle letture e'
                // un'altra cosa e sta in un altro campo.
                val concordato = maxOf(stato.letto, stato.spedito.quando)

                val esito = client.cambiate(ledgerId, adattatore.entity, stato.cursore, lotto)
                val arrivati = when (esito) {
                    is SyncCall.Ok -> esito.value
                    is SyncCall.Errore ->
                        return SyncReport(
                            ricevute = ricevute,
                            conflitti = conflitti,
                            errore = esito.messaggio,
                        )
                }
                if (arrivati.isEmpty()) break

                arrivati.forEach { remoto ->
                    val esitoRiga = applica(adattatore, remoto, concordato)
                    // La ricevuta si segna comunque: quello che e' arrivato, il
                    // server ce l'ha per definizione. Anche quando ha perso un
                    // conflitto - li' la versione locale e' piu' recente e
                    // ripartira' lo stesso, perche' il suo `updated_at` non
                    // combacia con quello segnato qui.
                    segnaRicevuta(remoto)
                    when (esitoRiga) {
                        Esito.SCRITTO -> ricevute++
                        Esito.CONFLITTO -> conflitti++
                        Esito.NIENTE -> Unit
                    }
                }

                // Il cursore e' l'**ultimo della fila**, non il piu' recente:
                // la fila la ordina il server, e prendere il massimo di un
                // campo diverso da quello su cui si ordina vorrebbe dire
                // ripartire da un punto che nella fila sta altrove.
                avanzaLetto(
                    entity = adattatore.entity,
                    finoAlClient = arrivati.maxOf { it.updatedAt },
                    cursore = arrivati.last().let { ultimo ->
                        ultimo.serverAt?.let { CursoreServer(it, ultimo.id) }
                    },
                )
                // Un lotto pieno vuol dire che ce n'e' ancora: si continua
                // subito invece di aspettare la prossima sincronizzazione.
                if (arrivati.size < lotto) break
            }
        }
        return SyncReport(ricevute = ricevute, conflitti = conflitti)
    }

    private enum class Esito { SCRITTO, CONFLITTO, NIENTE }

    private fun applica(adattatore: SyncAdapter, remoto: SyncRecord, concordato: Long): Esito {
        // Precedente all'ultimo svuotamento onorato: e' uno dei documenti
        // vecchi rimasti sul server, quello che deve restare invisibile. Si
        // segna comunque come vista (chi chiama fa `segnaRicevuta` sempre) e
        // basta - riprenderlo vorrebbe dire far tornare esattamente quello
        // che lo svuotamento doveva far sparire.
        if (remoto.updatedAt <= wipedAt) return Esito.NIENTE

        val locale = adattatore.quandoLocale(remoto.id)

        // Non c'era: si prende e basta.
        if (locale == null) {
            adattatore.scrivi(remoto)
            return Esito.SCRITTO
        }
        if (locale == remoto.updatedAt) return Esito.NIENTE

        // Ha scritto anche questo dispositivo dall'ultima volta che ci si e'
        // parlati? Se no, non c'e' nessun conflitto: uno solo dei due ha
        // cambiato qualcosa, e l'altro prende.
        val toccataAncheQui = locale > concordato

        return if (remoto.updatedAt > locale) {
            if (toccataAncheQui) {
                // Vince il piu' recente, ma quello che perde si conserva.
                adattatore.leggi(remoto.id)?.let { annota(perdente = it, vincente = remoto) }
                adattatore.scrivi(remoto)
                Esito.CONFLITTO
            } else {
                adattatore.scrivi(remoto)
                Esito.SCRITTO
            }
        } else {
            // Qui e' piu' recente: si tiene quello locale, e ripartira' in coda
            // al prossimo giro perche' e' oltre il segnalibro delle spedizioni.
            if (toccataAncheQui) {
                adattatore.leggi(remoto.id)?.let { annota(perdente = remoto, vincente = it) }
                Esito.CONFLITTO
            } else {
                Esito.NIENTE
            }
        }
    }

    private fun annota(perdente: SyncRecord, vincente: SyncRecord) {
        db.syncQueries.insertConflict(
            Sync_conflict(
                id = Ids.new(),
                ledger_id = ledgerId,
                entity = perdente.entity.code,
                entity_id = perdente.id,
                losing_json = perdente.comeJson(),
                winning_json = vincente.comeJson(),
                detected_at = now(),
                reviewed_at = null,
            )
        )
    }

    // ----------------------------------------------------------- i segnalibri

    /** @return letto fino a, spedito fino a. */
    /**
     * I tre segnalibri di un tipo di dato, che rispondono a tre domande diverse.
     *
     * [letto] e [spedito] parlano di `updated_at`, l'ora del client: servono a
     * capire se una modifica e' un conflitto vero, e a sapere cosa resta da
     * spedire. [cursore] parla invece dell'ordine del server, ed e' l'unico che
     * dice dove si era arrivati a leggere. Tenerli separati e' tutto il punto:
     * prima erano la stessa colonna, e una colonna sola non puo' rispondere a
     * due domande che si contraddicono appena due orologi non concordano.
     */
    private data class Stato(
        val letto: Long,
        val spedito: Posizione,
        val cursore: CursoreServer?,
    )

    /**
     * Che versione di queste righe il server ha gia'.
     *
     * In blocco e non una per una: il lotto ne guarda duecento, e duecento
     * interrogazioni per decidere se spedire costerebbero piu' di quello che si
     * sta risparmiando.
     */
    private fun ricevuteDi(entity: SyncEntity, ids: List<String>): Map<String, Long> {
        if (ids.isEmpty()) return emptyMap()
        return db.syncQueries.acksOf(ledgerId, entity.code, ids)
            .executeAsList()
            .associate { it.entity_id to it.updated_at }
    }

    /** Segna che di questa riga, in questa versione, il server e noi siamo d'accordo. */
    private fun segnaRicevuta(record: SyncRecord) {
        db.syncQueries.setAck(
            ledgerId = ledgerId,
            entity = record.entity.code,
            entityId = record.id,
            updatedAt = record.updatedAt,
        )
    }

    private fun statoDi(entity: SyncEntity): Stato {
        val riga = db.syncQueries.syncState(ledgerId, entity.code).executeAsOneOrNull()
        return Stato(
            letto = riga?.last_pulled_at ?: 0L,
            spedito = Posizione(riga?.last_pushed_at ?: 0L, riga?.last_pushed_id.orEmpty()),
            cursore = riga?.last_pulled_cursor?.let {
                CursoreServer(it, riga.last_pulled_id.orEmpty())
            },
        )
    }

    private fun avanzaLetto(entity: SyncEntity, finoAlClient: Long, cursore: CursoreServer?) {
        val stato = statoDi(entity)
        scrivi(
            entity,
            stato.copy(
                // L'`updated_at` piu' avanti che si sia mai visto: non torna
                // indietro nemmeno se un lotto ne porta uno piu' vecchio.
                letto = maxOf(stato.letto, finoAlClient),
                // Il cursore invece **segue la fila** e si sposta sempre in
                // avanti di un lotto: e' una posizione, non un massimo.
                cursore = cursore ?: stato.cursore,
            ),
        )
    }

    private fun avanzaSpedito(entity: SyncEntity, fino: Posizione) {
        val stato = statoDi(entity)
        // Solo in avanti: le righe si spediscono in ordine di posizione, e una
        // risposta che arriva fuori ordine non deve far tornare indietro il
        // segnalibro su roba gia' partita.
        if (fino.quando < stato.spedito.quando) return
        if (fino.quando == stato.spedito.quando && fino.quale <= stato.spedito.quale) return
        scrivi(entity, stato.copy(spedito = fino))
    }

    private fun scrivi(entity: SyncEntity, stato: Stato) {
        db.syncQueries.setSyncState(
            ledgerId = ledgerId,
            entity = entity.code,
            lastPulledAt = stato.letto,
            lastPushedAt = stato.spedito.quando,
            lastPulledCursor = stato.cursore?.serverAt,
            lastPulledId = stato.cursore?.id,
            lastPushedId = stato.spedito.quale,
        )
    }

    private companion object {
        /**
         * Quanti documenti per volta.
         *
         * Duecento e non duemila: una richiesta che va in timeout a meta' non
         * lascia niente a meta', ma fa ricominciare tutto, e su un telefono in
         * movimento succede spesso.
         */
        const val LOTTO = 200

        /** Un tetto ai giri: un ciclo che non finisce mangerebbe il piano gratuito. */
        const val PAGINE_MASSIME = 20

        /**
         * Da quanti tentativi falliti una riga si considera bloccata e non
         * "sta ancora provando". Cinque giri di sincronizzazione che rifiutano
         * tutti allo stesso modo non sono sfortuna di rete, sono un payload che
         * il server non accettera' mai.
         */
        const val SOGLIA_BLOCCATA = 5L
    }
}
