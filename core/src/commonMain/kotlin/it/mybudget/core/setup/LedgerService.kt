package it.mybudget.core.setup

import it.mybudget.core.Ids
import it.mybudget.core.auth.AuthSession
import it.mybudget.core.db.Ledger
import it.mybudget.core.db.Ledger_member
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.model.MemberRole

/**
 * Il registro locale e il suo aggancio all'account Google.
 *
 * L'app e' utilizzabile prima di accedere: al primo avvio nasce un registro
 * con un identificatore casuale e senza proprietario. Quando poi si accede,
 * quel registro viene semplicemente intestato all'account, con i dati gia'
 * dentro. Non si sposta niente e non si rinomina niente: l'identificatore era
 * gia' unico dall'inizio, ed e' proprio per questo che non e' "local".
 */
class LedgerService(private val db: MyBudgetDb) {

    /** Il registro su cui l'app sta lavorando, creandolo se e' il primo avvio. */
    fun currentLedger(now: Long): Ledger {
        db.ledgerQueries.selectLedgers().executeAsList().firstOrNull()?.let { esistente ->
            if (esistente.owner_uid == UNCLAIMED) {
                Bootstrap(db).ensureDefaults(esistente.id, now)
            }
            return esistente
        }

        Bootstrap(db).ensureCurrencies()
        val id = Ids.new()
        Bootstrap(db).createLedgerIfMissing(
            ledgerId = id,
            name = "Personale",
            ownerUid = UNCLAIMED,
            now = now,
        )
        return db.ledgerQueries.selectLedgers().executeAsList().first()
    }

    /**
     * Intesta all'account il registro locale, oppure verifica che quello
     * esistente appartenga davvero a chi ha appena effettuato l'accesso.
     *
     * @return l'esito, perche' il caso "questo registro e' di un altro" non e'
     *   un errore tecnico ma una situazione che l'interfaccia deve raccontare.
     */
    fun claim(session: AuthSession, now: Long): ClaimOutcome {
        val ledger = currentLedger(now)

        return when (ledger.owner_uid) {
            UNCLAIMED -> {
                db.transaction {
                    db.ledgerQueries.setOwner(session.uid, now, session.uid, ledger.id)
                    addMember(ledger.id, session, MemberRole.OWNER, now)
                }
                ClaimOutcome.Claimed(ledger.id)
            }

            session.uid -> {
                // Gia' suo: ci si assicura solo che la riga di appartenenza ci
                // sia, perche' senza le regole Firestore negherebbero l'accesso.
                if (db.ledgerQueries.selectMember(ledger.id, session.uid).executeAsOneOrNull() == null) {
                    addMember(ledger.id, session, MemberRole.OWNER, now)
                }
                ClaimOutcome.AlreadyOwned(ledger.id)
            }

            else -> ClaimOutcome.OwnedBySomeoneElse(ledger.id)
        }
    }

    private fun addMember(ledgerId: String, session: AuthSession, role: MemberRole, now: Long) {
        db.ledgerQueries.insertMember(
            Ledger_member(
                ledger_id = ledgerId,
                uid = session.uid,
                email = session.email,
                display_name = session.displayName,
                role = role.code,
                joined_at = now,
                updated_at = now,
                deleted_at = null,
                modified_by = session.uid,
            )
        )
    }

    /**
     * Adotta il registro che l'account usa gia' su un altro dispositivo.
     *
     * Serve perche' il registro nasce prima dell'accesso: l'app e' utilizzabile
     * subito, quindi telefono e computer se ne creano ognuno uno con un
     * identificatore casuale. Al primo accesso in comune bisogna decidere quale
     * dei due e' "il" registro, altrimenti i due dispositivi spediscono in due
     * cartelle diverse e vedono sincronizzazioni perfettamente riuscite che non
     * portano niente.
     *
     * **Si adotta solo un registro vuoto**, cioe' senza movimenti e senza conti
     * creati a mano: quello che si butta via sono le categorie predefinite, che
     * si rifanno identiche. Con dei dati dentro non si tocca niente e si
     * risponde di no: unire due archivi non e' una cosa che si fa di nascosto,
     * e quale delle due storie tenere non lo puo' decidere il codice.
     */
    fun adotta(
        ledgerId: String,
        session: AuthSession,
        now: Long,
        forza: Boolean = false,
    ): AdoptOutcome {
        val locale = currentLedger(now)
        if (locale.id == ledgerId) return AdoptOutcome.GiaQuello

        val movimenti = db.txnQueries
            .selectTxnsBetween(locale.id, Long.MIN_VALUE, Long.MAX_VALUE).executeAsList()
        val conti = db.accountQueries.selectAllAccounts(locale.id).executeAsList()

        // Se il registro locale è temporaneo/non ancora intestato (UNCLAIMED) oppure appartiene allo stesso utente (session.uid),
        // si pulisce l'archivio locale temporaneo e si adotta direttamente quello online dell'account alla prima iterazione.
        // Se invece appartiene a un altro utente ancora loggato e ci sono dati, ci si ferma per sicurezza.
        val eLocaleNonIntestato = locale.owner_uid == UNCLAIMED || locale.owner_uid == session.uid
        val deveBloccare = !forza && !eLocaleNonIntestato && (movimenti.isNotEmpty() || conti.isNotEmpty())

        if (deveBloccare) {
            return AdoptOutcome.NonVuoto(movimenti.size, conti.size)
        }

        db.transaction {
            // Prima il nuovo, poi via il vecchio: non seminiamo le categorie predefinite
            // qui perché stiamo adottando un registro cloud già esistente che le scaricherà
            // durante la prima sincronizzazione (senza ri-inviare quelle di default).
            Bootstrap(db).createLedgerIfMissing(
                ledgerId = ledgerId,
                name = locale.name,
                ownerUid = session.uid,
                now = now,
                seedDefaults = false,
            )
            // Figli prima dei genitori: con le chiavi esterne accese il verso
            // sbagliato fa tornare indietro tutta l'adozione.
            with(db.ledgerQueries) {
                hardDeleteLedgerSettlements(locale.id)
                hardDeleteLedgerClaims(locale.id)
                hardDeleteLedgerTxnTags(locale.id)
                hardDeleteLedgerAttachments(locale.id)
                hardDeleteLedgerLines(locale.id)
                hardDeleteLedgerTxns(locale.id)
                hardDeleteLedgerTemplates(locale.id)
                hardDeleteLedgerCategoryPlans(locale.id)
                hardDeleteLedgerValuations(locale.id)
                hardDeleteLedgerBudgets(locale.id)
                hardDeleteLedgerGoals(locale.id)
                hardDeleteLedgerRecurrences(locale.id)
                hardDeleteLedgerNotificationSettings(locale.id)
                hardDeleteLedgerImportBatches(locale.id)
                hardDeleteLedgerAccounts(locale.id)
                hardDeleteLedgerContents(locale.id)
                hardDeleteLedgerTags(locale.id)
                hardDeleteLedgerPeople(locale.id)
                hardDeleteLedgerTypes(locale.id)
                hardDeleteLedgerMembers(locale.id)
                hardDeleteLedger(locale.id)
            }
        }
        claim(session, now)
        return AdoptOutcome.Adottato(ledgerId)
    }

    sealed interface AdoptOutcome {
        data object GiaQuello : AdoptOutcome
        data class Adottato(val ledgerId: String) : AdoptOutcome

        /** Qui dentro c'e' gia' un archivio: unirli e' una decisione, non un automatismo. */
        data class NonVuoto(val movimenti: Int, val conti: Int) : AdoptOutcome
    }

    sealed interface ClaimOutcome {
        /** Il registro locale e' stato intestato all'account: i dati restano dove sono. */
        data class Claimed(val ledgerId: String) : ClaimOutcome

        data class AlreadyOwned(val ledgerId: String) : ClaimOutcome

        /**
         * Su questo dispositivo c'e' il registro di un altro account. Va detto
         * chiaramente invece di sovrascrivere i dati di qualcuno.
         */
        data class OwnedBySomeoneElse(val ledgerId: String) : ClaimOutcome
    }

    companion object {
        /** Registro creato ma non ancora legato a nessun account Google. */
        const val UNCLAIMED = ""
    }
}
