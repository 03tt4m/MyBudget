# -*- coding: utf-8 -*-
"""Crea un .xlsx finto con la stessa struttura dell'export dell'app precedente.

Serve ai test: il file vero contiene cinque anni di movimenti personali e non
puo' stare in una repository. Questo invece e' inventato riga per riga, ha la
stessa forma e contiene di proposito tutte le insidie trovate nel file vero:
celle unite nel titolo, importi in valuta estera diversi da quelli in euro,
uno split scritto a mano, un commento vuoto, uno spazio finale nel nome di un
conto e una perdita di cassa.
"""
import io, os, sys
from datetime import datetime
import openpyxl

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8', errors='replace')

OUT = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    'core', 'src', 'jvmTest', 'resources', 'storico-campione.xlsx',
)

INTESTAZIONI_MOVIMENTI = [
    'Data e ora', 'Categoria', 'Conto', 'Importo in valuta predefinita',
    'Valuta predefinita', 'Importo in valuta del conto', 'Valuta conto',
    'Importo in valuta della transazione', 'Valuta transazione', 'Tag', 'Commento',
]
INTESTAZIONI_BONIFICI = [
    'Data e ora', 'In uscita', 'In entrata', 'Importo nella valuta in uscita',
    'Valuta in uscita', 'Importo nella valuta in entrata', 'Valuta in entrata', 'Commento',
]

SPESE = [
    # data, categoria, conto, importo EUR, importo conto, valuta conto, val.tx, commento
    ('2024-01-05', 'Alimentari', 'Conto Principale', 34.20, 34.20, 'EUR', '', 'Spesa Eurospin'),
    ('2024-01-05', 'Bar e ristoranti', 'Contanti', 1.20, 1.20, 'EUR', '', 'Caffè al bar'),
    ('2024-01-07', 'Amazon', 'Credito Negozio', 29.94, 29.94, 'EUR', '', 'Acquisto Amazon - Router (1/2)'),
    ('2024-01-07', 'Amazon', 'Conto Principale', 55.05, 55.05, 'EUR', '', 'Acquisto Amazon - Router (2/2)'),
    ('2024-01-12', 'Trasporti', 'Conto Principale', 12.50, 12.50, 'EUR', '', 'Biglietto treno'),
    ('2024-02-02', 'Bar e ristoranti', 'Conto Estero', 9.58, 9.73, 'USD', 'USD', 'Cena in viaggio'),
    ('2024-02-03', 'Vestiti e Accessori', 'Conto Estero', 30.44, 31.25, 'USD', 'USD', 'Maglietta'),
    ('2024-02-14', 'Salute', 'Conto Principale', 18.00, 18.00, 'EUR', '', 'Farmacia'),
    ('2024-03-01', 'Altro', 'Contanti', 5.00, 5.00, 'EUR', '', 'Perdita non registrata'),
    ('2024-03-04', 'Alimentari', 'PayPal ', 22.10, 22.10, 'EUR', '', ''),
    ('2024-03-09', 'Temu', 'Conto Principale', 15.00, 15.00, 'EUR', '', 'Acquisto Temu'),
    ('2024-03-15', 'Mezzi di trasporto', 'Conto Principale', 62.00, 62.00, 'EUR', '', 'Pieno benzina'),
]

ENTRATE = [
    ('2024-01-01', 'Fondi mensili', 'Conto Principale', 300.00, 300.00, 'EUR', '', 'Fondi Gennaio'),
    ('2024-01-20', 'Rimborso', 'Conto Principale', 40.00, 40.00, 'EUR', '', 'Rimborso pranzo'),
    ('2024-02-01', 'Fondi mensili', 'Conto Principale', 300.00, 300.00, 'EUR', '', 'Fondi Febbraio'),
    ('2024-02-28', 'Interessi', 'Risparmi', 1.35, 1.35, 'EUR', '', 'Interessi Febbraio'),
    ('2024-03-11', 'Reso Amazon', 'Credito Negozio', 12.99, 12.99, 'EUR', '', 'Reso articolo'),
]

BONIFICI = [
    ('2024-01-03', 'Conto Principale', 'Contanti', 100.00, 'EUR', '', '', 'Prelievo'),
    ('2024-01-30', 'Conto Principale', 'Risparmi', 250.00, 'EUR', '', '', ''),
    ('2024-02-01', 'Conto Principale', 'Conto Estero', 50.37, 'EUR', 50.00, 'USD', 'Cambio euro dollari'),
    ('2024-03-02', 'Risparmi', 'Conto Principale', 80.00, 'EUR', '', '', 'Rientro risparmi'),
]


def scrivi_foglio(ws, titolo, intestazioni, righe, costruisci):
    ws.cell(row=1, column=1, value=titolo)
    ws.merge_cells(start_row=1, start_column=1, end_row=1, end_column=len(intestazioni) - 1)
    for i, testo in enumerate(intestazioni, start=1):
        ws.cell(row=2, column=i, value=testo)
    for r, riga in enumerate(righe, start=3):
        for c, valore in enumerate(costruisci(riga), start=1):
            cella = ws.cell(row=r, column=c, value=valore)
            if c == 1:
                cella.number_format = 'dd/mm/yyyy'


wb = openpyxl.Workbook()

ws = wb.active
ws.title = 'Spese'
scrivi_foglio(
    ws, 'elenco spese', INTESTAZIONI_MOVIMENTI, SPESE,
    lambda r: [datetime.fromisoformat(r[0]), r[1], r[2], r[3], 'EUR', r[4], r[5], '', r[6], '', r[7]],
)

ws = wb.create_sheet('Entrate')
scrivi_foglio(
    ws, 'elenco entrate', INTESTAZIONI_MOVIMENTI, ENTRATE,
    lambda r: [datetime.fromisoformat(r[0]), r[1], r[2], r[3], 'EUR', r[4], r[5], '', r[6], '', r[7]],
)

ws = wb.create_sheet('Bonifici')
scrivi_foglio(
    ws, 'elenco bonifici', INTESTAZIONI_BONIFICI, BONIFICI,
    lambda r: [datetime.fromisoformat(r[0]), r[1], r[2], r[3], r[4], r[5], r[6], r[7]],
)

os.makedirs(os.path.dirname(OUT), exist_ok=True)
wb.save(OUT)
print('campione scritto: %s' % OUT)
print('  spese %d, entrate %d, bonifici %d' % (len(SPESE), len(ENTRATE), len(BONIFICI)))
