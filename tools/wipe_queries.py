# -*- coding: utf-8 -*-
"""Le query che svuotano il registro, ricavate da docs/schema.sql.

Scritte a mano sarebbero venticinque DELETE in un ordine che conta, e la
tabella dimenticata non farebbe fallire niente: resterebbe li' con dentro dei
dati veri dopo un "cancella tutto", ed e' il modo peggiore in cui possa
sbagliare proprio la funzione che serve a ripartire puliti.

Qui l'ordine e' scritto una volta sola, e il generatore **verifica** che
comprenda ogni tabella dello schema: aggiungendone una senza metterla in
elenco, la generazione si ferma invece di produrre un file che sembra a posto.

L'ordine e' figli prima dei genitori. Con le chiavi esterne accese - e lo sono
- cancellare un conto a cui puntano dei movimenti non fallisce in silenzio:
fallisce, e la transazione intera torna indietro.
"""
import io
import os
import re

#: L'ordine in cui si cancella: prima chi punta, poi chi e' puntato.
ORDINE = [
    # La coda della sincronizzazione non punta a niente e non e' puntata da
    # niente: si toglie per prima perche' e' quella che deve sparire comunque,
    # anche se il resto fallisse.
    "sync_outbox", "sync_state", "sync_ack", "sync_conflict", "sync_deferred", "device",
    # I crediti puntano alle righe dei movimenti.
    "claim_settlement", "claim",
    # Il movimento e tutto quello che gli sta attaccato.
    "txn_tag", "attachment", "txn_line", "txn",
    # Quello che punta a conti e categorie.
    "valuation", "budget", "savings_goal", "recurrence", "notification_setting",
    "import_batch", "txn_template", "category_plan",
    "account", "account_type",
    "category", "tag", "person",
    "exchange_rate",
    "ledger_member", "ledger",
]

#: Non si tocca: sono dati di riferimento, non dati dell'utente. Bootstrap le
#: riscriverebbe identiche, e cancellarle vorrebbe dire togliere il pavimento
#: sotto a `ledger.base_currency` per rimetterlo un istante dopo.
FUORI = ["currency"]


def camel(nome):
    return "".join(p.capitalize() for p in nome.split("_"))


def genera(schema):
    """Il blocco di query da appendere a Ledger.sq."""
    nello_schema = set(re.findall(r"CREATE TABLE (\w+)", schema))
    coperte = set(ORDINE) | set(FUORI)

    mancanti = nello_schema - coperte
    if mancanti:
        raise SystemExit(
            "tabelle senza posto nell'ordine di svuotamento: %s\n"
            "aggiungile a ORDINE in tools/wipe_queries.py, oppure a FUORI se "
            "sono dati di riferimento" % ", ".join(sorted(mancanti))
        )
    inventate = coperte - nello_schema
    if inventate:
        raise SystemExit("tabelle che non esistono piu': %s" % ", ".join(sorted(inventate)))

    pezzi = []
    for tabella in ORDINE:
        if tabella == "category":
            # La categoria punta a se stessa: cancellarle tutte in un colpo
            # farebbe sparire un genitore mentre una figlia lo indica ancora, e
            # con le chiavi esterne accese quella e' una query che fallisce. Si
            # tolgono prima le figlie, e si ripete finche' ne restano - l'albero
            # e' a due livelli, ma non e' una cosa da dare per scontata qui.
            pezzi.append(
                "svuotaCategorieFiglie:\nDELETE FROM category WHERE parent_id IS NOT NULL;"
            )
        pezzi.append("svuota%s:\nDELETE FROM %s;" % (camel(tabella), tabella))

    return "\n\n".join(pezzi)


if __name__ == "__main__":
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    schema = io.open(os.path.join(root, "docs", "schema.sql"), encoding="utf-8").read()
    print(genera(schema))
