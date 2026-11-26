package it.mybudget.core.importer

import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.home.DateRange
import it.mybudget.core.model.TxnKind
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.SuggestionService
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate

/**
 * Import di un estratto conto in CSV, come lo danno le banche: ognuna con le
 * sue colonne, il suo separatore e il suo modo di scrivere date e importi.
 *
 * Il percorso e' sempre lo stesso: si legge il testo ([leggiCsv]), si
 * propone quali colonne sono cosa ([indovinaMappatura]) e la persona
 * corregge, si trasformano le righe ([righeDa]), si guarda l'anteprima con i
 * doppioni gia' segnati ([ImportCsvService.anteprima]) e si importa solo
 * quello che si e' lasciato spuntato.
 */

/** Come una banca scrive le date. */
enum class FormatoData(val etichetta: String) {
    GIORNO_MESE_ANNO("31/12/2026"),
    ANNO_MESE_GIORNO("2026-12-31"),
    MESE_GIORNO_ANNO("12/31/2026");

    fun leggi(testo: String): LocalDate? {
        val parti = testo.trim().split('/', '-', '.', ' ').filter { it.isNotEmpty() }
        if (parti.size < 3) return null
        val numeri = parti.take(3).map { it.toIntOrNull() ?: return null }
        val (g, m, a) = when (this) {
            GIORNO_MESE_ANNO -> Triple(numeri[0], numeri[1], numeri[2])
            ANNO_MESE_GIORNO -> Triple(numeri[2], numeri[1], numeri[0])
            MESE_GIORNO_ANNO -> Triple(numeri[1], numeri[0], numeri[2])
        }
        val anno = if (a < 100) 2000 + a else a
        return runCatching { LocalDate(anno, m, g) }.getOrNull()
    }
}

/**
 * Quali colonne sono cosa. L'importo sta in una colonna sola, con il segno,
 * oppure in due (accrediti e addebiti), come fanno molte banche italiane.
 */
data class MappaturaCsv(
    val data: Int,
    val descrizione: Int?,
    val importo: Int? = null,
    val entrate: Int? = null,
    val uscite: Int? = null,
    val formato: FormatoData = FormatoData.GIORNO_MESE_ANNO,
    /** La prima riga sono i nomi delle colonne. */
    val intestazione: Boolean = true,
) {
    val completa: Boolean get() = importo != null || entrate != null || uscite != null
}

/** Una riga dell'estratto conto, gia' capita. [importo] e' negativo se e' uscito. */
data class RigaCsv(val numero: Int, val data: LocalDate, val importo: Long, val descrizione: String)

/** Le righe capite e quelle no, con il perche'. */
data class LetturaCsv(val righe: List<RigaCsv>, val scartate: List<Pair<Int, String>>)

/**
 * Le celle del file. Il separatore si sceglie guardando la prima riga: il
 * punto e virgola delle banche italiane, la virgola, o la tabulazione.
 * Le virgolette proteggono separatori e a capo dentro una cella.
 */
fun leggiCsv(testo: String): List<List<String>> {
    val pulito = testo.removePrefix("﻿")
    val prima = pulito.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
    val separatore = listOf(';', ',', '\t').maxBy { s -> prima.count { it == s } }
    val righe = mutableListOf<List<String>>()
    var riga = mutableListOf<String>()
    val cella = StringBuilder()
    var tra = false
    var i = 0
    while (i < pulito.length) {
        val c = pulito[i]
        when {
            tra && c == '"' && pulito.getOrNull(i + 1) == '"' -> { cella.append('"'); i++ }
            c == '"' -> tra = !tra
            !tra && c == separatore -> { riga.add(cella.toString().trim()); cella.clear() }
            !tra && (c == '\n' || c == '\r') -> {
                if (c == '\r' && pulito.getOrNull(i + 1) == '\n') i++
                riga.add(cella.toString().trim()); cella.clear()
                if (riga.any { it.isNotEmpty() }) righe.add(riga)
                riga = mutableListOf()
            }
            else -> cella.append(c)
        }
        i++
    }
    riga.add(cella.toString().trim())
    if (riga.any { it.isNotEmpty() }) righe.add(riga)
    return righe
}

/**
 * Un importo come lo scrivono le banche: "1.234,56", "-12.50", "€ 12,00",
 * "12,00-". In centesimi; nullo se non e' un numero. L'ultimo fra punto e
 * virgola e' quello dei decimali.
 */
fun leggiImportoCsv(testo: String): Long? {
    var t = testo.replace("€", "").replace("EUR", "", ignoreCase = true).replace(" ", "").replace(" ", "").trim()
    if (t.isEmpty()) return null
    var negativo = false
    if (t.endsWith("-")) { negativo = true; t = t.dropLast(1) }
    if (t.startsWith("-")) { negativo = true; t = t.drop(1) } else if (t.startsWith("+")) t = t.drop(1)
    if (t.startsWith("(") && t.endsWith(")")) { negativo = true; t = t.drop(1).dropLast(1) }
    val decimali = maxOf(t.lastIndexOf(','), t.lastIndexOf('.'))
    val (intera, frazione) = if (decimali >= 0 && t.length - decimali - 1 in 1..2) {
        t.substring(0, decimali) to t.substring(decimali + 1).padEnd(2, '0')
    } else t to "00"
    val cifre = intera.replace(".", "").replace(",", "").replace("'", "")
    if (cifre.isEmpty() && frazione == "00") return null
    val centesimi = (cifre.ifEmpty { "0" }.toLongOrNull() ?: return null) * 100 + (frazione.toLongOrNull() ?: return null)
    return if (negativo) -centesimi else centesimi
}

/** Una proposta di mappatura dai nomi delle colonne; la persona poi la corregge. */
fun indovinaMappatura(celle: List<List<String>>): MappaturaCsv {
    val nomi = celle.firstOrNull().orEmpty().map { it.lowercase() }
    // Le parole in ordine di preferenza: con "Data contabile; Data operazione;
    // Descrizione" la descrizione e' la terza colonna, non la seconda perche'
    // contiene "operazione".
    val prese = mutableSetOf<Int>()
    fun trova(vararg parole: String): Int? = parole.firstNotNullOfOrNull { p ->
        nomi.indices.firstOrNull { it !in prese && nomi[it].contains(p) }
    }?.also { prese += it }
    val data = trova("data contabile", "data operazione", "data", "date") ?: 0
    val entrate = trova("accredit", "entrat", "avere", "credit")
    val uscite = trova("addebit", "uscit", "dare", "debit")
    val importo = trova("importo", "amount", "ammontare").takeIf { entrate == null && uscite == null }
    val descrizione = trova("descrizione", "causale", "dettagl", "operazione", "description", "memo")
        ?.takeIf { it != data }
    val haIntestazione = celle.firstOrNull()?.let { r -> r.none { leggiImportoCsv(it) != null && it.any(Char::isDigit) && it.length < 15 } } ?: false
    val esempio = celle.getOrNull(if (haIntestazione) 1 else 0)?.getOrNull(data).orEmpty()
    val formato = when {
        Regex("""^\d{4}[-/.]""").containsMatchIn(esempio) -> FormatoData.ANNO_MESE_GIORNO
        else -> FormatoData.GIORNO_MESE_ANNO
    }
    return MappaturaCsv(
        data = data, descrizione = descrizione,
        importo = importo ?: if (entrate == null && uscite == null) nomi.indices.firstOrNull { it != data && it != descrizione } else null,
        entrate = entrate, uscite = uscite, formato = formato, intestazione = haIntestazione,
    )
}

/** Le righe del file lette con [m]; quelle che non si capiscono restano da parte, con il motivo. */
fun righeDa(celle: List<List<String>>, m: MappaturaCsv): LetturaCsv {
    val buone = mutableListOf<RigaCsv>()
    val scartate = mutableListOf<Pair<Int, String>>()
    celle.forEachIndexed { indice, r ->
        if (m.intestazione && indice == 0) return@forEachIndexed
        val numero = indice + 1
        val data = r.getOrNull(m.data)?.let(m.formato::leggi)
        if (data == null) { scartate += numero to "data non leggibile"; return@forEachIndexed }
        val importo = when {
            m.importo != null -> r.getOrNull(m.importo)?.let(::leggiImportoCsv)
            else -> {
                val dentro = m.entrate?.let { r.getOrNull(it) }?.let(::leggiImportoCsv)
                val fuori = m.uscite?.let { r.getOrNull(it) }?.let(::leggiImportoCsv)
                // Le banche scrivono gli addebiti a volte con il meno, a volte senza: in quella colonna sono comunque uscite.
                (dentro?.let { kotlin.math.abs(it) } ?: 0L) - (fuori?.let { kotlin.math.abs(it) } ?: 0L)
            }
        }
        if (importo == null || importo == 0L) { scartate += numero to "importo mancante o a zero"; return@forEachIndexed }
        buone += RigaCsv(numero, data, importo, m.descrizione?.let { r.getOrNull(it) }.orEmpty().replace(Regex("\\s+"), " "))
    }
    return LetturaCsv(buone, scartate)
}

/** Una riga dell'anteprima: la categoria proposta e se sembra gia' registrata. */
data class VoceImport(val riga: RigaCsv, val categoryId: String?, val doppione: Boolean)

data class EsitoImportCsv(val importati: Int, val problemi: List<String>)

class ImportCsvService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val transazioni: TransactionService,
    private val suggerimenti: SuggestionService,
) {
    /**
     * Le righe con la categoria proposta e i doppioni segnati.
     *
     * Doppione: sullo stesso conto c'e' gia' un movimento dello stesso giorno
     * (o di quello prima o dopo: le banche contano la data valuta) con lo
     * stesso importo. Ogni movimento gia' registrato "copre" una riga sola,
     * cosi' due caffe' uguali nello stesso giorno non si annullano a vicenda.
     */
    fun anteprima(righe: List<RigaCsv>, accountId: String): List<VoceImport> {
        if (righe.isEmpty()) return emptyList()
        val da = righe.minOf { it.data }.toEpochDays() - 1
        val a = righe.maxOf { it.data }.toEpochDays() + 1
        val esistenti = db.txnQueries.selectTxnsBetween(ledgerId, da.toLong(), a.toLong()).executeAsList()
            .flatMap { t -> db.txnQueries.selectLinesOfTxn(t.id).executeAsList().filter { it.account_id == accountId }.map { t.txn_date to it.amount } }
            .toMutableList()
        return righe.map { r ->
            val giorno = r.data.toEpochDays().toLong()
            val trovato = esistenti.indexOfFirst { (d, imp) -> imp == r.importo && d in (giorno - 1)..(giorno + 1) }
            if (trovato >= 0) esistenti.removeAt(trovato)
            VoceImport(r, categoriaPer(r), doppione = trovato >= 0)
        }
    }

    /**
     * La categoria di una nota gia' usata che compare nella descrizione della
     * banca ("PAGAMENTO POS ESSELUNGA" contiene "Esselunga"); la piu' usata
     * se sono piu' d'una. Nulla se non si riconosce niente.
     */
    private fun categoriaPer(r: RigaCsv): String? {
        val tipo = if (r.importo < 0) TxnKind.EXPENSE else TxnKind.INCOME
        val testo = r.descrizione.lowercase()
        return suggerimenti.notes("", tipo, limite = 400)
            .filter { it.note.length >= 4 && it.categoryId != null && testo.contains(it.note.lowercase()) }
            .maxByOrNull { it.uses }?.categoryId
    }

    /**
     * Registra le [voci] sul conto. Una voce senza categoria prende quella di
     * ripiego del suo verso; se manca anche quella resta fuori e lo si dice.
     */
    fun importa(
        voci: List<VoceImport>,
        accountId: String,
        valuta: String,
        ripiegoUscite: String?,
        ripiegoEntrate: String?,
    ): EsitoImportCsv {
        var fatti = 0
        val problemi = mutableListOf<String>()
        voci.forEach { v ->
            val r = v.riga
            val uscita = r.importo < 0
            val categoria = v.categoryId ?: if (uscita) ripiegoUscite else ripiegoEntrate
            if (categoria == null) { problemi += "Riga ${r.numero}: manca la categoria."; return@forEach }
            val bozza = TransactionDraft(
                kind = if (uscita) TxnKind.EXPENSE else TxnKind.INCOME,
                date = r.data,
                note = r.descrizione,
                lines = listOf(LineDraft(accountId = accountId, categoryId = categoria, amount = r.importo, currency = valuta)),
            )
            when (val esito = transazioni.save(bozza)) {
                is SaveResult.Saved -> fatti++
                is SaveResult.Invalid -> problemi += "Riga ${r.numero}: " + esito.problems.joinToString(" ")
            }
        }
        return EsitoImportCsv(fatti, problemi)
    }
}

/** L'intervallo coperto dalle righe, per dirlo nell'anteprima. */
fun intervalloDi(righe: List<RigaCsv>): DateRange? =
    if (righe.isEmpty()) null else DateRange(righe.minOf { it.data }, righe.maxOf { it.data })
