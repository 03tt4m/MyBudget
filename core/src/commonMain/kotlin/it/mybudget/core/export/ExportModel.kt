package it.mybudget.core.export

import it.mybudget.core.account.AccountService
import it.mybudget.core.account.AccountView
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.ClaimView
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.HomeSummary
import it.mybudget.core.model.TxnKind
import it.mybudget.core.model.ClaimStatus
import kotlinx.datetime.LocalDate

/**
 * Una riga del registro come esce da un export.
 *
 * E' una **riga** e non un movimento, al contrario di quello che mostra la
 * home: una spesa divisa fra due conti e' una cosa sola da guardare, ma due
 * cose da esportare - riunirle vorrebbe dire perdere proprio l'informazione
 * che lo split esiste per portare. [voci] e [voce] servono a rimettere insieme
 * i pezzi leggendo il foglio: "1 di 3" dice che le due righe sotto appartengono
 * a questa.
 */
data class VoceEsportata(
    val txnId: String,
    val lineId: String,
    val data: LocalDate,
    /** Minuti dalla mezzanotte, nullo quando l'ora non e' mai stata registrata. */
    val minuti: Int?,
    val tipo: TxnKind,
    val contoId: String,
    val conto: String,
    val categoriaId: String?,
    val categoria: String?,
    /** La categoria padre, quando questa e' una sottocategoria. */
    val famiglia: String?,
    /** Nella valuta del conto, col segno: negativo esce, positivo entra. */
    val importo: Long,
    val valuta: String,
    val importoBase: Long,
    val valutaBase: String,
    val tassoApplicato: Double?,
    val tassoRiferimento: Double?,
    val nota: String?,
    val notaRiga: String?,
    val persona: String?,
    val tag: List<String>,
    /** Di quante righe e' fatto il movimento, e quale di quelle e' questa. */
    val voci: Int,
    val voce: Int,
    /** Per i giroconti: conto di origine e conto di destinazione. */
    val contoPartenza: String? = null,
    val contoArrivo: String? = null,
) {
    val esce: Boolean get() = importo < 0

    /**
     * Come si chiama la categoria per esteso: "Alimentari / Supermercato".
     *
     * L'export vecchio aveva una colonna sola e le sottocategorie non
     * esistevano. Qui c'e' l'albero, e appiattirlo alla sola foglia
     * perderebbe l'unica cosa che dice a quale famiglia appartiene.
     */
    val categoriaCompleta: String?
        get() = when {
            categoria == null -> null
            famiglia == null || famiglia == categoria -> categoria
            else -> "$famiglia / $categoria"
        }
}

/**
 * Un giroconto rimesso insieme: due righe, un movimento.
 *
 * Nel foglio dei bonifici sta su una riga sola, come nell'export da cui questa
 * applicazione ha importato lo storico. Diviso in due righe sarebbe illeggibile
 * proprio nel caso per cui il foglio esiste - vedere dove sono andati i soldi.
 */
data class GirocontoEsportato(
    val txnId: String,
    val data: LocalDate,
    val da: String,
    val a: String,
    val importoUscita: Long,
    val valutaUscita: String,
    val importoEntrata: Long,
    val valutaEntrata: String,
    val nota: String?,
    val tag: List<String>,
)

/**
 * Come gestire i giroconti nell'estratto conto.
 */
enum class ModalitaGiroconti(val etichetta: String, val descrizione: String) {
    INCLUDI("Includi nei movimenti", "I giroconti compaiono nel flusso cronologico ordinario"),
    SEZIONE_SEPARATA("Sezione separata", "I giroconti vengono raggruppati in una tabella dedicata a parte"),
    ESCLUDI("Escludi giroconti", "I giroconti non vengono inclusi (mostra solo entrate e uscite effettive)"),
}

/**
 * Organizzazione delle transazioni nell'estratto conto.
 */
enum class RaggruppamentoConti(val etichetta: String, val descrizione: String) {
    CRONOLOGICO("Tutti insieme", "Un unico flusso cronologico di movimenti"),
    DIVISI_PER_CONTO("Divisi per conto", "Una sezione distinta per ogni conto con i propri saldi e movimenti"),
}

/**
 * Un movimento di un estratto conto, con quanto restava dopo.
 */
data class RigaEstratto(
    val data: LocalDate,
    /** Su quale conto: si mostra solo quando l'estratto ne comprende piu' di uno. */
    val conto: String,
    val contoId: String = "",
    val tipo: TxnKind = TxnKind.EXPENSE,
    val descrizione: String,
    val categoria: String?,
    val importo: Long,
    val saldoDopo: Long,
) {
    val eGiroconto: Boolean get() = tipo == TxnKind.TRANSFER
}

/**
 * Movimenti e saldi di un singolo conto (quando l'estratto è diviso per conti).
 */
data class EstrattoSingoloConto(
    val conto: AccountView,
    val saldoIniziale: Long,
    val righe: List<RigaEstratto>,
    val girocontiSeparati: List<RigaEstratto> = emptyList(),
) {
    val entrate: Long get() = righe.filter { it.importo > 0 }.sumOf { it.importo }
    val uscite: Long get() = righe.filter { it.importo < 0 }.sumOf { -it.importo }
    val saldoFinale: Long get() = righe.lastOrNull()?.saldoDopo ?: saldoIniziale
}

/**
 * Sezione dell'estratto conto dedicata a una specifica valuta (es. EUR, USD, CHF...).
 */
data class SezioneValutaEstratto(
    val valuta: String,
    val conti: List<AccountView>,
    val saldoIniziale: Long,
    val righe: List<RigaEstratto>,
    val girocontiSeparati: List<RigaEstratto> = emptyList(),
    val sottoSezioniConto: List<EstrattoSingoloConto> = emptyList(),
) {
    val entrate: Long get() = righe.filter { it.importo > 0 }.sumOf { it.importo }
    val uscite: Long get() = righe.filter { it.importo < 0 }.sumOf { -it.importo }
    val saldoFinale: Long get() = righe.lastOrNull()?.saldoDopo ?: saldoIniziale
    val piuDiUnConto: Boolean get() = conti.size > 1
}

/**
 * L'estratto conto di uno o piu' conti in un periodo, con supporto multi-valuta,
 * divisione per conti e gestione flessibile dei giroconti.
 */
data class EstrattoConto(
    /** Come si chiama quello che si sta guardando: un conto, un tipo, o tutti. */
    val titolo: String,
    val periodo: DateRange,
    val modalitaGiroconti: ModalitaGiroconti = ModalitaGiroconti.INCLUDI,
    val raggruppamento: RaggruppamentoConti = RaggruppamentoConti.CRONOLOGICO,
    val sezioniValuta: List<SezioneValutaEstratto>,
) {
    val valutaPrincipale: SezioneValutaEstratto get() = sezioniValuta.first()
    val valuta: String get() = valutaPrincipale.valuta
    val conti: List<AccountView> get() = valutaPrincipale.conti
    val saldoIniziale: Long get() = valutaPrincipale.saldoIniziale
    val saldoFinale: Long get() = valutaPrincipale.saldoFinale
    val entrate: Long get() = valutaPrincipale.entrate
    val uscite: Long get() = valutaPrincipale.uscite
    val righe: List<RigaEstratto> get() = valutaPrincipale.righe
    val girocontiSeparati: List<RigaEstratto> get() = valutaPrincipale.girocontiSeparati
    val piuDiUnConto: Boolean get() = conti.size > 1
    val altreValute: List<SezioneValutaEstratto> get() = sezioniValuta.drop(1)
    val esclusi: List<AccountView> get() = altreValute.flatMap { it.conti }

    /** Costruttore di compatibilità per codice preesistente. */
    constructor(
        titolo: String,
        conti: List<AccountView>,
        esclusi: List<AccountView>,
        valuta: String,
        periodo: DateRange,
        saldoIniziale: Long,
        righe: List<RigaEstratto>,
    ) : this(
        titolo = titolo,
        periodo = periodo,
        sezioniValuta = buildList {
            add(SezioneValutaEstratto(valuta, conti, saldoIniziale, righe))
            if (esclusi.isNotEmpty()) {
                val perVal = esclusi.groupBy { it.currency }
                perVal.forEach { (curr, contiCurr) ->
                    add(SezioneValutaEstratto(curr, contiCurr, 0L, emptyList()))
                }
            }
        },
    )
}

/**
 * Un fatto nella storia di un debito: o si e' anticipato, o e' rientrato.
 *
 * Le due cose stanno nella stessa lista e non in due elenchi separati perche'
 * la domanda a cui l'estratto risponde - "quanto mi deve, e da quando" - si
 * legge solo mettendole in fila: un anticipo di marzo e un rimborso di aprile
 * raccontano insieme qualcosa che due tabelle affiancate non dicono.
 */
data class RigaPersona(
    val data: LocalDate,
    val descrizione: String,
    val categoria: String?,
    /** Positivo: hai anticipato tu. Negativo: e' rientrato. */
    val importo: Long,
    /** Quanto ti doveva dopo questa riga. */
    val dovutoDopo: Long,
    /** Per una riga di anticipo: se quel credito e' poi stato chiuso del tutto. */
    val rimborsato: Boolean,
)

/**
 * L'estratto di un debitore: quello che hai anticipato per lui e quello che e'
 * rientrato, in fila.
 *
 * **Ci sono anche le spese gia' rimborsate**, e sono la maggior parte del
 * valore di questo documento: un estratto che mostrasse solo i crediti aperti
 * risponderebbe a "quanto mi deve adesso", che e' un numero gia' scritto nella
 * schermata Crediti. Quello che qui si va a cercare e' l'altra domanda - "cosa
 * e' successo fra me e lui questo mese" - e li' un rimborso arrivato conta
 * quanto uno che manca.
 *
 * [dovutoPrima] e' il debito alla sera prima del periodo: senza, un estratto di
 * aprile farebbe sembrare saldato tutto quello che era rimasto aperto a marzo.
 */
data class EstrattoPersona(
    val personaId: String,
    val persona: String,
    val periodo: DateRange,
    val valuta: String,
    val dovutoPrima: Long,
    val righe: List<RigaPersona>,
    /** I crediti ancora aperti alla fine del periodo, per il riepilogo in fondo. */
    val ancoraAperti: List<ClaimView>,
    /**
     * Crediti che nel periodo erano ancora aperti, ma che poi sono stati
     * rimborsati dopo la fine del periodo. Utile per mostrare cosa si e'
     * risolto nel frattempo.
     */
    val rimborsateSuccessivamente: List<ClaimView> = emptyList(),
    /** Le spese anticipate dentro il periodo, ognuna con quanto ne restava alla fine. */
    val delPeriodo: List<CreditoAllaData> = emptyList(),
    /** Rimborsi arrivati nel periodo per spese fatte prima. */
    val rimborsiDiPrima: List<RimborsoDiPrima> = emptyList(),
    /** Spese di prima del periodo ancora aperte alla sua fine. */
    val apertiDiPrima: List<CreditoAllaData> = emptyList(),
) {
    /** Quanto doveva alla fine del periodo, fra spese del periodo e di prima. */
    val totaleDovuto: Long get() = delPeriodo.sumOf { it.resta } + apertiDiPrima.sumOf { it.resta }

    val anticipato: Long get() = righe.filter { it.importo > 0 }.sumOf { it.importo }
    val rientrato: Long get() = righe.filter { it.importo < 0 }.sumOf { -it.importo }
    val dovutoDopo: Long get() = righe.lastOrNull()?.dovutoDopo ?: dovutoPrima

    /** Quanto è rientrato dopo la fine del periodo scelto. */
    val rientratoSuccessivamente: Long get() = rimborsateSuccessivamente
        .flatMap { it.settlements }
        .filter { it.date > periodo.to }
        .sumOf { it.amount }

    /** Quanto deve ancora oggi, aggiornato alla data attuale di generazione del file. */
    val deveAncoraOggi: Long get() = (dovutoDopo - rientratoSuccessivamente).coerceAtLeast(0L)

    /** Niente da dire: nessun movimento nel periodo e nessun debito che veniva da prima. */
    val vuoto: Boolean get() = righe.isEmpty() && dovutoPrima == 0L
}

/**
 * Un credito fotografato alla fine di un periodo: quanto era, quanto ne era
 * rientrato fino a quel giorno, quanto restava. I rimborsi arrivati dopo non
 * contano, cosi' l'estratto di marzo resta quello di marzo anche se lo si
 * stampa a giugno.
 */
data class CreditoAllaData(
    val credito: ClaimView,
    val descrizione: String,
    val anticipato: Long,
    val rientrato: Long,
    val resta: Long,
)

/** Un rimborso arrivato nel periodo per una spesa fatta in un periodo precedente. */
data class RimborsoDiPrima(
    val dataSpesa: LocalDate,
    val descrizione: String,
    val dataRimborso: LocalDate,
    val importo: Long,
)

/**
 * Una categoria messa a confronto con quanto pesava nel periodo prima.
 *
 * [prima] nullo vuol dire che in quel periodo quella categoria non c'era: e'
 * diverso da zero, e la frase giusta e' "non c'era" invece di "+100%".
 */
data class ConfrontoCategoria(
    val nome: String,
    val adesso: Long,
    val prima: Long?,
    val movimenti: Int,
) {
    val differenza: Long? get() = prima?.let { adesso - it }

    val variazione: Int?
        get() = prima?.takeIf { it != 0L }?.let {
            it.let { p -> ((adesso - p) * 100.0 / p) }
        }?.let { kotlin.math.round(it).toInt() }
}

/**
 * Tutto quello che serve al report analitico, raccolto in una volta.
 *
 * Sta insieme in un oggetto solo e non in cinque chiamate dentro chi disegna il
 * PDF perche' le domande vanno fatte tutte allo stesso momento: con dodici
 * interrogazioni sparse dentro l'impaginazione, un movimento inserito mentre si
 * esporta finirebbe in una pagina e non nell'altra.
 */
data class ReportAnalitico(
    val periodo: DateRange,
    val nomePeriodo: String,
    val riepilogo: HomeSummary,
    /** Lo stesso periodo, ma prima. Nullo quando un prima non esiste. */
    val riepilogoPrima: HomeSummary?,
    val nomePeriodoPrima: String?,
    val uscitePerCategoria: List<ConfrontoCategoria>,
    val entratePerCategoria: List<ConfrontoCategoria>,
    val conti: List<AccountView>,
    val liquidita: Long,
    val patrimonio: Long,
    val valutaBase: String,
    val creditiAperti: List<ClaimView>,
)

/**
 * Da dove l'export prende i dati.
 *
 * Non scrive niente su nessun file: qui si risponde alle domande, e chi
 * impagina un foglio o un PDF le riceve gia' pronte. E' quello che permette di
 * tenere sotto test la parte che puo' sbagliare davvero - un saldo progressivo
 * che non torna, un giroconto contato due volte - senza dover aprire un
 * documento per guardarci dentro.
 */
class ExportRepository(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) {

    private val conti by lazy { AccountService(db, ledgerId) }
    private val crediti by lazy { ClaimService(db, ledgerId) }
    private val home by lazy { HomeRepository(db, ledgerId) }

    fun valutaBase(): String = conti.baseCurrency()

    /**
     * Tutti i crediti, non solo quelli aperti.
     *
     * Un export completo e' una copia dell'archivio, e uno gia' rientrato e'
     * successo: toglierlo vorrebbe dire un foglio da cui non si puo' ricostruire
     * chi ha restituito cosa. I crediti aperti da soli stanno nel report, dove
     * la domanda e' un'altra - chi mi deve dei soldi adesso.
     */
    fun tuttiICrediti(): List<ClaimView> = crediti.claims()

    /**
     * Le righe del periodo, dalla piu' vecchia.
     *
     * I giroconti ci sono: chi esporta vuole una copia del registro, non una
     * vista contabile, e un bonifico mancante e' un conto che nel foglio non
     * torna piu'.
     */
    fun voci(periodo: DateRange): List<VoceEsportata> {
        val contiPerId = db.accountQueries.selectAllAccounts(ledgerId).executeAsList()
            .associateBy { it.id }
        val categorie = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
            .associateBy { it.id }
        // Anche gli archiviati: un movimento di tre anni fa punta a una persona
        // che nel frattempo puo' essere stata messa via, e l'export deve dire
        // di chi si trattava invece di lasciare la colonna vuota.
        val persone = db.personQueries.selectEveryPerson(ledgerId).executeAsList()
            .associate { it.id to it.name }
        val tagPerMovimento = db.txnQueries
            .tagsOfTxnsBetween(ledgerId, periodo.fromEpochDay, periodo.toEpochDay)
            .executeAsList()
            .groupBy({ it.txnId }, { it.name })

        val righe = db.txnQueries
            .exportLinesBetween(ledgerId, periodo.fromEpochDay, periodo.toEpochDay)
            .executeAsList()

        // Quante righe ha ogni movimento si sa solo dopo averle lette tutte, e
        // serve gia' sulla prima: "1 di 3" non si puo' scrivere finche' non si
        // sa che sono tre.
        val quante = righe.groupingBy { it.txnId }.eachCount()
        val progressivo = mutableMapOf<String, Int>()

        val girocontiInfo = righe.filter { TxnKind.from(it.kind) == TxnKind.TRANSFER }
            .groupBy { it.txnId }
            .mapValues { (_, txnRighe) ->
                val partenza = txnRighe.firstOrNull { it.amount < 0 }?.accountId?.let { contiPerId[it]?.name }
                val arrivo = txnRighe.firstOrNull { it.amount > 0 }?.accountId?.let { contiPerId[it]?.name }
                partenza to arrivo
            }

        return righe.map { r ->
            val voce = progressivo.getOrElse(r.txnId) { 0 } + 1
            progressivo[r.txnId] = voce
            val categoria = r.categoryId?.let { categorie[it] }
            val infoGiro = if (TxnKind.from(r.kind) == TxnKind.TRANSFER) girocontiInfo[r.txnId] else null
            VoceEsportata(
                txnId = r.txnId,
                lineId = r.lineId,
                data = LocalDate.fromEpochDays(r.txnDate.toInt()),
                minuti = r.txnTime?.toInt(),
                tipo = TxnKind.from(r.kind),
                contoId = r.accountId,
                conto = contiPerId[r.accountId]?.name.orEmpty(),
                categoriaId = r.categoryId,
                categoria = categoria?.name,
                famiglia = categoria?.parent_id?.let { categorie[it]?.name },
                importo = r.amount,
                valuta = r.currency,
                importoBase = r.amountBase,
                valutaBase = r.baseCurrency,
                tassoApplicato = r.appliedRate,
                tassoRiferimento = r.referenceRate,
                nota = r.note,
                notaRiga = r.lineNote,
                persona = r.personId?.let { persone[it] },
                tag = tagPerMovimento[r.txnId].orEmpty(),
                voci = quante[r.txnId] ?: 1,
                voce = voce,
                contoPartenza = infoGiro?.first,
                contoArrivo = infoGiro?.second,
            )
        }
    }

    /** I giroconti del periodo, ognuno rimesso su una riga sola. */
    fun giroconti(voci: List<VoceEsportata>): List<GirocontoEsportato> =
        voci.filter { it.tipo == TxnKind.TRANSFER }
            .groupBy { it.txnId }
            .values
            .mapNotNull { righe ->
                // Un giroconto malformato - una gamba sola - si salta invece
                // di inventarsi il conto che manca.
                val uscita = righe.firstOrNull { it.importo < 0 } ?: return@mapNotNull null
                val entrata = righe.firstOrNull { it.importo > 0 } ?: return@mapNotNull null
                GirocontoEsportato(
                    txnId = uscita.txnId,
                    data = uscita.data,
                    da = uscita.conto,
                    a = entrata.conto,
                    importoUscita = -uscita.importo,
                    valutaUscita = uscita.valuta,
                    importoEntrata = entrata.importo,
                    valutaEntrata = entrata.valuta,
                    nota = uscita.nota,
                    tag = uscita.tag,
                )
            }
            .sortedBy { it.data }

    /**
     * L'estratto conto di uno o piu' conti.
     *
     * I giroconti ci sono da tutte e due i lati, perche' su un conto un
     * bonifico in uscita e' denaro che se ne va: e' la differenza fra un
     * estratto conto e il riepilogo della home, dove i giroconti non contano
     * proprio perche' li' si guarda il patrimonio nel suo insieme.
     *
     * **La valuta.** Con conti che la condividono si usa la loro, esatta.
     * Mescolandole non c'e' modo di sommarle - i tassi di cambio sono un
     * modulo che non c'e' ancora - quindi si tiene quella base e gli altri
     * conti si dicono invece di sparire: un estratto che escludesse in
     * silenzio il conto in dollari mostrerebbe un saldo finale che non
     * corrisponde a niente.
     *
     * @param accountIds vuoto vuol dire tutti i conti del registro.
     */
    /**
     * L'estratto conto di uno o piu' conti.
     *
     * Include tutte le valute dei conti scelti, ciascuna nella propria sezione dedicata.
     * Supporta la gestione dei giroconti (inclusi, sezione separata o esclusi)
     * e l'organizzazione cronologica o suddivisa per conto.
     */
    fun estrattoConto(
        accountIds: Set<String>,
        periodo: DateRange,
        titolo: String,
        modalitaGiroconti: ModalitaGiroconti = ModalitaGiroconti.INCLUDI,
        raggruppamento: RaggruppamentoConti = RaggruppamentoConti.CRONOLOGICO,
    ): EstrattoConto? {
        val tutti = conti.overview().all
        val scelti = if (accountIds.isEmpty()) tutti else tutti.filter { it.id in accountIds }
        if (scelti.isEmpty()) return null

        val valutaBase = conti.baseCurrency()
        // Ordiniamo le valute: prima la valuta base, poi le altre alfabeticamente
        val contiPerValuta = scelti.groupBy { it.currency }
            .entries
            .sortedWith(compareBy({ if (it.key == valutaBase) 0 else 1 }, { it.key }))

        val tutteLeVoci = voci(periodo)

        val sezioni = contiPerValuta.map { (valuta, contiDellaValuta) ->
            costruisciSezioneValuta(
                valuta = valuta,
                contiDellaValuta = contiDellaValuta,
                tutteLeVoci = tutteLeVoci,
                periodo = periodo,
                modalitaGiroconti = modalitaGiroconti,
                raggruppamento = raggruppamento,
            )
        }

        return EstrattoConto(
            titolo = titolo,
            periodo = periodo,
            modalitaGiroconti = modalitaGiroconti,
            raggruppamento = raggruppamento,
            sezioniValuta = sezioni,
        )
    }

    private fun costruisciSezioneValuta(
        valuta: String,
        contiDellaValuta: List<AccountView>,
        tutteLeVoci: List<VoceEsportata>,
        periodo: DateRange,
        modalitaGiroconti: ModalitaGiroconti,
        raggruppamento: RaggruppamentoConti,
    ): SezioneValutaEstratto {
        val ids = contiDellaValuta.map { it.id }.toSet()
        val vociValuta = tutteLeVoci.filter { it.contoId in ids }

        fun saldoInizialeDi(conto: AccountView): Long =
            conto.openingBalance + db.accountQueries.sumLinesOfAccountBefore(conto.id, periodo.fromEpochDay).executeAsOne()

        val saldoInizialeTotale = contiDellaValuta.sumOf { saldoInizialeDi(it) }

        val (vociPrincipali, vociGiroconti) = when (modalitaGiroconti) {
            ModalitaGiroconti.INCLUDI -> vociValuta to emptyList()
            ModalitaGiroconti.ESCLUDI -> vociValuta.filter { it.tipo != TxnKind.TRANSFER } to emptyList()
            ModalitaGiroconti.SEZIONE_SEPARATA ->
                vociValuta.filter { it.tipo != TxnKind.TRANSFER } to vociValuta.filter { it.tipo == TxnKind.TRANSFER }
        }

        var saldoProgressivo = saldoInizialeTotale
        val righeCronologiche = vociPrincipali.map { voce ->
            saldoProgressivo += voce.importo
            RigaEstratto(
                data = voce.data,
                conto = voce.conto,
                contoId = voce.contoId,
                tipo = voce.tipo,
                descrizione = descrizione(voce),
                categoria = voce.categoriaCompleta,
                importo = voce.importo,
                saldoDopo = saldoProgressivo,
            )
        }

        val righeGiroconti = vociGiroconti.map { voce ->
            RigaEstratto(
                data = voce.data,
                conto = voce.conto,
                contoId = voce.contoId,
                tipo = voce.tipo,
                descrizione = descrizione(voce),
                categoria = voce.categoriaCompleta,
                importo = voce.importo,
                saldoDopo = 0L,
            )
        }

        val sottoSezioni = if (raggruppamento == RaggruppamentoConti.DIVISI_PER_CONTO) {
            contiDellaValuta.map { conto ->
                val sIniziale = saldoInizialeDi(conto)
                var sProgConto = sIniziale
                val righeConto = vociPrincipali.filter { it.contoId == conto.id }.map { voce ->
                    sProgConto += voce.importo
                    RigaEstratto(
                        data = voce.data,
                        conto = voce.conto,
                        contoId = voce.contoId,
                        tipo = voce.tipo,
                        descrizione = descrizione(voce),
                        categoria = voce.categoriaCompleta,
                        importo = voce.importo,
                        saldoDopo = sProgConto,
                    )
                }
                val girocontiConto = vociGiroconti.filter { it.contoId == conto.id }.map { voce ->
                    RigaEstratto(
                        data = voce.data,
                        conto = voce.conto,
                        contoId = voce.contoId,
                        tipo = voce.tipo,
                        descrizione = descrizione(voce),
                        categoria = voce.categoriaCompleta,
                        importo = voce.importo,
                        saldoDopo = 0L,
                    )
                }
                EstrattoSingoloConto(
                    conto = conto,
                    saldoIniziale = sIniziale,
                    righe = righeConto,
                    girocontiSeparati = girocontiConto,
                )
            }
        } else emptyList()

        return SezioneValutaEstratto(
            valuta = valuta,
            conti = contiDellaValuta,
            saldoIniziale = saldoInizialeTotale,
            righe = righeCronologiche,
            girocontiSeparati = righeGiroconti,
            sottoSezioniConto = sottoSezioni,
        )
    }

    /** Chi puo' comparire in un estratto per debitore: chiunque abbia mai un credito. */
    fun debitori(): List<Pair<String, String>> =
        crediti.claims().map { it.personId to it.personName }.distinct()
            .sortedBy { it.second.lowercase() }

    /**
     * L'estratto di un debitore.
     *
     * Si costruisce da due tipi di fatto messi in fila: un credito che nasce -
     * hai anticipato tu - e una saldatura - e' rientrato. Nessuno dei due e'
     * una riga di movimento, ed e' il motivo per cui questo estratto non si
     * ricava da [voci]: la spesa che genera un credito puo' valere piu' del
     * credito stesso - una cena da ottanta di cui trenta sono suoi - e nel
     * documento deve comparire trenta, non ottanta.
     *
     * @param personId nullo per costruirli tutti, uno per persona.
     */
    fun estrattiPersone(periodo: DateRange, personId: String? = null): List<EstrattoPersona> {
        val valuta = conti.baseCurrency()
        val perPersona = crediti.claims()
            .filter { personId == null || it.personId == personId }
            .groupBy { it.personId }

        return perPersona.map { (id, suoi) ->
            val fatti = mutableListOf<Triple<LocalDate, Long, RigaPersona>>()

            suoi.forEach { credito ->
                fatti += Triple(
                    credito.date, +credito.expected,
                    RigaPersona(
                        data = credito.date,
                        descrizione = credito.note?.takeIf { it.isNotBlank() }
                            ?: "Anticipo per ${credito.personName}",
                        categoria = null,
                        importo = credito.expected,
                        dovutoDopo = 0,
                        rimborsato = !credito.isOpen,
                    ),
                )
                credito.settlements.forEach { saldatura ->
                    fatti += Triple(
                        saldatura.date, -saldatura.amount,
                        RigaPersona(
                            data = saldatura.date,
                            descrizione = "Rimborso" +
                                (credito.note?.takeIf { it.isNotBlank() }?.let { " - $it" } ?: ""),
                            categoria = null,
                            importo = -saldatura.amount,
                            dovutoDopo = 0,
                            rimborsato = true,
                        ),
                    )
                }
            }

            // Prima di tutto quello che e' successo prima del periodo: e' il
            // debito che ci si porta dietro, e senza quello un estratto di
            // aprile farebbe sembrare saldato tutto quello che era aperto a
            // marzo.
            val prima = fatti.filter { it.first < periodo.from }.sumOf { it.second }
            var dovuto = prima

            val righe = fatti
                .filter { it.first >= periodo.from && it.first <= periodo.to }
                // A parita' di giorno prima l'anticipo e poi il rimborso: al
                // contrario, il progressivo scenderebbe sotto zero per una riga
                // e risalirebbe, e sembrerebbe un errore.
                .sortedWith(compareBy({ it.first }, { -it.second }))
                .map { (_, importo, riga) ->
                    dovuto += importo
                    riga.copy(dovutoDopo = dovuto)
                }

            // Crediti aperti o anticipati fino alla fine del periodo che hanno avuto
            // saldature successive: l'utente vuole sapere cosa è rientrato in seguito.
            val rimborsateSuccessivamente = suoi.filter { credito ->
                credito.date <= periodo.to && credito.settlements.any { it.date > periodo.to }
            }

            fun descrizione(c: ClaimView) = c.note?.takeIf { it.isNotBlank() } ?: "Anticipo per ${c.personName}"
            fun allaFine(c: ClaimView): CreditoAllaData {
                val rientrato = c.settlements.filter { it.date <= periodo.to }.sumOf { it.amount }
                // Un credito condonato non e' piu' dovuto: non sappiamo quando
                // e' stato condonato, quindi non lo si conta da nessuna parte.
                val resta = if (c.status == ClaimStatus.WAIVED) 0L
                else (c.expected - rientrato).coerceAtLeast(0L)
                return CreditoAllaData(c, descrizione(c), c.expected, rientrato, resta)
            }
            val delPeriodo = suoi
                .filter { it.date >= periodo.from && it.date <= periodo.to }
                .sortedBy { it.date }
                .map(::allaFine)
            val diPrima = suoi.filter { it.date < periodo.from }.sortedBy { it.date }
            val rimborsiDiPrima = diPrima.flatMap { c ->
                c.settlements
                    .filter { it.date >= periodo.from && it.date <= periodo.to }
                    .map { RimborsoDiPrima(c.date, descrizione(c), it.date, it.amount) }
            }.sortedBy { it.dataRimborso }
            val apertiDiPrima = diPrima.map(::allaFine).filter { it.resta > 0 }

            EstrattoPersona(
                delPeriodo = delPeriodo,
                rimborsiDiPrima = rimborsiDiPrima,
                apertiDiPrima = apertiDiPrima,
                personaId = id,
                persona = suoi.first().personName,
                periodo = periodo,
                valuta = valuta,
                dovutoPrima = prima,
                righe = righe,
                ancoraAperti = suoi.filter { it.isOpen },
                rimborsateSuccessivamente = rimborsateSuccessivamente,
            )
        }.sortedBy { it.persona.lowercase() }
    }

    /**
     * Come si chiama un movimento in un estratto conto.
     *
     * Per i giroconti indica sempre sia il conto di partenza che quello di arrivo.
     * La nota per prima, perche' e' quello che l'utente ha scritto e quindi
     * l'unica cosa che glielo fa riconoscere. Senza nota si ripiega sulla
     * categoria, e senza nemmeno quella sul tipo.
     */
    private fun descrizione(voce: VoceEsportata): String {
        val descBase = when (voce.tipo) {
            TxnKind.TRANSFER -> {
                if (!voce.contoPartenza.isNullOrBlank() && !voce.contoArrivo.isNullOrBlank()) {
                    "Giroconto: da ${voce.contoPartenza} a ${voce.contoArrivo}"
                } else "Giroconto"
            }
            TxnKind.ADJUSTMENT -> "Rettifica di cassa"
            TxnKind.INCOME -> "Entrata"
            TxnKind.EXPENSE -> "Spesa"
        }
        val note = listOfNotNull(
            voce.nota?.takeIf { it.isNotBlank() },
            voce.notaRiga?.takeIf { it.isNotBlank() },
        ).distinct()

        if (voce.tipo == TxnKind.TRANSFER) {
            return if (note.isNotEmpty()) "$descBase - ${note.joinToString(" - ")}" else descBase
        }
        if (note.isNotEmpty()) return note.joinToString(" - ")
        return voce.categoriaCompleta ?: descBase
    }

    /** Tutto quello che entra nel report analitico, chiesto in una volta sola. */
    fun report(
        periodo: DateRange,
        nomePeriodo: String,
        periodoPrima: DateRange? = null,
        nomePeriodoPrima: String? = null,
    ): ReportAnalitico {
        val adesso = home.summary(periodo)
        val prima = periodoPrima?.let { home.summary(it) }
        val panoramica = conti.overview()

        return ReportAnalitico(
            periodo = periodo,
            nomePeriodo = nomePeriodo,
            riepilogo = adesso,
            riepilogoPrima = prima,
            nomePeriodoPrima = nomePeriodoPrima,
            uscitePerCategoria = confronta(adesso.expenseByCategory, prima?.expenseByCategory),
            entratePerCategoria = confronta(adesso.incomeByCategory, prima?.incomeByCategory),
            conti = panoramica.all.filterNot { it.closed },
            liquidita = panoramica.liquidity,
            patrimonio = panoramica.netWorth,
            valutaBase = panoramica.baseCurrency,
            creditiAperti = crediti.claims().filter { it.isOpen },
        )
    }

    private fun confronta(
        adesso: List<CategorySlice>,
        prima: List<CategorySlice>?,
    ): List<ConfrontoCategoria> {
        val precedenti = prima?.associateBy { it.categoryId }
        return adesso.map { fetta ->
            ConfrontoCategoria(
                nome = fetta.name,
                adesso = fetta.amount,
                // Senza un periodo precedente non c'e' confronto da fare, ed e'
                // diverso da un confronto con zero: la colonna resta vuota
                // invece di dire "-100%" su ogni riga.
                prima = precedenti?.get(fetta.categoryId)?.amount ?: precedenti?.let { 0L },
                movimenti = fetta.movements,
            )
        }
    }
}
