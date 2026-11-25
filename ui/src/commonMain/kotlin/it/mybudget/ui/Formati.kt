package it.mybudget.ui

import androidx.compose.ui.graphics.Color
import it.mybudget.core.model.Money
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Come si scrivono importi, date, colori e icone nell'interfaccia, uguale sul
 * telefono e sul computer.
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

private val GIORNI_SETTIMANA = listOf(
    "Lunedì", "Martedì", "Mercoledì", "Giovedì", "Venerdì", "Sabato", "Domenica"
)

/** 1.234,56 seguito dal simbolo della valuta. */
fun importo(minor: Long, valuta: String = "EUR", simbolo: String = "€", decimali: Int = 2): String =
    "${Money(minor, valuta).format(decimali)} $simbolo"

/** Col segno davanti anche quando e' positivo: serve dove il verso e' la notizia. */
fun importoConSegno(minor: Long, valuta: String = "EUR", simbolo: String = "€", decimali: Int = 2): String =
    (if (minor > 0) "+" else "") + importo(minor, valuta, simbolo, decimali)

/** 26 ago 2026 */
fun dataItaliana(epochDay: Long): String = dataItaliana(LocalDate.fromEpochDays(epochDay.toInt()))

fun dataItaliana(data: LocalDate): String =
    "${data.day} ${MESI_BREVI[data.month.ordinal]} ${data.year}"

/** "Oggi · Lunedì 31 ago", "Ieri · Domenica 30 ago", o "Lunedì 24 ago 2026" */
fun etichettaGiornoIntelligente(epochDay: Long, oggi: LocalDate): String {
    val diff = epochDay - oggi.toEpochDays()
    val data = LocalDate.fromEpochDays(epochDay.toInt())
    val giornoSettimana = GIORNI_SETTIMANA[data.dayOfWeek.ordinal]
    return when (diff) {
        0L -> "Oggi · $giornoSettimana ${data.day} ${MESI_BREVI[data.month.ordinal]}"
        -1L -> "Ieri · $giornoSettimana ${data.day} ${MESI_BREVI[data.month.ordinal]}"
        else -> "$giornoSettimana ${data.day} ${MESI_BREVI[data.month.ordinal]} ${data.year}"
    }
}

fun etichettaGiornoIntelligente(data: LocalDate, oggi: LocalDate): String =
    etichettaGiornoIntelligente(data.toEpochDays().toLong(), oggi)

/** ago 2026, per le etichette di un grafico dove non ci sta altro. */
fun meseBreve(data: LocalDate): String =
    "${MESI_BREVI[data.month.ordinal]} ${data.year}"

/** 26 agosto 2026, dove c'e' spazio per scriverlo per esteso. */
fun dataEstesa(data: LocalDate): String =
    "${data.day} ${MESI[data.month.ordinal]} ${data.year}"

/** 26/08/2026, il formato che si digita. */
fun dataDigitata(data: LocalDate): String =
    "${data.day.pad()}/${(data.month.ordinal + 1).pad()}/${data.year}"

private fun Int.pad() = toString().padStart(2, '0')

/**
 * Legge una data scritta a mano. Nullo se non e' una data vera, cosi' chi
 * chiama decide cosa dire invece di ritrovarsi il 32 dicembre.
 *
 * Accetta la data intera (26/08/2026, 26-08-26), giorno e mese (26/08, anno
 * corrente) o il solo giorno (26, mese e anno correnti).
 */
fun leggiData(
    testo: String,
    annoDefault: Int = it.mybudget.core.home.oggi().year,
    meseDefault: Int = it.mybudget.core.home.oggi().month.ordinal + 1,
): LocalDate? {
    val pezzi = testo.trim().split("/", "-", ".").filter { it.isNotBlank() }
    val numeri = pezzi.map { it.toIntOrNull() ?: return null }
    val (giorno, mese, anno) = when (numeri.size) {
        1 -> Triple(numeri[0], meseDefault, annoDefault)
        2 -> Triple(numeri[0], numeri[1], annoDefault)
        3 -> Triple(numeri[0], numeri[1], numeri[2].let { if (it < 100) 2000 + it else it })
        else -> return null
    }
    return runCatching { LocalDate(anno, mese, giorno) }.getOrNull()
}

/**
 * Legge un importo scritto a mano, in centesimi. Accetta virgola e punto (la
 * tastiera del telefono propone l'una o l'altro) e semplici conti come
 * "10+2,50".
 */
fun leggiImporto(testo: String, valuta: String = "EUR", decimali: Int = 2): Long? =
    it.mybudget.core.txn.valutaEspressione(testo, valuta, decimali)

/**
 * "1 movimento" e non "1 movimenti": un elenco dove meta' delle righe dicono
 * "1 movimenti" fa sembrare l'app scritta male.
 */
fun movimenti(quanti: Int): String =
    if (quanti == 1) "1 movimento" else "$quanti movimenti"

/**
 * Quanto tempo fa e' successa una cosa, in modo grossolano: "tre ore fa" e non
 * l'ora esatta. Oltre la settimana si torna alla data.
 */
fun quandoEra(millis: Long, adesso: Long = Clock.System.now().toEpochMilliseconds()): String {
    val minuti = (adesso - millis) / 60_000
    return when {
        minuti < 2 -> "adesso"
        minuti < 60 -> "$minuti minuti fa"
        minuti < 120 -> "un'ora fa"
        minuti < 24 * 60 -> "${minuti / 60} ore fa"
        minuti < 48 * 60 -> "ieri"
        minuti < 7 * 24 * 60 -> "${minuti / (24 * 60)} giorni fa"
        else -> "il " + dataItaliana(
            Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault()).date
        )
    }
}

/** I colori salvati sono stringhe "#RRGGBB", come quelle delle categorie. */
fun coloreDaHex(hex: String?): Color? = hex
    ?.let { runCatching { Color(it.removePrefix("#").toLong(16) or 0xFF000000) }.getOrNull() }

/** I colori fra cui si sceglie per conti, categorie e tag, e la tavolozza di riserva. */
val COLORI = listOf(
    "#E8544A", "#E88B4A", "#E8C64A", "#7FB84A", "#4AB88F",
    "#4A9BE8", "#2AA198", "#9C6B3F", "#8A8F98", "#5A6472",
)

/**
 * I nomi delle icone salvate nel database - "bank", "card", "piggy" - e il
 * glifo con cui si disegnano. Nel database va il nome, non il disegno: e' la
 * convenzione con cui nascono i tipi di conto predefiniti e quella con cui
 * l'import ha gia' segnato i conti veri.
 */
private val GLIFI = mapOf(
    // conti
    "banknote" to "💶", "bank" to "🏦", "card" to "💳", "card-clock" to "⏱",
    "piggy" to "🐷", "globe" to "🌍", "shop" to "🛒", "chart" to "📈",
    "handshake" to "🤝", "wallet" to "👛",
    // categorie, con i nomi che genera tools/genera_default.py
    "cart" to "🛒", "cup" to "☕", "chip" to "💻", "car" to "🚗", "scooter" to "🛵",
    "train" to "🚆", "plane" to "✈", "home" to "🏠", "health" to "🩺", "cross" to "➕",
    "shirt" to "👕", "book" to "📚", "play" to "▶", "ticket" to "🎫", "dumbbell" to "🏋",
    "trophy" to "🏆", "scissors" to "✂", "family" to "👪", "gift" to "🎁", "phone" to "📱",
    "percent" to "％", "stamp" to "📮", "sparkle" to "✨", "refund" to "↩", "undo" to "↺",
    "question" to "❓", "dots" to "⋯",
)

/** Le icone fra cui si sceglie per un conto: "dumbbell" per un conto corrente non aiuta nessuno. */
val ICONE_CONTO: List<String> = listOf(
    "banknote", "bank", "card", "card-clock", "piggy",
    "globe", "shop", "chart", "handshake", "gift", "phone", "wallet",
)

/** Le icone fra cui si sceglie per una categoria. */
val ICONE_CATEGORIA: List<String> = listOf(
    "cart", "cup", "chip", "car", "scooter", "train", "plane", "home",
    "health", "cross", "shirt", "book", "play", "ticket", "dumbbell", "trophy",
    "scissors", "family", "gift", "phone", "percent", "stamp", "sparkle",
    "refund", "undo", "wallet", "bank", "question", "dots",
)

/** Il glifo di un'icona, o nullo se il nome non e' conosciuto: meglio nessuna icona che la parola "banknote". */
fun glifoIcona(nome: String?): String? = nome?.let { GLIFI[it] }

/**
 * Come si chiama un movimento in un elenco: la sua nota. Un giroconto dice
 * sempre di esserlo ("Giroconto", o "Giroconto: nota"), perche' un
 * "(senza nota)" fra le spese non fa capire che i soldi sono solo passati da
 * un conto all'altro.
 */
fun titoloMovimento(nota: String?, tipo: it.mybudget.core.model.TxnKind, ripiego: String? = null): String {
    val testo = nota?.trim()?.takeIf { it.isNotEmpty() }
    if (tipo == it.mybudget.core.model.TxnKind.TRANSFER) return if (testo == null) "Giroconto" else "Giroconto: $testo"
    return testo ?: ripiego ?: "(senza nota)"
}

/** Vedi [titoloMovimento]. */
fun it.mybudget.core.home.TxnRow.titolo(ripiego: String? = null): String = titoloMovimento(note, kind, ripiego)
