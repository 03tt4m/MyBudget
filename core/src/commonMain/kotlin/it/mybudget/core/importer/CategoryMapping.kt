package it.mybudget.core.importer

/**
 * Dove finisce ogni categoria del vecchio sistema nel nuovo albero.
 *
 * Generato da tools/genera_mappatura.py: le regole vengono dall'analisi dei
 * commenti di 1.503 spese reali, e la ripartizione e' verificata completa.
 * Non modificare a mano, altrimenti Kotlin e Python direbbero cose diverse.
 *
 * Le parole chiave si cercano nel commento del movimento, che nello storico
 * e' compilato nel 98% dei casi ed e' molto piu' informativo della categoria.
 */
object CategoryMapping {

    data class Target(val slug: String, val tags: List<String> = emptyList())

    /** I negozi online: la categoria vera si ricava dal commento, il negozio diventa tag. */
    private val storeTags: Map<String, String> = mapOf(
        "Amazon" to "amazon",
        "Amazon (family)" to "amazon",
        "Temu" to "temu",
        "AliExpress" to "aliexpress",
        "eBay" to "ebay",
    )

    private val familyTags: Map<String, String> = mapOf("Amazon (family)" to "famiglia")

    private val deliveryKeywords: List<String> = listOf("deliveroo", "glovo", "just eat", "justeat")

    /** Per gli acquisti online: dal prodotto scritto nel commento alla categoria. */
    private val onlineRules: List<Pair<String, List<String>>> = listOf(
        "tecnologia-audio" to listOf("cuffiett", "cuffie", "cassa bluetooth", "bt450", "redmi buds", "galaxy buds"),
        "tecnologia-informatica" to listOf("ram corsair", "scheda di rete", "memoria usb", "alimentatore", "mouse", "notebook", "router", "decoder", "tablet"),
        "tecnologia-telefonia-e-accessori" to listOf("vetrin", "vetri protettiv", "vetro protettiv", "cover", "porta telefono", "porta-telefono", "powerbank", "powebank", "cavi usb", "caricatore", "smartwatch", "galaxy watch", "custodia"),
        "assicurazioni" to listOf("assicurazion"),
        "casa-elettrodomestici" to listOf("piastra a induzione", "ventilatore", "aspirapolvere", "lavatrice", "bilancia", "moka", "caraffa", "filtri acqua"),
        "casa-biancheria" to listOf("asciugaman", "lenzuol", "cesto biancheria", "tappeti bagno", "mollette bucato"),
        "casa-manutenzione-e-utensili" to listOf("zanzariera", "insetticida", "ganci muro", "stoviglie", "multi-tool", "robin"),
        "casa-casalinghi-e-arredamento" to listOf("cuscini e", "ombrello"),
        "mezzi-di-trasporto-ricambi-e-accessori" to listOf("tergicristall", "raschietto ghiaccio", "specchietto", "lancia y", "citroen", "catena bicicletta"),
        "attivita-sportiva-integratori-e-sport-drink" to listOf("creatina", "caseina", "proteine", "integrator", "shaker", "magnesio", "potassio", "multicentrum"),
        "attivita-sportiva-attrezzatura" to listOf("elastici", "corda da saltare", "cintura palestra", "lucchetto palestra", "ginocchiera", "elettrostimolatore", "borraccia", "ciabatte piscina", "braccio"),
        "salute-dispositivi" to listOf("misuratore pressione", "fonendoscopio", "tagliapillole", "lavaggi nasali", "clistere", "spugna in silicone"),
        "salute-farmacia" to listOf("colluttorio", "connettivin", "cicaplast", "crema lenitiva", "saugella", "spazzola lingua", "condoms", "lubrificante"),
        "cura-della-persona-rasatura" to listOf("rasoio", "rasoi", "lamette", "oneblade", "schiuma da barba", "testina rasoio", "depilatori", "depilatoria", "strisce depilat"),
        "cura-della-persona-skincare" to listOf("skincare", "siero viso", "detergente viso", "tonico", "crema idratante", "maschera garnier", "black mask", "pietra pomice", "antitraspirante"),
        "cura-della-persona-igiene" to listOf("assorbenti", "spazzolino", "profumatore armadio", "mascherina per dormire", "matita pelle"),
        "abbigliamento-e-attrezzatura-intimo" to listOf("mutande", "calvin klein", " ck", "calzini"),
        "abbigliamento-e-attrezzatura-accessori" to listOf("cintura rossa"),
        "abbigliamento-e-attrezzatura-altro" to listOf("zaino", "camel back", "torcia frontale", "moschettoni", "anti zecche", "anti zanzare", "campeggio", "scarponi", "lacci"),
        "istruzione-libri-e-materiale" to listOf("cancelleria", "calcolatrice", "metro da sarta", "libro", "libri"),
        "alimentari-altro-cibo" to listOf("frutta secca"),
        "abbonamenti-digitali-streaming" to listOf("amazon prime"),
        "telefonia-e-internet-sim-e-ricariche" to listOf("sim "),
        "regali-e-altre-persone-regali" to listOf("regalo", "bomboniere"),
        "altro-non-categorizzato" to listOf("portadocumenti", "cctv", "fototessere"),
    )

    /** Per ogni categoria di origine, come scegliere la sottocategoria. */
    private val subRules: Map<String, List<Pair<String, List<String>>>> = mapOf(
        "Telefonia e Internet" to listOf(
            "telefonia-e-internet-sim-e-ricariche" to listOf("sim", "ricarica", "vodafone", "iliad", "llamaya", "tim "),
            "telefonia-e-internet-internet-casa" to listOf("fibra", "adsl", "internet casa", "modem"),
        ),
        "Salute" to listOf(
            "salute-ottica" to listOf("grandvision", "occhiali", "lenti", "contatto"),
            "salute-farmacia" to listOf("farmacia", "amoxicillina", "ibuprofene", "paracetamolo", "probiotici", "vitamina", "tampone", "integrat"),
            "salute-fisioterapia" to listOf("tecar", "fisioterap", "sedute", "massagg"),
            "salute-visite-ed-esami" to listOf("visita", "certificato", "medico", "analisi", "esame", "dentist", "rimozione"),
        ),
        "Vestiti e Accessori" to listOf(
            "abbigliamento-e-attrezzatura-scarpe" to listOf("scarpe", "sneaker", "stivali", "ciabatte"),
            "abbigliamento-e-attrezzatura-intimo" to listOf("intimo", "mutande", "calzini", "slip", "boxer"),
            "abbigliamento-e-attrezzatura-altro" to listOf("zaino", "camel back", "torcia frontale", "moschettoni", "anti zecche", "anti zanzare", "campeggio", "scarponi", "lacci"),
            "abbigliamento-e-attrezzatura-accessori" to listOf("cintura", "borsa", "pochette", "cappello", "portafogl"),
        ),
        "CRI" to listOf(
            "volontariato-cri-quota-associativa" to listOf("quota", "associativa"),
            "volontariato-cri-pasti-in-servizio" to listOf("pranzo", "pasto", "spesa", "servizio", "118"),
        ),
        "Servizi Digitali" to listOf(
            "abbonamenti-digitali-streaming" to listOf("netflix", "prime", "disney", "spotify", "now tv"),
            "abbonamenti-digitali-ai-e-software" to listOf("claude", "chatgpt", "openai", "copilot", "office", "adobe"),
        ),
        "Svago" to listOf(
            "svago-cinema" to listOf("cinema"),
            "svago-musei-e-attrazioni" to listOf("museo", "prado", "palazzo", "oceanograf", "audioguide", "ingress", "biglietti"),
            "svago-giochi-e-altro" to listOf("biliardo", "gioco", "giochi"),
        ),
        "Attività fisica" to listOf(
            "attivita-sportiva-palestra-e-piscina" to listOf("gym", "palestra", "abbonamento", "piscina", "ingressi", "cus"),
            "attivita-sportiva-integratori-e-sport-drink" to listOf("fit drink", "integrat", "proteine", "creatina"),
        ),
        "Istruzione" to listOf(
            "istruzione-tasse-universitarie" to listOf("tasse", "unicam", "universit", "assicurazione"),
            "istruzione-libri-e-materiale" to listOf("libro", "libri", "fotocopie", "papeler"),
        ),
        "Casa" to listOf(
            "casa-casalinghi-e-arredamento" to listOf("ikea", "arredamento", "mobili"),
            "casa-prodotti-per-la-pulizia" to listOf("pulizia", "detersiv"),
        ),
        "Bar e ristoranti" to listOf(
            "bar-e-ristoranti-fast-food" to listOf("mcdonald", "mc drive", "mc donald", "burger king", "popeyes", "kfc", "subway", "five guys", "jack in the box", "in-n-out", "kebab", "american graffiti", "old wild west", "roadhouse", "autogrill"),
            "bar-e-ristoranti-pizzeria" to listOf("pizz"),
            "bar-e-ristoranti-sushi-e-etnico" to listOf("sushi", "cinese", "messicano", "giappones", "wok", "ramen", "poke"),
            "bar-e-ristoranti-gelateria-e-pasticceria" to listOf("gelat", "pasticc", "cornetto", "crepe", "waffle", "donut", "krapfen", "bakery", "uova e farina", "torta"),
            "bar-e-ristoranti-caffetteria" to listOf("caff", "colazione", "cappuccino", "starbucks", "frappuccino", "spremuta", "merenda", "snack", "brioche"),
            "bar-e-ristoranti-aperitivi-e-drink" to listOf("drink", "aperitiv", "spritz", "birr", "cocktail", "pub", "vino", "shot"),
            "bar-e-ristoranti-mensa-universitaria" to listOf("universit", "polimi", "unicam", "mensa", "umu", "campus"),
            "bar-e-ristoranti-ristorante" to listOf("ristorante", "cena", "pranzo", "trattoria", "osteria", "menu", "tavola", "picca", "piabe"),
        ),
        "Alimentari" to listOf(
            "alimentari-spesa-supermercato" to listOf("spesa", "eurospin", "penny", "coop", "superconti", "conad", "aldi", "dia", "mercadona", "carrefour", "lidl", "esselunga", "cino"),
        ),
        "Trasporti" to listOf(
            "trasporti-aereo" to listOf("volo", "aereo", "ryanair", "wizz", "easyjet", "vueling"),
            "trasporti-treno" to listOf("treno", "trenitalia", "italo", "renfe", "cercan", "biglietto", "biglietti"),
            "trasporti-bus-tram-e-metro" to listOf("tram", "metro", "bus", "tper", "marconi express", "autobus", "bono"),
            "trasporti-taxi-e-monopattini" to listOf("taxi", "bird", "monopattino", "uber", "cabify"),
        ),
        "Mezzi di trasporto" to listOf(
            "mezzi-di-trasporto-carburante" to listOf("pieno", "benzina", "rifornimento", "gasolio", "diesel", "carburante"),
            "mezzi-di-trasporto-parcheggi-e-pedaggi" to listOf("parcheggio", "autostrada", "pedaggio", "telepass", "park"),
            "mezzi-di-trasporto-manutenzione-e-lavaggio" to listOf("autolavaggio", "lavaggio", "tagliando", "gomme", "revisione", "officina"),
            "mezzi-di-trasporto-ricambi-e-accessori" to listOf("tergicristall", "specchietto", "raschietto"),
        ),
    )

    /** La famiglia in cui atterra ogni categoria di origine. */
    private val families: Map<String, String> = mapOf(
        "Telefonia e Internet" to "telefonia-e-internet",
        "Salute" to "salute",
        "Parrucchiere" to "parrucchiere-e-barbiere",
        "Prodotti per cura della persona" to "cura-della-persona",
        "Vestiti e Accessori" to "abbigliamento-e-attrezzatura",
        "CRI" to "volontariato-cri",
        "Servizi Digitali" to "abbonamenti-digitali",
        "Svago" to "svago",
        "Attività fisica" to "attivita-sportiva",
        "Istruzione" to "istruzione",
        "Affitto" to "casa",
        "Casa" to "casa",
        "Prodotti per la pulizia della casa" to "casa",
        "Tecnologia" to "tecnologia",
        "Viaggi" to "viaggi",
        "Regali" to "regali-e-altre-persone",
        "Rimborsi" to "regali-e-altre-persone",
        "Famiglia" to "regali-e-altre-persone",
        "Operazioni finanziarie e trasferimento denaro" to "burocrazia-e-finanza",
        "Pubblica Amministrazione" to "burocrazia-e-finanza",
        "Bar e ristoranti" to "bar-e-ristoranti",
        "Alimentari" to "alimentari",
        "Trasporti" to "trasporti",
        "Mezzi di trasporto" to "mezzi-di-trasporto",
        "Shopping" to "altro",
    )

    /** Le categorie di entrata, che si riducono a otto famiglie. */
    private val incomeFamilies: Map<String, String> = mapOf(
        "Rimborso" to "in-rimborsi",
        "Rimborso spese mensili" to "in-rimborsi",
        "Rimborso CRI" to "in-rimborsi",
        "Rimborso acquisto famiglia da Amazon" to "in-rimborsi",
        "Rimborso Temu" to "in-rimborsi",
        "Fondi mensili" to "in-contributi-famiglia",
        "Fondi extra" to "in-contributi-famiglia",
        "Budget" to "in-contributi-famiglia",
        "Regalo" to "in-regali-ricevuti",
        "Stipendio" to "in-redditi-stipendio",
        "Borsa di studio" to "in-redditi-borsa-di-studio",
        "INPS" to "in-redditi-inps",
        "Pubblica Amministrazione" to "in-redditi",
        "Premi sondaggi" to "in-premi-e-vincite",
        "Vincita" to "in-premi-e-vincite",
        "Indennizzo assicurativo" to "in-premi-e-vincite",
        "Reso Amazon" to "in-resi-e-storni",
        "Storno" to "in-resi-e-storni",
        "Reso merce" to "in-resi-e-storni",
        "Bonus Temu" to "in-resi-e-storni",
        "Interessi" to "in-interessi",
        "Altro" to "in-altro",
    )

    const val UNCATEGORISED: String = "da-categorizzare"
    const val OTHER_EXPENSE: String = "altro-non-categorizzato"
    const val CASH_ADJUSTMENT: String = "altro-rettifiche-di-cassa"
    const val DELIVERY: String = "delivery"
    const val INCOME_FALLBACK: String = "in-altro"

    /**
     * @param legacyCategory la categoria scritta nel file di origine
     * @param income vero per le entrate
     * @param note il commento, che spesso dice molto piu' della categoria
     */
    fun target(legacyCategory: String, income: Boolean, note: String = ""): Target {
        val nota = note.lowercase()

        if (income) {
            return Target(incomeFamilies[legacyCategory] ?: INCOME_FALLBACK)
        }

        // Un delivery scritto nel commento vince sulla categoria: nel vecchio
        // sistema finiva fra i ristoranti perche' non c'era altro posto.
        deliveryKeywords.firstOrNull { nota.contains(it) }?.let { operatore ->
            return Target(DELIVERY, listOf(operatore.replace(" ", "")))
        }

        storeTags[legacyCategory]?.let { tagNegozio ->
            val tags = buildList {
                add(tagNegozio)
                familyTags[legacyCategory]?.let { add(it) }
            }
            val vera = onlineRules.firstOrNull { (_, parole) -> parole.any { nota.contains(it) } }
            // Quando il commento dice solo "Acquisto Amazon" non c'e' niente da
            // dedurre: la riga va in una lista di lavoro invece che in una
            // categoria indovinata a caso.
            return Target(vera?.first ?: UNCATEGORISED, tags)
        }

        if (legacyCategory == "Altro" && nota.startsWith("perdita")) {
            return Target(CASH_ADJUSTMENT)
        }

        val famiglia = families[legacyCategory] ?: return Target(OTHER_EXPENSE)
        val sotto = subRules[legacyCategory]
            ?.firstOrNull { (_, parole) -> parole.any { nota.contains(it) } }
            ?.first
        return Target(sotto ?: famiglia)
    }
}
