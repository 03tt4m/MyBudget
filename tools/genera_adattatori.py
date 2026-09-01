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

ATTENZIONE: questo generatore non produce ancora le convalide sui riferimenti
che oggi vivono solo in Adattatori.kt scritte a mano dopo l'ultima generazione
- la valuta di conto/budget/obiettivo/credito/saldatura, il tipo di conto con
ripiego, category_id/account_id/txn_id azzerati se non validi, e soprattutto
il prerequisito obbligatorio di CLAIM (txn_line_id, person_id) e
CLAIM_SETTLEMENT (claim_id) che fa restituire `false` invece di scrivere una
riga con un riferimento rotto. Rilanciare questo script sovrascriverebbe tutte
queste convalide: prima di farlo, riportale qui.
"""
import io
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sync_queries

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
    """Da campo del documento a valore da scrivere in colonna."""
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
    righe.append("    override fun scrivi(record: SyncRecord): Boolean {")
    righe.append("        val campi = record.fields")
    righe.append("        db.syncQueries.syncUpsert%s(" % nome)
    for c, tipo, obb in cols:
        if c == "id":
            righe.append("            id = record.id,")
        elif c == "ledger_id":
            righe.append("            ledger_id = ledgerId,")
        elif c == "updated_at":
            righe.append("            updated_at = record.updatedAt,")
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
