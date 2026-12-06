package it.mybudget.next

import it.mybudget.ui.*

import androidx.compose.ui.graphics.Color
import it.mybudget.next.ui.RiquadroPanoramica
import it.mybudget.core.home.Period
import java.io.File
import java.io.StringReader
import java.util.Properties

enum class TemaDesktop(val etichetta: String, val descrizione: String) {
    AUTOMATICO("Automatico", "Segue le impostazioni di Windows"),
    CHIARO("Chiaro", "Sempre chiaro"),
    SCURO("Scuro", "Sempre scuro"),
    AMOLED("AMOLED", "Scuro con sfondo a nero pieno");

    companion object {
        fun da(nome: String?) = entries.firstOrNull { it.name == nome } ?: AUTOMATICO
    }
}

data class ColorePreferitoDesktop(val hex: String, val nome: String)

class PreferenzeDesktop(private val dir: File = Contenitore.dataDir()) {

    private val file = File(dir, "preferenze.properties")
    private val props = Properties()

    init {
        carica()
    }

    private fun carica() {
        if (file.isFile) {
            try {
                file.reader(Charsets.UTF_8).use { props.load(it) }
            } catch (_: Exception) {}
        }
    }

    private fun salva() {
        try {
            file.writer(Charsets.UTF_8).use { props.store(it, "MyBudget Desktop Preferenze") }
        } catch (_: Exception) {}
    }

    var tema: TemaDesktop
        get() = TemaDesktop.da(props.getProperty("tema"))
        set(v) {
            props.setProperty("tema", v.name)
            salva()
        }

    var coloreDiSistema: Boolean
        get() = props.getProperty("colore_sistema", "false").toBoolean()
        set(v) {
            props.setProperty("colore_sistema", v.toString())
            salva()
        }

    // Chiavi nuove (2.1): chi aggiorna riparte dal cobalto e dai colori di Stitch, poi sceglie di nuovo se vuole.
    var colore: String
        get() = props.getProperty("colore_v21", COLORI.first().hex).takeUnless { it.equals("#6B4E8F", ignoreCase = true) } ?: COLORI.first().hex
        set(v) {
            props.setProperty("colore_v21", v)
            salva()
        }

    /** I colori di entrate e uscite. Di partenza quelli della 2.1 (Stitch). */
    var paletteSoldi: it.mybudget.ui.PaletteSoldi
        get() = it.mybudget.ui.PaletteSoldi.da(props.getProperty("palette_soldi_v21"), it.mybudget.ui.PaletteSoldi.NORDICO)
        set(v) {
            props.setProperty("palette_soldi_v21", v.name)
            salva()
        }

    /** Superfici e caratteri: di partenza "Nordic Mist" (2.1); Cruscotto e Grigio neutro della 2.0 come opzioni. */
    var stile: it.mybudget.ui.StileGrafico
        get() = it.mybudget.ui.StileGrafico.da(props.getProperty("stile"))
        set(v) {
            props.setProperty("stile", v.name)
            salva()
        }

    /** Il periodo su cui si apre la Panoramica. */
    var periodoHome: Period
        get() = Period.entries.firstOrNull { it.name == props.getProperty("home_periodo") } ?: Period.MONTH
        set(v) {
            props.setProperty("home_periodo", v.name)
            salva()
        }

    /** I riquadri della Panoramica, nell'ordine scelto. */
    var riquadriHome: List<RiquadroPanoramica>
        get() = leggiComposizione(props.getProperty("home_riquadri"), RiquadroPanoramica.entries, RiquadroPanoramica.predefiniti)
        set(v) {
            props.setProperty("home_riquadri", scriviComposizione(v))
            salva()
        }

    /** Chiedere Windows Hello all'apertura e dopo un po' di finestra ridotta a icona. */
    var bloccoWindowsHello: Boolean
        get() = props.getProperty("blocco_hello", "false").toBoolean()
        set(v) {
            props.setProperty("blocco_hello", v.toString())
            salva()
        }

    /** Mostrare gli avvisi come notifiche di Windows mentre MyBudget e' aperto. */
    var avvisiAttivi: Boolean
        get() = props.getProperty("avvisi_attivi", "true").toBoolean()
        set(v) {
            props.setProperty("avvisi_attivi", v.toString())
            salva()
        }

    /** Gli importi nelle notifiche diventano "••• €", come su Android. */
    var nascondiImportiAvvisi: Boolean
        get() = props.getProperty("avvisi_senza_importi", "false").toBoolean()
        set(v) {
            props.setProperty("avvisi_senza_importi", v.toString())
            salva()
        }

    companion object {
        val COLORI = listOf(
            ColorePreferitoDesktop("#1E3A8A", "Cobalto"),
            ColorePreferitoDesktop("#7BE0B0", "Menta"),
            ColorePreferitoDesktop("#0078D4", "Blu di Windows"),
            ColorePreferitoDesktop("#107C41", "Verde foresta"),
            ColorePreferitoDesktop("#2F7A4F", "Smeraldo"),
            ColorePreferitoDesktop("#2C6E8F", "Petrolio"),
            ColorePreferitoDesktop("#B03A47", "Rosso cremisi"),
            ColorePreferitoDesktop("#B4762B", "Ambra"),
            ColorePreferitoDesktop("#4A5D75", "Ardesia"),
            ColorePreferitoDesktop("#7A5A3A", "Marrone"),
        )

        /**
         * Rileva l'accent color configurato nel sistema operativo Windows tramite il registro.
         */
        fun rilevaColoreAccentoWindows(): Color? {
            if (!System.getProperty("os.name", "").contains("Windows", ignoreCase = true)) return null
            try {
                val process = ProcessBuilder("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\DWM", "/v", "AccentColor").start()
                val output = process.inputStream.bufferedReader().readText()
                val regex = Regex("AccentColor\\s+REG_DWORD\\s+0x([0-9a-fA-F]+)")
                val match = regex.find(output)
                if (match != null) {
                    val hexValue = match.groupValues[1].toLong(16)
                    // Il formato in Windows DWM AccentColor e' AABBGGRR (ABGR)
                    val alpha = ((hexValue shr 24) and 0xFF).toInt()
                    val blue = ((hexValue shr 16) and 0xFF).toInt()
                    val green = ((hexValue shr 8) and 0xFF).toInt()
                    val red = (hexValue and 0xFF).toInt()
                    return Color(red = red, green = green, blue = blue, alpha = if (alpha == 0) 255 else alpha)
                }
            } catch (_: Exception) {}
            return null
        }

        /**
         * Rileva se Windows e' impostato in tema scuro tramite il registro.
         */
        fun rilevaTemaScuroWindows(): Boolean {
            if (!System.getProperty("os.name", "").contains("Windows", ignoreCase = true)) return false
            try {
                val process = ProcessBuilder(
                    "reg", "query", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "/v", "AppsUseLightTheme"
                ).start()
                val output = process.inputStream.bufferedReader().readText()
                val match = Regex("AppsUseLightTheme\\s+REG_DWORD\\s+0x([0-9a-fA-F]+)").find(output)
                if (match != null) {
                    val value = match.groupValues[1].toInt(16)
                    return value == 0 // 0 = Dark mode, 1 = Light mode
                }
            } catch (_: Exception) {}
            return false
        }
    }
}



