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

/**
 * Le voci che si chiamano cosi', nell'ordine in cui vanno mostrate.
 *
 * Prima quelle che **cominciano** con quello che si e' scritto: cercando "casa"
 * si vuole Casa, non "Prodotti per la pulizia della casa". A parita', in ordine
 * alfabetico. Senza niente scritto non torna niente: chi chiama questa funzione
 * mostra l'elenco intero, che e' una cosa diversa da un risultato di ricerca.
 *
 * Sta qui e non dentro una schermata perche' i posti dove si cerca una
 * categoria sono tre - l'inserimento, lo spostamento in blocco, la schermata
 * delle categorie - e tre copie della stessa regola diventano tre regole
 * diverse alla prima correzione.
 */
fun <T> cercando(voci: List<T>, testo: String, nome: (T) -> String): List<T> {
    val chiave = perCercare(testo.trim())
    if (chiave.isEmpty()) return emptyList()

    return voci
        .map { it to perCercare(nome(it)) }
        .filter { (_, confronto) -> confronto.contains(chiave) }
        .sortedWith(compareBy({ !it.second.startsWith(chiave) }, { it.second }))
        .map { it.first }
}

private const val ACCENTATE = "àáâäãåèéêëìíîïòóôöõùúûüçñ"
private const val SEMPLICI = "aaaaaaeeeeiiiiooooouuuucn"
