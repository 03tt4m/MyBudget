package it.mybudget.core.importer

import java.io.File

/** Una riga letta dal foglio, gia' interpretata ma non ancora scritta a database. */
sealed interface ParsedRow {
    val sourceSheet: String
    val sourceLine: Int
    val date: String
    val note: String

    data class Movement(
        override val sourceSheet: String,
        override val sourceLine: Int,
        override val date: String,
        override val note: String,
        val income: Boolean,
        val category: String,
        val account: String,
        /** Importo nella valuta base, sempre positivo come nel file di origine. */
        val amountBase: Long,
        val baseCurrency: String,
        /** Importo nella valuta del conto: coincide con quello base per i conti in euro. */
        val amountAccount: Long,
        val accountCurrency: String,
    ) : ParsedRow

    data class Transfer(
        override val sourceSheet: String,
        override val sourceLine: Int,
        override val date: String,
        override val note: String,
        val fromAccount: String,
        val toAccount: String,
        val amountOut: Long,
        val currencyOut: String,
        val amountIn: Long,
        val currencyIn: String,
    ) : ParsedRow
}

/** Una riga che non e' stato possibile interpretare, con il motivo. */
data class SkippedRow(val sheet: String, val line: Int, val reason: String, val raw: String)

data class ParsedWorkbook(
    val rows: List<ParsedRow>,
    val skipped: List<SkippedRow>,
    val sheetsFound: List<String>,
) {
    val movements: List<ParsedRow.Movement> get() = rows.filterIsInstance<ParsedRow.Movement>()
    val transfers: List<ParsedRow.Transfer> get() = rows.filterIsInstance<ParsedRow.Transfer>()
}

/**
 * Legge l'export a tre fogli dell'applicazione precedente.
 *
 * Il formato e' riconosciuto dalle intestazioni, non dalla posizione dei
 * fogli: se un domani l'export cambia l'ordine o traduce un titolo, il
 * riconoscimento regge lo stesso.
 *
 * Nessuna riga viene scartata in silenzio. Quelle che non si riesce a
 * interpretare finiscono in [ParsedWorkbook.skipped] con scritto perche', e
 * l'anteprima le mostra prima che l'utente confermi.
 */
class LegacyXlsxParser(private val reader: XlsxReader = XlsxReader()) {

    fun parse(file: File): ParsedWorkbook {
        val sheets = reader.read(file)
        val rows = mutableListOf<ParsedRow>()
        val skipped = mutableListOf<SkippedRow>()

        sheets.forEach { sheet ->
            when (riconosci(sheet)) {
                Tipo.SPESE -> leggiMovimenti(sheet, income = false, rows, skipped)
                Tipo.ENTRATE -> leggiMovimenti(sheet, income = true, rows, skipped)
                Tipo.BONIFICI -> leggiBonifici(sheet, rows, skipped)
                Tipo.SCONOSCIUTO -> skipped += SkippedRow(
                    sheet.name, 0,
                    "Foglio non riconosciuto: le intestazioni non corrispondono a un export noto.",
                    sheet.rows.getOrNull(1)?.joinToString(" | ").orEmpty(),
                )
            }
        }
        return ParsedWorkbook(rows, skipped, sheets.map { it.name })
    }

    private enum class Tipo { SPESE, ENTRATE, BONIFICI, SCONOSCIUTO }

    private fun riconosci(sheet: XlsxSheet): Tipo {
        val intestazioni = sheet.rows.getOrNull(1)?.map { it.lowercase().trim() } ?: return Tipo.SCONOSCIUTO
        val nome = sheet.name.lowercase()
        return when {
            intestazioni.any { it.startsWith("in uscita") } &&
                intestazioni.any { it.startsWith("in entrata") } -> Tipo.BONIFICI
            intestazioni.contains("categoria") && intestazioni.contains("conto") ->
                if (nome.contains("entrat")) Tipo.ENTRATE else Tipo.SPESE
            else -> Tipo.SCONOSCIUTO
        }
    }

    private fun leggiMovimenti(
        sheet: XlsxSheet,
        income: Boolean,
        rows: MutableList<ParsedRow>,
        skipped: MutableList<SkippedRow>,
    ) {
        sheet.rows.drop(2).forEachIndexed { index, riga ->
            val numeroRiga = index + 3
            if (riga.all { it.isBlank() }) return@forEachIndexed

            val data = normalizzaData(riga.getOrEmpty(0))
            val categoria = riga.getOrEmpty(1).trim()
            // Il nome del conto NON si normalizza qui: "PayPal " con lo spazio
            // finale e "PayPal" devono restare due voci distinte, perche' e'
            // l'anteprima a doverlo segnalare e l'utente a decidere se unirli.
            // Correggerlo in silenzio nasconderebbe un problema dei dati.
            val conto = riga.getOrEmpty(2)
            val importoBase = leggiImporto(riga.getOrEmpty(3))
            val valutaBase = riga.getOrEmpty(4).trim().ifBlank { "EUR" }
            val importoConto = leggiImporto(riga.getOrEmpty(5)) ?: importoBase
            val valutaConto = riga.getOrEmpty(6).trim().ifBlank { valutaBase }

            val problema = when {
                data == null -> "Data mancante o illeggibile"
                conto.isBlank() -> "Conto mancante"
                importoBase == null -> "Importo mancante o illeggibile"
                importoBase == 0L -> "Importo a zero"
                else -> null
            }
            if (problema != null) {
                skipped += SkippedRow(sheet.name, numeroRiga, problema, riga.joinToString(" | "))
                return@forEachIndexed
            }

            rows += ParsedRow.Movement(
                sourceSheet = sheet.name,
                sourceLine = numeroRiga,
                date = data!!,
                note = riga.getOrEmpty(10).trim(),
                income = income,
                category = categoria,
                account = conto,
                amountBase = importoBase!!,
                baseCurrency = valutaBase,
                amountAccount = importoConto ?: importoBase,
                accountCurrency = valutaConto,
            )
        }
    }

    private fun leggiBonifici(
        sheet: XlsxSheet,
        rows: MutableList<ParsedRow>,
        skipped: MutableList<SkippedRow>,
    ) {
        sheet.rows.drop(2).forEachIndexed { index, riga ->
            val numeroRiga = index + 3
            if (riga.all { it.isBlank() }) return@forEachIndexed

            val data = normalizzaData(riga.getOrEmpty(0))
            val da = riga.getOrEmpty(1)
            val a = riga.getOrEmpty(2)
            val importoUscita = leggiImporto(riga.getOrEmpty(3))
            val valutaUscita = riga.getOrEmpty(4).trim().ifBlank { "EUR" }
            // Nel file vero l'importo in entrata e' compilato solo quando c'e'
            // un cambio di valuta: altrimenti e' lo stesso di quello in uscita.
            val importoEntrata = leggiImporto(riga.getOrEmpty(5)) ?: importoUscita
            val valutaEntrata = riga.getOrEmpty(6).trim().ifBlank { valutaUscita }

            val problema = when {
                data == null -> "Data mancante o illeggibile"
                da.isBlank() || a.isBlank() -> "Conto di partenza o di arrivo mancante"
                da.trim() == a.trim() -> "Giroconto fra lo stesso conto"
                importoUscita == null || importoUscita == 0L -> "Importo mancante o a zero"
                else -> null
            }
            if (problema != null) {
                skipped += SkippedRow(sheet.name, numeroRiga, problema, riga.joinToString(" | "))
                return@forEachIndexed
            }

            rows += ParsedRow.Transfer(
                sourceSheet = sheet.name,
                sourceLine = numeroRiga,
                date = data!!,
                note = riga.getOrEmpty(7).trim(),
                fromAccount = da,
                toAccount = a,
                amountOut = importoUscita!!,
                currencyOut = valutaUscita,
                amountIn = importoEntrata ?: importoUscita,
                currencyIn = valutaEntrata,
            )
        }
    }

    private fun List<String>.getOrEmpty(index: Int): String = getOrNull(index).orEmpty()

    /** @return la data in formato ISO, oppure null se non si riesce a leggerla. */
    internal fun normalizzaData(grezzo: String): String? {
        val testo = grezzo.trim()
        if (testo.isEmpty()) return null

        // Gia' ISO, con o senza orario.
        Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(testo)?.let { return it.groupValues[0] }

        // Formato italiano, con separatori diversi e anno a due o quattro cifre.
        Regex("^(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})").find(testo)?.let { m ->
            val giorno = m.groupValues[1].padStart(2, '0')
            val mese = m.groupValues[2].padStart(2, '0')
            val anno = m.groupValues[3].let { if (it.length == 2) "20$it" else it }
            return "$anno-$mese-$giorno"
        }
        return null
    }

    /**
     * Legge un importo e lo restituisce in centesimi.
     * Accetta sia "1.234,56" sia "1234.56": nel file vero compaiono entrambi.
     */
    internal fun leggiImporto(grezzo: String): Long? {
        val pulito = grezzo.trim().replace(" ", "").replace(" ", "").replace("€", "")
        if (pulito.isEmpty()) return null

        val normalizzato = when {
            pulito.contains(',') && pulito.contains('.') ->
                if (pulito.lastIndexOf(',') > pulito.lastIndexOf('.')) {
                    pulito.replace(".", "").replace(',', '.')
                } else {
                    pulito.replace(",", "")
                }
            pulito.contains(',') -> pulito.replace(',', '.')
            else -> pulito
        }
        val valore = normalizzato.toDoubleOrNull() ?: return null
        return Math.round(valore * 100)
    }
}
