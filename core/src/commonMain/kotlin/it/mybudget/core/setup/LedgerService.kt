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
        db.ledgerQueries.selectLedgers().executeAsList().firstOrNull()?.let { return it }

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
