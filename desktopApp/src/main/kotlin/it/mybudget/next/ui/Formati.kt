package it.mybudget.next.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import it.mybudget.core.model.Money
import kotlinx.datetime.LocalDate

/**
 * Come si scrivono importi, date, colori e icone nell'interfaccia Windows.
 *
 * Lo stesso ruolo di `Formati.kt` su Android, tenuto separato perche' le due
 * interfacce non condividono modulo: qui restano solo le funzioni che servono
 * alla home in modalita' normale.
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

/** 26 ago 2026 */
internal fun dataItaliana(epochDay: Long): String = dataItaliana(LocalDate.fromEpochDays(epochDay.toInt()))

internal fun dataItaliana(data: LocalDate): String =
    "${data.day} ${MESI_BREVI[data.month.ordinal]} ${data.year}"

/** 26 agosto 2026, dove c'e' spazio per scriverlo per esteso. */
internal fun dataEstesa(data: LocalDate): String =
    "${data.day} ${MESI[data.month.ordinal]} ${data.year}"

/** 26/08/2026, il formato che si digita. */
internal fun dataDigitata(data: LocalDate): String =
    "${data.day.toString().padStart(2, '0')}/${(data.month.ordinal + 1).toString().padStart(2, '0')}/${data.year}"

/**
 * Legge una data scritta a mano. Nullo se non e' una data vera.
 * Supporta formati completi (es. 26/08/2026 o 26-08-26), formati brevi giorno/mese
 * (es. 26/08 assumendo l'anno corrente) o anche solo il giorno (es. 26 assumendo mese e anno correnti).
 */
internal fun leggiData(testo: String, annoDefault: Int = it.mybudget.core.home.oggi().year, meseDefault: Int = it.mybudget.core.home.oggi().month.ordinal + 1): LocalDate? {
    val t = testo.trim()
    if (t.isBlank()) return null
    val pezzi = t.split("/", "-", ".").filter { it.isNotBlank() }
    return when (pezzi.size) {
        1 -> {
            val giorno = pezzi[0].toIntOrNull() ?: return null
            runCatching { LocalDate(annoDefault, meseDefault, giorno) }.getOrNull()
        }
        2 -> {
            val giorno = pezzi[0].toIntOrNull() ?: return null
            val mese = pezzi[1].toIntOrNull() ?: return null
            runCatching { LocalDate(annoDefault, mese, giorno) }.getOrNull()
        }
        3 -> {
            val giorno = pezzi[0].toIntOrNull() ?: return null
            val mese = pezzi[1].toIntOrNull() ?: return null
            val anno = pezzi[2].toIntOrNull()?.let { if (it < 100) 2000 + it else it } ?: return null
            runCatching { LocalDate(anno, mese, giorno) }.getOrNull()
        }
        else -> null
    }
}

/**
 * Converte una stringa di importo (es. "12,50" o "10+2.5") in centesimi.
 */
internal fun leggiImporto(testo: String, valuta: String = "EUR", decimali: Int = 2): Long? =
    it.mybudget.core.txn.valutaEspressione(testo, valuta, decimali)

/** ago 2026, per le etichette di un grafico dove non ci sta altro. */
internal fun meseBreve(data: LocalDate): String =
    "${MESI_BREVI[data.month.ordinal]} ${data.year}"

/**
 * "1 movimento" e non "1 movimenti".
 */
internal fun movimenti(quanti: Int): String =
    if (quanti == 1) "1 movimento" else "$quanti movimenti"

/** I colori salvati sono stringhe "#RRGGBB", come quelle delle categorie. */
internal fun coloreDaHex(hex: String?): Color? = hex
    ?.let { runCatching { Color(it.removePrefix("#").toLong(16) or 0xFF000000) }.getOrNull() }

/**
 * Il verde dei soldi che entrano. Non e' quello del tema: il colore principale
 * cambia col tema di Windows, e "entrata" deve restare verde comunque.
 */
@Composable
internal fun verde(): Color =
    if (isSystemInDarkTheme()) Color(0xFF5CBF8E) else Color(0xFF1E6B49)

/** I colori fra cui si sceglie per conti, categorie e tag, e la tavolozza di riserva. */
internal val COLORI = listOf(
    "#E8544A", "#E88B4A", "#E8C64A", "#7FB84A", "#4AB88F",
    "#4A9BE8", "#2AA198", "#9C6B3F", "#8A8F98", "#5A6472",
)

internal val ICONE_CONTO: List<String> = listOf(
    "banknote", "bank", "card", "card-clock", "piggy",
    "globe", "shop", "chart", "handshake", "gift", "phone", "wallet",
)

internal val ICONE_CATEGORIA: List<String> = listOf(
    "cart", "cup", "chip", "car", "scooter", "train", "plane", "home",
    "health", "cross", "shirt", "book", "play", "ticket", "dumbbell", "trophy",
    "scissors", "family", "gift", "phone", "percent", "stamp", "sparkle",
    "refund", "undo", "wallet", "bank", "question", "dots",
)

/**
 * I glifi delle icone salvate nel database. Lo stesso elenco di Android:
 * nel database c'e' il nome, non il disegno.
 */
private val GLIFI = mapOf(
    "banknote" to "💶", "bank" to "🏦", "card" to "💳", "card-clock" to "⏱",
    "piggy" to "🐷", "globe" to "🌍", "shop" to "🛒", "chart" to "📈",
    "handshake" to "🤝", "wallet" to "👛",
    "cart" to "🛒", "cup" to "☕", "chip" to "💻", "car" to "🚗", "scooter" to "🛵",
    "train" to "🚆", "plane" to "✈", "home" to "🏠", "health" to "🩺", "cross" to "➕",
    "shirt" to "👕", "book" to "📚", "play" to "▶", "ticket" to "🎫", "dumbbell" to "🏋",
    "trophy" to "🏆", "scissors" to "✂", "family" to "👪", "gift" to "🎁", "phone" to "📱",
    "percent" to "％", "stamp" to "📮", "sparkle" to "✨", "refund" to "↩", "undo" to "↺",
    "question" to "❓", "dots" to "⋯",
)

internal fun glifoIcona(nome: String?): String? = nome?.let { GLIFI[it] }


