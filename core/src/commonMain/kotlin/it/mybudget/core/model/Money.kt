package it.mybudget.core.model

/**
 * Un importo, tenuto in unita' minime della sua valuta: 12,10 EUR sono 1210.
 *
 * I decimali in virgola mobile accumulano errori di arrotondamento, e su
 * cinque anni di movimenti la differenza si vede. Qui non puo' succedere:
 * si sommano interi.
 */
data class Money(val minor: Long, val currency: String) {

    init {
        require(currency.length == 3) { "Codice valuta non valido: $currency" }
    }

    operator fun plus(other: Money): Money {
        requireSameCurrency(other)
        return Money(minor + other.minor, currency)
    }

    operator fun minus(other: Money): Money {
        requireSameCurrency(other)
        return Money(minor - other.minor, currency)
    }

    operator fun unaryMinus(): Money = Money(-minor, currency)

    val isNegative: Boolean get() = minor < 0
    val isZero: Boolean get() = minor == 0L

    /** Rappresentazione italiana: 1.234,56 */
    fun format(decimals: Int = 2): String {
        val sign = if (minor < 0) "-" else ""
        val abs = if (minor < 0) -minor else minor
        var pow = 1L
        repeat(decimals) { pow *= 10 }
        val whole = abs / pow
        val frac = abs % pow

        val grouped = buildString {
            val digits = whole.toString()
            digits.forEachIndexed { i, ch ->
                if (i > 0 && (digits.length - i) % 3 == 0) append('.')
                append(ch)
            }
        }
        return if (decimals == 0) "$sign$grouped"
        else "$sign$grouped,${frac.toString().padStart(decimals, '0')}"
    }

    private fun requireSameCurrency(other: Money) =
        require(currency == other.currency) {
            "Non si sommano valute diverse: $currency e ${other.currency}"
        }

    companion object {
        fun zero(currency: String) = Money(0, currency)

        /** Accetta sia "1.234,56" sia "1234.56": l'import incontra entrambi. */
        fun parse(text: String, currency: String, decimals: Int = 2): Money {
            val cleaned = text.trim().replace(" ", "").replace("\u00A0", "")

            // Senza decimali - lo yen, il won - un punto o una virgola non
            // possono essere il separatore decimale, perche' non c'e' nessun
            // decimale da separare: sono solo le migliaia, quante ce ne sono.
            // Senza questo caso a parte "1.234" yen si leggeva "1,234" e poi,
            // troncando a zero decimali, diventava semplicemente 1.
            if (decimals == 0) {
                val negativo = cleaned.startsWith("-")
                val cifre = cleaned.removePrefix("-").removePrefix("+").replace(".", "").replace(",", "")
                require(cifre.isNotEmpty() && cifre.all { it.isDigit() }) {
                    "Importo non riconosciuto: $text"
                }
                val valore = cifre.toLong()
                return Money(if (negativo) -valore else valore, currency)
            }

            val normalized = when {
                cleaned.contains(',') && cleaned.contains('.') ->
                    if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.'))
                        cleaned.replace(".", "").replace(',', '.')
                    else cleaned.replace(",", "")
                cleaned.contains(',') -> cleaned.replace(',', '.')
                else -> cleaned
            }
            // Due separatori decimali non sono un importo. Senza questo controllo
            // "8,0020,00" diventava 8,00 e "1.234.567" diventava 1,23: il testo
            // in piu' spariva in silenzio, che e' il modo peggiore di sbagliare
            // quando si parla di soldi.
            require(normalized.count { it == '.' } <= 1) {
                "Importo non riconosciuto: $text"
            }

            val negative = normalized.startsWith("-")
            val body = normalized.removePrefix("-").removePrefix("+")
            val dot = body.indexOf('.')
            val whole = if (dot < 0) body else body.substring(0, dot)
            val fracRaw = if (dot < 0) "" else body.substring(dot + 1)
            val frac = fracRaw.padEnd(decimals, '0').take(decimals)

            require(whole.all { it.isDigit() } && frac.all { it.isDigit() }) {
                "Importo non riconosciuto: $text"
            }
            var pow = 1L
            repeat(decimals) { pow *= 10 }
            val value = (whole.ifEmpty { "0" }.toLong() * pow) + (frac.ifEmpty { "0" }.toLong())
            return Money(if (negative) -value else value, currency)
        }
    }
}
