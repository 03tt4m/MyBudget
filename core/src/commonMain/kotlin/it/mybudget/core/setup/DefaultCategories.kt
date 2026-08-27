package it.mybudget.core.setup

/**
 * Le categorie con cui il registro nasce.
 *
 * Generato da tools/genera_default.py a partire dall'albero calcolato
 * sulle 1.503 spese storiche: non e' una lista inventata, e' quella che
 * i dati hanno prodotto. Restano tutte modificabili dall'utente.
 *
 * Gli identificatori sono slug stabili e non UUID casuali: cosi' due
 * dispositivi che creano il registro in momenti diversi non si
 * ritrovano con due alberi duplicati da riconciliare.
 */
data class DefaultCategory(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val icon: String? = null,
    val color: String? = null,
)

data class DefaultTag(val id: String, val name: String, val color: String)

object DefaultCategories {

    val expense: List<DefaultCategory> = listOf(
        DefaultCategory("alimentari", "Alimentari", null, "cart", "#2F7A4F"),
        DefaultCategory("alimentari-spesa-supermercato", "Spesa supermercato", "alimentari"),
        DefaultCategory("alimentari-altro-cibo", "Altro cibo", "alimentari"),
        DefaultCategory("bar-e-ristoranti", "Bar e ristoranti", null, "cup", "#B4762B"),
        DefaultCategory("bar-e-ristoranti-ristorante", "Ristorante", "bar-e-ristoranti"),
        DefaultCategory("bar-e-ristoranti-fast-food", "Fast food", "bar-e-ristoranti"),
        DefaultCategory("bar-e-ristoranti-aperitivi-e-drink", "Aperitivi e drink", "bar-e-ristoranti"),
        DefaultCategory("bar-e-ristoranti-sushi-e-etnico", "Sushi e etnico", "bar-e-ristoranti"),
        DefaultCategory("bar-e-ristoranti-caffetteria", "Caffetteria", "bar-e-ristoranti"),
        DefaultCategory("bar-e-ristoranti-pizzeria", "Pizzeria", "bar-e-ristoranti"),
        DefaultCategory("bar-e-ristoranti-gelateria-e-pasticceria", "Gelateria e pasticceria", "bar-e-ristoranti"),
        DefaultCategory("bar-e-ristoranti-mensa-universitaria", "Mensa universitaria", "bar-e-ristoranti"),
        DefaultCategory("tecnologia", "Tecnologia", null, "chip", "#3F5BA9"),
        DefaultCategory("tecnologia-informatica", "Informatica", "tecnologia"),
        DefaultCategory("tecnologia-telefonia-e-accessori", "Telefonia e accessori", "tecnologia"),
        DefaultCategory("tecnologia-audio", "Audio", "tecnologia"),
        DefaultCategory("casa", "Casa", null, "home", "#7A5A3A"),
        DefaultCategory("casa-affitto", "Affitto", "casa"),
        DefaultCategory("casa-elettrodomestici", "Elettrodomestici", "casa"),
        DefaultCategory("casa-biancheria", "Biancheria", "casa"),
        DefaultCategory("casa-casalinghi-e-arredamento", "Casalinghi e arredamento", "casa"),
        DefaultCategory("casa-manutenzione-e-utensili", "Manutenzione e utensili", "casa"),
        DefaultCategory("casa-prodotti-per-la-pulizia", "Prodotti per la pulizia", "casa"),
        DefaultCategory("salute", "Salute", null, "health", "#B03A47"),
        DefaultCategory("salute-ottica", "Ottica", "salute"),
        DefaultCategory("salute-visite-ed-esami", "Visite ed esami", "salute"),
        DefaultCategory("salute-fisioterapia", "Fisioterapia", "salute"),
        DefaultCategory("salute-farmacia", "Farmacia", "salute"),
        DefaultCategory("salute-dispositivi", "Dispositivi", "salute"),
        DefaultCategory("mezzi-di-trasporto", "Mezzi di trasporto", null, "car", "#4A5D75"),
        DefaultCategory("mezzi-di-trasporto-carburante", "Carburante", "mezzi-di-trasporto"),
        DefaultCategory("mezzi-di-trasporto-ricambi-e-accessori", "Ricambi e accessori", "mezzi-di-trasporto"),
        DefaultCategory("mezzi-di-trasporto-parcheggi-e-pedaggi", "Parcheggi e pedaggi", "mezzi-di-trasporto"),
        DefaultCategory("mezzi-di-trasporto-manutenzione-e-lavaggio", "Manutenzione e lavaggio", "mezzi-di-trasporto"),
        DefaultCategory("attivita-sportiva", "Attività sportiva", null, "dumbbell", "#3E8E7E"),
        DefaultCategory("attivita-sportiva-palestra-e-piscina", "Palestra e piscina", "attivita-sportiva"),
        DefaultCategory("attivita-sportiva-integratori-e-sport-drink", "Integratori e sport drink", "attivita-sportiva"),
        DefaultCategory("attivita-sportiva-attrezzatura", "Attrezzatura", "attivita-sportiva"),
        DefaultCategory("abbigliamento-e-attrezzatura", "Abbigliamento e Attrezzatura", null, "shirt", "#8A5FA8"),
        DefaultCategory("abbigliamento-e-attrezzatura-scarpe", "Scarpe", "abbigliamento-e-attrezzatura"),
        DefaultCategory("abbigliamento-e-attrezzatura-intimo", "Intimo", "abbigliamento-e-attrezzatura"),
        DefaultCategory("abbigliamento-e-attrezzatura-altro", "Altro", "abbigliamento-e-attrezzatura"),
        DefaultCategory("abbigliamento-e-attrezzatura-accessori", "Accessori", "abbigliamento-e-attrezzatura"),
        DefaultCategory("trasporti", "Trasporti", null, "train", "#2C6E8F"),
        DefaultCategory("trasporti-treno", "Treno", "trasporti"),
        DefaultCategory("trasporti-aereo", "Aereo", "trasporti"),
        DefaultCategory("trasporti-bus-tram-e-metro", "Bus, tram e metro", "trasporti"),
        DefaultCategory("regali-e-altre-persone", "Regali e altre persone", null, "gift", "#C1553F"),
        DefaultCategory("regali-e-altre-persone-famiglia", "Famiglia", "regali-e-altre-persone"),
        DefaultCategory("regali-e-altre-persone-regali", "Regali", "regali-e-altre-persone"),
        DefaultCategory("regali-e-altre-persone-anticipi-per-altri", "Anticipi per altri", "regali-e-altre-persone"),
        DefaultCategory("istruzione", "Istruzione", null, "book", "#5B7A9E"),
        DefaultCategory("istruzione-tasse-universitarie", "Tasse universitarie", "istruzione"),
        DefaultCategory("istruzione-libri-e-materiale", "Libri e materiale", "istruzione"),
        DefaultCategory("telefonia-e-internet", "Telefonia e Internet", null, "phone", "#4E8AA8"),
        DefaultCategory("telefonia-e-internet-sim-e-ricariche", "SIM e ricariche", "telefonia-e-internet"),
        DefaultCategory("da-categorizzare", "Da categorizzare", null, "question", "#8A8F98"),
        DefaultCategory("da-categorizzare-acquisti-online-senza-dettaglio", "Acquisti online senza dettaglio", "da-categorizzare"),
        DefaultCategory("cura-della-persona", "Cura della persona", null, "sparkle", "#C06A8E"),
        DefaultCategory("cura-della-persona-cosmetici-e-profumi", "Cosmetici e profumi", "cura-della-persona"),
        DefaultCategory("cura-della-persona-rasatura", "Rasatura", "cura-della-persona"),
        DefaultCategory("cura-della-persona-skincare", "Skincare", "cura-della-persona"),
        DefaultCategory("cura-della-persona-igiene", "Igiene", "cura-della-persona"),
        DefaultCategory("parrucchiere-e-barbiere", "Parrucchiere e barbiere", null, "scissors", "#96547A"),
        DefaultCategory("svago", "Svago", null, "ticket", "#C8963E"),
        DefaultCategory("svago-musei-e-attrazioni", "Musei e attrazioni", "svago"),
        DefaultCategory("svago-cinema", "Cinema", "svago"),
        DefaultCategory("svago-giochi-e-altro", "Giochi e altro", "svago"),
        DefaultCategory("abbonamenti-digitali", "Abbonamenti digitali", null, "play", "#7E5CB7"),
        DefaultCategory("abbonamenti-digitali-streaming", "Streaming", "abbonamenti-digitali"),
        DefaultCategory("abbonamenti-digitali-ai-e-software", "AI e software", "abbonamenti-digitali"),
        DefaultCategory("altro", "Altro", null, "dots", "#77787B"),
        DefaultCategory("altro-non-categorizzato", "Non categorizzato", "altro"),
        DefaultCategory("altro-rettifiche-di-cassa", "Rettifiche di cassa", "altro"),
        DefaultCategory("volontariato-cri", "Volontariato CRI", null, "cross", "#A32E2E"),
        DefaultCategory("volontariato-cri-pasti-in-servizio", "Pasti in servizio", "volontariato-cri"),
        DefaultCategory("volontariato-cri-quota-associativa", "Quota associativa", "volontariato-cri"),
        DefaultCategory("viaggi", "Viaggi", null, "plane", "#2E8B90"),
        DefaultCategory("burocrazia-e-finanza", "Burocrazia e finanza", null, "stamp", "#6B6F76"),
        DefaultCategory("burocrazia-e-finanza-commissioni-e-operazioni", "Commissioni e operazioni", "burocrazia-e-finanza"),
        DefaultCategory("burocrazia-e-finanza-pubblica-amministrazione", "Pubblica Amministrazione", "burocrazia-e-finanza"),
        DefaultCategory("burocrazia-e-finanza-documenti-e-spedizioni", "Documenti e spedizioni", "burocrazia-e-finanza"),
        DefaultCategory("delivery", "Delivery", null, "scooter", "#C25E3A"),
    )

    val income: List<DefaultCategory> = listOf(
        DefaultCategory("in-rimborsi", "Rimborsi", null, "refund", "#2F7A4F"),
        DefaultCategory("in-contributi-famiglia", "Contributi famiglia", null, "family", "#3E8E7E"),
        DefaultCategory("in-redditi", "Redditi", null, "wallet", "#2C6E8F"),
        DefaultCategory("in-redditi-stipendio", "Stipendio", "in-redditi"),
        DefaultCategory("in-redditi-borsa-di-studio", "Borsa di studio", "in-redditi"),
        DefaultCategory("in-redditi-inps", "INPS", "in-redditi"),
        DefaultCategory("in-regali-ricevuti", "Regali ricevuti", null, "gift", "#C1553F"),
        DefaultCategory("in-premi-e-vincite", "Premi e vincite", null, "trophy", "#C8963E"),
        DefaultCategory("in-resi-e-storni", "Resi e storni", null, "undo", "#7A5A3A"),
        DefaultCategory("in-interessi", "Interessi", null, "percent", "#5B7A9E"),
        DefaultCategory("in-altro", "Altro", null, "dots", "#77787B"),
    )

    val tags: List<DefaultTag> = listOf(
        DefaultTag("tag-amazon", "amazon", "#E8912D"),
        DefaultTag("tag-temu", "temu", "#F26B21"),
        DefaultTag("tag-aliexpress", "aliexpress", "#D8262C"),
        DefaultTag("tag-ebay", "ebay", "#3665F3"),
        DefaultTag("tag-deliveroo", "deliveroo", "#00CCBC"),
        DefaultTag("tag-glovo", "glovo", "#F2C200"),
        DefaultTag("tag-justeat", "justeat", "#F36805"),
        DefaultTag("tag-famiglia", "famiglia", "#6B8E5A"),
    )

    private const val CASH_ADJUSTMENT_SLUG: String = "altro-rettifiche-di-cassa"
    private const val UNCATEGORISED_SLUG: String = "da-categorizzare"
    private const val REFUND_SLUG: String = "in-rimborsi"

    /** La categoria su cui atterrano le rettifiche di cassa. */
    fun cashAdjustmentId(ledgerId: String): String =
        it.mybudget.core.Ids.scoped(ledgerId, CASH_ADJUSTMENT_SLUG)

    /** Dove finiscono le entrate che chiudono un credito verso una persona. */
    fun refundId(ledgerId: String): String =
        it.mybudget.core.Ids.scoped(ledgerId, REFUND_SLUG)

    /**
     * Le categorie su cui l'app fa affidamento per scrivere da sola: la
     * rettifica di cassa, il rimborso, e dove atterrano gli acquisti importati
     * senza dettaglio. Si archiviano come le altre, ma non si cancellano:
     * sparendo, la prima rettifica di cassa scriverebbe una riga che punta a
     * una categoria che non c'e' piu'.
     */
    fun systemIds(ledgerId: String): Set<String> = setOf(
        cashAdjustmentId(ledgerId),
        uncategorisedId(ledgerId),
        refundId(ledgerId),
    )

    /** Dove finiscono gli acquisti importati senza dettaglio sufficiente. */
    fun uncategorisedId(ledgerId: String): String =
        it.mybudget.core.Ids.scoped(ledgerId, UNCATEGORISED_SLUG)
}
