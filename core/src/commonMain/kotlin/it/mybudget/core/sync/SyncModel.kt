package it.mybudget.core.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
    BUDGET("budget", "budgets"),
    SAVINGS_GOAL("savings_goal", "savingsGoals"),
    /** Aggiunta il 2026-11-24: collezione nuova, niente di quello che c'era cambia. */
    TEMPLATE("txn_template", "templates"),
    /** Aggiunta il 2026-11-25 (2.0): tipo di spesa e obiettivo delle categorie, collezione nuova. */
    CATEGORY_PLAN("category_plan", "categoryPlans"),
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
    /**
     * L'istante che il **server** ha messo su questo documento, come lo ha
     * scritto lui.
     *
     * Nullo su un record che sta andando verso il server: e' il server a
     * deciderlo, e chi scrive non lo sa finche' non rilegge. Valorizzato su
     * tutto quello che arriva, ed e' li' che serve - e' il segnalibro delle
     * letture, l'unico orologio su cui due dispositivi concordano per
     * costruzione.
     *
     * E' una stringa e non un numero apposta: Firestore lo da' con i
     * nanosecondi, e riscriverlo in millisecondi per rimandarlo indietro come
     * cursore salterebbe o ripeterebbe delle righe al confine di un lotto.
     */
    val serverAt: String? = null,
)

/**
 * Fin dove si e' arrivati, come **posizione** e non come istante.
 *
 * E' la correzione del difetto che perdeva dati in silenzio: con il solo
 * istante, due righe scritte nello stesso millisecondo si nascondono a vicenda
 * - la prima porta il segnalibro a quel millisecondo, e le altre non sono piu'
 * "dopo" niente. L'importatore scrive tutte e duemilaquattrocento le righe
 * dello storico con lo stesso istante, quindi non e' un caso raro: e' il primo
 * giro vero.
 *
 * [quale] fa da spareggio a parita' di [quando]. Vuoto vuol dire "dall'inizio":
 * un identificatore e' sempre maggiore della stringa vuota.
 */
data class Posizione(val quando: Long, val quale: String) {
    companion object {
        val dallInizio = Posizione(0L, "")
    }
}

/**
 * Lo stesso, ma per le letture: la posizione la detta il server.
 *
 * [serverAt] e' l'istante che ha messo lui, [id] il documento a cui apparteneva.
 * Nullo vuol dire dall'inizio.
 */
data class CursoreServer(val serverAt: String, val id: String)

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

    /**
     * Scrive più documenti in un'unica transazione/richiesta batch dove supportato.
     */
    suspend fun scriviLotto(ledgerId: String, records: List<SyncRecord>): SyncCall<Unit> =
        if (records.isEmpty()) SyncCall.Ok(Unit)
        else {
            var ultimoErrore: SyncCall.Errore? = null
            for (r in records) {
                when (val res = scrivi(ledgerId, r)) {
                    is SyncCall.Ok -> Unit
                    is SyncCall.Errore -> {
                        ultimoErrore = res
                        if (res.recuperabile) return res
                    }
                }
            }
            ultimoErrore ?: SyncCall.Ok(Unit)
        }

    /**
     * I documenti che vengono **dopo** [dopo], nell'ordine deciso dal server.
     *
     * Non "cambiati dopo un istante": scorrere per istante salta le righe che
     * lo condividono, e con due orologi che non concordano salta anche quelle
     * scritte dal dispositivo indietro. Qui si scorre per posizione, e la
     * posizione la assegna il server - che e' l'unico orologio su cui i due
     * dispositivi sono d'accordo senza doversi parlare.
     *
     * @param dopo nullo per cominciare dal principio.
     */
    suspend fun cambiate(
        ledgerId: String,
        entity: SyncEntity,
        dopo: CursoreServer?,
        limite: Int,
    ): SyncCall<List<SyncRecord>>
}

/**
 * Le pagine di [entity] sul server da [da] in poi, una richiesta per pagina.
 *
 * Il modo di scorrere sta qui una volta sola, per la sincronizzazione e per la
 * verifica. Si ferma alla pagina corta, a [pagineMassime], o a un documento
 * senza posizione del server: ripartire dal principio rileggerebbe tutto.
 */
suspend fun SyncTransport.pagine(
    ledgerId: String,
    entity: SyncEntity,
    da: CursoreServer?,
    lotto: Int,
    pagineMassime: Int = Int.MAX_VALUE,
): SyncCall<List<List<SyncRecord>>> {
    val pagine = mutableListOf<List<SyncRecord>>()
    var cursore = da
    while (pagine.size < pagineMassime) {
        val pagina = when (val r = cambiate(ledgerId, entity, cursore, lotto)) {
            is SyncCall.Ok -> r.value
            is SyncCall.Errore -> return r
        }
        if (pagina.isEmpty()) break
        pagine += pagina
        if (pagina.size < lotto) break
        val ultimo = pagina.last()
        cursore = ultimo.serverAt?.let { CursoreServer(it, ultimo.id) } ?: break
    }
    return SyncCall.Ok(pagine)
}

/** Tutte le righe locali di questo tipo, a lotti di [lotto]. */
fun SyncAdapter.tutte(lotto: Int): List<SyncRecord> {
    val tutte = mutableListOf<SyncRecord>()
    var dopo = Posizione.dallInizio
    while (true) {
        val pagina = cambiate(dopo, lotto)
        tutte += pagina
        if (pagina.size < lotto) break
        val ultimo = pagina.last()
        dopo = Posizione(ultimo.updatedAt, ultimo.id)
    }
    return tutte
}

/**
 * [SyncRecord] e [SyncValue] come si salvano quando un record differito va
 * messo da parte, e da come si rileggono per ritentarlo.
 *
 * Non e' [comeJson]: quello e' un formato da **mostrare**, non da rileggere -
 * qui invece il giro completo serve davvero, quindi passa da kotlinx invece
 * che da una stringa scritta a mano.
 */
@Serializable
sealed interface SyncValueDto {
    @Serializable
    @SerialName("testo")
    data class Testo(val v: String) : SyncValueDto

    @Serializable
    @SerialName("numero")
    data class Numero(val v: Long) : SyncValueDto

    @Serializable
    @SerialName("booleano")
    data class Booleano(val v: Boolean) : SyncValueDto

    @Serializable
    @SerialName("decimale")
    data class Decimale(val v: Double) : SyncValueDto

    @Serializable
    @SerialName("niente")
    data object Niente : SyncValueDto

    @Serializable
    @SerialName("elenco")
    data class Elenco(val v: List<Map<String, SyncValueDto>>) : SyncValueDto
}

@Serializable
data class SyncRecordDto(
    val entity: String,
    val id: String,
    val updatedAt: Long,
    val deleted: Boolean,
    val fields: Map<String, SyncValueDto>,
    val serverAt: String? = null,
)

private fun SyncValue.aDto(): SyncValueDto = when (this) {
    is SyncValue.Testo -> SyncValueDto.Testo(value)
    is SyncValue.Numero -> SyncValueDto.Numero(value)
    is SyncValue.Booleano -> SyncValueDto.Booleano(value)
    is SyncValue.Decimale -> SyncValueDto.Decimale(value)
    SyncValue.Niente -> SyncValueDto.Niente
    is SyncValue.Elenco -> SyncValueDto.Elenco(values.map { riga -> riga.mapValues { it.value.aDto() } })
}

private fun SyncValueDto.aValore(): SyncValue = when (this) {
    is SyncValueDto.Testo -> SyncValue.Testo(v)
    is SyncValueDto.Numero -> SyncValue.Numero(v)
    is SyncValueDto.Booleano -> SyncValue.Booleano(v)
    is SyncValueDto.Decimale -> SyncValue.Decimale(v)
    SyncValueDto.Niente -> SyncValue.Niente
    is SyncValueDto.Elenco -> SyncValue.Elenco(v.map { riga -> riga.mapValues { it.value.aValore() } })
}

fun SyncRecord.aDto() = SyncRecordDto(
    entity = entity.code,
    id = id,
    updatedAt = updatedAt,
    deleted = deleted,
    fields = fields.mapValues { it.value.aDto() },
    serverAt = serverAt,
)

/** Nullo se l'entita' non si riconosce piu' - uno strumento tolto da una versione successiva. */
fun SyncRecordDto.aRecord(): SyncRecord? {
    val ent = SyncEntity.from(entity) ?: return null
    return SyncRecord(
        entity = ent,
        id = id,
        updatedAt = updatedAt,
        deleted = deleted,
        fields = fields.mapValues { it.value.aValore() },
        serverAt = serverAt,
    )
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

    /**
     * Le righe che vengono dopo [dopo], dalla piu' vecchia.
     *
     * La posizione e' una coppia e non un istante, e la ragione e' in
     * [Posizione]: a parita' di millisecondo decide l'identificatore.
     */
    fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord>

    /** Quando e' stata toccata l'ultima volta la riga locale con questo id, se c'e'. */
    fun quandoLocale(id: String): Long?

    /** La riga locale com'e' adesso, per poterla conservare se perde un confronto. */
    fun leggi(id: String): SyncRecord?

    /**
     * Scrive quello che e' arrivato dal server, sovrascrivendo.
     *
     * @return `false` quando il record punta a qualcosa che non esiste ancora
     *   in locale (una riga di movimento, una persona, un credito) e non si e'
     *   potuto scrivere: il motore lo mette da parte e riprova ai giri
     *   successivi, invece di perderlo. `true` in ogni altro caso, compreso
     *   quello - il piu' comune - in cui non c'e' nessun prerequisito da
     *   aspettare.
     * @param seManca cosa fare di un riferimento facoltativo che qui non c'e':
     *   di norma si aspetta; il motore chiede di azzerarlo solo quando ha
     *   aspettato abbastanza (vedi [SeMancaRiferimento]).
     */
    fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento = SeMancaRiferimento.ASPETTA): Boolean
}

/**
 * Cosa fa [SyncAdapter.scrivi] con un riferimento facoltativo (categoria,
 * persona, tag, madre...) che punta a una riga non presente in locale.
 *
 * I riferimenti obbligatori (il conto di una riga, la persona di un credito)
 * aspettano sempre: azzerarli cambierebbe il significato del dato.
 */
enum class SeMancaRiferimento {
    /** Non scrive e restituisce `false`: il motore ritenta al giro dopo. */
    ASPETTA,

    /**
     * Scrive con il riferimento a nullo. Il motore lo usa dopo troppi giri
     * a vuoto (TENTATIVI_MASSIMI in [SyncEngine]), e conserva il documento
     * originale fra i conflitti: meglio un movimento senza categoria che un
     * movimento che non arriva mai.
     */
    AZZERA,
}
