package it.mybudget.core.claim

import it.mybudget.core.Ids
import it.mybudget.core.db.Claim
import it.mybudget.core.db.Claim_settlement
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Person
import it.mybudget.core.model.ClaimStatus
import kotlinx.datetime.LocalDate

/** Una persona o un ente, con quanto ti deve ancora. */
data class PersonNode(
    val id: String,
    val name: String,
    val notes: String?,
    val color: String?,
    val archived: Boolean,
    /** Quanto resta da farsi rimborsare, sommando i crediti aperti. */
    val outstanding: Long,
    val openClaims: Int,
    val totalClaims: Int,
)

/** Un credito con intorno il movimento da cui nasce. */
data class ClaimView(
    val id: String,
    val personId: String,
    val personName: String,
    val lineId: String,
    val txnId: String,
    val date: LocalDate,
    /** La nota del movimento: e' cosi' che si riconosce di cosa si tratta. */
    val note: String?,
    val expected: Long,
    val settled: Long,
    val currency: String,
    val status: ClaimStatus,
    val notes: String?,
) {
    val remaining: Long get() = (expected - settled).coerceAtLeast(0)
    val isOpen: Boolean get() = status == ClaimStatus.OPEN || status == ClaimStatus.PARTIAL
}

/** I crediti di una persona, gia' divisi fra aperti e chiusi. */
data class PersonClaims(
    val person: PersonNode,
    val open: List<ClaimView>,
    val closed: List<ClaimView>,
)

data class PersonDraft(
    val id: String? = null,
    val name: String,
    val notes: String? = null,
    val color: String? = null,
) {
    fun problems(): List<String> = buildList {
        if (name.isBlank()) add("La persona deve avere un nome.")
    }
}

sealed interface ClaimResult {
    data class Saved(val id: String) : ClaimResult
    data class Invalid(val problems: List<String>) : ClaimResult
}

/**
 * I crediti verso persone: chi ti deve dei soldi, per cosa, e quanto e'
 * rientrato finora.
 *
 * Un credito nasce da una **riga** e non da una transazione. Di una spesa mista
 * - la cena da sessanta euro pagata tutta tu - si marca come rimborsabile solo
 * la parte degli altri, e il resto resta una spesa normale. Sulla transazione
 * intera non si potrebbe.
 *
 * Lo stato non e' una cosa che si sceglie ma il risultato di quanto e'
 * rientrato: si ricalcola dopo ogni saldatura invece di lasciarlo aggiornare a
 * mano, perche' uno stato scritto a mano e un totale che dice un'altra cosa
 * sono il modo piu' veloce di non fidarsi piu' dei numeri.
 */
class ClaimService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = System::currentTimeMillis,
) {

    // ------------------------------------------------------------------ persone

    fun people(includeArchived: Boolean = true): List<PersonNode> {
        val crediti = claims()
        return db.personQueries.selectEveryPerson(ledgerId).executeAsList()
            .filter { includeArchived || it.archived == 0L }
            .map { p ->
                val suoi = crediti.filter { it.personId == p.id }
                p.toNode(
                    outstanding = suoi.filter { it.isOpen }.sumOf { it.remaining },
                    openClaims = suoi.count { it.isOpen },
                    totalClaims = suoi.size,
                )
            }
    }

    fun createPerson(draft: PersonDraft): ClaimResult {
        val problemi = draft.problems().toMutableList()
        if (people().any { it.name.trim().lowercase() == draft.name.trim().lowercase() }) {
            problemi += "C'è già una persona che si chiama così."
        }
        if (problemi.isNotEmpty()) return ClaimResult.Invalid(problemi)

        val id = Ids.new()
        val istante = now()
        db.personQueries.insertPerson(
            Person(
                id = id, ledger_id = ledgerId, name = draft.name.trim(),
                notes = draft.notes?.ifBlank { null }, color = draft.color, archived = 0,
                updated_at = istante, deleted_at = null, modified_by = null,
            )
        )
        return ClaimResult.Saved(id)
    }

    fun updatePerson(draft: PersonDraft): ClaimResult {
        val id = draft.id ?: return ClaimResult.Invalid(listOf("Manca la persona da modificare."))
        val problemi = draft.problems().toMutableList()
        if (db.personQueries.selectPersonById(id).executeAsOneOrNull() == null) {
            problemi += "La persona non esiste più."
        }
        if (people().any { it.id != id && it.name.trim().lowercase() == draft.name.trim().lowercase() }) {
            problemi += "C'è già una persona che si chiama così."
        }
        if (problemi.isNotEmpty()) return ClaimResult.Invalid(problemi)

        db.personQueries.updatePerson(
            name = draft.name.trim(),
            notes = draft.notes?.ifBlank { null },
            color = draft.color,
            updatedAt = now(),
            id = id,
        )
        return ClaimResult.Saved(id)
    }

    /**
     * Archivia una persona. Chi ha ancora crediti aperti non si archivia: e'
     * proprio la persona che si vuole tenere sott'occhio.
     */
    fun setPersonArchived(id: String, archived: Boolean): ClaimResult {
        val persona = people().firstOrNull { it.id == id }
            ?: return ClaimResult.Invalid(listOf("La persona non esiste più."))
        if (archived && persona.outstanding != 0L) {
            return ClaimResult.Invalid(
                listOf("${persona.name} ti deve ancora qualcosa: salda o rinuncia prima di archiviare.")
            )
        }
        db.personQueries.setPersonArchived(if (archived) 1L else 0L, now(), id)
        return ClaimResult.Saved(id)
    }

    // ------------------------------------------------------------------ crediti

    /** Tutti i crediti vivi, dal movimento piu' recente. */
    fun claims(): List<ClaimView> {
        val nomi = db.personQueries.selectEveryPerson(ledgerId).executeAsList()
            .associate { it.id to it.name }
        val saldato = db.claimQueries.settledByClaim(ledgerId).executeAsList()
            .associate { it.claimId to it.settled }

        return db.claimQueries.claimsWithContext(ledgerId).executeAsList().map { r ->
            ClaimView(
                id = r.claimId,
                personId = r.personId,
                personName = nomi[r.personId].orEmpty(),
                lineId = r.lineId,
                txnId = r.txnId,
                date = LocalDate.fromEpochDays(r.txnDate.toInt()),
                note = r.txnNote,
                expected = r.expected,
                settled = saldato[r.claimId] ?: 0L,
                currency = r.currency,
                status = ClaimStatus.from(r.status),
                notes = r.claimNotes,
            )
        }
    }

    /**
     * L'elenco per la schermata Crediti: una persona per volta, con sotto le
     * voci che compongono il suo totale.
     *
     * Chi non deve piu' niente resta in fondo invece di sparire: serve a
     * ritrovare quello che e' gia' stato rimborsato.
     */
    fun overview(): List<PersonClaims> {
        val crediti = claims().groupBy { it.personId }
        return people().map { persona ->
            val suoi = crediti[persona.id].orEmpty()
            PersonClaims(
                person = persona,
                open = suoi.filter { it.isOpen },
                closed = suoi.filterNot { it.isOpen },
            )
        }.sortedWith(
            compareByDescending<PersonClaims> { it.person.outstanding }
                .thenBy { it.person.name }
        )
    }

    fun claimOfLine(lineId: String): ClaimView? = claims().firstOrNull { it.lineId == lineId }

    /** Quanto ti devono in tutto. */
    fun totalOutstanding(): Long = claims().filter { it.isOpen }.sumOf { it.remaining }

    /**
     * Marca una riga come "da farsi rimborsare", o aggiorna quella marcatura.
     *
     * @param expected quanto ci si aspetta indietro: puo' essere meno di quanto
     *   e' stato speso, perche' di una cena da sessanta pagata tutta tu ne
     *   tornano quaranta.
     */
    fun setClaimOnLine(
        lineId: String,
        personId: String,
        expected: Long,
        date: LocalDate,
        currency: String = "EUR",
        notes: String? = null,
    ): ClaimResult {
        if (expected <= 0) {
            return ClaimResult.Invalid(listOf("L'importo da farsi rimborsare deve essere positivo."))
        }
        if (db.personQueries.selectPersonById(personId).executeAsOneOrNull() == null) {
            return ClaimResult.Invalid(listOf("La persona non esiste più."))
        }

        val istante = now()
        val esistente = db.claimQueries.claimOfLine(lineId).executeAsOneOrNull()
        if (esistente != null) {
            db.claimQueries.updateClaim(personId, expected, notes, istante, esistente.id)
            recomputeStatus(esistente.id)
            return ClaimResult.Saved(esistente.id)
        }

        val id = Ids.new()
        db.claimQueries.insertClaim(
            Claim(
                id = id,
                ledger_id = ledgerId,
                txn_line_id = lineId,
                person_id = personId,
                expected_amount = expected,
                currency = currency,
                status = ClaimStatus.OPEN.code,
                opened_date = date.toEpochDays().toLong(),
                closed_date = null,
                notes = notes,
                updated_at = istante,
                deleted_at = null,
                modified_by = null,
            )
        )
        return ClaimResult.Saved(id)
    }

    /** Toglie la marcatura da una riga: la spesa torna una spesa normale. */
    fun removeClaimFromLine(lineId: String) {
        val esistente = db.claimQueries.claimOfLine(lineId).executeAsOneOrNull() ?: return
        val istante = now()
        db.transaction {
            db.claimQueries.settlementsOfClaim(esistente.id).executeAsList().forEach {
                db.claimQueries.softDeleteSettlement(istante, it.id)
            }
            db.claimQueries.softDeleteClaim(istante, esistente.id)
        }
    }

    /**
     * Registra che una parte del credito e' rientrata.
     *
     * @param txnId l'entrata che l'ha saldato, oppure nullo se sono tornati in
     *   contanti senza passare da un movimento.
     */
    fun settle(
        claimId: String,
        amount: Long,
        date: LocalDate,
        txnId: String? = null,
        notes: String? = null,
    ): ClaimResult {
        val credito = db.claimQueries.selectClaimById(claimId).executeAsOneOrNull()
            ?: return ClaimResult.Invalid(listOf("Il credito non esiste più."))
        if (amount <= 0) {
            return ClaimResult.Invalid(listOf("L'importo rimborsato deve essere positivo."))
        }

        val gia = db.claimQueries.settledByClaim(ledgerId).executeAsList()
            .firstOrNull { it.claimId == claimId }?.settled ?: 0L
        if (gia + amount > credito.expected_amount) {
            return ClaimResult.Invalid(
                listOf("Sono già rientrati più soldi di quelli attesi: ne mancano ${credito.expected_amount - gia}.")
            )
        }

        val istante = now()
        val id = Ids.new()
        db.transaction {
            db.claimQueries.insertSettlement(
                Claim_settlement(
                    id = id,
                    ledger_id = ledgerId,
                    claim_id = claimId,
                    txn_id = txnId,
                    amount = amount,
                    settled_date = date.toEpochDays().toLong(),
                    notes = notes,
                    updated_at = istante,
                    deleted_at = null,
                    modified_by = null,
                )
            )
        }
        recomputeStatus(claimId)
        return ClaimResult.Saved(id)
    }

    /**
     * Rinuncia: quei soldi non torneranno, e va bene cosi'.
     *
     * Non e' una cancellazione, e la differenza conta: il credito resta nello
     * storico, smette solo di essere atteso.
     */
    fun waive(claimId: String) {
        db.claimQueries.setClaimStatus(
            ClaimStatus.WAIVED.code,
            now(),
            now(),
            claimId,
        )
    }

    /** Riporta un credito rinunciato fra quelli che si aspettano. */
    fun reopen(claimId: String) {
        recomputeStatus(claimId, forzando = true)
    }

    /** I crediti ancora aperti di una persona, dai piu' vecchi. */
    fun openClaimsOf(personId: String): List<ClaimView> =
        claims().filter { it.personId == personId && it.isOpen }.sortedBy { it.date }

    // ------------------------------------- quello che succede alle transazioni

    /**
     * Chiamata quando una transazione viene riscritta: i crediti attaccati a
     * righe che non esistono piu' vanno chiusi.
     *
     * Senza, resterebbero a contare nel totale della persona pur non comparendo
     * piu' da nessuna parte, perche' l'elenco li unisce alla loro riga.
     */
    fun onLinesRemoved(lineIds: List<String>) {
        if (lineIds.isEmpty()) return
        db.claimQueries.softDeleteClaimsOfLines(now(), lineIds)
    }

    /**
     * Chiamata quando una transazione viene cancellata.
     *
     * Sparisce con i suoi crediti, e i crediti che quella transazione aveva
     * saldato si riaprono: quei soldi non sono piu' rientrati.
     */
    fun onTransactionDeleted(txnId: String) {
        val istante = now()
        val riaperti = db.claimQueries.settlementsOfTxn(txnId).executeAsList().map { it.claim_id }
        db.transaction {
            db.claimQueries.softDeleteClaimsOfTxn(istante, txnId)
            db.claimQueries.softDeleteSettlementsOfTxn(istante, txnId)
        }
        riaperti.distinct().forEach { recomputeStatus(it) }
    }

    // ------------------------------------------------------------------ pezzi

    /**
     * Rimette lo stato d'accordo con i numeri.
     *
     * @param forzando riporta in gioco anche un credito a cui si era rinunciato.
     */
    private fun recomputeStatus(claimId: String, forzando: Boolean = false) {
        val credito = db.claimQueries.selectClaimById(claimId).executeAsOneOrNull() ?: return
        if (!forzando && credito.status == ClaimStatus.WAIVED.code) return

        val saldato = db.claimQueries.settledByClaim(ledgerId).executeAsList()
            .firstOrNull { it.claimId == claimId }?.settled ?: 0L

        val nuovo = when {
            saldato >= credito.expected_amount -> ClaimStatus.SETTLED
            saldato > 0 -> ClaimStatus.PARTIAL
            else -> ClaimStatus.OPEN
        }
        db.claimQueries.setClaimStatus(
            nuovo.code,
            if (nuovo == ClaimStatus.SETTLED) now() else null,
            now(),
            claimId,
        )
    }

    private fun Person.toNode(outstanding: Long, openClaims: Int, totalClaims: Int) = PersonNode(
        id = id,
        name = name,
        notes = notes,
        color = color,
        archived = archived == 1L,
        outstanding = outstanding,
        openClaims = openClaims,
        totalClaims = totalClaims,
    )
}
