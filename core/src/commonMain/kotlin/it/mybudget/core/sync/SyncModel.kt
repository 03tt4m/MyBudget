package it.mybudget.core.sync

/**
 * Che cosa si sincronizza, e dove finisce.
 *
 * I nomi delle collezioni non si scelgono qui: sono gia' scritti uno per uno
 * nelle regole di sicurezza in `firebase/firestore.rules`, e le regole sono
 * l'unica cosa che separa i dati di un utente da quelli di chiunque altro -
 * un nome che non combacia non e' un dato che finisce nel posto sbagliato, e'
 * un dato che viene rifiutato. Cambiarne uno qui vuol dire cambiarlo anche li'.
 *
 * **Le righe di una transazione non hanno una collezione loro**, e non e' una
 * dimenticanza: un movimento con le sue voci e' una cosa sola che deve arrivare
 * tutta o niente. Diviso in tre documenti, una connessione che cade a meta'
 * lascerebbe sull'altro dispositivo mezza spesa - due voci su tre - e i totali
 * dei due dispositivi direbbero cifre diverse senza che niente sembri rotto.
 *
 * L'ordine e' quello in cui si spedisce, e conta: un movimento che arriva prima
 * del conto su cui sta e' un movimento che l'altro dispositivo non sa dove
 * mettere. Si spediscono prima le cose a cui le altre puntano.
 */
enum class SyncEntity(
    /** Come si chiama la tabella locale, e come si scrive nella coda. */
    val code: String,
    /** La collezione dentro `ledgers/{id}`, come da regole. */
    val collection: String,
) {
    ACCOUNT_TYPE("account_type", "accountTypes"),
    CATEGORY("category", "categories"),
    TAG("tag", "tags"),
    PERSON("person", "people"),
    ACCOUNT("account", "accounts"),
    TRANSACTION("txn", "transactions"),
    CLAIM("claim", "claims"),
    CLAIM_SETTLEMENT("claim_settlement", "claimSettlements"),
    RECURRENCE("recurrence", "recurrences"),
    NOTIFICATION_SETTING("notification_setting", "notificationSettings");

    companion object {
        fun from(code: String) = entries.firstOrNull { it.code == code }
    }
}

/**
 * Un valore dentro un documento.
 *
 * Firestore ha un tipo per ogni cosa e non accetta "qualunque JSON": un intero
 * scritto come numero JSON torna indietro come stringa, e un importo in
 * centesimi che passa da `1250` a `"1250"` e poi a `1250.0` e' esattamente il
 * modo in cui, dopo tre sincronizzazioni, un conto non torna piu'.
 *
 * I soldi non hanno un tipo decimale e non lo avranno: sono interi in
 * centesimi, e su cinque anni di movimenti la differenza fra le due cose si
 * vede. [Decimale] esiste per i tassi di cambio, che decimali lo sono davvero.
 */
sealed interface SyncValue {
    data class Testo(val value: String) : SyncValue
    data class Numero(val value: Long) : SyncValue
    data class Booleano(val value: Boolean) : SyncValue

    /**
     * L'unico posto dove servono i decimali sono i tassi di cambio, che stanno
     * nelle righe come sono arrivati dalla banca. I soldi no: quelli sono
     * interi in centesimi, e non passano mai di qui.
     */
    data class Decimale(val value: Double) : SyncValue
    data object Niente : SyncValue

    /** Le righe di una transazione: un elenco di gruppetti di campi. */
    data class Elenco(val values: List<Map<String, SyncValue>>) : SyncValue

    companion object {
        fun di(value: String?) = value?.let { Testo(it) } ?: Niente
        fun di(value: Long?) = value?.let { Numero(it) } ?: Niente
    }
}

/** Legge un campo sapendo gia' che tipo aspettarsi, o il valore di ripiego. */
fun Map<String, SyncValue>.testo(nome: String): String? =
    (this[nome] as? SyncValue.Testo)?.value

fun Map<String, SyncValue>.numero(nome: String): Long? =
    (this[nome] as? SyncValue.Numero)?.value

fun Map<String, SyncValue>.decimale(nome: String): Double? =
    (this[nome] as? SyncValue.Decimale)?.value

fun Map<String, SyncValue>.elenco(nome: String): List<Map<String, SyncValue>> =
    (this[nome] as? SyncValue.Elenco)?.values.orEmpty()

/**
 * Una riga come viaggia, uguale in tutte e due le direzioni.
 *
 * [updatedAt] non e' un campo come gli altri: e' quello su cui si decide chi
 * vince un conflitto e quello su cui il server filtra "cosa e' cambiato da
 * quando ti ho visto l'ultima volta". Sta fuori dai campi apposta, cosi' non lo
 * si puo' dimenticare scrivendo un adattatore nuovo.
 *
 * [deleted] e' la cancellazione logica: un documento cancellato resta e dice di
 * esserlo. Sparendo davvero, l'altro dispositivo non troverebbe niente da
 * propagare e alla sincronizzazione dopo rimanderebbe indietro la riga che si
 * era appena cancellata.
 */
data class SyncRecord(
    val entity: SyncEntity,
    val id: String,
    val updatedAt: Long,
    val deleted: Boolean,
    val fields: Map<String, SyncValue>,
)

/**
 * La riga scritta come si legge, per conservarla quando perde un confronto.
 *
 * Non e' un formato da rileggere ma da **mostrare**: una versione scartata
 * serve a far dire "ah, avevo cambiato la nota" a chi la guarda sei mesi dopo,
 * e per quello un JSON piatto e' piu' utile di qualunque cosa compressa.
 */
fun SyncRecord.comeJson(): String {
    fun valore(v: SyncValue): String = when (v) {
        is SyncValue.Testo -> "\"" + v.value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        is SyncValue.Numero -> v.value.toString()
        is SyncValue.Booleano -> v.value.toString()
        is SyncValue.Decimale -> v.value.toString()
        SyncValue.Niente -> "null"
        is SyncValue.Elenco -> v.values.joinToString(",", "[", "]") { riga ->
            riga.entries.joinToString(",", "{", "}") { "\"${it.key}\":${valore(it.value)}" }
        }
    }
    val campi = (fields + mapOf("updated_at" to SyncValue.Numero(updatedAt)))
        .entries.joinToString(",") { "\"${it.key}\":${valore(it.value)}" }
    return "{$campi}"
}

/** Cosa e' successo a una chiamata. Mai un'eccezione da dimenticarsi di catturare. */
sealed interface SyncCall<out T> {
    data class Ok<T>(val value: T) : SyncCall<T>

    /**
     * @param recuperabile una rete che non c'e' o un server che risponde 500 si
     *   riprovano; un documento rifiutato dalle regole no, e insistere
     *   vorrebbe dire bruciare il piano gratuito su una richiesta che non
     *   passera' mai.
     */
    data class Errore(val messaggio: String, val recuperabile: Boolean) : SyncCall<Nothing>
}

/**
 * Come i documenti vanno e vengono.
 *
 * E' un'interfaccia e non direttamente il client REST perche' il motore e la
 * rete sono due cose che si rompono in modi diversi: la logica - chi vince un
 * conflitto, fin dove avanza un segnalibro - si mette sotto test solo se si
 * puo' rispondere al posto del server.
 */
interface SyncTransport {

    suspend fun scrivi(ledgerId: String, record: SyncRecord): SyncCall<Unit>

    suspend fun cambiate(
        ledgerId: String,
        entity: SyncEntity,
        dopo: Long,
        limite: Int,
    ): SyncCall<List<SyncRecord>>
}

/**
 * Chi sa tradurre una tabella locale in documenti e viceversa.
 *
 * Uno per tipo di dato. Il motore non sa niente di conti e di spese: sa solo
 * chiedere "cosa e' cambiato da questo momento in poi" e dire "scrivi questo".
 * E' quello che permette di aggiungere un tipo nuovo senza toccare il motore, e
 * di mettere il motore sotto test senza un database vero.
 */
interface SyncAdapter {

    val entity: SyncEntity

    /** Le righe cambiate dopo [dopo], dalla piu' vecchia: l'ordine e' il segnalibro. */
    fun cambiate(dopo: Long, limite: Int): List<SyncRecord>

    /** Quando e' stata toccata l'ultima volta la riga locale con questo id, se c'e'. */
    fun quandoLocale(id: String): Long?

    /** La riga locale com'e' adesso, per poterla conservare se perde un confronto. */
    fun leggi(id: String): SyncRecord?

    /** Scrive quello che e' arrivato dal server, sovrascrivendo. */
    fun scrivi(record: SyncRecord)
}
