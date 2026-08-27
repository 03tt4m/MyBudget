package it.mybudget.core

/**
 * Il testo ridotto a quello che serve per cercarlo: minuscolo e senza accenti.
 *
 * Chi cerca una categoria scrive "attivita" e non "attività": sulla tastiera
 * del telefono l'accento e' un tasto tenuto premuto, e pretenderlo vorrebbe
 * dire non trovare niente proprio quando si ha fretta. Vale anche al contrario,
 * per chi l'accento lo scrive: si normalizzano tutti e due i lati.
 *
 * Sta nel core e non accanto all'interfaccia perche' e' il genere di funzione
 * che si rompe in silenzio - basta una lettera in piu' in una delle due liste e
 * le traduzioni scalano tutte di uno - e li' si puo' tenere sotto test.
 */
fun perCercare(testo: String): String {
    require(ACCENTATE.length == SEMPLICI.length) {
        "le due tabelle delle lettere devono corrispondere una a una"
    }
    return buildString {
        testo.lowercase().forEach { c ->
            val i = ACCENTATE.indexOf(c)
            append(if (i >= 0) SEMPLICI[i] else c)
        }
    }
}

private const val ACCENTATE = "àáâäãåèéêëìíîïòóôöõùúûüçñ"
private const val SEMPLICI = "aaaaaaeeeeiiiiooooouuuucn"
