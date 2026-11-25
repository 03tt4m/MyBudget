package it.mybudget.core.sync

import it.mybudget.core.Ids
import it.mybudget.core.oraDiSistema
import it.mybudget.core.db.Device
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Sync_conflict
import it.mybudget.core.db.Sync_deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json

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
    private val json = Json { ignoreUnknownKeys = true }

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

        // Un credito o una saldatura messi da parte al giro scorso perche' la
        // riga o la persona a cui puntavano non erano ancora arrivate: proprio
        // questo giro puo' averle appena portate, quindi si ritenta subito,
        // prima di spedire, invece di aspettare il prossimo avvio.
        riprovaDifferiti()

        var totaleSpedite = 0
        var ultimoErrore: String? = null
        var giriSpedizione = 0
        val maxGiriSpedizione = PAGINE_MASSIME * 3

        while (giriSpedizione < maxGiriSpedizione) {
            giriSpedizione++
            riempiLaCoda(lotto)
            val spedizione = spedisci(lotto)
            totaleSpedite += spedizione.spedite
            if (spedizione.errore != null) {
                ultimoErrore = spedizione.errore
                break
            }
            if (spedizione.spedite == 0) {
                break
            }
        }

        return SyncReport(
            spedite = totaleSpedite,
            ricevute = ricezione.ricevute,
            conflitti = ricezione.conflitti,
            inCoda = inCoda(),
            errore = ultimoErrore,
        )
    }

    /**
     * Quante righe partiranno ancora da sole, senza contare quelle
     * [bloccate] - un documento che il server rifiuta in modo definitivo non
     * e' "ancora da mandare", perche' non partira' mai piu' senza che
     * qualcuno lo scarti a mano. Era il "111 che non scende mai" segnalato da
     * chi usa l'app: le righe bloccate si vedevano gia' altrove, ma
     * continuavano a contare anche qui.
     */
    fun inCoda(): Int =
        db.syncQueries.countPending(ledgerId, SOGLIA_BLOCCATA).executeAsOne().toInt()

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
     * sparire. Restano fuori da [inCoda] apposta: contarle come "ancora da
     * mandare" era il "111 che non scende mai" segnalato da chi usa l'app.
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
     * Scorre in lotti tutti i candidati e sposta il segnalibro anche oltre
     * le righe gia' sincronizzate (ricevute), per evitare che blocchino
     * la scansione delle modifiche successive.
     */
    private fun riempiLaCoda(lotto: Int) {
        val adesso = now()
        adattatori.forEach { adattatore ->
            var cursore = statoDi(adattatore.entity).spedito
            var pagine = 0
            while (pagine < PAGINE_MASSIME) {
                pagine++
                val candidati = adattatore.cambiate(dopo = cursore, limite = lotto)
                if (candidati.isEmpty()) break

                val gia = db.syncQueries
                    .pendingIdsOf(ledgerId, adattatore.entity.code)
                    .executeAsList()
                    .toSet()

                val ricevute = ricevuteDi(adattatore.entity, candidati.map { it.id })

                for (record in candidati) {
                    if (record.id !in gia && ricevute[record.id] != record.updatedAt) {
                        db.syncQueries.enqueue(
                            ledgerId = ledgerId,
                            entity = record.entity.code,
                            entityId = record.id,
                            operation = "upsert",
                            payload = null,
                            queuedAt = adesso,
                        )
                    }
                }

                val ultimo = candidati.last()
                cursore = Posizione(ultimo.updatedAt, ultimo.id)

                if (candidati.size < lotto) break
            }
        }
    }

    /** Riprova tutte le righe bloccate azzerando i tentativi. */
    fun sbloccaTutte() = db.syncQueries.resetAllAttempts(ledgerId)

    /** Svuota completamente la outbox locale. */
    fun svuotaOutbox() = db.syncQueries.deleteAllFromOutbox(ledgerId)

    /**
     * Carica in coda e invia al cloud solo ed esclusivamente i record attualmente
     * esistenti e non cancellati, per uno snapshot pulito.
     */
    suspend fun sincronizzaPulita(): SyncReport {
        val adesso = now()
        db.syncQueries.deleteAllFromOutbox(ledgerId)
        for (adattatore in adattatori) {
            val candidati = adattatore.cambiate(dopo = Posizione.dallInizio, limite = 2000)
                .filter { !it.deleted }
            candidati.forEach { record ->
                db.syncQueries.enqueue(
                    ledgerId = ledgerId,
                    entity = record.entity.code,
                    entityId = record.id,
                    operation = "upsert",
                    payload = null,
                    queuedAt = adesso,
                )
            }
        }
        return spedisci(LOTTO * 5)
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
        var pagine = 0

        while (pagine < PAGINE_MASSIME) {
            pagine++
            val inAttesa = db.syncQueries.selectPending(ledgerId, lotto.toLong()).executeAsList()
            if (inAttesa.isEmpty()) break

            val coppie = mutableListOf<Pair<it.mybudget.core.db.Sync_outbox, SyncRecord>>()
            for (riga in inAttesa) {
                val entity = SyncEntity.from(riga.entity)
                val adattatore = entity?.let { perTipo[it] }
                if (adattatore == null) {
                    db.syncQueries.deleteFromOutbox(riga.id)
                    continue
                }

                val record = adattatore.leggi(riga.entity_id)
                if (record == null) {
                    db.syncQueries.deleteFromOutbox(riga.id)
                    continue
                }
                coppie.add(riga to record)
            }

            if (coppie.isEmpty()) break

            val daSpedire = coppie.map { it.second }
            when (val esitoLotto = client.scriviLotto(ledgerId, daSpedire)) {
                is SyncCall.Ok -> {
                    coppie.forEach { (riga, record) ->
                        db.syncQueries.deleteFromOutbox(riga.id)
                        segnaRicevuta(record)
                        avanzaSpedito(record.entity, Posizione(record.updatedAt, record.id))
                        spedite++
                    }
                }
                is SyncCall.Errore -> {
                    if (esitoLotto.recuperabile) {
                        return SyncReport(spedite = spedite, errore = esitoLotto.messaggio)
                    }
                    for ((riga, record) in coppie) {
                        when (val esito = client.scrivi(ledgerId, record)) {
                            is SyncCall.Ok -> {
                                db.syncQueries.deleteFromOutbox(riga.id)
                                segnaRicevuta(record)
                                avanzaSpedito(record.entity, Posizione(record.updatedAt, record.id))
                                spedite++
                            }
                            is SyncCall.Errore -> {
                                db.syncQueries.markAttempt(esito.messaggio, riga.id)
                                if (esito.recuperabile) {
                                    return SyncReport(spedite = spedite, errore = esito.messaggio)
                                }
                            }
                        }
                    }
                }
            }
            if (coppie.size < lotto) break
        }
        return SyncReport(spedite = spedite)
    }

    // ------------------------------------------------------------ in entrata

    private suspend fun ricevi(lotto: Int): SyncReport = coroutineScope {
        val deferreds = adattatori.map { adattatore ->
            async {
                val da = statoDi(adattatore.entity).cursore
                when (val esito = client.pagine(ledgerId, adattatore.entity, da, lotto, PAGINE_MASSIME)) {
                    is SyncCall.Ok -> Triple(adattatore, esito.value, null)
                    is SyncCall.Errore -> Triple(adattatore, emptyList(), esito.messaggio)
                }
            }
        }

        val risultati = deferreds.awaitAll()
        var ricevute = 0
        var conflitti = 0

        for ((adattatore, raccolti, errore) in risultati) {
            if (errore != null) {
                return@coroutineScope SyncReport(
                    ricevute = ricevute,
                    conflitti = conflitti,
                    errore = errore,
                )
            }
            val stato = statoDi(adattatore.entity)
            val concordato = maxOf(stato.letto, stato.spedito.quando)

            for (arrivati in raccolti) {
                arrivati.forEach { remoto ->
                    val esitoRiga = applica(adattatore, remoto, concordato)
                    // Anche un record differito si segna come ricevuto: il
                    // cursore di lettura avanza per pagina e non lo
                    // riproporrebbe piu' da solo, ma da qui in poi il
                    // ritentativo e' compito di [riprovaDifferiti], che lo
                    // rilegge dalla copia messa da parte invece che dal
                    // server.
                    segnaRicevuta(remoto)
                    when (esitoRiga) {
                        Esito.SCRITTO -> ricevute++
                        Esito.CONFLITTO -> conflitti++
                        Esito.DIFFERITO, Esito.NIENTE -> Unit
                    }
                }

                avanzaLetto(
                    entity = adattatore.entity,
                    finoAlClient = arrivati.maxOf { it.updatedAt },
                    cursore = arrivati.last().let { ultimo ->
                        ultimo.serverAt?.let { CursoreServer(it, ultimo.id) }
                    },
                )
            }
        }
        SyncReport(ricevute = ricevute, conflitti = conflitti)
    }

    private enum class Esito { SCRITTO, CONFLITTO, DIFFERITO, NIENTE }

    /**
     * Scrive, oppure - se l'adattatore dice che manca un prerequisito - mette
     * il record da parte invece di perderlo. [esitoSeScritto] e' quello che
     * conta per le statistiche quando la scrittura riesce davvero.
     */
    private fun scriviOMetiDaParte(adattatore: SyncAdapter, remoto: SyncRecord, esitoSeScritto: Esito): Esito =
        if (adattatore.scrivi(remoto)) {
            rimuoviDifferito(adattatore.entity, remoto.id)
            esitoSeScritto
        } else {
            differisci(adattatore.entity, remoto)
            Esito.DIFFERITO
        }

    private fun applica(adattatore: SyncAdapter, remoto: SyncRecord, concordato: Long): Esito {
        // Precedente all'ultimo svuotamento onorato: e' uno dei documenti
        // vecchi rimasti sul server, quello che deve restare invisibile -
        // anche se in locale esiste gia' una riga con lo stesso id (per
        // esempio una categoria di default, che ha un identificatore
        // deterministico e viene ricreata identica dal bootstrap subito dopo
        // lo svuotamento). Un confronto che si limitasse ai soli id nuovi
        // farebbe rientrare quei valori vecchi come un falso conflitto contro
        // la riga appena ricreata, proprio nel momento in cui lo svuotamento
        // dovrebbe dare una schermata pulita.
        if (remoto.updatedAt <= wipedAt) return Esito.NIENTE

        val locale = adattatore.quandoLocale(remoto.id)

        // Non c'era: si prende e basta.
        if (locale == null) {
            return scriviOMetiDaParte(adattatore, remoto, Esito.SCRITTO)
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
                scriviOMetiDaParte(adattatore, remoto, Esito.CONFLITTO)
            } else {
                scriviOMetiDaParte(adattatore, remoto, Esito.SCRITTO)
            }
        } else {
            // Qui e' piu' recente: si tiene quello locale, e ripartira' in coda
            // al prossimo giro perche' e' oltre il segnalibro delle spedizioni.
            if (toccataAncheQui) {
                adattatore.leggi(remoto.id)?.let { annota(perdente = remoto, vincente = it) }
                Esito.CONFLITTO
            } else {
                if (!toccataAncheQui && remoto.deleted) {
                    scriviOMetiDaParte(adattatore, remoto, Esito.SCRITTO)
                } else {
                    Esito.NIENTE
                }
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

    /** Quanti record aspettano ancora un prerequisito prima di potersi scrivere. */
    fun differiti(): Int = db.syncQueries.countDeferred(ledgerId).executeAsOne().toInt()

    /** Mette da parte un record che non si e' potuto scrivere, per ritentarlo. */
    private fun differisci(entity: SyncEntity, record: SyncRecord) {
        db.syncQueries.insertDeferred(
            Sync_deferred(
                ledger_id = ledgerId,
                entity = entity.code,
                entity_id = record.id,
                updated_at = record.updatedAt,
                payload = json.encodeToString(record.aDto()),
                queued_at = now(),
                attempts = 0,
                last_error = null,
            )
        )
    }

    private fun rimuoviDifferito(entity: SyncEntity, id: String) =
        db.syncQueries.deleteDeferred(ledgerId, entity.code, id)

    /**
     * Ritenta i record messi da parte ai giri precedenti.
     *
     * Si rilegge dalla copia locale e non dal server: il documento e' gia'
     * arrivato una volta, e chiederlo di nuovo servirebbe solo a consumare il
     * piano gratuito per qualcosa che si ha gia'. Quello che manca e' il
     * prerequisito in locale, non il dato - e proprio per questo un giro di
     * troppo non e' un problema: [SyncAdapter.scrivi] o scrive o non tocca
     * niente, mai a meta'.
     */
    private fun riprovaDifferiti() {
        val perTipo = adattatori.associateBy { it.entity }
        val righe = db.syncQueries.selectDeferred(ledgerId, LOTTO.toLong() * 5).executeAsList()

        for (riga in righe) {
            val entity = SyncEntity.from(riga.entity)
            val adattatore = entity?.let { perTipo[it] }
            val record = runCatching { json.decodeFromString<SyncRecordDto>(riga.payload).aRecord() }.getOrNull()

            if (adattatore == null || record == null) {
                // Un tipo di dato o un formato che non si riconosce piu': non
                // c'e' nessun prerequisito che possa mai arrivare per questo.
                db.syncQueries.deleteDeferred(ledgerId, riga.entity, riga.entity_id)
                continue
            }

            // Precedente a uno svuotamento: come in [applica], non deve rientrare.
            if (record.updatedAt <= wipedAt) {
                db.syncQueries.deleteDeferred(ledgerId, riga.entity, riga.entity_id)
                continue
            }

            if (adattatore.scrivi(record) || scriviAzzerando(adattatore, record, riga.attempts)) {
                db.syncQueries.deleteDeferred(ledgerId, riga.entity, riga.entity_id)
            } else {
                db.syncQueries.markDeferredAttempt(null, ledgerId, riga.entity, riga.entity_id)
            }
        }
    }

    /**
     * L'ultima risorsa per un record che aspetta da [TENTATIVI_MASSIMI] giri:
     * un riferimento facoltativo che non e' arrivato finora (un documento mai
     * spedito, uno anteriore a uno svuotamento) con ogni probabilita' non
     * arrivera' piu'. Si scrive senza, e il documento cosi' com'era arrivato
     * resta fra i conflitti: il dato si vede, e niente va perso.
     *
     * @return `false` se non e' ancora ora, o se manca un riferimento
     *   obbligatorio (quello non si azzera mai).
     */
    private fun scriviAzzerando(adattatore: SyncAdapter, record: SyncRecord, tentativi: Long): Boolean {
        if (tentativi + 1 < TENTATIVI_MASSIMI) return false
        if (!adattatore.scrivi(record, SeMancaRiferimento.AZZERA)) return false
        annota(perdente = record, vincente = adattatore.leggi(record.id) ?: record)
        return true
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

        /**
         * Dopo quanti giri a vuoto un record differito si scrive azzerando i
         * riferimenti facoltativi mancanti. Venti giri sono giorni di uso
         * normale: abbastanza perche' un riferimento in viaggio arrivi.
         */
        const val TENTATIVI_MASSIMI = 20L
    }
}
