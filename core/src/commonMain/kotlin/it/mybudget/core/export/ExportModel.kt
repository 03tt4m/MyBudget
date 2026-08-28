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
 * Un movimento di un estratto conto, con quanto restava dopo.
 *
 * Il saldo progressivo non e' un campo del database e non potrebbe esserlo: e'
 * il saldo iniziale piu' tutto quello che e' successo fino a quella riga
 * compresa, e dipende dall'ordine in cui si guardano le righe. Si calcola
 * leggendo il periodo dal vecchio al nuovo, che e' l'unico verso in cui un
 * estratto conto ha senso.
 */
data class RigaEstratto(
    val data: LocalDate,
    /** Su quale conto: si mostra solo quando l'estratto ne comprende piu' di uno. */
    val conto: String,
    val descrizione: String,
    val categoria: String?,
    val importo: Long,
    val saldoDopo: Long,
)

/**
 * L'estratto conto di uno o piu' conti in un periodo.
 *
 * [saldoIniziale] e' quello della sera prima del periodo, non quello del primo
 * movimento: un estratto conto che comincia dal primo movimento del mese non
 * dice quanto c'era il primo del mese, e la differenza e' esattamente cio' che
 * si va a controllare.
 *
 * **Su piu' conti i giroconti interni compaiono da tutte e due i lati**, ed e'
 * giusto cosi': l'estratto racconta i movimenti, e un prelievo dal conto ai
 * contanti e' successo davvero due volte, una in uscita e una in entrata. Il
 * saldo progressivo non se ne accorge nemmeno, perche' i due importi si
 * elidono da soli.
 *
 * [esclusi] sono i conti lasciati fuori perche' in un'altra valuta. Sommare
 * euro e dollari darebbe un numero che non vuol dire niente, e senza i tassi
 * di cambio non c'e' modo di convertirli: si nominano, invece di sparire.
 */
data class EstrattoConto(
    /** Come si chiama quello che si sta guardando: un conto, un tipo, o tutti. */
    val titolo: String,
    val conti: List<AccountView>,
    val esclusi: List<AccountView>,
    val valuta: String,
    val periodo: DateRange,
    val saldoIniziale: Long,
    val righe: List<RigaEstratto>,
) {
    val entrate: Long get() = righe.filter { it.importo > 0 }.sumOf { it.importo }
    val uscite: Long get() = righe.filter { it.importo < 0 }.sumOf { -it.importo }
    val saldoFinale: Long get() = righe.lastOrNull()?.saldoDopo ?: saldoIniziale

    /** Con un conto solo la colonna del conto e' rumore: dice sempre la stessa cosa. */
    val piuDiUnConto: Boolean get() = conti.size > 1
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
) {
    val anticipato: Long get() = righe.filter { it.importo > 0 }.sumOf { it.importo }
    val rientrato: Long get() = righe.filter { it.importo < 0 }.sumOf { -it.importo }
    val dovutoDopo: Long get() = righe.lastOrNull()?.dovutoDopo ?: dovutoPrima

    /** Niente da dire: nessun movimento nel periodo e nessun debito che veniva da prima. */
    val vuoto: Boolean get() = righe.isEmpty() && dovutoPrima == 0L
}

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

        return righe.map { r ->
            val voce = progressivo.getOrElse(r.txnId) { 0 } + 1
            progressivo[r.txnId] = voce
            val categoria = r.categoryId?.let { categorie[it] }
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
    fun estrattoConto(
        accountIds: Set<String>,
        periodo: DateRange,
        titolo: String,
    ): EstrattoConto? {
        val tutti = conti.overview().all
        val scelti = if (accountIds.isEmpty()) tutti else tutti.filter { it.id in accountIds }
        if (scelti.isEmpty()) return null

        val valute = scelti.map { it.currency }.distinct()
        val valuta = valute.singleOrNull() ?: conti.baseCurrency()
        val dentro = scelti.filter { it.currency == valuta }
        val fuori = scelti.filterNot { it.currency == valuta }
        if (dentro.isEmpty()) return null

        val dentroIds = dentro.map { it.id }.toSet()

        // Il saldo di partenza: quello iniziale di ogni conto piu' tutto
        // quello che e' successo prima del periodo. Le due cose vanno sommate,
        // perche' `opening_balance` e' il saldo del giorno in cui il conto e'
        // nato, non quello di ieri.
        var saldo = dentro.sumOf { conto ->
            conto.openingBalance +
                db.accountQueries.sumLinesOfAccountBefore(conto.id, periodo.fromEpochDay)
                    .executeAsOne()
        }
        val saldoIniziale = saldo

        val righe = voci(periodo)
            .filter { it.contoId in dentroIds }
            .map { voce ->
                saldo += voce.importo
                RigaEstratto(
                    data = voce.data,
                    conto = voce.conto,
                    descrizione = descrizione(voce),
                    categoria = voce.categoriaCompleta,
                    importo = voce.importo,
                    saldoDopo = saldo,
                )
            }

        return EstrattoConto(
            titolo = titolo,
            conti = dentro,
            esclusi = fuori,
            valuta = valuta,
            periodo = periodo,
            saldoIniziale = saldoIniziale,
            righe = righe,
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

            EstrattoPersona(
                personaId = id,
                persona = suoi.first().personName,
                periodo = periodo,
                valuta = valuta,
                dovutoPrima = prima,
                righe = righe,
                ancoraAperti = suoi.filter { it.isOpen },
            )
        }.sortedBy { it.persona.lowercase() }
    }

    /**
     * Come si chiama un movimento in un estratto conto.
     *
     * La nota per prima, perche' e' quello che l'utente ha scritto e quindi
     * l'unica cosa che glielo fa riconoscere. Senza nota si ripiega sulla
     * categoria, e senza nemmeno quella sul tipo: una riga senza descrizione
     * e' una riga che costringe ad aprire l'app per capire cos'era.
     */
    private fun descrizione(voce: VoceEsportata): String {
        val pezzi = listOfNotNull(
            voce.nota?.takeIf { it.isNotBlank() },
            voce.notaRiga?.takeIf { it.isNotBlank() },
        )
        if (pezzi.isNotEmpty()) return pezzi.joinToString(" - ")
        return voce.categoriaCompleta
            ?: when (voce.tipo) {
                TxnKind.TRANSFER -> "Giroconto"
                TxnKind.ADJUSTMENT -> "Rettifica di cassa"
                TxnKind.INCOME -> "Entrata"
                TxnKind.EXPENSE -> "Spesa"
            }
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
