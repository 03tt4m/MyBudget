package it.mybudget.android

import it.mybudget.ui.leggiComposizione
import it.mybudget.ui.scriviComposizione
import it.mybudget.ui.*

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

    /** L'interruttore generale degli avvisi: spento, non parte niente. */
    var notificheAttive: Boolean
        get() = prefs.getBoolean("notifiche_attive", true)
        set(valore) = prefs.edit().putBoolean("notifiche_attive", valore).apply()

    /** Importi coperti da "•••" nelle notifiche e nel widget. */
    var nascondiImporti: Boolean
        get() = prefs.getBoolean("nascondi_importi", false)
        set(valore) = prefs.edit().putBoolean("nascondi_importi", valore).apply()

    /** Niente anteprima nelle app recenti e niente screenshot. */
    var schermoProtetto: Boolean
        get() = prefs.getBoolean("schermo_protetto", false)
        set(valore) = prefs.edit().putBoolean("schermo_protetto", valore).apply()

    /** Secondi in secondo piano prima che il blocco chieda di nuovo lo sblocco. */
    var graziaBlocco: Int
        get() = prefs.getInt("grazia_blocco", 0)
        set(valore) = prefs.edit().putInt("grazia_blocco", valore).apply()

    /** Il colore lo decide il sistema (Material You) invece che una scelta. */
    var coloreDiSistema: Boolean
        // Spento di partenza: il colore di sistema segue lo sfondo del telefono, e con uno sfondo viola
        // tingeva di viola tutta l'app. Si accende da Impostazioni, se lo si vuole.
        get() = prefs.getBoolean(COLORE_SISTEMA, false)
        set(valore) = prefs.edit().putBoolean(COLORE_SISTEMA, valore).apply()

    /** Quello scelto a mano, quando non si vuole quello di sistema. */
    var colore: String
        get() = (prefs.getString(COLORE, COLORI.first().hex) ?: COLORI.first().hex)
            // Il viola non c'e' piu' fra i colori: chi lo aveva scelto torna al primo.
            .takeUnless { it.equals("#6B4E8F", ignoreCase = true) } ?: COLORI.first().hex
        set(valore) = prefs.edit().putString(COLORE, valore).apply()

    /** I colori di entrate e uscite; restano del dispositivo come il tema. */
    var paletteSoldi: it.mybudget.ui.PaletteSoldi
        get() = it.mybudget.ui.PaletteSoldi.da(prefs.getString("palette_soldi_v21", null), it.mybudget.ui.PaletteSoldi.NORDICO)
        set(valore) = prefs.edit().putString("palette_soldi_v21", valore.name).apply()

    /** Superfici e caratteri: di partenza "Nordic Mist" (2.1); Grigio neutro e Cruscotto della 2.0 come opzioni. */
    var stile: it.mybudget.ui.StileGrafico
        get() = it.mybudget.ui.StileGrafico.da(prefs.getString("stile", null))
        set(valore) = prefs.edit().putString("stile", valore.name).apply()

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

    /**
     * Ogni quanto la sincronizzazione parte da sola, o mai.
     *
     * Sta fra le preferenze del dispositivo e non a database, come il blocco e
     * per lo stesso motivo: e' una scelta **di questo telefono**. Il computer
     * resta acceso e collegato, il telefono no, e una cadenza decisa qui che
     * arrivasse anche di la' regolerebbe una cosa che di la' costa diverso.
     */
    var cadenzaSync: CadenzaSync
        get() = CadenzaSync.da(prefs.getString(SYNC_CADENZA, null))
        set(valore) = prefs.edit().putString(SYNC_CADENZA, valore.name).apply()

    /**
     * Se il giro periodico aspetta il Wi-Fi.
     *
     * Spento di partenza: quello che viaggia sono qualche decina di documenti
     * di testo, non foto, e una sincronizzazione che aspetta la rete di casa e'
     * una sincronizzazione che non avviene mai per chi sta fuori tutto il
     * giorno - cioe' proprio quando le spese si segnano.
     */
    var syncSoloWifi: Boolean
        get() = prefs.getBoolean(SYNC_WIFI, false)
        set(valore) = prefs.edit().putBoolean(SYNC_WIFI, valore).apply()

    /**
     * Se all'apertura si sincronizza subito.
     *
     * E' la risposta a "ho appena segnato una spesa sul computer e voglio
     * vederla adesso": il lavoro periodico arriva quando arriva, e aprire
     * l'app e' il momento in cui si guarda. Costa un giro per ogni apertura,
     * quindi ha un interruttore suo invece di essere sempre acceso.
     */
    var syncAllAvvio: Boolean
        get() = prefs.getBoolean(SYNC_AVVIO, true)
        set(valore) = prefs.edit().putBoolean(SYNC_AVVIO, valore).apply()

    /**
     * Se chiudendo l'app si sincronizza.
     *
     * Acceso di partenza, al contrario della cadenza periodica, ed e' una
     * differenza voluta: e' il momento in cui si e' appena finito di segnare
     * le spese della giornata, quindi il momento in cui c'e' davvero qualcosa
     * da mandare. Costa una scrittura per movimento inserito - su una giornata
     * normale sono meno di dieci - contro le ventimila al giorno del piano
     * gratuito.
     *
     * Il giro non parte dentro l'app che si sta chiudendo ma da un lavoro di
     * sistema: un'applicazione che va in secondo piano puo' essere terminata
     * un istante dopo, e una sincronizzazione avviata li' morirebbe a meta'
     * senza che nessuno lo sappia.
     */
    var syncAllaChiusura: Boolean
        get() = prefs.getBoolean(SYNC_CHIUSURA, true)
        set(valore) = prefs.edit().putBoolean(SYNC_CHIUSURA, valore).apply()

    /**
     * Se un giro parte da solo poco dopo ogni movimento salvato, invece che
     * solo alla chiusura o a intervalli.
     *
     * Acceso di partenza: e' quello che si aspetta chi ha appena segnato una
     * spesa e vuole vederla sull'altro dispositivo senza premere niente. Non
     * parte all'istante ma dopo qualche secondo di quiete - vedi
     * `CoordinatoreSync.segnala` nel core - cosi' otto spese segnate una via l'altra
     * restano un giro solo e non otto.
     */
    var syncDopoOgniOperazione: Boolean
        get() = prefs.getBoolean(SYNC_DOPO_OPERAZIONE, true)
        set(valore) = prefs.edit().putBoolean(SYNC_DOPO_OPERAZIONE, valore).apply()

    /**
     * Quando e' finito l'ultimo giro, comunque sia partito.
     *
     * Lo scrivono tutti e tre - il pulsante, il lavoro periodico e la chiusura
     * - perche' serve a una cosa sola: fare da freno. Chi apre e chiude l'app
     * dieci volte in un quarto d'ora ha fatto una cosa sola, e dieci giri di
     * rete per portarla via sono nove sprecati.
     */
    /** Fine dell'ultimo giro riuscito: l'ora che l'indicatore in alto mostra. */
    var ultimaSyncRiuscita: Long?
        get() = prefs.getLong(SYNC_ULTIMA_RIUSCITA, 0L).takeIf { it > 0L }
        set(valore) = prefs.edit().putLong(SYNC_ULTIMA_RIUSCITA, valore ?: 0L).apply()

    var ultimoGiro: Long
        get() = prefs.getLong(SYNC_ULTIMO_GIRO, 0L)
        set(valore) = prefs.edit().putLong(SYNC_ULTIMO_GIRO, valore).apply()

    /**
     * Com'e' andato l'ultimo giro partito da solo, per poterlo raccontare.
     *
     * Il lavoro periodico gira quando l'app e' chiusa: senza lasciare scritto
     * cos'e' successo, una sincronizzazione automatica che fallisce da tre
     * giorni e' indistinguibile da una che non e' mai stata accesa - e le
     * impostazioni continuerebbero a mostrare l'esito di quella a mano di
     * settimana scorsa.
     */
    var esitoSyncAutomatica: EsitoSyncAutomatica?
        get() {
            val quando = prefs.getLong(SYNC_ULTIMO, 0L)
            if (quando == 0L) return null
            return EsitoSyncAutomatica(
                quando = quando,
                riuscita = prefs.getBoolean(SYNC_ULTIMO_OK, false),
                racconto = prefs.getString(SYNC_ULTIMO_TESTO, null).orEmpty(),
            )
        }
        set(valore) = prefs.edit().apply {
            if (valore == null) {
                remove(SYNC_ULTIMO); remove(SYNC_ULTIMO_OK); remove(SYNC_ULTIMO_TESTO)
            } else {
                putLong(SYNC_ULTIMO, valore.quando)
                putBoolean(SYNC_ULTIMO_OK, valore.riuscita)
                putString(SYNC_ULTIMO_TESTO, valore.racconto)
            }
        }.apply()

    /** I pezzi della home accesi; nessuna scelta vuol dire quelli predefiniti. */
    var riquadriHome: List<RiquadroHome>
        get() = leggiComposizione(prefs.getString(RIQUADRI_HOME, null), RiquadroHome.entries, RiquadroHome.predefiniti)
        set(valore) = prefs.edit().putString(RIQUADRI_HOME, scriviComposizione(valore)).apply()

    companion object {
        private const val TEMA = "tema"
        private const val RIQUADRI_HOME = "home_riquadri"
        // Chiave nuova (v2): quella vecchia partiva da "acceso", e chi non l'aveva mai toccata si ritrovava
// il colore di sistema senza averlo scelto.
private const val COLORE_SISTEMA = "colore_di_sistema_v2"
        // Chiave nuova (2.1): chi aggiorna riparte dal cobalto di Stitch.
        private const val COLORE = "colore_v21"
        private const val CONTO = "conto_predefinito"
        private const val PERIODO = "periodo"
        private const val BLOCCO = "blocco_con_impronta"
        private const val DISPOSITIVO = "id_dispositivo"
        private const val SYNC_CADENZA = "sync_cadenza"
        private const val SYNC_WIFI = "sync_solo_wifi"
        private const val SYNC_AVVIO = "sync_all_avvio"
        private const val SYNC_CHIUSURA = "sync_alla_chiusura"
        private const val SYNC_DOPO_OPERAZIONE = "sync_dopo_operazione"
        private const val SYNC_ULTIMO_GIRO = "sync_ultimo_giro"
        private const val SYNC_ULTIMA_RIUSCITA = "sync_ultima_riuscita"
        private const val SYNC_ULTIMO = "sync_ultimo_automatico"
        private const val SYNC_ULTIMO_OK = "sync_ultimo_automatico_ok"
        private const val SYNC_ULTIMO_TESTO = "sync_ultimo_automatico_testo"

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
            ColorePreferito("#1E3A8A", "Cobalto"),
            ColorePreferito("#3F5BA9", "Blu"),
            ColorePreferito("#2F7A4F", "Verde"),
            ColorePreferito("#B03A47", "Rosso"),
            ColorePreferito("#7A5A3A", "Marrone"),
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

/**
 * Ogni quanto la sincronizzazione parte da sola.
 *
 * Un lavoro periodico e non "dopo ogni salvataggio", che era l'altra strada
 * possibile: segnando otto spese di seguito - come si fa la sera, recuperando
 * la giornata - "dopo ogni salvataggio" vuol dire otto giri di rete uno dietro
 * l'altro, e sul piano gratuito le scritture si contano. Il lavoro periodico
 * le raccoglie e ne fa uno.
 *
 * Un quarto d'ora e' il pavimento che Android accetta per un lavoro periodico:
 * chiedere meno non fa girare piu' spesso, fa solo girare ogni quindici minuti
 * senza dirlo. Qui il minimo e' un'ora apposta, perche' anche quindici minuti
 * su un telefono che sta in tasca tutto il giorno sono novantasei giri per
 * accorgersi di niente.
 */
enum class CadenzaSync(val ore: Int, val etichetta: String, val descrizione: String) {
    MAI(0, "Mai", "Parte solo quando lo chiedi tu"),
    ORA(1, "Ogni ora", "Il computer e il telefono restano quasi allineati"),
    SEI_ORE(6, "Ogni 6 ore", "Quattro giri al giorno: abbastanza per non accorgersene"),
    GIORNO(24, "Una volta al giorno", "Il minimo per non dover pensare a sincronizzare");

    val attiva: Boolean get() = this != MAI

    companion object {
        /**
         * Il valore di partenza e' [MAI], e non e' timidezza: la
         * sincronizzazione va accesa dopo averla vista funzionare almeno una
         * volta a mano, perche' il primo giro puo' fermarsi a chiedere quale
         * dei due archivi tenere - e una domanda del genere non si fa da un
         * lavoro che gira mentre il telefono e' in tasca.
         */
        fun da(nome: String?) = entries.firstOrNull { it.name == nome } ?: MAI
    }
}

/** Com'e' andato un giro partito da solo, come si legge nelle impostazioni. */
data class EsitoSyncAutomatica(
    val quando: Long,
    val riuscita: Boolean,
    /** Gia' scritto in italiano: chi lo mostra non deve ricomporlo. */
    val racconto: String,
)

