package it.mybudget.core.export

import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Una cella, con dentro **cosa** e' e non solo come si scrive.
 *
 * La differenza conta al momento di rileggere il file: un importo scritto come
 * testo torna indietro come testo, e un foglio che dovrebbe poter rientrare da
 * dove e' uscito diventa un foglio che si guarda e basta. Una data scritta come
 * numero e' l'altra faccia della stessa cosa - senza il formato giusto, il 26
 * agosto 2026 e' 46261 e nessuno lo riconosce.
 */
sealed interface Cella {
    data class Testo(val valore: String) : Cella

    /**
     * Soldi in unita' minime, come stanno a database.
     *
     * Non diventano mai un `Double` per strada: dividere per cento in virgola
     * mobile e poi riscrivere il risultato e' il modo in cui 1234,55 esce
     * 1234,5499999. Qui la virgola si mette spostando le cifre.
     */
    data class Soldi(val minor: Long) : Cella

    data class Numero(val valore: Long) : Cella

    /** Un tasso di cambio: qui i decimali sono davvero decimali. */
    data class Decimale(val valore: Double) : Cella

    data class Data(val epochDay: Long) : Cella

    data object Vuota : Cella
}

/**
 * Un foglio.
 *
 * [intestazione] non e' semplicemente la prima riga: e' quella che viene
 * scritta in grassetto e su cui l'importatore riconosce il formato. Sopra ci va
 * ancora il titolo del foglio, perche' e' cosi' che e' fatto l'export da cui
 * questa applicazione ha importato lo storico, e "compatibile" vuol dire uguale
 * anche nelle due righe che non contengono dati.
 */
data class Foglio(
    val nome: String,
    val titolo: String,
    val intestazione: List<String>,
    val righe: List<List<Cella>>,
)

/**
 * Scrive un file .xlsx senza librerie esterne.
 *
 * Il rovescio di [it.mybudget.core.importer.XlsxReader], e per la stessa
 * ragione: Apache POI porterebbe una decina di megabyte dentro l'APK per una
 * funzione che si usa quando si vuole una copia dei propri dati. Un .xlsx e'
 * un archivio ZIP di documenti XML, e scriverne cinque basta.
 *
 * Quello che **non** fa: niente formule, niente grafici, niente celle unite.
 * Le colonne prendono la larghezza del contenuto, titolo e intestazione restano
 * fermi e l'intestazione ha i filtri: solo aspetto, i dati non cambiano. Tre formati e basta -
 * grassetto, data, importo - perche' un foglio di movimenti non ha bisogno di
 * altro e ogni formato in piu' e' un pezzo di specifica OOXML da azzeccare.
 *
 * Le stringhe vanno **dentro la cella** (`inlineStr`) invece che in una tabella
 * condivisa. Il file viene un po' piu' grande, e in cambio si scrive in un
 * passaggio solo senza tenere in memoria un dizionario di tutte le note di
 * cinquemila movimenti.
 */
class XlsxWriter {

    fun write(file: File, fogli: List<Foglio>) {
        file.outputStream().use { scrivi(it, fogli) }
    }

    fun scrivi(destinazione: OutputStream, fogli: List<Foglio>) {
        ZipOutputStream(destinazione).use { zip ->
            zip.voce("[Content_Types].xml", contentTypes(fogli.size))
            zip.voce("_rels/.rels", RELAZIONI_RADICE)
            zip.voce("xl/workbook.xml", workbook(fogli))
            zip.voce("xl/_rels/workbook.xml.rels", relazioniWorkbook(fogli.size))
            zip.voce("xl/styles.xml", STILI)
            fogli.forEachIndexed { indice, foglio ->
                zip.voce("xl/worksheets/sheet${indice + 1}.xml", foglioXml(foglio))
            }
        }
    }

    // ------------------------------------------------------------------ pezzi

    private fun ZipOutputStream.voce(nome: String, contenuto: String) {
        putNextEntry(ZipEntry(nome))
        write(contenuto.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun contentTypes(quanti: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append(
            """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>"""
        )
        append(
            """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>"""
        )
        repeat(quanti) { i ->
            append(
                """<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
            )
        }
        append("</Types>")
    }

    private fun workbook(fogli: List<Foglio>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" """)
        append("""xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        fogli.forEachIndexed { i, foglio ->
            append("""<sheet name="${xml(foglio.nome)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""")
        }
        append("</sheets></workbook>")
    }

    private fun relazioniWorkbook(quanti: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        repeat(quanti) { i ->
            append(
                """<Relationship Id="rId${i + 1}" Type="$TIPO_FOGLIO" Target="worksheets/sheet${i + 1}.xml"/>"""
            )
        }
        // Gli stili vanno dopo i fogli: l'identificatore e' progressivo e
        // infilarli in mezzo sposterebbe quelli dei fogli, che sono citati per
        // nome dentro workbook.xml.
        append("""<Relationship Id="rId${quanti + 1}" Type="$TIPO_STILI" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun foglioXml(foglio: Foglio): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        // Solo aspetto, nessun dato: titolo e intestazione restano fermi
        // scorrendo, le colonne sono larghe quanto serve e l'intestazione ha
        // i filtri. Chi rilegge il file guarda le celle, e quelle non cambiano.
        val colonne = maxOf(foglio.intestazione.size, foglio.righe.maxOfOrNull { it.size } ?: 0)
        if (foglio.intestazione.isNotEmpty()) {
            append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="2" topLeftCell="A3" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        }
        if (colonne > 0) {
            append("<cols>")
            for (c in 0 until colonne) {
                val piuLunga = (listOfNotNull(foglio.intestazione.getOrNull(c)?.length) +
                    foglio.righe.take(500).map { larghezzaCella(it.getOrNull(c)) }).maxOrNull() ?: 8
                val larghezza = (piuLunga + 2).coerceIn(8, 60)
                append("""<col min="${c + 1}" max="${c + 1}" width="$larghezza" customWidth="1"/>""")
            }
            append("</cols>")
        }
        append("<sheetData>")

        rigaXml(this, 1, listOf(Cella.Testo(foglio.titolo)), stile = STILE_TITOLO)
        rigaXml(this, 2, foglio.intestazione.map { Cella.Testo(it) }, stile = STILE_TITOLO)
        foglio.righe.forEachIndexed { i, riga -> rigaXml(this, i + 3, riga, stile = null) }

        append("</sheetData>")
        if (foglio.intestazione.isNotEmpty() && colonne > 0) {
            append("""<autoFilter ref="A2:${lettere(colonne - 1)}${foglio.righe.size + 2}"/>""")
        }
        append("</worksheet>")
    }

    private fun rigaXml(sb: StringBuilder, numero: Int, celle: List<Cella>, stile: Int?) {
        sb.append("""<row r="$numero">""")
        celle.forEachIndexed { indice, cella ->
            val riferimento = "${lettere(indice)}$numero"
            when (cella) {
                Cella.Vuota -> Unit
                is Cella.Testo ->
                    if (cella.valore.isEmpty()) Unit
                    else sb.append(
                        """<c r="$riferimento"${attributoStile(stile)} t="inlineStr"><is><t xml:space="preserve">${xml(cella.valore)}</t></is></c>"""
                    )

                is Cella.Soldi -> sb.append(
                    """<c r="$riferimento" s="$STILE_IMPORTO"><v>${decimali(cella.minor)}</v></c>"""
                )

                is Cella.Numero -> sb.append("""<c r="$riferimento"><v>${cella.valore}</v></c>""")

                is Cella.Decimale -> sb.append(
                    """<c r="$riferimento" s="$STILE_TASSO"><v>${cella.valore}</v></c>"""
                )

                // Excel conta i giorni dal 1900, con dentro un 29 febbraio che
                // non e' mai esistito: la stessa costante che il lettore
                // sottrae, qui si somma.
                is Cella.Data -> sb.append(
                    """<c r="$riferimento" s="$STILE_DATA"><v>${cella.epochDay + SCARTO_1900}</v></c>"""
                )
            }
        }
        sb.append("</row>")
    }

    /** Quanti caratteri occupa una cella una volta formattata, per la larghezza della colonna. */
    private fun larghezzaCella(cella: Cella?): Int = when (cella) {
        null, Cella.Vuota -> 0
        is Cella.Testo -> cella.valore.length
        is Cella.Soldi -> decimali(cella.minor).length + 3
        is Cella.Numero -> cella.valore.toString().length
        is Cella.Decimale -> 8
        is Cella.Data -> 10
    }

    private fun attributoStile(stile: Int?) = if (stile == null) "" else """ s="$stile""""

    /** 1234,55 come lo vuole un file XML: `1234.55`, senza mai passare da un double. */
    private fun decimali(minor: Long): String {
        val segno = if (minor < 0) "-" else ""
        val assoluto = if (minor < 0) -minor else minor
        return "$segno${assoluto / 100}.${(assoluto % 100).toString().padStart(2, '0')}"
    }

    /** 0 diventa A, 25 Z, 26 AA: le colonne di Excel contano in base ventisei. */
    private fun lettere(indice: Int): String {
        var n = indice
        val sb = StringBuilder()
        while (true) {
            sb.insert(0, ('A' + n % 26))
            n = n / 26 - 1
            if (n < 0) break
        }
        return sb.toString()
    }

    private fun xml(testo: String): String = buildString(testo.length) {
        testo.forEach { c ->
            when {
                c == '&' -> append("&amp;")
                c == '<' -> append("&lt;")
                c == '>' -> append("&gt;")
                c == '"' -> append("&quot;")
                // I caratteri di controllo non sono ammessi in XML e un file
                // che ne contiene uno non si apre affatto: una nota copiata da
                // chissa' dove non deve poter rendere illeggibile l'export.
                c.code < 0x20 && c != '\t' && c != '\n' && c != '\r' -> append(' ')
                else -> append(c)
            }
        }
    }

    private companion object {
        const val SCARTO_1900 = 25569L
        const val STILE_TITOLO = 1
        const val STILE_DATA = 2
        const val STILE_IMPORTO = 3
        const val STILE_TASSO = 4

        const val TIPO_FOGLIO =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet"
        const val TIPO_STILI =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles"

        val RELAZIONI_RADICE = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

        /**
         * Quattro formati, nell'ordine in cui li citano le celle.
         *
         * `dd/mm/yyyy` e non il formato 14 predefinito di Excel, che e' quello
         * americano: chi apre il file lo apre in Italia. Il lettore riconosce
         * come date entrambi, perche' guarda se nel codice del formato ci sono
         * delle lettere di data e non quale numero ha.
         */
        val STILI = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<numFmts count="2">""" +
            """<numFmt numFmtId="164" formatCode="dd/mm/yyyy"/>""" +
            """<numFmt numFmtId="165" formatCode="#,##0.00"/>""" +
            """</numFmts>""" +
            """<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><name val="Calibri"/></font></fonts>""" +
            """<fills count="2"><fill><patternFill patternType="none"/></fill>""" +
            """<fill><patternFill patternType="gray125"/></fill></fills>""" +
            """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="5">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
            """<xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """<xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """</cellXfs>""" +
            """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
            """</styleSheet>"""
    }
}
