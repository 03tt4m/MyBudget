package it.mybudget.core.sync

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Firestore via REST.
 *
 * Non c'e' l'SDK: su Windows non esiste, e tenerne uno solo su Android
 * vorrebbe dire scrivere due volte la stessa sincronizzazione con due modelli
 * di errore diversi. Le API REST sono le stesse da tutte e due le parti, e il
 * motore che ci sta sopra non deve sapere da dove sta girando.
 *
 * I valori sono tipati uno per uno e non "un JSON qualunque": Firestore
 * restituisce gli interi come stringhe, e un importo in centesimi che passa da
 * `1250` a `"1250"` e poi a `1250.0` e' il modo in cui, dopo tre giri, un conto
 * non torna piu'.
 */
class FirestoreClient(
    private val projectId: String,
    private val http: HttpClient,
    /** Il token valido del momento, rinnovato da chi lo gestisce. */
    private val token: suspend () -> String?,
) : SyncTransport {

    private val base: String
        get() = "https://firestore.googleapis.com/v1/projects/$projectId/" +
            "databases/(default)/documents"

    /**
     * Lo stesso percorso ma senza il prefisso della chiamata: e' cosi' che
     * Firestore nomina i documenti dentro il corpo delle richieste, ed e' la
     * forma che vogliono sia `update.name` sia il `referenceValue` di un
     * cursore. Sbagliarla non da' un errore: da' zero risultati.
     */
    private val radice: String
        get() = "projects/$projectId/databases/(default)/documents"

    /**
     * Scrive un documento, creandolo se non c'e'.
     *
     * `PATCH` e non `POST`: l'identificatore lo decidiamo noi ed e' gia' quello
     * della riga locale. Lasciarlo scegliere al server vorrebbe dire tenere due
     * identita' per la stessa cosa e una tabella per farle combaciare.
     */
    override suspend fun scrivi(ledgerId: String, record: SyncRecord): SyncCall<Unit> = provando {
        val percorso = "$radice/ledgers/$ledgerId/${record.entity.collection}/${record.id}"
        val corpo = buildJsonObject {
            put("writes", buildJsonArray {
                add(buildJsonObject {
                    put("update", buildJsonObject {
                        put("name", percorso)
                        put("fields", documentoDa(record)["fields"]!!)
                    })
                    // Il campo che il server si scrive da solo. E' la ragione
                    // per cui questa non e' piu' una `PATCH`: le trasformazioni
                    // esistono solo su `:commit`, e senza di loro l'unico
                    // istante disponibile sarebbe quello dell'orologio di
                    // questo dispositivo - cioe' un orologio che non concorda
                    // con quello dell'altro, che e' esattamente il difetto da
                    // cui viene tutto questo.
                    put("updateTransforms", buildJsonArray {
                        add(buildJsonObject {
                            put("fieldPath", CAMPO_SERVER)
                            put("setToServerValue", "REQUEST_TIME")
                        })
                    })
                })
            })
        }

        val risposta = http.post("$base:commit") {
            autorizza()
            contentType(ContentType.Application.Json)
            setBody(corpo)
        }
        esito(risposta) { }
    }

    /**
     * I documenti che vengono **dopo** [dopo], nell'ordine del server.
     *
     * Si scorre per posizione e non per istante, ed e' la correzione del
     * difetto che perdeva dati in silenzio. `orderBy server_at, __name__` piu'
     * un cursore fa due cose che il vecchio `updated_at >` non faceva:
     *
     *   * l'ordine ha uno spareggio, quindi due documenti scritti nello stesso
     *     istante non si nascondono a vicenda al confine di un lotto;
     *   * l'istante lo mette il server, quindi due dispositivi con l'orologio
     *     sfasato scorrono comunque la stessa fila. Con l'`updated_at` del
     *     client, quello indietro scriveva documenti "prima" di un segnalibro
     *     gia' preso, e nessuno li leggeva piu'.
     *
     * Il filtro resta sul server: chiedere tutto e scartare in locale vorrebbe
     * dire pagare una lettura per ogni documento a ogni giro, e sul piano
     * gratuito le letture sono cinquantamila al giorno. Il limite c'e' perche'
     * il primo giro dopo l'import sono duemilaquattrocento movimenti.
     *
     * L'ordinamento su un campo solo piu' `__name__` sta dentro gli indici che
     * Firestore costruisce da solo: non serve dichiararne uno composto.
     *
     * **Un documento senza `server_at` non compare**, perche' un `orderBy`
     * salta i documenti a cui il campo manca. Ce l'hanno tutti quelli scritti
     * da [scrivi]; se un giorno ne comparisse uno da un'altra parte, andrebbe
     * toccato una volta per farlo entrare in fila.
     */
    override suspend fun cambiate(
        ledgerId: String,
        entity: SyncEntity,
        dopo: CursoreServer?,
        limite: Int,
    ): SyncCall<List<SyncRecord>> = provando {
        val query = buildJsonObject {
            put("structuredQuery", buildJsonObject {
                put("from", buildJsonArray {
                    add(buildJsonObject { put("collectionId", entity.collection) })
                })
                put("orderBy", buildJsonArray {
                    add(ordinaPer(CAMPO_SERVER))
                    // Lo spareggio: a parita' di istante decide il nome del
                    // documento. Senza, l'ordine fra due documenti scritti
                    // insieme non e' definito, e un cursore su un ordine non
                    // definito salta delle righe.
                    add(ordinaPer("__name__"))
                })
                if (dopo != null) {
                    put("startAt", buildJsonObject {
                        put("values", buildJsonArray {
                            add(buildJsonObject { put("timestampValue", dopo.serverAt) })
                            add(buildJsonObject {
                                put(
                                    "referenceValue",
                                    "$radice/ledgers/$ledgerId/${entity.collection}/${dopo.id}",
                                )
                            })
                        })
                        // `before = false` vuol dire "dopo questo, escluso":
                        // con true si rileggerebbe ogni volta l'ultimo del
                        // lotto precedente, e su un lotto pieno di documenti
                        // con lo stesso istante non si avanzerebbe mai.
                        put("before", false)
                    })
                }
                put("limit", limite)
            })
        }

        val risposta = http.post("$base/ledgers/$ledgerId:runQuery") {
            autorizza()
            contentType(ContentType.Application.Json)
            setBody(query)
        }
        esito(risposta) { testo ->
            val elementi = runCatching { json.parseToJsonElement(testo).jsonArray }
                .getOrElse { JsonArray(emptyList()) }
            elementi.mapNotNull { elemento ->
                // Una risposta senza `document` e' il segnaposto che Firestore
                // manda quando non ha trovato niente: non e' un errore.
                val documento = elemento.jsonObject["document"]?.jsonObject ?: return@mapNotNull null
                recordDa(entity, documento)
            }
        }
    }

    private fun ordinaPer(campo: String): JsonObject = buildJsonObject {
        put("field", buildJsonObject { put("fieldPath", campo) })
        put("direction", "ASCENDING")
    }

    /**
     * Quale registro usa questo account, se qualcuno l'ha gia' detto.
     *
     * Serve perche' il registro nasce **prima** dell'accesso: l'app funziona
     * subito e chiede l'account dopo, quindi telefono e computer si creano
     * ognuno il proprio con un identificatore casuale. Senza un posto dove
     * scrivere "il registro di questo account e' quello", i due non si
     * troverebbero mai: ognuno spedirebbe in una cartella sua e vedrebbe
     * sincronizzazioni perfettamente riuscite che non portano niente.
     *
     * @return l'identificatore, oppure nullo se nessun dispositivo l'ha ancora
     *   registrato - il che vuol dire che il primo ad arrivare decide.
     */
    suspend fun registroDellAccount(uid: String): SyncCall<String?> = provando {
        val risposta = http.get("$base/userIndex/$uid") { autorizza() }
        // Non c'e' ancora: e' il primo accesso, non un errore.
        if (risposta.status.value == 404) return@provando SyncCall.Ok(null)
        esito(risposta) { testo ->
            runCatching {
                json.parseToJsonElement(testo).jsonObject["fields"]?.jsonObject
                    ?.get("ledger_id")?.jsonObject
                    ?.get("stringValue")?.jsonPrimitive?.content
            }.getOrNull()
        }
    }

    /** Dice che il registro di questo account e' quello. */
    suspend fun registraIlRegistro(
        uid: String,
        ledgerId: String,
        adesso: Long,
    ): SyncCall<Unit> = provando {
        val risposta = http.patch("$base/userIndex/$uid") {
            autorizza()
            parameter("updateMask.fieldPaths", "ledger_id")
            parameter("updateMask.fieldPaths", "updated_at")
            contentType(ContentType.Application.Json)
            setBody(
                documento(
                    mapOf(
                        "ledger_id" to SyncValue.Testo(ledgerId),
                        "updated_at" to SyncValue.Numero(adesso),
                    )
                )
            )
        }
        esito(risposta) { }
    }

    /**
     * Quando il registro e' stato svuotato dappertutto, secondo il server.
     *
     * Nullo vuol dire mai. E' una lettura sola per giro, ed e' il prezzo intero
     * della propagazione: chi svuota sposta un istante su un documento, e tutti
     * gli altri se ne accorgono da qui.
     */
    suspend fun quandoSvuotato(ledgerId: String): SyncCall<Long?> = provando {
        val risposta = http.get("$base/ledgers/$ledgerId") { autorizza() }
        if (risposta.status.value == 404) return@provando SyncCall.Ok(null)
        esito(risposta) { testo ->
            runCatching {
                json.parseToJsonElement(testo).jsonObject["fields"]?.jsonObject
                    ?.get("wiped_at")?.jsonObject
                    ?.get("integerValue")?.jsonPrimitive?.content?.toLongOrNull()
            }.getOrNull()
        }
    }

    /**
     * Dice a tutti i dispositivi di svuotarsi.
     *
     * **Una scrittura sola.** L'alternativa era cancellare i documenti uno per
     * uno - duemilaseicento richieste per l'archivio di adesso - e non avrebbe
     * nemmeno funzionato: un documento che sparisce non si propaga, perche'
     * l'altro dispositivo ha ancora le sue righe, non vede cambiare niente, e
     * alla prima modifica le rimanda su.
     *
     * I documenti vecchi restano sul server e diventano invisibili: hanno tutti
     * un `server_at` precedente, e ogni dispositivo riparte da questo istante.
     * Si possono cancellare con calma, o lasciare li' - duemilaquattrocento
     * documenti minuscoli dentro un giga.
     *
     * `PATCH` con la maschera su un campo solo: senza, riscriverebbe il
     * documento intero e cancellerebbe `owner_uid`, che e' il campo su cui le
     * regole decidono chi puo' toccare questo registro.
     */
    suspend fun segnaSvuotato(ledgerId: String, quando: Long): SyncCall<Unit> = provando {
        val risposta = http.patch("$base/ledgers/$ledgerId") {
            autorizza()
            parameter("updateMask.fieldPaths", "wiped_at")
            parameter("updateMask.fieldPaths", "updated_at")
            contentType(ContentType.Application.Json)
            setBody(
                documento(
                    mapOf(
                        "wiped_at" to SyncValue.Numero(quando),
                        "updated_at" to SyncValue.Numero(quando),
                    )
                )
            )
        }
        esito(risposta) { }
    }

    /**
     * Registra il documento del registro e l'iscrizione di chi lo possiede.
     *
     * **`PATCH` con la maschera, qui pure.** Senza, ogni chiamata riscrive
     * l'intero documento del registro con solo questi tre campi - e la
     * chiamata parte a ogni avvio dell'app, non una volta sola (il
     * `registroPreparatoPer` che la salta e' in memoria, e sparisce con
     * l'applicazione). Un `wiped_at` scritto da [segnaSvuotato] un minuto
     * prima verrebbe cancellato dal primo riavvio successivo di un
     * dispositivo qualunque - anche di quello che ha appena svuotato - e da
     * quel momento ogni altro dispositivo, non trovando piu' niente da
     * onorare, continuerebbe a risincronizzare i documenti vecchi come se lo
     * svuotamento non fosse mai successo. E' esattamente il "cancella tutto
     * ovunque non svuota niente" segnalato da chi usa l'app.
     */
    suspend fun preparaRegistro(
        ledgerId: String,
        nome: String,
        uid: String,
        email: String,
        adesso: Long,
    ): SyncCall<Unit> = provando {
        val registro = http.patch("$base/ledgers/$ledgerId") {
            autorizza()
            parameter("updateMask.fieldPaths", "name")
            parameter("updateMask.fieldPaths", "owner_uid")
            parameter("updateMask.fieldPaths", "updated_at")
            contentType(ContentType.Application.Json)
            setBody(
                documento(
                    mapOf(
                        "name" to SyncValue.Testo(nome),
                        // Il nome del campo non e' negoziabile: le regole
                        // controllano owner_uid, e con un altro nome la
                        // creazione viene rifiutata senza spiegare perche'.
                        "owner_uid" to SyncValue.Testo(uid),
                        "updated_at" to SyncValue.Numero(adesso),
                    )
                )
            )
        }
        val primo = esito<Unit>(registro) { }
        if (primo is SyncCall.Errore) return@provando primo

        val membro = http.patch("$base/ledgers/$ledgerId/members/$uid") {
            autorizza()
            parameter("updateMask.fieldPaths", "role")
            parameter("updateMask.fieldPaths", "email")
            parameter("updateMask.fieldPaths", "updated_at")
            contentType(ContentType.Application.Json)
            setBody(
                documento(
                    mapOf(
                        "role" to SyncValue.Testo("owner"),
                        "email" to SyncValue.Testo(email),
                        "updated_at" to SyncValue.Numero(adesso),
                    )
                )
            )
        }
        esito(membro) { }
    }

    // ------------------------------------------------------------- i pezzi

    private fun io.ktor.client.request.HttpRequestBuilder.autorizza() {
        tokenCorrente?.let { header(HttpHeaders.Authorization, "Bearer $it") }
    }

    /**
     * Il token si legge una volta per chiamata e si tiene qui: leggerlo dentro
     * il costruttore della richiesta vorrebbe dire una funzione sospesa dentro
     * un blocco che non lo e'.
     */
    private var tokenCorrente: String? = null

    private suspend fun <T> provando(blocco: suspend () -> SyncCall<T>): SyncCall<T> {
        tokenCorrente = token()
        if (tokenCorrente == null) {
            return SyncCall.Errore("Non hai fatto l'accesso.", recuperabile = false)
        }
        return try {
            blocco()
        } catch (e: Throwable) {
            SyncCall.Errore(
                "Non è stato possibile contattare il server. Controlla la connessione.",
                recuperabile = true,
            )
        }
    }

    private suspend fun <T> esito(
        risposta: HttpResponse,
        leggi: (String) -> T,
    ): SyncCall<T> {
        val codice = risposta.status.value
        if (codice in 200..299) {
            return SyncCall.Ok(leggi(risposta.bodyAsText()))
        }
        val corpo = runCatching { risposta.bodyAsText() }.getOrDefault("")
        return SyncCall.Errore(
            traduci(codice, corpo),
            // Un rifiuto delle regole o una richiesta malfatta non migliorano
            // riprovando: insistere brucerebbe il piano gratuito su qualcosa
            // che non passera' mai.
            recuperabile = codice == 429 || codice >= 500,
        )
    }

    private fun traduci(codice: Int, corpo: String): String = when (codice) {
        401, 403 ->
            "Il server ha rifiutato l'accesso a questo registro. Se hai appena " +
                "cambiato account, esci e rientra."
        404 -> "Il registro non esiste ancora sul server."
        429 -> "Troppe richieste per oggi: il piano gratuito ha un limite. Riprova domani."
        in 500..599 -> "Il server ha un problema suo. Riprova fra un po'."
        else -> "Il server ha risposto $codice." + corpo.take(200).let { if (it.isBlank()) "" else " $it" }
    }

    // ---------------------------------------------- documenti avanti e indietro

    private fun documentoDa(record: SyncRecord): JsonObject = documento(
        record.fields +
            mapOf(
                "updated_at" to SyncValue.Numero(record.updatedAt),
                "deleted" to SyncValue.Booleano(record.deleted),
            )
    )

    private fun documento(campi: Map<String, SyncValue>): JsonObject = buildJsonObject {
        put("fields", buildJsonObject {
            campi.forEach { (nome, valore) -> put(nome, valoreJson(valore)) }
        })
    }

    private fun valoreJson(valore: SyncValue): JsonObject = when (valore) {
        // Gli interi come stringa: e' come li vuole Firestore, ed e' anche
        // l'unico modo di non perdere precisione oltre i nove milioni di
        // miliardi - che qui non succede, ma il formato e' quello.
        is SyncValue.Numero -> buildJsonObject { put("integerValue", valore.value.toString()) }
        is SyncValue.Testo -> buildJsonObject { put("stringValue", valore.value) }
        is SyncValue.Booleano -> buildJsonObject { put("booleanValue", valore.value) }
        is SyncValue.Decimale -> buildJsonObject { put("doubleValue", valore.value) }
        SyncValue.Niente -> buildJsonObject { put("nullValue", JsonPrimitive(null as String?)) }
        is SyncValue.Elenco -> buildJsonObject {
            put("arrayValue", buildJsonObject {
                put("values", buildJsonArray {
                    valore.values.forEach { riga ->
                        add(buildJsonObject {
                            put("mapValue", buildJsonObject {
                                put("fields", buildJsonObject {
                                    riga.forEach { (n, v) -> put(n, valoreJson(v)) }
                                })
                            })
                        })
                    }
                })
            })
        }
    }

    private fun recordDa(entity: SyncEntity, documento: JsonObject): SyncRecord? {
        val nome = documento["name"]?.jsonPrimitive?.contentOrNull() ?: return null
        val id = nome.substringAfterLast('/')
        val campi = documento["fields"]?.jsonObject?.let { leggiCampi(it) }.orEmpty()

        return SyncRecord(
            entity = entity,
            id = id,
            updatedAt = campi.numero("updated_at") ?: 0,
            deleted = (campi["deleted"] as? SyncValue.Booleano)?.value ?: false,
            fields = campi - "updated_at" - "deleted" - CAMPO_SERVER,
            // Come l'ha scritto il server, senza reinterpretarlo: e' un
            // cursore, e un cursore riscritto non e' piu' lo stesso posto.
            serverAt = documento["fields"]?.jsonObject?.get(CAMPO_SERVER)
                ?.jsonObject?.get("timestampValue")?.jsonPrimitive?.contentOrNull(),
        )
    }

    private fun leggiCampi(oggetto: JsonObject): Map<String, SyncValue> =
        oggetto.mapValues { (_, elemento) -> leggiValore(elemento.jsonObject) }

    private fun leggiValore(valore: JsonObject): SyncValue = when {
        valore.containsKey("integerValue") ->
            valore["integerValue"]?.jsonPrimitive?.contentOrNull()?.toLongOrNull()
                ?.let { SyncValue.Numero(it) } ?: SyncValue.Niente
        valore.containsKey("stringValue") ->
            valore["stringValue"]?.jsonPrimitive?.contentOrNull()
                ?.let { SyncValue.Testo(it) } ?: SyncValue.Niente
        valore.containsKey("booleanValue") ->
            SyncValue.Booleano(valore["booleanValue"]?.jsonPrimitive?.contentOrNull() == "true")
        valore.containsKey("doubleValue") ->
            valore["doubleValue"]?.jsonPrimitive?.contentOrNull()?.toDoubleOrNull()
                ?.let { SyncValue.Decimale(it) } ?: SyncValue.Niente
        valore.containsKey("arrayValue") -> SyncValue.Elenco(
            valore["arrayValue"]?.jsonObject?.get("values")?.jsonArray.orEmpty()
                .mapNotNull { elemento ->
                    elemento.jsonObject["mapValue"]?.jsonObject?.get("fields")?.jsonObject
                        ?.let { leggiCampi(it) }
                }
        )
        else -> SyncValue.Niente
    }

    private fun JsonPrimitive.contentOrNull(): String? = if (isString || content != "null") content else null

    private companion object {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /**
         * Il campo con l'istante messo dal server.
         *
         * Non e' `updated_at` e non lo sostituisce: quello resta l'ora in cui
         * **l'utente** ha cambiato la cosa, ed e' su quello che si decide chi
         * vince un conflitto. Questo dice in che ordine il **sistema** l'ha
         * saputo, e serve solo a scorrere. Due domande diverse, due campi.
         */
        const val CAMPO_SERVER = "server_at"
    }
}

private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
