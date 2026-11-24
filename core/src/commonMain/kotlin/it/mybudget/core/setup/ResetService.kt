package it.mybudget.core.setup

import it.mybudget.core.auth.AuthSession
import it.mybudget.core.oraDiSistema
import it.mybudget.core.db.MyBudgetDb

/**
 * Che cosa e' stato buttato via.
 *
 * Si contano prima di cancellare e si mostrano dopo, perche' e' l'unico modo
 * di dire "e' andata" a chi ha appena premuto un pulsante che non fa niente di
 * visibile: dopo, la schermata sarebbe vuota tanto se avesse funzionato quanto
 * se non fosse partito niente.
 */
data class QuantoCancellato(
    val movimenti: Int,
    val conti: Int,
    val crediti: Int,
    val budget: Int,
)

/**
 * Riporta il registro com'era appena installata l'app.
 *
 * Serve a una cosa sola, ed e' quella per cui e' stata chiesta: ricominciare da
 * capo con un import fatto dal computer. Svuotare a mano venti conti e
 * duemilaquattrocento movimenti non e' una cosa che si possa fare, e
 * reinstallare l'app perde anche l'accesso e le preferenze.
 *
 * **Da solo, cancella questo dispositivo e non il server.** I documenti su
 * Firestore restano dove sono, e il primo giro dopo lo svuotamento li riporta
 * indietro. Non e' un difetto: e' il verso che serve a rimettere in ordine un
 * telefono, e ad uscire dall'account senza toccare l'archivio.
 *
 * Per cancellare **anche il server** c'e' `SyncFactory.svuotaDappertutto`, che
 * usa questo stesso servizio e in piu' sposta un istante sul documento del
 * registro: da li' ogni altro dispositivo si svuota da solo.
 *
 * **Il registro tiene il suo identificatore.** Rigenerarlo sarebbe piu' simile
 * a una reinstallazione, e sarebbe peggio: le categorie predefinite hanno
 * identificatori costruiti sul registro, quindi con un registro nuovo
 * arriverebbero dal server le vecchie *accanto* alle nuove, in doppia copia.
 * Tenendolo, quelle che ritornano sovrascrivono esattamente quelle appena
 * ricreate.
 */
class ResetService(
    private val db: MyBudgetDb,
    private val now: () -> Long = ::oraDiSistema,
) {

    private val ledgers = LedgerService(db)

    /**
     * Svuota tutto e riscrive i valori di fabbrica.
     *
     * Una transazione sola: uno svuotamento interrotto a meta' lascerebbe un
     * archivio senza conti ma con i movimenti, cioe' un archivio che non si
     * puo' ne' usare ne' riparare.
     *
     * @param sessione l'account con cui si e' entrati, per rimettere subito la
     *   riga di appartenenza: senza, le regole Firestore rifiuterebbero il
     *   primo giro di sincronizzazione dopo lo svuotamento, ed e' proprio il
     *   giro per cui si e' svuotato.
     */
    fun svuotaTutto(
        sessione: AuthSession?,
        /**
         * L'istante dello svuotamento globale da onorare, se questo e' uno.
         *
         * Si scrive sul registro appena ricreato: e' cosi' che il dispositivo
         * si ricorda di aver gia' fatto la sua parte, e non si risvuota a ogni
         * giro trovando lo stesso istante sul server.
         */
        svuotatoIl: Long? = null,
    ): QuantoCancellato {
        val istante = now()
        val registro = ledgers.currentLedger(istante)
        val quanto = conta()

        db.transaction {
            // L'ordine e' quello generato dallo schema: figli prima dei
            // genitori. Con le chiavi esterne accese il verso sbagliato non
            // fallisce in silenzio, fallisce - e la transazione torna indietro.
            db.ledgerQueries.svuotaSyncOutbox()
            db.ledgerQueries.svuotaSyncState()
            // Le ricevute con quello che il server ha gia': senza toglierle,
            // dopo lo svuotamento il motore crederebbe che il server
            // conosca gia' righe che qui non esistono piu'.
            db.ledgerQueries.svuotaSyncAck()
            db.ledgerQueries.svuotaSyncConflict()
            db.ledgerQueries.svuotaSyncDeferred()
            db.ledgerQueries.svuotaDevice()

            db.ledgerQueries.svuotaClaimSettlement()
            db.ledgerQueries.svuotaClaim()

            db.ledgerQueries.svuotaTxnTag()
            db.ledgerQueries.svuotaAttachment()
            db.ledgerQueries.svuotaTxnLine()
            db.ledgerQueries.svuotaTxn()

            db.ledgerQueries.svuotaValuation()
            db.ledgerQueries.svuotaBudget()
            db.ledgerQueries.svuotaSavingsGoal()
            db.ledgerQueries.svuotaRecurrence()
            db.ledgerQueries.svuotaNotificationSetting()
            db.ledgerQueries.svuotaImportBatch()
            db.ledgerQueries.svuotaTxnTemplate()

            db.ledgerQueries.svuotaAccount()
            db.ledgerQueries.svuotaAccountType()

            // Le figlie prima delle madri: la categoria punta a se stessa, e
            // cancellarle tutte in un colpo farebbe sparire una madre mentre
            // una figlia la indica ancora. Si ripete perche' l'albero e' a due
            // livelli oggi, e non e' una cosa da dare per scontata qui.
            repeat(PROFONDITA_MASSIMA) { db.ledgerQueries.svuotaCategorieFiglie() }
            db.ledgerQueries.svuotaCategory()

            db.ledgerQueries.svuotaTag()
            db.ledgerQueries.svuotaPerson()
            db.ledgerQueries.svuotaExchangeRate()
            db.ledgerQueries.svuotaLedgerMember()
            db.ledgerQueries.svuotaLedger()

            // E si riparte: stesso identificatore, valute, tipi di conto,
            // albero delle categorie e tag come al primo avvio.
            Bootstrap(db).createLedgerIfMissing(
                ledgerId = registro.id,
                name = registro.name,
                // Senza sessione il registro torna di nessuno, come al primo
                // avvio: e' il caso dell'uscita dall'account, e serve perche'
                // rientrando - magari con un altro account - l'adozione del
                // registro trovato sul server passi liscia.
                ownerUid = sessione?.uid ?: LedgerService.UNCLAIMED,
                baseCurrency = registro.base_currency,
                now = istante,
            )
            if (sessione != null) {
                ledgers.claim(sessione, istante)
            }
            if (svuotatoIl != null) {
                db.ledgerQueries.setWipedAt(svuotatoIl, istante, registro.id)
            }
        }
        return quanto
    }

    /** Fin quando questo dispositivo ha gia' onorato uno svuotamento globale. */
    fun svuotatoFinoA(): Long? = ledgers.currentLedger(now()).wiped_at

    /** Quanto c'e' dentro adesso: si chiede prima di cancellare, per poterlo dire dopo. */
    fun conta(): QuantoCancellato {
        val registro = ledgers.currentLedger(now())
        return QuantoCancellato(
            movimenti = db.txnQueries.selectTxnsBetween(registro.id, 0, Long.MAX_VALUE)
                .executeAsList().size,
            conti = db.accountQueries.selectAllAccounts(registro.id).executeAsList().size,
            crediti = db.claimQueries.claimsWithContext(registro.id).executeAsList().size,
            budget = db.budgetQueries.selectBudgets(registro.id).executeAsList().size,
        )
    }

    private companion object {
        /** Quanti livelli di categorie si sbucciano prima di togliere le radici. */
        const val PROFONDITA_MASSIMA = 8
    }
}
