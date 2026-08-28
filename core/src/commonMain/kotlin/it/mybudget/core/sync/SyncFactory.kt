package it.mybudget.core.sync

import it.mybudget.core.auth.AuthRepository
import it.mybudget.core.config.AppConfig
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.net.createHttpClient
import it.mybudget.core.setup.LedgerService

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
    private val now: () -> Long = System::currentTimeMillis,
) {

    private val http by lazy { createHttpClient() }

    private val client by lazy {
        FirestoreClient(projectId, http) { auth.validIdToken() }
    }

    private val ledgers by lazy { LedgerService(db) }

    private fun ledgerId(): String = ledgers.currentLedger(now()).id

    private fun motore(): SyncEngine {
        val id = ledgerId()
        return SyncEngine(db, id, client, tuttiGliAdattatori(db, id), now)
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
        return client.preparaRegistro(
            ledgerId = registro.id,
            nome = registro.name,
            uid = sessione.uid,
            email = sessione.email,
            adesso = now(),
        )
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
     * Un giro completo: ci si accorda sul registro, si riceve, poi si spedisce.
     *
     * Il dispositivo si segna a ogni giro: serve a dire "l'ultima volta dal
     * telefono, tre giorni fa" quando due totali non tornano.
     */
    suspend fun sincronizza(deviceId: String, etichetta: String?): SyncReport {
        if (!configurata) {
            return SyncReport(errore = "Serve l'accesso con Google per sincronizzare.")
        }
        val accordo = allineaIlRegistro()
        if (accordo is SyncCall.Errore) return SyncReport(errore = accordo.messaggio)

        val preparazione = registroPronto()
        if (preparazione is SyncCall.Errore) {
            return SyncReport(errore = preparazione.messaggio)
        }

        val motore = motore()
        motore.registraDispositivo(deviceId, piattaforma, etichetta)
        return motore.sincronizza()
    }

    /** Quanto c'e' fermo in coda e quanti conflitti aspettano di essere guardati. */
    fun stato(): SyncStato {
        val motore = motore()
        return SyncStato(inCoda = motore.inCoda(), conflitti = motore.conflittiAperti())
    }
}

/** Come sta la sincronizzazione, senza toccare la rete. */
data class SyncStato(val inCoda: Int, val conflitti: Int) {
    val tuttoAPosto: Boolean get() = inCoda == 0 && conflitti == 0
}
