# -*- coding: utf-8 -*-
"""Le query della sincronizzazione, ricavate dalle colonne di docs/schema.sql.

Scritte a mano sarebbero undici tabelle per tre query, con l'elenco completo
delle colonne ripetuto ogni volta: la prima colonna aggiunta e dimenticata
sarebbe un dato che smette di viaggiare senza che nessuno se ne accorga - e in
una sincronizzazione un dato che non viaggia e' un dato perso su un dispositivo
e vivo sull'altro. Qui l'elenco lo legge lo schema.

Scrivere una riga arrivata dal server e' un UPSERT: `ON CONFLICT DO UPDATE`.
Non `INSERT OR REPLACE`, che cancella la riga in conflitto prima di riscriverla
- e con le chiavi esterne accese cancellare un conto a cui puntano dei movimenti
fallisce, mentre su una transazione staccherebbe i crediti attaccati alle sue
righe. Aggiornare al suo posto non tocca nessun riferimento.

L'UPSERT esiste da SQLite 3.24, e ci si puo' contare da quando il pavimento e'
Android 11, che porta la 3.28. Prima erano due query: un SELECT per guardare se
la riga c'era, e poi un UPDATE oppure un INSERT.
"""
import io
import os
import re

#: Le tabelle che viaggiano, nell'ordine in cui si spediscono: prima quelle a
#: cui le altre puntano. `txn_line` non e' un'entita' a se' - viaggia dentro il
#: documento della sua transazione - ma le query le servono lo stesso.
SYNC_TABLES = [
    "account_type", "account", "category", "tag", "person",
    "txn", "txn_line", "claim", "claim_settlement", "recurrence",
    "budget", "savings_goal", "txn_template", "category_plan", "notification_setting",
]

TIPI = ("TEXT", "INTEGER", "REAL", "BLOB")

#: Non hanno `ledger_id`: si filtrano attraverso la riga che le contiene.
SENZA_REGISTRO = {"txn_line"}


def _corpo_tabella(schema, tabella):
    inizio = re.search(r"CREATE TABLE %s\s*\(" % re.escape(tabella), schema)
    if inizio is None:
        raise SystemExit("tabella non trovata nello schema: %s" % tabella)
    profondita = 0
    for i in range(inizio.end() - 1, len(schema)):
        if schema[i] == "(":
            profondita += 1
        elif schema[i] == ")":
            profondita -= 1
            if profondita == 0:
                return schema[inizio.end():i]
    raise SystemExit("parentesi non chiusa per %s" % tabella)


def colonne(schema, tabella):
    """[(nome, tipo, obbligatoria)] delle colonne, saltando i vincoli di tabella."""
    fuori = []
    for riga in _corpo_tabella(schema, tabella).split("\n"):
        riga = riga.split("--")[0].strip().rstrip(",")
        if not riga:
            continue
        pezzi = riga.split()
        if len(pezzi) < 2:
            continue
        if pezzi[0].upper() in ("PRIMARY", "UNIQUE", "FOREIGN", "CHECK", "CONSTRAINT"):
            continue
        if pezzi[1].upper() not in TIPI:
            continue
        fuori.append((pezzi[0], pezzi[1].upper(), "NOT NULL" in riga.upper()))
    return fuori


def camel(nome):
    return "".join(p.capitalize() for p in nome.split("_"))


def genera(schema):
    """Il blocco di query da appendere a Sync.sq."""
    pezzi = []
    for tabella in SYNC_TABLES:
        cols = [c for c, _, _ in colonne(schema, tabella)]
        nome = camel(tabella)
        dove = "" if tabella in SENZA_REGISTRO else "ledger_id = :ledgerId AND "

        pezzi.append(
            "-- Quelle che vengono **dopo una certa posizione**, dalla piu' vecchia.\n"
            "--\n"
            "-- La posizione e' una coppia, non un istante: (quando, quale). Con il\n"
            "-- solo istante due righe scritte nello stesso millisecondo si\n"
            "-- nascondono a vicenda - la prima spedita porta il segnalibro a quel\n"
            "-- millisecondo, e le altre non sono piu' 'dopo' niente. Non e' un caso\n"
            "-- di scuola: l'importatore prende l'ora una volta sola e la scrive su\n"
            "-- tutte e duemilaquattrocento le righe dello storico, e cosi' ne\n"
            "-- partivano ottantotto su cinquecento senza che niente sembrasse rotto.\n"
            "--\n"
            "-- Le cancellate ci sono: sparire e' una modifica da propagare come le altre.\n"
            "syncChanged{n}:\n"
            "SELECT * FROM {t}\n"
            "WHERE {dove}(updated_at > :dopo OR (updated_at = :dopo AND id > :dopoId))\n"
            "ORDER BY updated_at, id\n"
            "LIMIT :limite;".format(n=nome, t=tabella, dove=dove)
        )
        pezzi.append(
            "sync{n}ById:\nSELECT * FROM {t} WHERE id = :id;".format(n=nome, t=tabella)
        )
        aggiornamenti = ",\n    ".join(
            "{c} = excluded.{c}".format(c=c) for c in cols if c != "id"
        )
        pezzi.append(
            "syncUpsert{n}:\n"
            "INSERT INTO {t} ({cols})\nVALUES ({par})\n"
            "ON CONFLICT(id) DO UPDATE SET\n    {agg};".format(
                n=nome,
                t=tabella,
                cols=", ".join(cols),
                par=", ".join(":" + c for c in cols),
                agg=aggiornamenti,
            )
        )

    # Le righe di una transazione: servono tutte insieme, perche' il documento
    # e' uno solo. Quelle sparite si cancellano in modo logico, non davvero:
    # un credito potrebbe ancora puntarci.
    pezzi.append(
        "syncLinesOfTxn:\nSELECT * FROM txn_line WHERE txn_id = :txnId ORDER BY sort_order;"
    )
    pezzi.append(
        "syncSoftDeleteLinesNotIn:\n"
        "UPDATE txn_line SET deleted_at = :quando, updated_at = :quando\n"
        "WHERE txn_id = :txnId AND deleted_at IS NULL AND id NOT IN :vive;"
    )
    pezzi.append(
        "syncSoftDeleteAllLines:\n"
        "UPDATE txn_line SET deleted_at = :quando, updated_at = :quando\n"
        "WHERE txn_id = :txnId AND deleted_at IS NULL;"
    )
    pezzi.append(
        "syncTagsOfTxn:\nSELECT tag_id FROM txn_tag WHERE txn_id = :txnId AND deleted_at IS NULL ORDER BY tag_id;"
    )
    pezzi.append(
        "syncClearTagsOfTxn:\n"
        "UPDATE txn_tag SET deleted_at = :quando, updated_at = :quando WHERE txn_id = :txnId;"
    )

    return "\n\n".join(pezzi)


if __name__ == "__main__":
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    schema = io.open(os.path.join(root, "docs", "schema.sql"), encoding="utf-8").read()
    print(genera(schema))
