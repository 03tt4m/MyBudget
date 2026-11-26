package it.mybudget.core.export

import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Una colonna di una tabella.
 *
 * [larghezza] e' in punti, la stessa unita' del resto: un A4 e' largo 595 punti
 * e i margini ne mangiano ottanta, quindi le colonne di una tabella devono
 * stare in 515. Non si distribuisce niente in automatico apposta - una colonna
 * degli importi che cambia larghezza da una pagina all'altra perche' su quella
 * pagina i numeri erano piu' corti e' peggio di una un po' larga.
 *
 * [numerica] allinea a destra. Le cifre restano in Helvetica, che le ha
 * tutte larghe uguale: si incolonnano come in Courier e si leggono meglio.
 */
data class ColonnaPdf(
    val titolo: String,
    val larghezza: Float,
    val numerica: Boolean = false,
)

/**
 * Scrive un PDF senza librerie esterne.
 *
 * Come per l'XLSX, e per lo stesso motivo: le librerie PDF per la JVM pesano
 * megabyte e su Android ci sarebbe `PdfDocument`, che pero' e' un'altra cosa
 * con un'altra API - due generatori per lo stesso documento vuol dire due
 * documenti diversi alla prima correzione. Un PDF e' un elenco di oggetti
 * numerati, una tabella che dice a che byte comincia ognuno, e dei flussi di
 * comandi di disegno: scriverne uno che contenga testo, righe e rettangoli sta
 * in un file.
 *
 * Quattro caratteri, e sono quelli che ogni lettore PDF ha gia' dentro:
 * Helvetica per il testo, Courier per i numeri. Non si incorpora niente,
 * quindi il file resta di qualche decina di kilobyte e si apre dappertutto.
 *
 * Le lettere accentate funzionano perche' il testo viaggia in `WinAnsiEncoding`,
 * che e' Latin-1: 'e' con l'accento e' un byte solo. Fuori da li' - un emoji in
 * una nota - il carattere diventa un punto interrogativo invece di rompere il
 * file.
 */
class PdfWriter(
    private val larghezza: Float = A4_LARGHEZZA,
    private val altezza: Float = A4_ALTEZZA,
    private val margine: Float = 40f,
) {

    private val pagine = mutableListOf<StringBuilder>()
    private var corrente: StringBuilder? = null

    /** Dove si sta scrivendo: dall'alto verso il basso, al contrario del PDF. */
    private var cursore: Float = 0f

    /** Ripetuta in cima a ogni pagina nuova, cosi' la seconda pagina si sa di chi e'. */
    private var testata: (() -> Unit)? = null

    /**
     * Se si sta disegnando l'intestazione.
     *
     * L'intestazione usa gli stessi metodi di tutto il resto, e quelli vanno a
     * capo pagina da soli quando lo spazio finisce: su una pagina appena aperta
     * lo spazio c'e' sempre, ma il giorno in cui un'intestazione diventasse
     * alta quanto un foglio il salto pagina chiamerebbe di nuovo
     * l'intestazione, e non si fermerebbe piu'. Qui il salto si spegne per il
     * tempo in cui l'intestazione si disegna.
     */
    private var dentroLaTestata = false

    val larghezzaUtile: Float get() = larghezza - margine * 2

    // ------------------------------------------------------------- le pagine

    /**
     * Comincia una pagina.
     *
     * [intestazione] viene rieseguita a ogni pagina nuova, comprese quelle che
     * nascono da sole quando il testo finisce lo spazio: un estratto conto di
     * quattro pagine in cui solo la prima dice di quale conto e' costringe a
     * tornare indietro ogni volta.
     */
    fun documento(intestazione: (() -> Unit)? = null) {
        testata = intestazione
        nuovaPagina()
    }

    fun nuovaPagina() {
        corrente = StringBuilder().also { pagine += it }
        cursore = margine

        val intestazione = testata ?: return
        dentroLaTestata = true
        try {
            intestazione()
        } finally {
            dentroLaTestata = false
        }
    }

    /** Quanto spazio verticale resta prima del margine di fondo. */
    private val spazioRimasto: Float get() = altezza - margine - cursore

    /** Va a capo pagina se quello che sta per essere scritto non ci sta. */
    fun assicura(altezzaRichiesta: Float) {
        if (!dentroLaTestata && spazioRimasto < altezzaRichiesta) nuovaPagina()
    }

    fun spazio(quanto: Float) {
        cursore += quanto
    }

    // --------------------------------------------------------------- il testo

    fun titolo(testo: String, dimensione: Float = 18f) {
        val righe = aCapo(testo, larghezzaUtile, dimensione)
        righe.forEach { riga ->
            assicura(dimensione * 1.5f)
            scriviTesto(margine, riga, dimensione, GRASSETTO, GRIGIO_TESTO)
            cursore += dimensione * 1.4f
        }
    }

    fun sottotitolo(testo: String, dimensione: Float = 10f) {
        val righe = aCapo(testo, larghezzaUtile, dimensione)
        righe.forEach { riga ->
            assicura(dimensione * 1.5f)
            scriviTesto(margine, riga, dimensione, NORMALE, GRIGIO_TENUE)
            cursore += dimensione * 1.5f
        }
    }

    fun paragrafo(testo: String, dimensione: Float = 9.5f) {
        aCapo(testo, larghezzaUtile, dimensione).forEach { riga ->
            assicura(dimensione * 1.6f)
            scriviTesto(margine, riga, dimensione, NORMALE, GRIGIO_TESTO)
            cursore += dimensione * 1.45f
        }
    }

    /** Una riga fatta di "etichetta a sinistra, valore a destra". */
    fun voce(etichetta: String, valore: String, dimensione: Float = 10f, forte: Boolean = false) {
        assicura(dimensione * 2)
        val wValore = larghezzaHelvetica(valore, dimensione)
        val maxLabelWidth = (larghezzaUtile - wValore - 8f).coerceAtLeast(50f)
        val etichettaTroncata = tronca(etichetta, maxLabelWidth, dimensione)
        scriviTesto(margine, etichettaTroncata, dimensione, if (forte) GRASSETTO else NORMALE, GRIGIO_TESTO)
        scriviTesto(
            larghezza - margine - wValore,
            valore, dimensione, if (forte) GRASSETTO else NORMALE, GRIGIO_TESTO,
        )
        cursore += dimensione * 1.7f
    }

    fun separatore(sopra: Float = 4f, sotto: Float = 8f) {
        cursore += sopra
        linea(margine, larghezza - margine)
        cursore += sotto
    }

    // -------------------------------------------------------------- le tabelle

    /**
     * Una tabella con l'intestazione che si ripete su ogni pagina.
     *
     * Le righe non si spezzano: una che non ci sta va tutta sulla pagina dopo.
     * Il testo che non entra nella sua colonna viene troncato con dei puntini,
     * e non mandato a capo, perche' una riga alta il doppio delle altre in mezzo
     * a un estratto conto rompe l'incolonnamento che e' l'unica ragione per cui
     * si guarda una tabella.
     *
     * @param evidenzia quali righe hanno lo sfondo, per numero: serve alle
     *   totalizzazioni, non alle righe alterne - lo zebrato su un estratto
     *   conto stampato in bianco e nero si legge peggio, non meglio.
     */
    fun tabella(
        colonne: List<ColonnaPdf>,
        righe: List<List<String>>,
        dimensione: Float = 8.5f,
        evidenzia: Set<Int> = emptySet(),
    ) {
        val altezzaRiga = dimensione * 1.75f
        val sommaLarghezze = colonne.sumOf { it.larghezza.toDouble() }.toFloat()
        val colonneEffettive = if (sommaLarghezze > larghezzaUtile && sommaLarghezze > 0f) {
            val fattore = larghezzaUtile / sommaLarghezze
            colonne.map { it.copy(larghezza = it.larghezza * fattore) }
        } else {
            colonne
        }

        fun intestazione() {
            var x = margine
            colonneEffettive.forEach { colonna ->
                val larghezzaTesto = larghezzaHelvetica(colonna.titolo, dimensione)
                scriviTesto(
                    if (colonna.numerica) x + colonna.larghezza - larghezzaTesto else x,
                    colonna.titolo, dimensione, GRASSETTO, GRIGIO_TENUE,
                )
                x += colonna.larghezza
            }
            cursore += altezzaRiga * 0.9f
            linea(margine, margine + colonneEffettive.sumOf { it.larghezza.toDouble() }.toFloat())
            cursore += 3f
        }

        assicura(altezzaRiga * 3)
        intestazione()

        righe.forEachIndexed { indice, riga ->
            if (!dentroLaTestata && spazioRimasto < altezzaRiga * 2) {
                nuovaPagina()
                intestazione()
            }
            if (indice in evidenzia) {
                rettangolo(
                    margine - 3f, cursore - 2f,
                    colonneEffettive.sumOf { it.larghezza.toDouble() }.toFloat() + 6f,
                    altezzaRiga, GRIGIO_SFONDO,
                )
            }

            var x = margine
            colonneEffettive.forEachIndexed { c, colonna ->
                val testo = riga.getOrNull(c).orEmpty()
                if (testo.isNotEmpty()) {
                    if (colonna.numerica) {
                        val w = larghezzaHelvetica(testo, dimensione)
                        scriviTesto(x + colonna.larghezza - w, testo, dimensione, NORMALE, GRIGIO_TESTO)
                    } else {
                        scriviTesto(
                            x,
                            tronca(testo, colonna.larghezza - 6f, dimensione),
                            dimensione, NORMALE, GRIGIO_TESTO,
                        )
                    }
                }
                x += colonna.larghezza
            }
            cursore += altezzaRiga
            // Un filo chiarissimo fra le righe: guida l'occhio lungo la riga
            // anche stampato in bianco e nero, dove lo zebrato si impasta.
            if (indice < righe.lastIndex) {
                cursore -= 3f
                linea(margine, margine + colonneEffettive.sumOf { it.larghezza.toDouble() }.toFloat(), grigio = 0.92f)
                cursore += 3f
            }
        }
    }

    // ---------------------------------------------------------------- il disegno

    fun linea(da: Float, a: Float, grigio: Float = 0.75f) {
        val y = altezza - cursore
        pagina().append("$grigio G 0.5 w ${p(da)} ${p(y)} m ${p(a)} ${p(y)} l S\n")
    }

    fun rettangolo(x: Float, y: Float, w: Float, h: Float, grigio: Float) {
        pagina().append("$grigio g ${p(x)} ${p(altezza - y - h)} ${p(w)} ${p(h)} re f\n")
    }

    /**
     * Una barra piena per quanto e' andato un budget.
     *
     * Un numero in percentuale lo si legge, una barra la si vede: in un report
     * di dodici budget serve capire in un colpo d'occhio quali sono quelli
     * sfondati, e dodici percentuali una sotto l'altra vanno lette tutte.
     */
    fun barra(quota: Float, colore: Triple<Float, Float, Float>, spessore: Float = 6f) {
        val piena = quota.coerceIn(0f, 1f)
        rettangolo(margine, cursore, larghezzaUtile, spessore, 0.88f)
        if (piena > 0f) {
            val y = altezza - cursore - spessore
            pagina().append(
                "${colore.first} ${colore.second} ${colore.third} rg " +
                    "${p(margine)} ${p(y)} ${p(larghezzaUtile * piena)} ${p(spessore)} re f\n"
            )
        }
        cursore += spessore + 4f
    }

    // ------------------------------------------------------------ la scrittura

    fun salva(file: File) {
        file.writeBytes(costruisci())
    }

    fun costruisci(): ByteArray {
        val oggetti = mutableListOf<ByteArray>()

        // Gli identificatori si assegnano prima di scrivere: un oggetto ne cita
        // altri per numero, e per citarli bisogna sapere quanti sono.
        val primaPagina = 3 + CARATTERI.size
        val figli = pagine.indices.joinToString(" ") { "${primaPagina + it * 2} 0 R" }

        oggetti += byte("<< /Type /Catalog /Pages 2 0 R >>")
        oggetti += byte(
            "<< /Type /Pages /Kids [$figli] /Count ${pagine.size} >>"
        )
        CARATTERI.forEachIndexed { i, nome ->
            oggetti += byte(
                "<< /Type /Font /Subtype /Type1 /BaseFont /$nome " +
                    "/Encoding /WinAnsiEncoding /Name /F${i + 1} >>"
            )
        }
        // Il primo oggetto libero e' il 3, ma i caratteri partono da li': la
        // pagina uno finisce dopo di loro.
        pagine.forEachIndexed { i, contenuto ->
            val idContenuto = primaPagina + i * 2 + 1
            val risorse = CARATTERI.indices.joinToString(" ") { "/F${it + 1} ${3 + it} 0 R" }
            oggetti += byte(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${p(larghezza)} ${p(altezza)}] " +
                    "/Resources << /Font << $risorse >> >> /Contents $idContenuto 0 R >>"
            )
            val flusso = contenuto.toString().toByteArray(Charsets.ISO_8859_1)
            oggetti += byte("<< /Length ${flusso.size} >>\nstream\n") + flusso +
                byte("\nendstream")
        }

        val fuori = ByteArrayOutputStream()
        fuori.write(byte("%PDF-1.4\n"))
        // Un commento con dei byte alti: dice ai programmi che il file e'
        // binario e non va trattato come testo, che altrimenti su Windows
        // trasformerebbe gli a capo e romperebbe le posizioni della tabella.
        fuori.write(byteArrayOf(0x25, 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), 0x0A))

        val posizioni = mutableListOf<Int>()
        oggetti.forEachIndexed { i, oggetto ->
            posizioni += fuori.size()
            fuori.write(byte("${i + 1} 0 obj\n"))
            fuori.write(oggetto)
            fuori.write(byte("\nendobj\n"))
        }

        val inizioXref = fuori.size()
        fuori.write(byte("xref\n0 ${oggetti.size + 1}\n"))
        fuori.write(byte("0000000000 65535 f \n"))
        posizioni.forEach { fuori.write(byte("${it.toString().padStart(10, '0')} 00000 n \n")) }
        fuori.write(
            byte(
                "trailer\n<< /Size ${oggetti.size + 1} /Root 1 0 R >>\n" +
                    "startxref\n$inizioXref\n%%EOF\n"
            )
        )
        return fuori.toByteArray()
    }

    // ------------------------------------------------------------------ pezzi

    private fun pagina(): StringBuilder = corrente ?: StringBuilder().also {
        pagine += it
        corrente = it
    }

    private fun scriviTesto(x: Float, testo: String, dimensione: Float, font: Int, grigio: Float) {
        if (testo.isEmpty()) return
        val y = altezza - cursore - dimensione
        pagina().append(
            "BT $grigio g /F$font ${p(dimensione)} Tf ${p(x)} ${p(y)} Td (${escape(testo)}) Tj ET\n"
        )
    }

    /**
     * Il testo spezzato per stare in [larghezzaMassima].
     *
     * Si va a capo fra una parola e l'altra. Una parola piu' lunga della riga -
     * un indirizzo web dentro una nota - resta intera e sborda: spezzarla a
     * meta' la renderebbe irriconoscibile, e in un documento che si conserva
     * questo conta piu' del margine.
     */
    private fun aCapo(testo: String, larghezzaMassima: Float, dimensione: Float): List<String> {
        val righe = mutableListOf<String>()
        testo.split("\n").forEach { paragrafo ->
            var riga = StringBuilder()
            paragrafo.split(" ").forEach { parola ->
                val prova = if (riga.isEmpty()) parola else "$riga $parola"
                if (larghezzaHelvetica(prova, dimensione) > larghezzaMassima && riga.isNotEmpty()) {
                    righe += riga.toString()
                    riga = StringBuilder(parola)
                } else {
                    riga = StringBuilder(prova)
                }
                while (larghezzaHelvetica(riga.toString(), dimensione) > larghezzaMassima) {
                    var taglio = riga.length - 1
                    while (taglio > 1 && larghezzaHelvetica(riga.substring(0, taglio), dimensione) > larghezzaMassima) {
                        taglio--
                    }
                    if (taglio <= 0) break
                    righe += riga.substring(0, taglio)
                    riga = StringBuilder(riga.substring(taglio))
                }
            }
            if (riga.isNotEmpty()) {
                righe += riga.toString()
            }
        }
        return righe
    }

    private fun tronca(testo: String, massima: Float, dimensione: Float): String {
        if (larghezzaHelvetica(testo, dimensione) <= massima) return testo
        var taglio = testo.length
        while (taglio > 1 && larghezzaHelvetica(testo.take(taglio) + "…", dimensione) > massima) {
            taglio--
        }
        return testo.take(taglio).trimEnd() + "…"
    }

    private fun larghezzaHelvetica(testo: String, dimensione: Float): Float {
        var millesimi = 0
        testo.forEach { c ->
            val i = c.code - 32
            millesimi += if (i in LARGHEZZE.indices) LARGHEZZE[i] else LARGHEZZA_IGNOTA
        }
        return millesimi * dimensione / 1000f
    }

    /** Courier e' a passo fisso: seicento millesimi per carattere, sempre. */
    private fun larghezzaCourier(testo: String, dimensione: Float): Float =
        testo.length * 0.6f * dimensione

    /**
     * Il testo come lo accetta un flusso PDF.
     *
     * Le parentesi delimitano le stringhe, quindi una nota che ne contiene una
     * romperebbe il documento: si scappano. Quello che sta fuori da Latin-1 -
     * un emoji copiato da un messaggio - diventa un punto interrogativo, perche'
     * i caratteri predefiniti non lo sanno disegnare e lasciarlo passare
     * produrrebbe un byte che il lettore interpreta come tutt'altro.
     */
    private fun escape(testo: String): String = buildString(testo.length + 8) {
        testo.forEach { c ->
            when {
                c == '(' || c == ')' || c == '\\' -> { append('\\'); append(c) }
                c == '…' -> append("...")
                // Fuori da Latin-1 ma dentro WinAnsi: si scrivono col loro byte.
                c == '€' -> append("\\200")
                c == '’' -> append("\\222")
                c == '“' -> append("\\223")
                c == '”' -> append("\\224")
                c == '–' -> append("\\226")
                c == '−' -> append('-')
                c.code in 32..255 -> append(c)
                else -> append('?')
            }
        }
    }

    /** Niente notazione esponenziale e niente virgola: un PDF vuole `12.5`. */
    private fun p(valore: Float): String {
        val arrotondato = kotlin.math.round(valore * 100) / 100.0
        return if (arrotondato == arrotondato.toLong().toDouble()) arrotondato.toLong().toString()
        else arrotondato.toString()
    }

    private fun byte(testo: String): ByteArray = testo.toByteArray(Charsets.ISO_8859_1)

    companion object {
        const val A4_LARGHEZZA = 595f
        const val A4_ALTEZZA = 842f

        private const val NORMALE = 1
        private const val GRASSETTO = 2
        private const val COURIER = 3
        private const val COURIER_GRASSETTO = 4

        private val CARATTERI = listOf("Helvetica", "Helvetica-Bold", "Courier", "Courier-Bold")

        const val GRIGIO_TESTO = 0.13f
        const val GRIGIO_TENUE = 0.45f
        const val GRIGIO_SFONDO = 0.93f

        val VERDE = Triple(0.12f, 0.45f, 0.30f)
        val ROSSO = Triple(0.65f, 0.16f, 0.20f)
        val AMBRA = Triple(0.75f, 0.52f, 0.13f)

        private const val LARGHEZZA_IGNOTA = 556

        /**
         * Le larghezze di Helvetica, in millesimi di em, da spazio a tilde.
         *
         * Sono i valori del carattere, non una stima: servono a troncare una
         * nota lunga esattamente dove finisce la colonna. Una stima a occhio
         * taglierebbe una lettera prima o una dopo, e su una colonna di
         * duecento righe si vede subito che il bordo balla.
         */
        private val LARGHEZZE = intArrayOf(
            278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
            1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
            667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
            333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
            556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584,
        )
    }
}
