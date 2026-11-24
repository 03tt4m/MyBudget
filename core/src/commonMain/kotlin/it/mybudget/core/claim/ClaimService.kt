package it.mybudget.core.claim

import it.mybudget.core.Ids
import it.mybudget.core.oraDiSistema
import it.mybudget.core.db.Claim
import it.mybudget.core.db.Claim_settlement
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Person
import it.mybudget.core.home.Period
import it.mybudget.core.home.dayOfMonth
import it.mybudget.core.home.monthNumber
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.ClaimStatus
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.DefaultCategories
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate

/** "3 marzo 2026": la data come la si scriverebbe a mano nella nota. */
private fun LocalDate.perEsteso(): String =
    "${dayOfMonth()} ${Period.mese(monthNumber())} $year"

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

/**
 * Una volta che dei soldi sono rientrati: quanti, quando, e con quale entrata.
 *
 * [txnId] e' nullo solo per i rimborsi registrati senza movimento - contanti
 * passati di mano - e per quelli scritti prima che l'entrata venisse creata
 * insieme alla saldatura.
 */
data class SettlementView(
    val id: String,
    val claimId: String,
    val txnId: String?,
    val amount: Long,
    val date: LocalDate,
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
    val currency: String,
    val status: ClaimStatus,
    val notes: String?,
    /** Le volte che qualcosa e' rientrato, dalla piu' vecchia. */
    val settlements: List<SettlementView> = emptyList(),
) {
    /** Quanto e' rientrato in tutto: la somma delle saldature, non un campo a parte. */
    val settled: Long get() = settlements.sumOf { it.amount }

    val remaining: Long get() = (expected - settled).coerceAtLeast(0)
    val isOpen: Boolean get() = status == ClaimStatus.OPEN || status == ClaimStatus.PARTIAL

    /** Quanto e' rientrato in piu' rispetto a quello che ci si aspettava. */
    val overpaid: Long get() = (settled - expected).coerceAtLeast(0)

    /** L'entrata che l'ha chiuso: l'ultima che ci ha messo dei soldi. */
    val settledByTxnId: String? get() = settlements.lastOrNull { it.txnId != null }?.txnId
}

/**
 * I crediti chiusi dalla stessa entrata.
 *
 * Chi restituisce quattro cene con un bonifico solo ha fatto una cosa sola, e
 * vederla come quattro righe slegate costringe ogni volta a ricomporla a mente.
 * [txnId] nullo raccoglie quelli che non hanno un'entrata dietro: i rinunciati,
 * e i rimborsi registrati senza movimento.
 */
data class SettlementGroup(
    val txnId: String?,
    val date: LocalDate?,
    val claims: List<ClaimView>,
) {
    /** Quanto e' rientrato con quell'entrata, per i soli crediti del gruppo. */
    val total: Long get() = claims.sumOf { credito ->
        credito.settlements.filter { it.txnId == txnId }.sumOf { it.amount }
    }
}

/**
 * Una spesa rimborsata da una certa entrata, con quanto le e' andato.
 *
 * Serve a rispondere alla domanda che ci si fa aprendo un'entrata di rimborso:
 * "questi 150 euro per cosa erano?". La risposta non si indovina dalle righe -
 * quelle portano un testo, non un collegamento - ma si legge dalle saldature,
 * che sanno esattamente quale credito hanno chiuso.
 */
data class Reimbursed(
    val claim: ClaimView,
    /** Quanto di quell'entrata e' andato su questo credito. */
    val amount: Long,
)

/** I crediti di una persona, gia' divisi fra aperti e chiusi. */
data class PersonClaims(
    val person: PersonNode,
    val open: List<ClaimView>,
    val closed: List<ClaimView>,
    /** I chiusi rimessi insieme per entrata, dal rimborso piu' recente. */
    val groups: List<SettlementGroup> = emptyList(),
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

/** Una quota da farsi rimborsare da una persona specifica per una spesa. */
data class DebitoreQuota(
    val personaId: String,
    val atteso: Long,
    val note: String? = null,
)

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
    private val now: () -> Long = ::oraDiSistema,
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
        val saldature = db.claimQueries.allSettlements(ledgerId).executeAsList()
            .map {
                SettlementView(
                    id = it.id,
                    claimId = it.claim_id,
                    txnId = it.txn_id,
                    amount = it.amount,
                    date = LocalDate.fromEpochDays(it.settled_date.toInt()),
                )
            }
            .groupBy { it.claimId }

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
                currency = r.currency,
                status = ClaimStatus.from(r.status),
                notes = r.claimNotes,
                settlements = saldature[r.claimId].orEmpty(),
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
            val chiusi = suoi.filterNot { it.isOpen }
            PersonClaims(
                person = persona,
                open = suoi.filter { it.isOpen },
                closed = chiusi,
                groups = raggruppaPerEntrata(chiusi),
            )
        }.sortedWith(
            compareByDescending<PersonClaims> { it.person.outstanding }
                .thenBy { it.person.name }
        )
    }

    fun claimOfLine(lineId: String): ClaimView? = claims().firstOrNull { it.lineId == lineId }

    /** Tutti i crediti associati a una riga (quando una spesa è rimborsata da più debitori). */
    fun claimsOfLine(lineId: String): List<ClaimView> = claims().filter { it.lineId == lineId }

    /**
     * Rimette insieme i crediti chiusi dalla stessa entrata.
     *
     * Chi ha reso quattro cene con un bonifico solo ha fatto una cosa sola. Un
     * credito finisce nel gruppo dell'ultima entrata che ci ha messo dei soldi:
     * e' quella che l'ha chiuso, ed e' quella che si va a cercare.
     */
    private fun raggruppaPerEntrata(chiusi: List<ClaimView>): List<SettlementGroup> =
        chiusi.groupBy { it.settledByTxnId }
            .map { (txnId, crediti) ->
                SettlementGroup(
                    txnId = txnId,
                    date = crediti.flatMap { it.settlements }
                        .filter { it.txnId == txnId }
                        .maxOfOrNull { it.date },
                    claims = crediti.sortedByDescending { it.date },
                )
            }
            // Dal rimborso piu' recente, e in fondo quelli senza un'entrata
            // dietro. Il criterio e' l'entrata e non la data: un rimborso
            // registrato senza movimento una data ce l'ha, ma resta un mucchio
            // di crediti chiusi a mano, non una cosa che si puo' andare ad
            // aprire, e mescolarlo ai rimborsi veri li nasconderebbe.
            .sortedWith(
                compareBy<SettlementGroup> { it.txnId == null }
                    .thenByDescending { it.date?.toEpochDays() ?: 0L }
            )

    /**
     * Le spese che questa entrata ha rimborsato, dalla piu' vecchia.
     *
     * Vuoto quando l'entrata non salda niente, che e' il caso della quasi
     * totalita' delle entrate: uno stipendio non rimborsa nessuno.
     */
    fun reimbursedBy(txnId: String): List<Reimbursed> {
        val quote = db.claimQueries.settlementsOfTxn(txnId).executeAsList()
            .groupBy { it.claim_id }
            .mapValues { (_, righe) -> righe.sumOf { it.amount } }
        if (quote.isEmpty()) return emptyList()

        return claims()
            .filter { it.id in quote }
            .sortedBy { it.date }
            .map { Reimbursed(it, quote.getValue(it.id)) }
    }

    /** Quanto ti devono in tutto. */
    fun totalOutstanding(): Long = claims().filter { it.isOpen }.sumOf { it.remaining }

    /**
     * Marca una riga come "da farsi rimborsare", o aggiorna quella marcatura per un singolo debitore.
     */
    fun setClaimOnLine(
        lineId: String,
        personId: String,
        expected: Long,
        date: LocalDate,
        currency: String = "EUR",
        notes: String? = null,
    ): ClaimResult {
        val errs = setClaimsOnLine(lineId, listOf(DebitoreQuota(personId, expected, notes)), date, currency)
        if (errs.isNotEmpty()) return ClaimResult.Invalid(errs)
        val claim = db.claimQueries.selectAllClaims(ledgerId).executeAsList()
            .firstOrNull { it.txn_line_id == lineId && it.person_id == personId && it.deleted_at == null }
        return ClaimResult.Saved(claim?.id ?: Ids.new())
    }

    /**
     * Salva o aggiorna tutti i crediti associati a una riga, per uno o più debitori contemporaneamente.
     */
    fun setClaimsOnLine(
        lineId: String,
        quote: List<DebitoreQuota>,
        date: LocalDate,
        currency: String = "EUR",
    ): List<String> {
        if (quote.isEmpty()) {
            removeClaimFromLine(lineId)
            return emptyList()
        }

        val errori = mutableListOf<String>()
        val personeEsistenti = db.personQueries.selectEveryPerson(ledgerId).executeAsList().associateBy { it.id }

        quote.forEach { q ->
            if (q.atteso <= 0) errori += "L'importo da farsi rimborsare deve essere positivo."
            if (q.personaId !in personeEsistenti) errori += "La persona non esiste più."
        }
        if (errori.isNotEmpty()) return errori.distinct()

        val istante = now()
        val esistenti = db.claimQueries.selectAllClaims(ledgerId).executeAsList()
            .filter { it.txn_line_id == lineId && it.deleted_at == null }

        db.transaction {
            val vecchiPerPersona = esistenti.groupBy { it.person_id }.mapValues { it.value.toMutableList() }
            val personeNuove = quote.map { it.personaId }.toSet()

            // Elimina i crediti di persone non più incluse
            esistenti.filter { it.person_id !in personeNuove }.forEach { vecchio ->
                db.claimQueries.settlementsOfClaim(vecchio.id).executeAsList().forEach {
                    db.claimQueries.softDeleteSettlement(istante, it.id)
                }
                db.claimQueries.softDeleteClaim(istante, vecchio.id)
            }

            // Aggiorna i crediti esistenti o creane di nuovi
            quote.forEach { q ->
                val lista = vecchiPerPersona[q.personaId]
                val vecchio = lista?.removeFirstOrNull()
                if (vecchio != null) {
                    db.claimQueries.updateClaim(q.personaId, q.atteso, q.note, istante, vecchio.id)
                    recomputeStatus(vecchio.id)
                } else {
                    val id = Ids.new()
                    db.claimQueries.insertClaim(
                        Claim(
                            id = id,
                            ledger_id = ledgerId,
                            txn_line_id = lineId,
                            person_id = q.personaId,
                            expected_amount = q.atteso,
                            currency = currency,
                            status = ClaimStatus.OPEN.code,
                            opened_date = date.toEpochDays().toLong(),
                            closed_date = null,
                            notes = q.note,
                            updated_at = istante,
                            deleted_at = null,
                            modified_by = null,
                        )
                    )
                }
            }
        }
        return emptyList()
    }

    /** Toglie la marcatura da una riga: la spesa torna una spesa normale. */
    fun removeClaimFromLine(lineId: String) {
        val esistenti = db.claimQueries.selectAllClaims(ledgerId).executeAsList()
            .filter { it.txn_line_id == lineId && it.deleted_at == null }
        val istante = now()
        db.transaction {
            esistenti.forEach { esistente ->
                db.claimQueries.settlementsOfClaim(esistente.id).executeAsList().forEach {
                    db.claimQueries.softDeleteSettlement(istante, it.id)
                }
                db.claimQueries.softDeleteClaim(istante, esistente.id)
            }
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
        if (db.claimQueries.selectClaimById(claimId).executeAsOneOrNull() == null) {
            return ClaimResult.Invalid(listOf("Il credito non esiste più."))
        }
        if (amount <= 0) {
            return ClaimResult.Invalid(listOf("L'importo rimborsato deve essere positivo."))
        }

        // Rientrare piu' del previsto va benissimo e capita di continuo: ne
        // aspetti 11,99 e te ne danno 12 perche' nessuno si mette a contare i
        // centesimi. Rifiutarlo vorrebbe dire costringere a truccare il numero
        // per far tornare l'app, che e' esattamente al contrario di come deve
        // funzionare.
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
     * Salda uno o piu' crediti con un rimborso solo, registrandolo come entrata.
     *
     * Dei soldi che rientrano sono soldi che entrano: senza il movimento il
     * saldo del conto resterebbe indietro di quanto ti hanno restituito, e la
     * lista delle entrate del mese direbbe una cosa falsa. Per questo l'entrata
     * si crea qui e non e' un secondo passaggio a carico di chi la usa.
     *
     * L'entrata nasce divisa in righe, una per spesa rimborsata, con dentro la
     * sua nota: aprendola si legge per cosa erano quei soldi, invece di trovare
     * un numero tondo di cui fra due mesi non si ricorda piu' niente.
     *
     * [total] si distribuisce dal credito piu' vecchio al piu' recente, ognuno
     * fino a quanto gli manca: se il rimborso non copre tutto, e' il debito che
     * aspetta da piu' tempo quello che si chiude per primo. Quello che avanza -
     * ne aspettavi 11,99 e te ne hanno dati 12, perche' nessuno si mette a
     * contare i centesimi - diventa una riga a parte dell'entrata: e' entrato
     * davvero, ma non e' il rimborso di niente, e confonderlo con un credito
     * saldato vorrebbe dire scrivere che si aspettava piu' di quanto si
     * aspettava.
     *
     * @param accountId il conto su cui sono arrivati. Nullo per i rimborsi che
     *   non passano da un movimento - contanti passati di mano - e in quel caso
     *   l'eccedenza finisce sull'ultimo credito, perche' non c'e' un'entrata su
     *   cui appoggiarla.
     * @return l'entrata creata, oppure la prima saldatura scritta se non c'era
     *   un conto su cui registrarla.
     */
    fun settleMany(
        claimIds: List<String>,
        total: Long,
        date: LocalDate,
        accountId: String? = null,
    ): ClaimResult {
        if (claimIds.isEmpty()) return ClaimResult.Invalid(listOf("Non hai scelto nessun credito."))
        if (total <= 0) return ClaimResult.Invalid(listOf("L'importo rimborsato deve essere positivo."))

        val scelti = claims()
            .filter { it.id in claimIds }
            .sortedBy { it.date }
        if (scelti.isEmpty()) return ClaimResult.Invalid(listOf("I crediti scelti non esistono più."))

        // Chi prende quanto, prima di scrivere qualsiasi cosa: l'entrata deve
        // nascere gia' con le sue righe, e le righe sono queste quote.
        var restante = total
        val quote = scelti.map { credito ->
            val quota = minOf(credito.remaining, restante)
            restante -= quota
            credito to quota
        }.filter { it.second > 0 }
        val eccedenza = restante

        if (quote.isEmpty() && accountId == null) {
            return ClaimResult.Invalid(listOf("Questi crediti sono già rientrati tutti."))
        }

        val entrata = if (accountId == null) null else {
            when (val esito = registraEntrata(accountId, date, quote, eccedenza)) {
                is ClaimResult.Invalid -> return esito
                is ClaimResult.Saved -> esito.id
            }
        }

        val problemi = mutableListOf<String>()
        var prima: String? = null
        quote.forEachIndexed { indice, (credito, quota) ->
            // Senza entrata l'eccedenza non ha una riga su cui stare: va
            // sull'ultimo credito, che e' meglio che vederla sparire.
            val importo =
                if (entrata == null && indice == quote.lastIndex) quota + eccedenza else quota
            when (val esito = settle(credito.id, importo, date, entrata)) {
                is ClaimResult.Invalid -> problemi += esito.problems
                is ClaimResult.Saved -> if (prima == null) prima = esito.id
            }
        }

        if (problemi.isNotEmpty()) return ClaimResult.Invalid(problemi)
        return ClaimResult.Saved(entrata ?: prima ?: scelti.first().id)
    }

    /**
     * L'entrata del rimborso: una riga per spesa rimborsata, piu' una per
     * l'eventuale eccedenza.
     */
    private fun registraEntrata(
        accountId: String,
        date: LocalDate,
        quote: List<Pair<ClaimView, Long>>,
        eccedenza: Long,
    ): ClaimResult {
        val conto = db.accountQueries.selectAccountById(accountId).executeAsOneOrNull()
            ?: return ClaimResult.Invalid(listOf("Il conto su cui sono arrivati non esiste più."))
        val categoria = categoriaRimborsi()
            ?: return ClaimResult.Invalid(
                listOf("Manca una categoria di entrata su cui mettere il rimborso.")
            )

        val persone = quote.map { it.first.personName }.distinct()
        val righe = quote.map { (credito, quota) ->
            LineDraft(
                accountId = accountId,
                categoryId = categoria,
                amount = quota,
                currency = conto.currency,
                note = descrizione(credito),
            )
        } + listOfNotNull(
            eccedenza.takeIf { it > 0 }?.let {
                LineDraft(
                    accountId = accountId,
                    categoryId = categoria,
                    amount = it,
                    currency = conto.currency,
                    note = "In più del dovuto",
                )
            }
        )

        val esito = TransactionService(db, ledgerId, now).save(
            TransactionDraft(
                kind = TxnKind.INCOME,
                date = date,
                note = if (persone.size == 1) "Rimborso da ${persone.single()}" else "Rimborso",
                // La persona si scrive solo quando ce n'e' una: un bonifico che
                // salda i crediti di due persone diverse non e' di nessuna
                // delle due, ed e' meglio lasciarlo vuoto che scegliere a caso.
                personId = quote.map { it.first.personId }.distinct().singleOrNull(),
                lines = righe,
            )
        )
        return when (esito) {
            is SaveResult.Saved -> ClaimResult.Saved(esito.id)
            is SaveResult.Invalid -> ClaimResult.Invalid(esito.problems)
        }
    }

    /** "Cena del 3 marzo": come si riconosce una spesa in mezzo alle altre. */
    private fun descrizione(credito: ClaimView): String {
        val cosa = credito.note?.takeIf { it.isNotBlank() } ?: "Spesa"
        return "$cosa del ${credito.date.perEsteso()}"
    }

    /**
     * Dove mettere i rimborsi. C'e' la categoria predefinita apposta, ma se
     * qualcuno l'ha archiviata o il registro e' nato prima, va bene la prima
     * entrata disponibile: rifiutare il rimborso per una categoria mancante
     * sarebbe sproporzionato.
     */
    private fun categoriaRimborsi(): String? {
        val preferita = DefaultCategories.refundId(ledgerId)
        db.categoryQueries.selectCategoryById(preferita).executeAsOneOrNull()
            ?.takeIf { it.deleted_at == null }
            ?.let { return it.id }

        return db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
            .firstOrNull { it.kind == CategoryKind.INCOME.code && it.archived == 0L }
            ?.id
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
     * Chiamata quando una transazione viene riscritta: se saldava dei crediti,
     * le saldature vanno rimesse d'accordo con quello che c'e' scritto adesso.
     *
     * Correggere a mano l'entrata di un rimborso - erano 40 e non 50 - e'
     * normale, e senza questo il credito continuerebbe a dirsi saldato per 50
     * mentre il movimento ne dice 40. Due numeri diversi per la stessa cosa
     * sono il modo piu' veloce di non fidarsi piu' di nessuno dei due.
     *
     * Le righe della transazione non si toccano: il nuovo importo e' quello che
     * ha scritto chi la stava modificando, e sono le saldature a inseguirlo. Se
     * avanza qualcosa oltre quello che i crediti possono assorbire, resta
     * nell'entrata senza saldare niente, esattamente come l'eccedenza di un
     * rimborso arrotondato per eccesso.
     */
    fun onTransactionChanged(txnId: String) {
        val vecchie = db.claimQueries.settlementsOfTxn(txnId).executeAsList()
        if (vecchie.isEmpty()) return

        val toccati = vecchie.map { it.claim_id }.distinct()
        val movimento = db.txnQueries.selectTxnById(txnId).executeAsOneOrNull() ?: return
        val nuovoTotale = db.txnQueries.selectLinesOfTxn(txnId).executeAsList()
            .sumOf { it.amount }
            .coerceAtLeast(0)

        // Da leggere prima di cancellare: serve sapere quanto e' rientrato di
        // ogni credito da entrate diverse da questa, che non va toccato.
        val scelti = claims()
            .filter { it.id in toccati }
            .sortedBy { it.date }

        val istante = now()
        val quando = movimento.txn_date
        db.transaction {
            vecchie.forEach { db.claimQueries.softDeleteSettlement(istante, it.id) }

            var restante = nuovoTotale
            scelti.forEach { credito ->
                val altrove = credito.settlements
                    .filter { it.txnId != txnId }
                    .sumOf { it.amount }
                val capienza = (credito.expected - altrove).coerceAtLeast(0)
                val quota = minOf(capienza, restante)
                if (quota > 0) {
                    db.claimQueries.insertSettlement(
                        Claim_settlement(
                            id = Ids.new(),
                            ledger_id = ledgerId,
                            claim_id = credito.id,
                            txn_id = txnId,
                            amount = quota,
                            settled_date = quando,
                            notes = null,
                            updated_at = istante,
                            deleted_at = null,
                            modified_by = null,
                        )
                    )
                    restante -= quota
                }
            }
        }
        toccati.forEach { recomputeStatus(it) }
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
