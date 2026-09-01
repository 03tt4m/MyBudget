package it.mybudget.android

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import it.mybudget.core.model.Money
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime

/**
 * Come si scrivono importi, date, colori e icone nell'interfaccia.
 *
 * Stanno insieme perche' devono venire uguali dappertutto: una data scritta in
 * due modi diversi in due schermate della stessa app si nota subito.
 */

private val MESI_BREVI = listOf(
    "gen", "feb", "mar", "apr", "mag", "giu",
    "lug", "ago", "set", "ott", "nov", "dic",
)

private val MESI = listOf(
    "gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno",
    "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre",
)

/** 1.234,56 seguito dal simbolo della valuta. */
internal fun importo(minor: Long, valuta: String = "EUR", simbolo: String = "€", decimali: Int = 2): String =
    "${Money(minor, valuta).format(decimali)} $simbolo"

/** Col segno davanti anche quando e' positivo: serve dove il verso e' la notizia. */
internal fun importoConSegno(minor: Long, valuta: String = "EUR", simbolo: String = "€", decimali: Int = 2): String =
    (if (minor > 0) "+" else "") + importo(minor, valuta, simbolo, decimali)

/** 26 ago 2026 */
internal fun dataItaliana(epochDay: Long): String = dataItaliana(LocalDate.fromEpochDays(epochDay.toInt()))

internal fun dataItaliana(data: LocalDate): String =
    "${data.day} ${MESI_BREVI[data.month.ordinal]} ${data.year}"

private val GIORNI_SETTIMANA = listOf(
    "Lunedì", "Martedì", "Mercoledì", "Giovedì", "Venerdì", "Sabato", "Domenica"
)

/** "Oggi · Lunedì 31 ago", "Ieri · Domenica 30 ago", o "Lunedì 24 ago 2026" */
internal fun etichettaGiornoIntelligente(epochDay: Long, oggi: LocalDate): String {
    val diff = epochDay - oggi.toEpochDays()
    val data = LocalDate.fromEpochDays(epochDay.toInt())
    val giornoSettimana = GIORNI_SETTIMANA[data.dayOfWeek.ordinal]
    return when (diff) {
        0L -> "Oggi · $giornoSettimana ${data.day} ${MESI_BREVI[data.month.ordinal]}"
        -1L -> "Ieri · $giornoSettimana ${data.day} ${MESI_BREVI[data.month.ordinal]}"
        else -> "$giornoSettimana ${data.day} ${MESI_BREVI[data.month.ordinal]} ${data.year}"
    }
}

internal fun etichettaGiornoIntelligente(data: LocalDate, oggi: LocalDate): String =
    etichettaGiornoIntelligente(data.toEpochDays().toLong(), oggi)

/** ago 2026, per le etichette di un grafico dove non ci sta altro. */
internal fun meseBreve(data: LocalDate): String =
    "${MESI_BREVI[data.month.ordinal]} ${data.year}"

/** 26 agosto 2026, dove c'e' spazio per scriverlo per esteso. */
internal fun dataEstesa(data: LocalDate): String =
    "${data.day} ${MESI[data.month.ordinal]} ${data.year}"

/** 26/08/2026, il formato che si digita. */
internal fun dataDigitata(data: LocalDate): String =
    "${data.day.pad()}/${(data.month.ordinal + 1).pad()}/${data.year}"

private fun Int.pad() = toString().padStart(2, '0')

/**
 * Legge una data scritta a mano. Restituisce nullo se non e' una data vera,
 * cosi' chi chiama decide cosa dire invece di ritrovarsi il 32 dicembre.
 */
internal fun leggiData(testo: String): LocalDate? {
    val pezzi = testo.trim().split("/", "-", ".").filter { it.isNotBlank() }
    if (pezzi.size != 3) return null
    val giorno = pezzi[0].toIntOrNull() ?: return null
    val mese = pezzi[1].toIntOrNull() ?: return null
    val anno = pezzi[2].toIntOrNull()?.let { if (it < 100) 2000 + it else it } ?: return null
    return runCatching { LocalDate(anno, mese, giorno) }.getOrNull()
}

/**
 * Legge un importo scritto a mano, in centesimi. Accetta sia la virgola sia il
 * punto perche' la tastiera del telefono propone l'una o l'altro a seconda di
 * com'e' configurata.
 */
internal fun leggiImporto(testo: String, valuta: String = "EUR", decimali: Int = 2): Long? =
    if (testo.isBlank()) null
    else runCatching { Money.parse(testo, valuta, decimali).minor }.getOrNull()

/**
 * I nomi delle icone salvate nel database - "bank", "card", "piggy" - e il
 * glifo con cui si disegnano.
 *
 * Nel database va il nome, non il disegno: e' la convenzione con cui nascono i
 * tipi di conto predefiniti ed e' quella con cui l'import ha gia' segnato i
 * venti conti veri. Scriverci dentro un'emoji funzionerebbe fino al giorno in
 * cui si vuole un set di icone disegnate, e allora toccherebbe rileggere ogni
 * riga del database per convertirla.
 */
private val GLIFI = mapOf(
    // conti
    "banknote" to "💶",
    "bank" to "🏦",
    "card" to "💳",
    "card-clock" to "⏱",
    "piggy" to "🐷",
    "globe" to "🌍",
    "shop" to "🛒",
    "chart" to "📈",
    "handshake" to "🤝",
    "wallet" to "👛",
    // categorie, con i nomi che genera tools/genera_default.py
    "cart" to "🛒",
    "cup" to "☕",
    "chip" to "💻",
    "car" to "🚗",
    "scooter" to "🛵",
    "train" to "🚆",
    "plane" to "✈",
    "home" to "🏠",
    "health" to "🩺",
    "cross" to "➕",
    "shirt" to "👕",
    "book" to "📚",
    "play" to "▶",
    "ticket" to "🎫",
    "dumbbell" to "🏋",
    "trophy" to "🏆",
    "scissors" to "✂",
    "family" to "👪",
    "gift" to "🎁",
    "phone" to "📱",
    "percent" to "％",
    "stamp" to "📮",
    "sparkle" to "✨",
    "refund" to "↩",
    "undo" to "↺",
    "question" to "❓",
    "dots" to "⋯",
)

/**
 * I nomi fra cui si sceglie per un conto, nell'ordine in cui si mostrano.
 *
 * E' un sottoinsieme: le icone delle categorie esistono nella stessa tavola
 * perche' il disegno e' lo stesso, ma proporre "dumbbell" per un conto
 * corrente non aiuterebbe nessuno.
 */
internal val ICONE_CONTO: List<String> = listOf(
    "banknote", "bank", "card", "card-clock", "piggy",
    "globe", "shop", "chart", "handshake", "gift", "phone", "wallet",
)

/**
 * I nomi fra cui si sceglie per una categoria: quelli che l'albero predefinito
 * usa gia', piu' qualcuno per le categorie che si aggiungono a mano.
 */
internal val ICONE_CATEGORIA: List<String> = listOf(
    "cart", "cup", "chip", "car", "scooter", "train", "plane", "home",
    "health", "cross", "shirt", "book", "play", "ticket", "dumbbell", "trophy",
    "scissors", "family", "gift", "phone", "percent", "stamp", "sparkle",
    "refund", "undo", "wallet", "bank", "question", "dots",
)

/**
 * Il glifo di un'icona, oppure nullo se il nome non e' fra quelli conosciuti:
 * meglio nessuna icona che la parola "banknote" scritta di fianco al conto.
 */
internal fun glifoIcona(nome: String?): String? = nome?.let { GLIFI[it] }

/**
 * "1 movimento" e non "1 movimenti".
 *
 * Sembra un dettaglio, ma un elenco di tag dove meta' delle righe dicono
 * "1 movimenti" fa sembrare l'app scritta male, che poi e' l'impressione che
 * conta quando i numeri sono i tuoi soldi.
 */
internal fun movimenti(quanti: Int): String =
    if (quanti == 1) "1 movimento" else "$quanti movimenti"

/**
 * Quanto tempo fa e' successa una cosa, in modo grossolano.
 *
 * "Tre ore fa" e non "alle 14:07 del 28 agosto": serve a rispondere a "e'
 * roba fresca?", e a quella domanda l'ora esatta non aggiunge niente. Oltre la
 * settimana si torna alla data, perche' "ventitre giorni fa" nessuno lo
 * converte in una data mentre legge.
 */
internal fun quandoEra(millis: Long, adesso: Long = System.currentTimeMillis()): String {
    val minuti = (adesso - millis) / 60_000
    return when {
        minuti < 2 -> "adesso"
        minuti < 60 -> "$minuti minuti fa"
        minuti < 120 -> "un'ora fa"
        minuti < 24 * 60 -> "${minuti / 60} ore fa"
        minuti < 48 * 60 -> "ieri"
        minuti < 7 * 24 * 60 -> "${minuti / (24 * 60)} giorni fa"
        else -> "il " + dataItaliana(
            kotlin.time.Instant.fromEpochMilliseconds(millis)
                .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date
        )
    }
}

/** I colori salvati sono stringhe "#RRGGBB", come quelle delle categorie. */
internal fun coloreDaHex(hex: String?): Color? = hex
    ?.let { runCatching { Color(it.removePrefix("#").toLong(16) or 0xFF000000) }.getOrNull() }

/**
 * Il verde dei soldi che entrano. Non e' quello del tema: il colore principale
 * cambia con Material You, e "entrata" deve restare verde comunque.
 */
@Composable
internal fun verde(): Color =
    if (isSystemInDarkTheme()) Color(0xFF5CBF8E) else Color(0xFF1E6B49)
