package it.mybudget.core.claim

import it.mybudget.core.Ids
import it.mybudget.core.oraDiSistema
import it.mybudget.core.db.Import_batch
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.model.TxnKind
import it.mybudget.core.perCercare
import it.mybudget.core.setup.DefaultCategories
import kotlinx.datetime.LocalDate

/**
 * Una spesa che potrebbe essere quella rimborsata, con perche' lo si pensa.
 *
 * [reason] non e' decorazione: e' quello che permette di dire "no, questa no"
 * senza dover riaprire il movimento. Un abbinamento proposto senza una ragione
 * leggibile si accetta a scatola chiusa, ed e' il modo in cui una migrazione
 * scrive trecento cose sbagliate in un colpo.
 */
data class ExpenseMatch(
    val lineId: String,
    val txnId: String,
    val date: LocalDate,
    val note: String?,
    val amount: Long,
    val score: Int,
    val reason: String,
)

/** Un'entrata di rimborso dello storico, con cosa si e' capito di lei. */
data class RefundCandidate(
    val txnId: String,
    val date: LocalDate,
    val amount: Long,
    val note: String?,
    /** Chi si pensa abbia rimborsato, dedotto dalla nota. Nullo se non si sa. */
    val suggestedPerson: String?,
    /** Le spese candidate, dalla piu' probabile. Vuota quando non si e' trovato niente. */
    val matches: List<ExpenseMatch>,
)

/** Cosa si e' deciso per un rimborso, dopo aver guardato l'anteprima. */
data class RefundDecision(
    val txnId: String,
    val personName: String,
    /** La riga di spesa da marcare come credito. */
    val lineId: String,
)

data class MigrationOutcome(
    val batchId: String,
    val claims: Int,
    val people: Int,
    val problems: List<String> = emptyList(),
)

/**
 * Trasforma i rimborsi dello storico in crediti verso persone.
 *
 * Nell'app precedente un anticipo fatto per qualcun altro era un'entrata nella
 * categoria "Rimborso*": 279 delle 596 entrate importate sono di quel tipo.
 * Come entrate sono corrette - quei soldi sono rientrati davvero - ma non
 * dicono per cosa, e chi rilegge un rimborso del 2023 non ha modo di risalire
 * alla spesa che copriva.
 *
 * Il pezzo difficile non e' scrivere le saldature ma **indovinare
 * l'abbinamento**: "Rimborso Sabrina" del 12 marzo a quale delle sue spese si
 * riferisce. Per questo qui non si scrive niente da soli: si propone, con il
 * motivo scritto accanto, e si scrive solo quello che e' stato confermato.
 * Quello che non trova una spesa resta l'entrata che e' sempre stato.
 */
class RefundMigration(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = ::oraDiSistema,
) {

    private val claims by lazy { ClaimService(db, ledgerId, now) }

    /**
     * I rimborsi ancora da convertire, dal piu' recente.
     *
     * Restano fuori quelli che gia' saldano qualcosa: sono stati convertiti in
     * un passaggio precedente, oppure sono nati con la nuova app, e in tutti e
     * due i casi rifarli creerebbe un secondo credito per gli stessi soldi.
     */
    fun candidates(): List<RefundCandidate> {
        val (rimborsi, spese) = registro()
        if (rimborsi.isEmpty()) return emptyList()

        val ricorrenti = paroleRicorrenti(rimborsi.map { it.note })

        return rimborsi.map { rimborso ->
            RefundCandidate(
                txnId = rimborso.txnId,
                date = rimborso.date,
                amount = rimborso.amount,
                note = rimborso.note,
                suggestedPerson = personaProposta(rimborso.note, ricorrenti),
                matches = abbina(rimborso, spese),
            )
        }.sortedByDescending { it.date }
    }

    /**
     * Scrive quello che e' stato confermato: le persone che mancano, il credito
     * sulla riga di spesa, e la saldatura che lo chiude con quell'entrata.
     *
     * L'elenco di cio' che si e' creato finisce in `report_json` del lotto, che
     * e' gia' un campo libero: cosi' l'operazione si annulla senza aggiungere
     * una colonna alle tabelle, che ormai richiederebbe una migrazione vera.
     */
    fun apply(decisions: List<RefundDecision>, fileName: String = "rimborsi storici"): MigrationOutcome {
        val istante = now()
        val batchId = Ids.new()
        val problemi = mutableListOf<String>()
        val creati = mutableListOf<String>()
        var personeCreate = 0

        val perNome = claims.people().associateBy { perCercare(it.name) }.toMutableMap()
        val (elenco, spese) = registro()
        val rimborsi = elenco.associateBy { it.txnId }
        val righeLibere = spese.associateBy { it.lineId }
        // Due rimborsi non possono marcare la stessa riga: il secondo
        // riscriverebbe il credito del primo, e uno dei due sparirebbe.
        val usate = mutableSetOf<String>()

        decisions.forEach { scelta ->
            val rimborso = rimborsi[scelta.txnId]
            if (rimborso == null) {
                problemi += "Il rimborso del ${scelta.txnId} non c'è più."
                return@forEach
            }
            val nome = scelta.personName.trim()
            if (nome.isEmpty()) {
                problemi += "Manca il nome di chi ha rimborsato ${rimborso.note ?: "un movimento"}."
                return@forEach
            }

            val persona = perNome[perCercare(nome)] ?: run {
                when (val esito = claims.createPerson(PersonDraft(name = nome))) {
                    is ClaimResult.Invalid -> {
                        problemi += esito.problems
                        return@forEach
                    }
                    is ClaimResult.Saved -> {
                        personeCreate++
                        claims.people().first { it.id == esito.id }.also {
                            perNome[perCercare(nome)] = it
                        }
                    }
                }
            }

            // Ci si aspettava indietro quello che e' rientrato, non l'intera
            // spesa: di una cena da sessanta possono essere tornati venti, ed
            // e' il rimborso stesso a dire quanti.
            val riga = righeLibere[scelta.lineId]
            if (riga == null || !usate.add(scelta.lineId)) {
                problemi += "La spesa scelta per “${rimborso.note ?: "un rimborso"}” non è " +
                    "disponibile: o non c'è più, o l'ha già presa un altro rimborso."
                return@forEach
            }
            val atteso = minOf(rimborso.amount, riga.amount)

            val credito = claims.setClaimOnLine(
                lineId = scelta.lineId,
                personId = persona.id,
                expected = atteso,
                date = rimborso.date,
            )
            if (credito is ClaimResult.Invalid) {
                problemi += credito.problems
                return@forEach
            }
            creati += (credito as ClaimResult.Saved).id

            val saldatura = claims.settle(credito.id, atteso, rimborso.date, txnId = rimborso.txnId)
            if (saldatura is ClaimResult.Invalid) problemi += saldatura.problems
            else creati += (saldatura as ClaimResult.Saved).id
        }

        db.importBatchQueries.insertBatch(
            Import_batch(
                id = batchId,
                ledger_id = ledgerId,
                source = SORGENTE,
                file_name = fileName,
                file_hash = null,
                imported_at = istante,
                row_count = decisions.size.toLong(),
                skipped_count = problemi.size.toLong(),
                mapping_json = null,
                report_json = creati.joinToString(","),
                reverted_at = null,
                updated_at = istante,
                deleted_at = null,
                modified_by = null,
            )
        )

        return MigrationOutcome(
            batchId = batchId,
            claims = creati.size / 2,
            people = personeCreate,
            problems = problemi,
        )
    }

    /**
     * L'ultima conversione ancora annullabile, se ce n'e' una.
     *
     * Serve al pulsante che la disfa: senza, chi si accorge di aver sbagliato
     * dovrebbe cercarsi l'identificativo del lotto da qualche parte.
     */
    fun lastBatch(): String? =
        db.importBatchQueries.selectBatches(ledgerId).executeAsList()
            .firstOrNull { it.source == SORGENTE && it.reverted_at == null }
            ?.id

    /**
     * Disfa una migrazione: i crediti e le saldature che aveva scritto se ne
     * vanno, e le entrate tornano quello che erano.
     *
     * Non tocca le persone create: potrebbero avere altri crediti nel
     * frattempo, e una persona in piu' nell'anagrafica si archivia in un
     * secondo, mentre un credito cancellato per sbaglio no.
     */
    fun revert(batchId: String): Int {
        val lotto = db.importBatchQueries.selectBatches(ledgerId).executeAsList()
            .firstOrNull { it.id == batchId && it.source == SORGENTE }
            ?: return 0
        if (lotto.reverted_at != null) return 0

        val ids = lotto.report_json.orEmpty().split(",").filter { it.isNotBlank() }
        val istante = now()
        db.transaction {
            ids.forEach {
                db.claimQueries.softDeleteSettlement(istante, it)
                db.claimQueries.softDeleteClaim(istante, it)
            }
            db.importBatchQueries.markBatchReverted(istante, istante, batchId)
        }
        return ids.size / 2
    }

    // ------------------------------------------------------------------ pezzi

    private data class Rimborso(
        val txnId: String,
        val date: LocalDate,
        val amount: Long,
        val note: String?,
    )

    /**
     * Le entrate che sono rimborsi e non saldano ancora niente.
     *
     * Si riconoscono dalla categoria, che l'import ha gia' ricondotto a
     * "Rimborsi": la nota non basterebbe, perche' e' il commento scritto a mano
     * e non dice sempre di cosa si tratta.
     */
    private data class Spesa(
        val lineId: String,
        val txnId: String,
        val date: LocalDate,
        val note: String?,
        val amount: Long,
        /**
         * Le parole della nota, gia' pronte. Ricavarle qui e non nel confronto
         * e' la differenza fra millecinquecento normalizzazioni e mezzo
         * milione: ogni rimborso guarda ogni spesa, e sono cinque anni di
         * roba da rivedere in una schermata sola.
         */
        val parole: Set<String>,
    )

    private data class Registro(val rimborsi: List<Rimborso>, val spese: List<Spesa>)

    /**
     * I rimborsi da convertire e le righe di spesa ancora libere.
     *
     * Si leggono insieme perche' vengono dalla stessa query: cinque anni di
     * righe con intorno il loro movimento. Chiederle movimento per movimento
     * sarebbero duemila interrogazioni per un'operazione sola.
     */
    private fun registro(): Registro {
        val categoria = DefaultCategories.refundId(ledgerId)
        val gia = db.claimQueries.allSettlements(ledgerId).executeAsList()
            .mapNotNull { it.txn_id }
            .toSet()
        val marcate = claims.claims().map { it.lineId }.toSet()
        val righe = db.txnQueries.allLines(ledgerId).executeAsList()

        // Un rimborso e' la transazione e non la riga: se e' diviso in piu'
        // voci, quello che e' rientrato e' la loro somma.
        val rimborsi = righe
            .filter { it.kind == TxnKind.INCOME.code && it.txnId !in gia }
            .groupBy { it.txnId }
            .filterValues { voci -> voci.any { it.categoryId == categoria } }
            .map { (txnId, voci) ->
                val prima = voci.first()
                Rimborso(
                    txnId = txnId,
                    date = LocalDate.fromEpochDays(prima.txnDate.toInt()),
                    amount = voci.sumOf { it.amount },
                    note = prima.note,
                )
            }

        val spese = righe
            .filter { it.kind == TxnKind.EXPENSE.code && it.lineId !in marcate }
            .map {
                Spesa(
                    lineId = it.lineId,
                    txnId = it.txnId,
                    date = LocalDate.fromEpochDays(it.txnDate.toInt()),
                    note = it.note,
                    amount = kotlin.math.abs(it.amount),
                    parole = parole(it.note),
                )
            }

        return Registro(rimborsi, spese)
    }

    /**
     * Le spese che possono essere quella rimborsata, dalla piu' probabile.
     *
     * Solo prima del rimborso e non troppo indietro: si viene rimborsati dopo
     * aver speso, e una spesa di due anni prima con lo stesso importo e' una
     * coincidenza, non un abbinamento.
     */
    private fun abbina(rimborso: Rimborso, spese: List<Spesa>): List<ExpenseMatch> {
        val paroleRimborso = parole(rimborso.note)

        return spese.asSequence()
            .filter { it.date <= rimborso.date }
            .mapNotNull { spesa ->
                val giorni = rimborso.date.toEpochDays() - spesa.date.toEpochDays()
                if (giorni > FINESTRA_GIORNI) return@mapNotNull null

                val comuni = spesa.parole.intersect(paroleRimborso)
                val stessoImporto = spesa.amount == rimborso.amount

                var punti = 0
                val motivi = mutableListOf<String>()
                if (stessoImporto) {
                    punti += 100
                    motivi += "stesso importo"
                }
                if (comuni.isNotEmpty()) {
                    // Due parole che dicono qualcosa - "cena" e "gruppo" - sono
                    // gia' un indizio serio; una sola no, ed e' il motivo per
                    // cui da sola non basta a superare la soglia.
                    punti += minOf(comuni.size, 3) * PESO_PAROLA
                    motivi += "in comune " + comuni.take(3).joinToString(", ")
                }
                punti += when {
                    giorni <= 7 -> 25
                    giorni <= 30 -> 15
                    giorni <= 90 -> 5
                    else -> 0
                }
                if (punti < SOGLIA) return@mapNotNull null

                motivi += when (giorni) {
                    0L -> "lo stesso giorno"
                    1L -> "il giorno prima"
                    else -> "$giorni giorni prima"
                }
                ExpenseMatch(
                    lineId = spesa.lineId,
                    txnId = spesa.txnId,
                    date = spesa.date,
                    note = spesa.note,
                    amount = spesa.amount,
                    score = punti,
                    reason = motivi.joinToString(" · "),
                )
            }
            .sortedWith(compareByDescending<ExpenseMatch> { it.score }.thenByDescending { it.date })
            .take(QUANTE_PROPOSTE)
            .toList()
    }

    /**
     * Chi ha rimborsato, dedotto dalla nota.
     *
     * Si sceglie la parola che ricorre di piu' fra tutti i rimborsi: chi
     * anticipa soldi lo fa per le stesse due o tre persone, e quei nomi
     * emergono da soli. Una parola che compare una volta invece non e' un
     * nome, e' un dettaglio di quella spesa.
     */
    private fun personaProposta(note: String?, ricorrenti: Map<String, Int>): String? =
        parole(note)
            .filter { (ricorrenti[it] ?: 0) >= RICORRENZE_MINIME }
            .maxByOrNull { ricorrenti.getValue(it) }
            ?.replaceFirstChar { it.uppercase() }

    private fun paroleRicorrenti(note: List<String?>): Map<String, Int> {
        val conteggio = mutableMapOf<String, Int>()
        note.forEach { n -> parole(n).forEach { conteggio[it] = (conteggio[it] ?: 0) + 1 } }
        return conteggio
    }

    /** Le parole che dicono qualcosa: via le corte e quelle che ci sono sempre. */
    private fun parole(testo: String?): Set<String> =
        perCercare(testo.orEmpty())
            .split(' ', '-', '/', ',', '.', '(', ')', ':', ';', '"')
            .map { it.trim() }
            .filter { it.length >= 3 && it !in VUOTE }
            .toSet()

    private companion object {
        const val SORGENTE = "refund_migration"
        const val FINESTRA_GIORNI = 180L
        const val SOGLIA = 60
        const val PESO_PAROLA = 20
        const val QUANTE_PROPOSTE = 5
        const val RICORRENZE_MINIME = 3

        /**
         * Parole che in un rimborso ci sono quasi sempre e non distinguono
         * niente: proporle come nome di persona darebbe trecento crediti
         * intestati a "Spese".
         */
        val VUOTE = setOf(
            "rimborso", "rimborsi", "rimborsato", "spesa", "spese", "acquisto",
            "acquisti", "per", "del", "della", "dei", "delle", "dal", "dalla",
            "con", "che", "una", "uno", "gli", "mensili", "mensile", "euro",
            "pagamento", "pagato", "soldi", "parte", "totale", "extra",
        )
    }
}
