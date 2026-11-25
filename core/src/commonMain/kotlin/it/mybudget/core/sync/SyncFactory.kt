package it.mybudget.core.sync

import it.mybudget.core.auth.AuthRepository
import it.mybudget.core.oraDiSistema
import it.mybudget.core.config.AppConfig
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.net.createHttpClient
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.setup.QuantoCancellato
import it.mybudget.core.setup.ResetService

/**
 * Tiene insieme la sincronizzazione per le due applicazioni.
 *
 * Le interfacce non devono sapere che sotto c'e' Firestore, ne' come si
 * costruisce un adattatore: chiedono "sincronizza" e leggono com'e' andata.
 * E' anche il motivo per cui questa classe esiste invece di quattro righe in
 * ciascun contenitore - quattro righe scritte due volte diventano due
 * sincronizzazioni diverse alla prima correzione.
 *
 * [registroPronto] va chiamato **prima** della prima sincronizzazione di un
 * account: senza il documento del registro e la riga di appartenenza, le regole
 * di sicurezza rifiutano ogni scrittura, e il rifiuto non spiega il motivo.
 */
class SyncFactory(
    private val db: MyBudgetDb,
    private val auth: AuthRepository,
    private val piattaforma: String,
    private val projectId: String = AppConfig.FIREBASE_PROJECT_ID,
    private val now: () -> Long = ::oraDiSistema,
) {

    private val http by lazy { createHttpClient() }

    private val client by lazy {
        FirestoreClient(projectId, http) { auth.validIdToken() }
    }

    private val ledgers by lazy { LedgerService(db) }

    /**
     * Per quale account il registro e' gia' stato preparato sul server.
     *
     * [registroPronto] sono due scritture che non portano niente: riscrivono
     * due documenti con lo stesso contenuto perche' senza di loro le regole
     * rifiuterebbero tutto il resto. Servono una volta, e finche' l'app e'
     * accesa una volta bastano.
     *
     * Con il pulsante a mano erano due scritture ogni tanto e non le notava
     * nessuno. Da quando il giro parte anche alla chiusura e a intervalli
     * regolari sono due scritture per ogni giro, quasi sempre a vuoto - e
     * l'unico posto dove il piano gratuito si consuma sono le scritture.
     *
     * Vive quanto il processo apposta: dopo un riavvio si rifanno, e sono due.
     * Tenerne memoria a database vorrebbe dire una colonna nuova, cioe' una
     * migrazione, per risparmiare due scritture al giorno.
     */
    private var registroPreparatoPer: String? = null

    private fun ledgerId(): String = ledgers.currentLedger(now()).id

    private fun motore(): SyncEngine {
        val id = ledgerId()
        val wipedAt = ledgers.currentLedger(now()).wiped_at ?: 0L
        return SyncEngine(db, id, client, tuttiGliAdattatori(db, id), wipedAt, now)
    }

    /**
     * Confronta la copia locale con quella su Firestore, senza scrivere niente
     * da nessuna parte (vedi [VerificaAllineamento]).
     */
    suspend fun verifica(): SyncCall<RapportoVerifica> {
        val registro = ledgers.currentLedger(now())
        return VerificaAllineamento(
            client, tuttiGliAdattatori(db, registro.id), registro.id, wipedAt = registro.wiped_at ?: 0L,
        ).verifica()
    }

    /** Se ha senso anche solo provarci: senza accesso non si va da nessuna parte. */
    val configurata: Boolean
        get() = AppConfig.isConfigured && auth.currentSession != null

    /**
     * Crea sul server il registro e l'iscrizione di chi lo possiede.
     *
     * Da fare una volta per account, e costa due scritture. Va rifatto senza
     * paura: sono due `PATCH` sugli stessi due documenti, e riscriverli con lo
     * stesso contenuto non cambia niente.
     */
    suspend fun registroPronto(): SyncCall<Unit> {
        val sessione = auth.currentSession
            ?: return SyncCall.Errore("Non hai fatto l'accesso.", recuperabile = false)
        val registro = ledgers.currentLedger(now())

        // La chiave e' account **piu'** registro: cambiando l'uno o l'altro -
        // si esce e si rientra con un altro account, oppure si adotta il
        // registro trovato sul server - le due scritture vanno rifatte, e
        // saltarle lascerebbe ogni richiesta successiva a sbattere contro le
        // regole senza che il rifiuto spieghi il motivo.
        val chiave = "${sessione.uid}/${registro.id}"
        if (registroPreparatoPer == chiave) return SyncCall.Ok(Unit)

        val esito = client.preparaRegistro(
            ledgerId = registro.id,
            nome = registro.name,
            uid = sessione.uid,
            email = sessione.email,
            adesso = now(),
        )
        if (esito is SyncCall.Ok) registroPreparatoPer = chiave
        return esito
    }

    /**
     * Mette d'accordo i due dispositivi su **quale** registro sia il loro.
     *
     * Il registro nasce prima dell'accesso, perche' l'app e' utilizzabile
     * subito: telefono e computer se ne creano ognuno uno con un identificatore
     * casuale. Senza questo passaggio ognuno spedirebbe nella propria cartella e
     * vedrebbe sincronizzazioni perfettamente riuscite che non portano niente -
     * il modo peggiore di non funzionare, perche' non sembra un guasto.
     *
     * Il primo che arriva decide. Il secondo adotta, ma solo se non ha niente
     * da perdere: con dei movimenti dentro si ferma e lo dice, perche' unire
     * due archivi non e' una cosa da fare di nascosto.
     */
    suspend fun allineaIlRegistro(): SyncCall<String> {
        val sessione = auth.currentSession
            ?: return SyncCall.Errore("Non hai fatto l'accesso.", recuperabile = false)

        val registrato = when (val esito = client.registroDellAccount(sessione.uid)) {
            is SyncCall.Ok -> esito.value
            is SyncCall.Errore -> return esito
        }
        val locale = ledgerId()

        if (registrato == null) {
            val scritto = client.registraIlRegistro(sessione.uid, locale, now())
            return if (scritto is SyncCall.Errore) scritto else SyncCall.Ok(locale)
        }
        if (registrato == locale) return SyncCall.Ok(locale)

        return when (val esito = ledgers.adotta(registrato, sessione, now())) {
            is LedgerService.AdoptOutcome.Adottato -> SyncCall.Ok(esito.ledgerId)
            LedgerService.AdoptOutcome.GiaQuello -> SyncCall.Ok(registrato)
            is LedgerService.AdoptOutcome.NonVuoto -> SyncCall.Errore(
                "Questo account usa già un altro archivio, e qui dentro ci sono " +
                    "${esito.movimenti} movimenti su ${esito.conti} conti. Unirli non è " +
                    "una cosa che si possa fare da soli: va deciso quale delle due storie " +
                    "tenere.",
                recuperabile = false,
            )
        }
    }

    /**
     * Imposta questo archivio locale come il registro cloud ufficiale per l'account Google,
     * sovrascrivendo l'eventuale puntatore a un archivio precedente.
     */
    suspend fun impostaComeRegistroPrincipale(): SyncCall<Unit> {
        val sessione = auth.currentSession
            ?: return SyncCall.Errore("Non hai fatto l'accesso.", recuperabile = false)
        val locale = ledgerId()
        val scritto = client.registraIlRegistro(sessione.uid, locale, now())
        if (scritto is SyncCall.Errore) return scritto
        registroPreparatoPer = null
        return registroPronto()
    }

    /**
     * Un giro completo: ci si accorda sul registro, si riceve, poi si spedisce.
     *
     * Il dispositivo si segna a ogni giro: serve a dire "l'ultima volta dal
     * telefono, tre giorni fa" quando due totali non tornano.
     */
    suspend fun sincronizza(
        deviceId: String,
        etichetta: String?,
        forzaLocaleComeBase: Boolean = false,
    ): SyncReport {
        if (!configurata) {
            return SyncReport(errore = "Serve l'accesso con Google per sincronizzare.")
        }
        if (forzaLocaleComeBase) {
            val imposto = impostaComeRegistroPrincipale()
            if (imposto is SyncCall.Errore) return SyncReport(errore = imposto.messaggio)
        }
        val accordo = allineaIlRegistro()
        if (accordo is SyncCall.Errore) return SyncReport(errore = accordo.messaggio)

        val preparazione = registroPronto()
        if (preparazione is SyncCall.Errore) {
            return SyncReport(errore = preparazione.messaggio)
        }

        // Prima di qualunque cosa: qualcuno ha svuotato tutto? Se si', questo
        // dispositivo si svuota adesso, e riparte dai segnalibri azzerati. Va
        // fatto **prima** di leggere e prima di spedire: leggendo prima si
        // scaricherebbero documenti che stanno per essere buttati, spedendo
        // prima si rimanderebbe su l'archivio che si e' appena deciso di
        // cancellare.
        val svuotamento = onoraLoSvuotamento()
        if (svuotamento is SyncCall.Errore) return SyncReport(errore = svuotamento.messaggio)

        val motore = motore()
        motore.registraDispositivo(deviceId, piattaforma, etichetta)
        return motore.sincronizza()
    }

    /**
     * Svuota se qualcun altro ha deciso di svuotare.
     *
     * Costa una lettura per giro, ed e' tutto il prezzo della propagazione:
     * chi svuota sposta un istante su un documento, e gli altri se ne accorgono
     * da qui. L'alternativa - cancellare i duemilaseicento documenti uno per
     * uno - oltre a costare duemilaseicento richieste non funzionerebbe: un
     * documento che sparisce non si propaga, perche' l'altro dispositivo ha
     * ancora le sue righe e non vede cambiare niente.
     */
    private suspend fun onoraLoSvuotamento(): SyncCall<Unit> {
        val registro = ledgers.currentLedger(now())
        val remoto = when (val esito = client.quandoSvuotato(registro.id)) {
            is SyncCall.Ok -> esito.value
            is SyncCall.Errore -> return esito
        }
        if (remoto == null) return SyncCall.Ok(Unit)
        // Gia' fatto: `wiped_at` locale dice fin dove si e' onorato.
        if ((registro.wiped_at ?: 0L) >= remoto) return SyncCall.Ok(Unit)

        ResetService(db, now).svuotaTutto(auth.currentSession, svuotatoIl = remoto)
        return SyncCall.Ok(Unit)
    }

    /**
     * Svuota il registro qui e su tutti gli altri dispositivi.
     *
     * **Una scrittura sola.** Non si cancellano i documenti: si sposta un
     * istante sul documento del registro, e ogni dispositivo che lo trova piu'
     * avanti del proprio si svuota da solo al primo giro. I documenti vecchi
     * restano sul server e diventano invisibili - hanno tutti un `server_at`
     * precedente, e nessuno ripartira' mai da prima di questo istante.
     *
     * L'ordine conta: prima il server, poi qui. Al contrario, una rete che cade
     * in mezzo lascerebbe questo dispositivo vuoto e tutti gli altri pieni, e
     * al primo giro si riempirebbe di nuovo da loro - lo svuotamento sembrerebbe
     * non aver funzionato.
     *
     * **Chi era spento perde quello che non aveva ancora sincronizzato**, ed e'
     * nella natura della cosa: va detto a chi preme il pulsante, non aggiustato
     * qui.
     */
    suspend fun svuotaDappertutto(): SyncCall<QuantoCancellato> {
        if (!configurata) {
            return SyncCall.Errore("Serve l'accesso con Google.", recuperabile = false)
        }
        val accordo = allineaIlRegistro()
        if (accordo is SyncCall.Errore) return accordo
        val preparazione = registroPronto()
        if (preparazione is SyncCall.Errore) return preparazione

        val quando = now()
        val registro = ledgers.currentLedger(quando)
        val segnato = client.segnaSvuotato(registro.id, quando)
        if (segnato is SyncCall.Errore) return segnato

        return SyncCall.Ok(
            ResetService(db, now).svuotaTutto(auth.currentSession, svuotatoIl = quando)
        )
    }

    /**
     * Ripulisce la sincronizzazione cloud, azzera la coda locale e invia un nuovo
     * snapshot pulito dei soli record attuali.
     */
    suspend fun ripulisciCloudERiparti(deviceId: String = "", etichetta: String = ""): SyncCall<SyncReport> {
        if (!configurata) {
            return SyncCall.Errore("Serve l'accesso con Google.", recuperabile = false)
        }
        val accordo = allineaIlRegistro()
        if (accordo is SyncCall.Errore) return accordo
        val preparazione = registroPronto()
        if (preparazione is SyncCall.Errore) return preparazione

        val quando = now()
        val registro = ledgers.currentLedger(quando)
        val segnato = client.segnaSvuotato(registro.id, quando)
        if (segnato is SyncCall.Errore) return segnato

        // Svuota outbox e azzera stato
        db.syncQueries.deleteAllFromOutbox(registro.id)
        db.syncQueries.azzeraSyncState(registro.id)
        db.ledgerQueries.setWipedAt(wipedAt = quando, updatedAt = quando, id = registro.id)

        if (deviceId.isNotBlank()) {
            motore().registraDispositivo(deviceId, piattaforma, etichetta)
        }

        val report = motore().sincronizzaPulita()
        return SyncCall.Ok(report)
    }

    /** Svuota la coda locale da modifiche bloccate o non più volute. */
    fun svuotaOutbox() = motore().svuotaOutbox()

    /** Quanto c'e' fermo in coda e quanti conflitti aspettano di essere guardati. */
    fun stato(): SyncStato {
        val motore = motore()
        return SyncStato(
            inCoda = motore.inCoda(),
            conflitti = motore.conflittiAperti(),
            bloccate = motore.bloccate().size,
        )
    }

    /**
     * Le righe rimaste ferme in coda: il server le rifiuta sempre allo stesso
     * modo, e nessun giro in piu' le fara' passare. E' quello che spiega un
     * "in coda" che non scende mai nonostante ogni sincronizzazione dica
     * "riuscita".
     */
    fun righeBloccate(): List<RigaBloccata> = motore().bloccate().map {
        RigaBloccata(
            id = it.id,
            entita = SyncEntity.from(it.entity),
            entityId = it.entity_id,
            tentativi = it.attempts.toInt(),
            ultimoErrore = it.last_error,
        )
    }

    /** Rinuncia a spedire una riga bloccata: resta cosi' com'e' in locale, e basta. */
    fun scartaBloccata(id: Long) = motore().scartaBloccata(id)

    /** Riprova tutte le righe bloccate azzerando i tentativi. */
    fun sbloccaTutte() = motore().sbloccaTutte()

    /** I conflitti non ancora guardati, con dentro la versione persa e quella vincente. */
    fun conflitti(): List<ConflictView> = motore().conflitti().map {
        ConflictView(
            id = it.id,
            entita = SyncEntity.from(it.entity),
            entityId = it.entity_id,
            perdenteJson = it.losing_json,
            vincenteJson = it.winning_json,
            rilevatoIl = it.detected_at,
        )
    }

    /** Segna un conflitto come guardato. */
    fun risolviConflitto(id: String) = motore().risolviConflitto(id)
}

/** Un conflitto come lo si mostra a chi deve solo prenderne atto. */
data class ConflictView(
    val id: String,
    val entita: SyncEntity?,
    val entityId: String,
    /** La versione scartata, cosi' com'era: un JSON piatto, per essere letto e non rielaborato. */
    val perdenteJson: String,
    /** La versione che ha vinto ed e' quella rimasta. */
    val vincenteJson: String,
    val rilevatoIl: Long,
)

/** Come sta la sincronizzazione, senza toccare la rete. */
data class SyncStato(val inCoda: Int, val conflitti: Int, val bloccate: Int = 0) {
    val tuttoAPosto: Boolean get() = inCoda == 0 && conflitti == 0
    /** In coda ma che non si muove: il vero "111 che non scende mai". */
    val ferma: Boolean get() = bloccate > 0 && bloccate >= inCoda
}

/** Una riga ferma in coda, come la si mostra a chi deve decidere se scartarla. */
data class RigaBloccata(
    val id: Long,
    val entita: SyncEntity?,
    val entityId: String,
    val tentativi: Int,
    val ultimoErrore: String?,
)
