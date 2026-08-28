package it.mybudget.android

import android.content.Context
import it.mybudget.core.home.Period

/**
 * Come si vede l'app.
 *
 * AMOLED non e' un vezzo: su uno schermo di quel tipo il nero vero non accende
 * il pixel, e una schermata che si guarda dieci volte al giorno quasi sempre di
 * sera fa la differenza sulla batteria. E' lo scuro con lo sfondo portato a
 * nero pieno, non un tema a se'.
 */
enum class Tema(val etichetta: String, val descrizione: String) {
    AUTOMATICO("Automatico", "Come il sistema"),
    CHIARO("Chiaro", "Sempre chiaro"),
    SCURO("Scuro", "Sempre scuro"),
    AMOLED("AMOLED", "Scuro con il nero pieno, per gli schermi che lo spengono");

    companion object {
        fun da(nome: String?) = entries.firstOrNull { it.name == nome } ?: AUTOMATICO
    }
}

/**
 * Le preferenze di questo dispositivo.
 *
 * Stanno nelle preferenze locali e non a database: sono di come si guarda
 * l'app, non dei soldi. Metterle in una tabella vorrebbe dire un file di
 * migrazione - ormai sul telefono ci sono dati veri e ogni modifica alle
 * tabelle ne richiede uno - per far viaggiare fra i dispositivi la scelta di
 * un colore. Il prezzo e' che sul computer il tema va rimesso una volta.
 */
class Preferenze(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("mybudget.preferenze", Context.MODE_PRIVATE)

    var tema: Tema
        get() = Tema.da(prefs.getString(TEMA, null))
        set(valore) = prefs.edit().putString(TEMA, valore.name).apply()

    /** Il colore lo decide il sistema (Material You) invece che una scelta. */
    var coloreDiSistema: Boolean
        get() = prefs.getBoolean(COLORE_SISTEMA, true)
        set(valore) = prefs.edit().putBoolean(COLORE_SISTEMA, valore).apply()

    /** Quello scelto a mano, quando non si vuole quello di sistema. */
    var colore: String
        get() = prefs.getString(COLORE, COLORI.first().hex) ?: COLORI.first().hex
        set(valore) = prefs.edit().putString(COLORE, valore).apply()

    /**
     * Il conto proposto aprendo un movimento nuovo, o nullo per non proporne
     * nessuno.
     *
     * E' una cosa diversa dal precompilare con l'ultimo usato, che era il
     * comportamento vecchio e ha riempito lo storico di movimenti sul conto
     * sbagliato: qui il conto lo si e' scelto una volta, apposta, sapendo che
     * verra' proposto sempre. La categoria invece resta vuota comunque, perche'
     * quella cambia a ogni spesa.
     */
    var contoPredefinito: String?
        get() = prefs.getString(CONTO, null)
        set(valore) = prefs.edit().apply {
            if (valore == null) remove(CONTO) else putString(CONTO, valore)
        }.apply()

    /**
     * Come si chiama questo dispositivo per la sincronizzazione.
     *
     * Nasce alla prima richiesta e non cambia piu': serve a distinguere il
     * telefono dal computer quando due totali non tornano, e un identificatore
     * che cambia a ogni avvio riempirebbe l'elenco dei dispositivi di fantasmi
     * tutti uguali.
     */
    val idDispositivo: String
        get() = prefs.getString(DISPOSITIVO, null) ?: it.mybudget.core.Ids.new().also {
            prefs.edit().putString(DISPOSITIVO, it).apply()
        }

    /**
     * Se all'apertura si deve sbloccare.
     *
     * Sta nelle preferenze del dispositivo e non a database apposta: e' una
     * scelta **di questo telefono**, non del registro. Un blocco che
     * arrivasse anche sul computer chiuderebbe fuori da li' senza che nessuno
     * l'abbia chiesto, e il computer una serratura come questa non ce l'ha.
     */
    var bloccoConImpronta: Boolean
        get() = prefs.getBoolean(BLOCCO, false)
        set(valore) = prefs.edit().putBoolean(BLOCCO, valore).apply()

    /**
     * Il periodo su cui si apre la home.
     *
     * Prima ripartiva da "Mese" a ogni avvio: chi guarda sempre la settimana
     * doveva ridirlo tutte le volte.
     */
    var periodo: Period
        get() = Period.entries.firstOrNull { it.name == prefs.getString(PERIODO, null) }
            ?: Period.MONTH
        set(valore) = prefs.edit().putString(PERIODO, valore.name).apply()

    companion object {
        private const val TEMA = "tema"
        private const val COLORE_SISTEMA = "colore_di_sistema"
        private const val COLORE = "colore"
        private const val CONTO = "conto_predefinito"
        private const val PERIODO = "periodo"
        private const val BLOCCO = "blocco_con_impronta"
        private const val DISPOSITIVO = "id_dispositivo"

        /**
         * I colori fra cui scegliere quando non si vuole quello di sistema.
         *
         * Pochi e gia' decisi invece di una ruota con sedici milioni di
         * possibilita': da una ruota esce quasi sempre qualcosa che sul chiaro
         * o sullo scuro non si legge, e toccherebbe correggerlo di nascosto.
         *
         * Il nome non e' un commento ma un dato: da quando la scelta sta in un
         * menu a tendina, la riga chiusa deve poter dire quale colore e' senza
         * mostrarlo, e "#B4762B" non lo dice a nessuno.
         */
        val COLORI = listOf(
            ColorePreferito("#3F5BA9", "Blu"),
            ColorePreferito("#2F7A4F", "Verde"),
            ColorePreferito("#B03A47", "Rosso"),
            ColorePreferito("#7A5A3A", "Marrone"),
            ColorePreferito("#6B4E8F", "Viola"),
            ColorePreferito("#B4762B", "Ambra"),
            ColorePreferito("#2C6E8F", "Petrolio"),
            ColorePreferito("#4A5D75", "Ardesia"),
        )

        /** Come si chiama il colore scelto, o il primo se e' uno che non c'e' piu'. */
        fun nomeColore(hex: String): String =
            COLORI.firstOrNull { it.hex == hex }?.nome ?: COLORI.first().nome
    }
}

/** Un colore della tavolozza, con il nome con cui si chiama nel menu. */
data class ColorePreferito(val hex: String, val nome: String)
