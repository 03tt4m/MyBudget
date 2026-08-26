package it.mybudget.core.importer

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory

/**
 * Un foglio letto: nome e righe, ogni riga come lista di celle testuali.
 * Le celle vuote in mezzo sono presenti come stringa vuota, cosi' gli indici
 * di colonna restano affidabili anche quando il foglio ha buchi.
 */
data class XlsxSheet(val name: String, val rows: List<List<String>>)

/**
 * Legge un file .xlsx senza librerie esterne.
 *
 * Un .xlsx e' un archivio ZIP di documenti XML, e leggerne quattro basta per
 * ricavare i dati. Apache POI farebbe lo stesso lavoro, ma porterebbe una
 * decina di megabyte dentro un'APK per una funzione che si usa una volta ogni
 * tanto: qui il file intero e' meno di trecento righe e non ha dipendenze.
 *
 * Cosa NON fa, ed e' bene saperlo: non valuta le formule (legge il valore
 * memorizzato, che e' quello che serve), non gestisce i fogli protetti e
 * ignora la formattazione, tranne quella che serve a capire se un numero e'
 * in realta' una data.
 */
class XlsxReader {

    fun read(file: File): List<XlsxSheet> = ZipFile(file).use { zip ->
        val sharedStrings = zip.entryStream("xl/sharedStrings.xml")
            ?.use { parseSharedStrings(it) } ?: emptyList()

        val dateStyles = zip.entryStream("xl/styles.xml")
            ?.use { parseDateStyles(it) } ?: emptySet()

        val relazioni = zip.entryStream("xl/_rels/workbook.xml.rels")
            ?.use { parseRelationships(it) } ?: emptyMap()

        val fogli = zip.entryStream("xl/workbook.xml")
            ?.use { parseWorkbook(it) } ?: emptyList()

        fogli.mapNotNull { (nome, relId) ->
            val percorso = relazioni[relId]?.let { normalizzaPercorso(it) } ?: return@mapNotNull null
            val righe = zip.entryStream(percorso)?.use { parseSheet(it, sharedStrings, dateStyles) }
                ?: return@mapNotNull null
            XlsxSheet(nome, righe)
        }
    }

    // ------------------------------------------------------------------ parti

    private fun ZipFile.entryStream(name: String): InputStream? =
        getEntry(name)?.let { getInputStream(it) }

    private fun normalizzaPercorso(target: String): String =
        if (target.startsWith("/")) target.removePrefix("/") else "xl/$target"

    private fun parseSharedStrings(input: InputStream): List<String> {
        val risultato = mutableListOf<String>()
        val corrente = StringBuilder()
        var dentroTesto = false

        parse(input, object : DefaultHandler() {
            override fun startElement(uri: String?, local: String?, qName: String, attrs: Attributes?) {
                when (qName.localName()) {
                    "si" -> corrente.setLength(0)
                    "t" -> dentroTesto = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (dentroTesto) corrente.appendRange(ch, start, start + length)
            }

            override fun endElement(uri: String?, local: String?, qName: String) {
                when (qName.localName()) {
                    "t" -> dentroTesto = false
                    // Una stringa puo' essere spezzata in piu' <r><t>: si
                    // concatenano, altrimenti il testo formattato a meta'
                    // arriverebbe troncato.
                    "si" -> risultato += corrente.toString()
                }
            }
        })
        return risultato
    }

    /**
     * Quali indici di stile corrispondono a un formato data.
     * Senza questo, una data diventerebbe il numero seriale che Excel usa
     * internamente: 20692 invece del 31 luglio 2026.
     */
    private fun parseDateStyles(input: InputStream): Set<Int> {
        val formatiData = mutableSetOf<Int>()
        val stiliData = mutableSetOf<Int>()
        var dentroCellXfs = false
        var indice = 0

        parse(input, object : DefaultHandler() {
            override fun startElement(uri: String?, local: String?, qName: String, attrs: Attributes?) {
                when (qName.localName()) {
                    "numFmt" -> {
                        val id = attrs?.getValue("numFmtId")?.toIntOrNull() ?: return
                        val codice = attrs.getValue("formatCode").orEmpty()
                        if (sembraUnaData(codice)) formatiData += id
                    }
                    "cellXfs" -> { dentroCellXfs = true; indice = 0 }
                    "xf" -> if (dentroCellXfs) {
                        val numFmtId = attrs?.getValue("numFmtId")?.toIntOrNull() ?: 0
                        if (numFmtId in FORMATI_DATA_PREDEFINITI || numFmtId in formatiData) {
                            stiliData += indice
                        }
                        indice++
                    }
                }
            }

            override fun endElement(uri: String?, local: String?, qName: String) {
                if (qName.localName() == "cellXfs") dentroCellXfs = false
            }
        })
        return stiliData
    }

    private fun sembraUnaData(formatCode: String): Boolean {
        val senzaLetterali = formatCode.replace(Regex("\\[[^]]*]"), "").replace(Regex("\"[^\"]*\""), "")
        return senzaLetterali.any { it in "ymdhs" } && !senzaLetterali.contains("General")
    }

    private fun parseRelationships(input: InputStream): Map<String, String> {
        val mappa = mutableMapOf<String, String>()
        parse(input, object : DefaultHandler() {
            override fun startElement(uri: String?, local: String?, qName: String, attrs: Attributes?) {
                if (qName.localName() == "Relationship") {
                    val id = attrs?.getValue("Id") ?: return
                    val target = attrs.getValue("Target") ?: return
                    mappa[id] = target
                }
            }
        })
        return mappa
    }

    private fun parseWorkbook(input: InputStream): List<Pair<String, String>> {
        val fogli = mutableListOf<Pair<String, String>>()
        parse(input, object : DefaultHandler() {
            override fun startElement(uri: String?, local: String?, qName: String, attrs: Attributes?) {
                if (qName.localName() == "sheet") {
                    val nome = attrs?.getValue("name") ?: return
                    val relId = attrs.getValue("r:id") ?: attrs.getValue("id") ?: return
                    fogli += nome to relId
                }
            }
        })
        return fogli
    }

    private fun parseSheet(
        input: InputStream,
        sharedStrings: List<String>,
        dateStyles: Set<Int>,
    ): List<List<String>> {
        val righe = mutableListOf<List<String>>()
        var riga = mutableListOf<String>()
        var colonna = 0
        var tipo: String? = null
        var stile = 0
        var valore = StringBuilder()
        var dentroValore = false

        parse(input, object : DefaultHandler() {
            override fun startElement(uri: String?, local: String?, qName: String, attrs: Attributes?) {
                when (qName.localName()) {
                    "row" -> { riga = mutableListOf(); colonna = 0 }
                    "c" -> {
                        tipo = attrs?.getValue("t")
                        stile = attrs?.getValue("s")?.toIntOrNull() ?: -1
                        // Il riferimento dice in quale colonna sta davvero la
                        // cella: senza, un buco a meta' riga sposterebbe tutto
                        // quello che viene dopo.
                        val riferimento = attrs?.getValue("r")
                        val indiceReale = riferimento?.let { colonnaDa(it) } ?: colonna
                        while (riga.size < indiceReale) riga.add("")
                        colonna = indiceReale
                        valore = StringBuilder()
                    }
                    "v", "t" -> dentroValore = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (dentroValore) valore.appendRange(ch, start, start + length)
            }

            override fun endElement(uri: String?, local: String?, qName: String) {
                when (qName.localName()) {
                    "v", "t" -> dentroValore = false
                    "c" -> {
                        riga.add(interpreta(valore.toString(), tipo, stile, sharedStrings, dateStyles))
                        colonna++
                    }
                    "row" -> righe += riga.toList()
                }
            }
        })
        return righe
    }

    private fun interpreta(
        grezzo: String,
        tipo: String?,
        stile: Int,
        sharedStrings: List<String>,
        dateStyles: Set<Int>,
    ): String = when {
        grezzo.isEmpty() -> ""
        tipo == "s" -> grezzo.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
        tipo == "inlineStr" || tipo == "str" -> grezzo
        tipo == "b" -> if (grezzo == "1") "true" else "false"
        stile in dateStyles -> {
            val seriale = grezzo.toDoubleOrNull()
            if (seriale == null) grezzo else isoDaSeriale(seriale)
        }
        else -> grezzo
    }

    private companion object {
        /** Formati data e ora predefiniti di Excel. */
        val FORMATI_DATA_PREDEFINITI = (14..22) + (45..47)

        /**
         * Excel conta i giorni dal 1900, con dentro un 29 febbraio 1900 che non
         * e' mai esistito. Sottrarre 25569 tiene conto sia dell'origine diversa
         * sia di quel giorno fantasma, per tutte le date dal 1900 in poi.
         */
        const val SCARTO_EPOCA = 25_569

        fun isoDaSeriale(seriale: Double): String {
            val giorni = seriale.toLong() - SCARTO_EPOCA
            val data = java.time.LocalDate.ofEpochDay(giorni)
            val frazione = seriale - seriale.toLong()
            return if (frazione < 1.0 / 86_400) {
                data.toString()
            } else {
                val secondi = Math.round(frazione * 86_400).toInt()
                val ora = java.time.LocalTime.ofSecondOfDay(secondi.toLong().coerceIn(0, 86_399))
                "${data}T$ora"
            }
        }

        fun colonnaDa(riferimento: String): Int {
            var indice = 0
            for (c in riferimento) {
                if (!c.isLetter()) break
                indice = indice * 26 + (c.uppercaseChar() - 'A' + 1)
            }
            return indice - 1
        }

        val factory: SAXParserFactory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            // Un foglio di calcolo e' un file che arriva da fuori: disattivare
            // le entita' esterne evita che leggerlo possa aprire file locali.
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }

        fun String.localName(): String = substringAfterLast(':')
    }

    private fun parse(input: InputStream, handler: DefaultHandler) {
        factory.newSAXParser().parse(input, handler)
    }
}
