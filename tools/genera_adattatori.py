# -*- coding: utf-8 -*-
"""Genera gli adattatori della sincronizzazione da docs/schema.sql.

Un adattatore traduce una tabella locale in un documento e viceversa. Scritti a
mano sarebbero nove classi che elencano ognuna tutte le proprie colonne quattro
volte: un campo dimenticato non fa fallire niente, semplicemente smette di
viaggiare - e in una sincronizzazione un campo che non viaggia e' un dato vivo
su un dispositivo e perso sull'altro, che si scopre mesi dopo.

Restano fuori `txn` e `txn_line`, scritti a mano in TransactionAdapter.kt: un
movimento e' **un solo documento** con dentro le sue righe e i suoi tag, perche'
le regole di sicurezza non prevedono una collezione per le righe. Non e' una
traduzione riga-per-riga e non si genera.

Scrivere una riga arrivata dal server e' una query sola, un UPSERT. Prima erano
tre - un SELECT per guardare se c'era, poi un UPDATE o un INSERT - perche' il
pavimento era Android 8 e la sua SQLite non conosceva `ON CONFLICT DO UPDATE`.
Sul primo travaso dello storico sono duemilaquattrocento interrogazioni in meno.

Un riferimento a un'altra tabella (`REFERENCES`) che nel documento arrivato da
un altro dispositivo punta a una riga che qui non esiste ancora - o non esiste
piu' - non si scrive cieco: `RIFERIMENTI`, sotto, dice per ogni tabella come
comportarsi. Tre casi:

  - obbligatorio: la riga non ha senso senza quel riferimento (un credito senza
    la persona a cui e' dovuto), e non c'e' un valore di ripiego che non ne
    cambi il significato. `scrivi()` restituisce `false` invece di scrivere una
    riga rotta: il chiamante mette da parte il record e lo ritenta piu' avanti.
  - opzionale: il riferimento e' gia' nullable nello schema (un budget senza
    categoria e' un budget complessivo). Se non e' ancora arrivato si aspetta
    (`scrivi()` = false); il motore chiede di azzerarlo
    (`SeMancaRiferimento.AZZERA`) solo dopo troppi giri a vuoto.
  - valuta: la colonna `currency` ha un ripiego a EUR se il codice ricevuto non
    e' fra quelli conosciuti in locale.

`account.type_id` e' un caso a parte: e' obbligatorio nello schema ma un conto
non puo' sparire solo perche' il tipo che aveva sull'altro dispositivo non
esiste piu' qui, quindi il ripiego e' il primo tipo esistente in locale.

Chi tocca `RIFERIMENTI` sta correggendo le stesse convalide che altrimenti
andrebbero scritte a mano in Adattatori.kt e dimenticate alla generazione
successiva.
"""
import io
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sync_queries


def obbligatorio(colonna, var, ok, controllo):
    """Riferimento senza cui la riga non ha senso: manca -> `scrivi()` = false."""
    return {"colonna": colonna, "var": var, "ok": ok, "controllo": controllo}


def opzionale(colonna, raw, risultato, parametro, controllo, stile="linea"):
    """Riferimento nullable.

    Nullo sul server -> nullo in locale. Valorizzato ma non ancora arrivato in
    locale -> `scrivi()` = false, e il motore ritenta piu' avanti. Azzerarlo
    invece voleva dire perdere il riferimento: una sottocategoria arrivata
    prima della madre restava orfana, e alla prima modifica su quel
    dispositivo l'orfana tornava sul server senza `parent_id`.
    """
    return {
        "colonna": colonna, "raw": raw, "risultato": risultato,
        "parametro": parametro, "controllo": controllo, "stile": stile,
    }


#: tabella -> come convalidare i suoi riferimenti in `scrivi()`. Vedi il
#: docstring del modulo per il significato di ogni chiave.
RIFERIMENTI = {
    "category_plan": {
        "obbligatori": [
            obbligatorio(
                "category_id", "catId", "catOk",
                "db.categoryQueries.selectCategoryById(catId).executeAsOneOrNull() != null",
            ),
        ],
    },
    "txn_template": {
        "opzionali": [
            opzionale(
                "account_id", "rawConto", "contoId", "a",
                "db.accountQueries.selectAccountById(a).executeAsOneOrNull() != null",
            ),
            opzionale(
                "to_account_id", "rawArrivo", "arrivoId", "a",
                "db.accountQueries.selectAccountById(a).executeAsOneOrNull() != null",
            ),
            opzionale(
                "category_id", "rawCat", "catId", "c",
                "db.categoryQueries.selectCategoryById(c).executeAsOneOrNull() != null",
            ),
        ],
    },
    "category": {
        "opzionali": [
            opzionale(
                "parent_id", "rawParent", "parentValido", "p",
                "db.categoryQueries.selectCategoryById(p).executeAsOneOrNull() != null",
                stile="blocco",
            ),
        ],
    },
    "account": {
        # type_id e' NOT NULL nello schema, ma il tipo che il conto aveva
        # sull'altro dispositivo puo' non esistere (piu') in locale: si
        # ripiega sul primo tipo esistente invece di rifiutare il conto.
        "ripiego_primo": {
            "colonna": "type_id", "raw": "rawType", "lista": "types",
            "lista_espr": "db.accountQueries.selectAllAccountTypes(ledgerId).executeAsList()",
            "campo_id": "id", "risultato": "typeValido",
        },
        "valuta": True,
    },
    "claim": {
        "obbligatori": [
            obbligatorio(
                "txn_line_id", "lineId", "lineOk",
                "db.syncQueries.syncTxnLineById(lineId).executeAsOneOrNull() != null",
            ),
            obbligatorio(
                "person_id", "personId", "personOk",
                "db.personQueries.selectPersonById(personId).executeAsOneOrNull() != null",
            ),
        ],
        "commento_obbligatori": [
            "txn_line_id e person_id sono chiavi esterne obbligatorie: un credito",
            "non ha senso senza la riga da cui nasce o la persona a cui e' dovuto,",
            "e non c'e' un valore di ripiego che non ne cambi il significato. Se",
            "non sono ancora arrivati in locale, il chiamante mette da parte",
            "questo record e lo ritenta piu' avanti invece di scartarlo.",
        ],
        "valuta": True,
    },
    "claim_settlement": {
        "obbligatori": [
            obbligatorio(
                "claim_id", "claimId", "claimOk",
                "db.claimQueries.selectClaimById(claimId).executeAsOneOrNull() != null",
            ),
        ],
        "commento_obbligatori": [
            "claim_id e' una chiave esterna obbligatoria: una saldatura senza il",
            "credito che salda non ha senso. Se il credito non e' ancora arrivato",
            "in locale, si mette da parte e si ritenta - non si scarta.",
        ],
        "opzionali": [
            opzionale(
                "txn_id", "rawTxn", "txnValido", "t",
                "db.txnQueries.selectTxnById(t).executeAsOneOrNull() != null",
            ),
        ],
    },
    "budget": {
        "opzionali": [
            opzionale(
                "category_id", "rawCat", "catId", "c",
                "db.categoryQueries.selectCategoryById(c).executeAsOneOrNull() != null",
            ),
        ],
        "valuta": True,
    },
    "savings_goal": {
        "opzionali": [
            opzionale(
                "account_id", "rawAcc", "accId", "a",
                "db.accountQueries.selectAccountById(a).executeAsOneOrNull() != null",
            ),
        ],
        "valuta": True,
    },
}


def classe_kotlin(tabella):
    """Come SQLDelight chiama la riga: solo l'iniziale maiuscola, `Account_type`."""
    return tabella[0].upper() + tabella[1:]


ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(
    ROOT, "core", "src", "commonMain", "kotlin", "it", "mybudget", "core", "sync",
    "Adattatori.kt",
)

#: tabella -> voce di SyncEntity. L'ordine e' quello in cui si spedisce.
ENTITA = [
    ("account_type", "ACCOUNT_TYPE", "AdattatoreTipiConto"),
    ("category", "CATEGORY", "AdattatoreCategorie"),
    ("tag", "TAG", "AdattatoreTag"),
    ("person", "PERSON", "AdattatorePersone"),
    ("account", "ACCOUNT", "AdattatoreConti"),
    ("claim", "CLAIM", "AdattatoreCrediti"),
    ("claim_settlement", "CLAIM_SETTLEMENT", "AdattatoreSaldature"),
    ("recurrence", "RECURRENCE", "AdattatoreRicorrenti"),
    ("budget", "BUDGET", "AdattatoreBudget"),
    ("savings_goal", "SAVINGS_GOAL", "AdattatoreObiettivi"),
    ("txn_template", "TEMPLATE", "AdattatoreModelli"),
    ("category_plan", "CATEGORY_PLAN", "AdattatorePianiCategoria"),
    ("notification_setting", "NOTIFICATION_SETTING", "AdattatoreAvvisi"),
]

#: Non diventano campi del documento: l'identificatore e' il nome del
#: documento, il registro e' il percorso, e la data di modifica sta gia' fuori
#: dai campi in SyncRecord.
FUORI = {"id", "ledger_id", "updated_at"}


def lettura(nome, tipo, obbligatoria):
    """Da colonna a SyncValue."""
    accesso = "riga.%s" % nome
    if tipo == "REAL":
        return ("SyncValue.Decimale(%s)" % accesso) if obbligatoria \
            else ("%s?.let { SyncValue.Decimale(it) } ?: SyncValue.Niente" % accesso)
    if tipo == "INTEGER":
        return ("SyncValue.Numero(%s)" % accesso) if obbligatoria \
            else ("SyncValue.di(%s)" % accesso)
    return ("SyncValue.Testo(%s)" % accesso) if obbligatoria \
        else ("SyncValue.di(%s)" % accesso)


def scrittura(nome, tipo, obbligatoria):
    """Da campo del documento a valore da scrivere in colonna, senza convalida."""
    if tipo == "REAL":
        letto = 'campi.decimale("%s")' % nome
        return letto + (" ?: 0.0" if obbligatoria else "")
    if tipo == "INTEGER":
        letto = 'campi.numero("%s")' % nome
        # Un campo obbligatorio che manca vuol dire un documento scritto da una
        # versione che non lo conosceva: si mette il vuoto invece di rifiutare
        # tutto il resto della riga.
        return letto + (" ?: 0L" if obbligatoria else "")
    letto = 'campi.testo("%s")' % nome
    return letto + (' ?: ""' if obbligatoria else "")


def blocco_convalide(tabella):
    """Le righe che convalidano i riferimenti di `tabella` prima dell'UPSERT.

    Restituisce (righe, sostituzioni): `sostituzioni` dice, per le colonne
    convalidate, quale variabile kotlin scrivere al posto della lettura
    ingenua da `campi` - `deleted_at` c'e' sempre, perche' ogni tabella deve
    distinguere "gia' cancellata" da "cancellata proprio ora" per scegliere la
    data giusta.
    """
    cfg = RIFERIMENTI.get(tabella, {})
    obbligatori = cfg.get("obbligatori", [])
    ripiego = cfg.get("ripiego_primo")
    opzionali = cfg.get("opzionali", [])
    valuta = cfg.get("valuta", False)

    righe = []
    sostituzioni = {}

    if obbligatori:
        for o in obbligatori:
            righe.append('        val %s = campi.testo("%s") ?: ""' % (o["var"], o["colonna"]))
        for o in obbligatori:
            righe.append("        val %s = %s" % (o["ok"], o["controllo"]))
        for riga in cfg.get("commento_obbligatori", []):
            righe.append("        // %s" % riga)
        condizione = " || ".join("!%s" % o["ok"] for o in obbligatori)
        righe.append("        if (%s) return false" % condizione)
        righe.append("")
        for o in obbligatori:
            sostituzioni[o["colonna"]] = o["var"]

    if ripiego:
        righe.append('        val %s = campi.testo("%s") ?: ""' % (ripiego["raw"], ripiego["colonna"]))
        righe.append("        val %s = %s" % (ripiego["lista"], ripiego["lista_espr"]))
        righe.append(
            "        val %s = if (%s.any { it.%s == %s }) %s else (%s.firstOrNull()?.%s ?: %s)" % (
                ripiego["risultato"], ripiego["lista"], ripiego["campo_id"], ripiego["raw"],
                ripiego["raw"], ripiego["lista"], ripiego["campo_id"], ripiego["raw"],
            )
        )
        sostituzioni[ripiego["colonna"]] = ripiego["risultato"]

    if opzionali:
        # Un record cancellato non aspetta niente: i suoi riferimenti non
        # servono a nessuno, e farlo attendere lo terrebbe in coda per sempre.
        righe.append("        val aspetta = !record.deleted && seManca == SeMancaRiferimento.ASPETTA")
    for o in opzionali:
        righe.append('        val %s = campi.testo("%s")' % (o["raw"], o["colonna"]))
        if o["stile"] == "blocco":
            righe.append("        val %s = %s?.takeIf { %s ->" % (o["risultato"], o["raw"], o["parametro"]))
            righe.append("            %s" % o["controllo"])
            righe.append("        }")
        else:
            righe.append("        val %s = %s?.takeIf { %s -> %s }" % (
                o["risultato"], o["raw"], o["parametro"], o["controllo"]))
        righe.append("        if (aspetta && %s != null && %s == null) return false" % (o["raw"], o["risultato"]))
        sostituzioni[o["colonna"]] = o["risultato"]

    if valuta:
        righe.append('        val rawCurr = campi.testo("currency") ?: "EUR"')
        righe.append(
            '        val currValida = if (db.currencyQueries.selectCurrencyByCode(rawCurr)'
            '.executeAsOneOrNull() != null) rawCurr else "EUR"'
        )
        sostituzioni["currency"] = "currValida"

    righe.append(
        '        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt)'
        ' else campi.numero("deleted_at")'
    )
    sostituzioni["deleted_at"] = "deletedAt"

    if obbligatori or valuta:
        righe.append("")

    return righe, sostituzioni


def adattatore(schema, tabella, voce, classe):
    cols = sync_queries.colonne(schema, tabella)
    nome = sync_queries.camel(tabella)
    campi = [c for c in cols if c[0] not in FUORI]

    righe = []
    righe.append("/** Il tipo di dato `%s`, come documenti `%s`. */" % (
        tabella, voce.lower().replace("_", " ")))
    righe.append("class %s(" % classe)
    righe.append("    private val db: MyBudgetDb,")
    righe.append("    private val ledgerId: String,")
    righe.append(") : SyncAdapter {")
    righe.append("")
    righe.append("    override val entity = SyncEntity.%s" % voce)
    righe.append("")
    righe.append("    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =")
    righe.append("        db.syncQueries.syncChanged%s(ledgerId, dopo.quando, dopo.quale, limite.toLong())" % nome)
    righe.append("            .executeAsList().map { comeRecord(it) }")
    righe.append("")
    righe.append("    override fun quandoLocale(id: String): Long? =")
    righe.append("        db.syncQueries.sync%sById(id).executeAsOneOrNull()?.updated_at" % nome)
    righe.append("")
    righe.append("    override fun leggi(id: String): SyncRecord? =")
    righe.append("        db.syncQueries.sync%sById(id).executeAsOneOrNull()?.let { comeRecord(it) }" % nome)
    righe.append("")
    righe.append("    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {")
    righe.append("        val campi = record.fields")
    convalide, sostituzioni = blocco_convalide(tabella)
    righe.extend(convalide)
    righe.append("        db.syncQueries.syncUpsert%s(" % nome)
    for c, tipo, obb in cols:
        if c == "id":
            righe.append("            id = record.id,")
        elif c == "ledger_id":
            righe.append("            ledger_id = ledgerId,")
        elif c == "updated_at":
            righe.append("            updated_at = record.updatedAt,")
        elif c in sostituzioni:
            righe.append("            %s = %s," % (c, sostituzioni[c]))
        else:
            righe.append("            %s = %s," % (c, scrittura(c, tipo, obb)))
    righe.append("        )")
    righe.append("        return true")
    righe.append("    }")
    righe.append("")
    righe.append("    private fun comeRecord(riga: %s) = SyncRecord(" % classe_kotlin(tabella))
    righe.append("        entity = entity,")
    righe.append("        id = riga.id,")
    righe.append("        updatedAt = riga.updated_at,")
    righe.append("        deleted = riga.deleted_at != null,")
    righe.append("        fields = mapOf(")
    for c, tipo, obb in campi:
        righe.append('            "%s" to %s,' % (c, lettura(c, tipo, obb)))
    righe.append("        ),")
    righe.append("    )")
    righe.append("}")
    return "\n".join(righe)


def main():
    schema = io.open(os.path.join(ROOT, "docs", "schema.sql"), encoding="utf-8").read()

    testa = [
        "package it.mybudget.core.sync",
        "",
        "import it.mybudget.core.db.MyBudgetDb",
    ]
    for tabella, _, _ in ENTITA:
        testa.append("import it.mybudget.core.db.%s" % classe_kotlin(tabella))
    testa += [
        "",
        "/**",
        " * Gli adattatori, uno per tipo di dato.",
        " *",
        " * Generato da tools/genera_adattatori.py a partire da docs/schema.sql.",
        " * Non modificare a mano: correggere lo schema, o il generatore, e rigenerare.",
        " *",
        " * Scritti a mano sarebbero nove classi che elencano ognuna tutte le proprie",
        " * colonne quattro volte, e un campo dimenticato non farebbe fallire niente:",
        " * smetterebbe soltanto di viaggiare. In una sincronizzazione un campo che non",
        " * viaggia e' un dato vivo su un dispositivo e perso sull'altro, e lo si scopre",
        " * mesi dopo guardando due totali che non tornano.",
        " *",
        " * Fuori dai campi restano l'identificatore, che e' il nome del documento, il",
        " * registro, che e' il percorso, e la data di modifica, che sta gia' per conto",
        " * suo dentro [SyncRecord] perche' e' quella che decide chi vince.",
        " *",
        " * Il movimento non e' qui: e' **un solo documento** con dentro le sue righe e",
        " * i suoi tag - le regole di sicurezza non prevedono una collezione per le",
        " * righe - e sta scritto a mano in TransactionAdapter.kt.",
        " */",
        "",
    ]

    corpi = [adattatore(schema, t, v, c) for t, v, c in ENTITA]

    coda = [
        "",
        "/**",
        " * Tutti quelli generati, nell'ordine in cui si spediscono.",
        " *",
        " * L'ordine conta: un movimento che arriva prima del conto su cui sta e' un",
        " * movimento che l'altro dispositivo non sa dove mettere. Il movimento si",
        " * aggiunge da fuori, perche' non e' generato.",
        " */",
        "fun adattatoriGenerati(db: MyBudgetDb, ledgerId: String): List<SyncAdapter> = listOf(",
    ]
    for _, _, classe in ENTITA:
        coda.append("    %s(db, ledgerId)," % classe)
    coda.append(")")

    testo = "\n".join(testa) + "\n\n".join(corpi) + "\n" + "\n".join(coda) + "\n"
    io.open(OUT, "w", encoding="utf-8", newline="\n").write(testo)
    print("Adattatori.kt: %d tipi di dato" % len(ENTITA))


if __name__ == "__main__":
    main()
