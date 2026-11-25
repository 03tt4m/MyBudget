# -*- coding: utf-8 -*-
"""Genera i file .sq di SQLDelight a partire da docs/schema.sql.

Lo schema resta la fonte unica: qui si taglia soltanto cio' che SQLDelight
non accetta (le PRAGMA) e si raggruppano gli oggetti per dominio.
"""
import io, os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8', errors='replace')

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "core", "src", "commonMain", "sqldelight", "it", "mybudget", "core", "db")
schema = io.open(os.path.join(ROOT, "docs", "schema.sql"), encoding='utf-8').read()

# statement completi, con il blocco di commento che li precede
blocks = []
buf = []
for line in schema.split('\n'):
    if line.startswith('PRAGMA'):
        continue
    buf.append(line)
    # Il corpo di un trigger ha i suoi ';': il blocco finisce solo a END;.
    in_trigger = any(re.match(r'\s*CREATE\s+TRIGGER', l, re.I) for l in buf)
    chiude = line.strip().upper() == 'END;' if in_trigger else line.rstrip().endswith(';')
    if chiude:
        blocks.append('\n'.join(buf).strip())
        buf = []
if [l for l in buf if l.strip()]:
    blocks.append('\n'.join(buf).strip())


def obj_name(sql):
    m = re.search(r'CREATE\s+(TABLE|VIEW|INDEX|TRIGGER)\s+(\w+)', sql, re.I)
    return (m.group(1).upper(), m.group(2)) if m else (None, None)


def table_of_index(sql):
    m = re.search(r'CREATE\s+(?:INDEX|TRIGGER)\s+\w+\s+.*?\bON\s+(\w+)', sql, re.I | re.S)
    return m.group(1) if m else None


GROUPS = [
    ("Ledger",       ["ledger", "ledger_member"]),
    ("Currency",     ["currency", "exchange_rate"]),
    ("Account",      ["account_type", "account"]),
    ("Category",     ["category", "tag"]),
    ("Person",       ["person"]),
    ("ImportBatch",  ["import_batch"]),
    ("Txn",          ["txn", "txn_line", "txn_tag", "attachment"]),
    ("Claim",        ["claim", "claim_settlement"]),
    ("Valuation",    ["valuation"]),
    ("Recurrence",   ["recurrence"]),
    ("Budget",       ["budget", "savings_goal", "category_plan"]),
    ("Template",     ["txn_template"]),
    ("Notification", ["notification_setting"]),
    ("Sync",         ["sync_outbox", "sync_state", "sync_ack", "sync_conflict", "sync_deferred", "device"]),
    ("Views",        ["v_account_balance", "v_person_balance"]),
]
where = {}
for fname, tables in GROUPS:
    for t in tables:
        where[t] = fname

files = {f: [] for f, _ in GROUPS}
orphans = []
for b in blocks:
    kind, name = obj_name(b)
    if kind is None:
        continue
    target = None
    if kind in ('TABLE', 'VIEW'):
        target = where.get(name)
    elif kind in ('INDEX', 'TRIGGER'):
        target = where.get(table_of_index(b))
    if target:
        files[target].append(b)
    else:
        orphans.append((kind, name))

# --- query di base, cosi' il modulo nasce con un'API utilizzabile ---
QUERIES = {
    "Template": """
selectTemplates:
SELECT * FROM txn_template
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY use_count DESC, name COLLATE NOCASE;

insertTemplate:
INSERT INTO txn_template VALUES ?;

softDeleteTemplate:
UPDATE txn_template SET deleted_at = :now, updated_at = :now WHERE id = :id;

useTemplate:
UPDATE txn_template SET use_count = use_count + 1, updated_at = :now WHERE id = :id;
""",
    "Account": """
selectAllAccounts:
SELECT * FROM account
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY sort_order, name;

selectActiveAccounts:
SELECT * FROM account
WHERE ledger_id = :ledgerId AND deleted_at IS NULL AND archived = 0 AND closed = 0
ORDER BY sort_order, name;

selectAccountsNeedingOpeningBalance:
SELECT * FROM account
WHERE ledger_id = :ledgerId AND deleted_at IS NULL AND needs_opening_balance = 1
ORDER BY sort_order, name;

selectAccountById:
SELECT * FROM account WHERE id = :id;

insertAccount:
INSERT INTO account VALUES ?;

setAccountArchived:
UPDATE account SET archived = :archived, archived_at = :archivedAt, updated_at = :updatedAt
WHERE id = :id;

setAccountClosed:
UPDATE account SET closed = :closed, closed_at = :closedAt, updated_at = :updatedAt
WHERE id = :id;

-- L'ordine deciso a mano trascinando i conti. Si scrive una riga per conto
-- della sezione toccata, e non tutto il registro: chi riordina i contanti non
-- deve far viaggiare anche gli investimenti alla sincronizzazione.
setAccountSortOrder:
UPDATE account SET sort_order = :sortOrder, updated_at = :updatedAt WHERE id = :id;

setOpeningBalance:
UPDATE account
SET opening_balance = :openingBalance, opening_date = :openingDate,
    needs_opening_balance = 0, updated_at = :updatedAt
WHERE id = :id;

-- Quello che la schermata del conto sa modificare. Fuori restano il saldo
-- iniziale, l'archiviazione e la chiusura: hanno gia' la loro query perche'
-- non sono campi di un modulo ma decisioni con una data.
updateAccount:
UPDATE account
SET name = :name, type_id = :typeId, currency = :currency,
    counts_liquidity = :countsLiquidity, counts_net_worth = :countsNetWorth,
    low_balance_alert = :lowBalanceAlert, color = :color, icon = :icon,
    notes = :notes, updated_at = :updatedAt
WHERE id = :id;

-- Quanto pesano le righe di un conto, quante sono e da quando.
--   total     serve a ricavare il saldo iniziale da quello di oggi:
--             iniziale = dichiarato - somma delle righe.
--   firstDate e' il primo movimento, e il saldo iniziale deve essere datato
--             prima di quello: la vista dei saldi somma tutte le righe senza
--             guardare le date, quindi una data piu' avanti conterebbe due
--             volte quello che sta in mezzo.
sumLinesOfAccount:
SELECT CAST(COALESCE(SUM(l.amount), 0) AS INTEGER) AS total,
       COUNT(*) AS movements,
       MIN(t.txn_date) AS firstDate
FROM txn_line l
JOIN txn t ON t.id = l.txn_id
WHERE l.account_id = :accountId
  AND l.deleted_at IS NULL AND t.deleted_at IS NULL;

-- Le stesse tre cose per tutti i conti insieme: l'elenco le vuole per venti
-- conti, e chiederle una riga alla volta si sentirebbe.
linesByAccount:
SELECT l.account_id AS accountId,
       CAST(COALESCE(SUM(l.amount), 0) AS INTEGER) AS total,
       COUNT(*) AS movements,
       MIN(t.txn_date) AS firstDate
FROM txn_line l
JOIN txn t ON t.id = l.txn_id
WHERE l.ledger_id = :ledgerId
  AND l.deleted_at IS NULL AND t.deleted_at IS NULL
GROUP BY l.account_id;

-- Quanto pesavano le righe di un conto PRIMA di una certa data.
--
-- E' il saldo di partenza di un estratto conto: quello che c'era la sera prima
-- del periodo. Ricavarlo scorrendo tutte le righe del conto e fermandosi alla
-- data vorrebbe dire tirare in memoria cinque anni di movimenti per sommarne
-- la meta' e buttare il resto.
sumLinesOfAccountBefore:
SELECT CAST(COALESCE(SUM(l.amount), 0) AS INTEGER) AS total
FROM txn_line l
JOIN txn t ON t.id = l.txn_id
WHERE l.account_id = :accountId
  AND l.deleted_at IS NULL AND t.deleted_at IS NULL
  AND t.txn_date < :fromDate;

selectAllAccountTypes:
SELECT * FROM account_type
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY sort_order, name;

insertAccountType:
INSERT INTO account_type VALUES ?;
""",
    "Category": """
-- Alfabetico, e non nell'ordine in cui sono state create: con settanta
-- categorie si cerca la lettera. `COLLATE NOCASE` perche' "Altro" e "altro"
-- sono la stessa lettera, e separarli spedirebbe meta' elenco in cima.
selectAllCategories:
SELECT * FROM category
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY name COLLATE NOCASE;

selectRootCategories:
SELECT * FROM category
WHERE ledger_id = :ledgerId AND deleted_at IS NULL AND parent_id IS NULL AND kind = :kind
ORDER BY name COLLATE NOCASE;

selectChildCategories:
SELECT * FROM category
WHERE ledger_id = :ledgerId AND deleted_at IS NULL AND parent_id = :parentId
ORDER BY name COLLATE NOCASE;

insertCategory:
INSERT INTO category VALUES ?;

selectCategoryById:
SELECT * FROM category WHERE id = :id;

updateCategory:
UPDATE category
SET name = :name, parent_id = :parentId, icon = :icon, color = :color,
    updated_at = :updatedAt
WHERE id = :id;

-- Le categorie usate non si cancellano, si archiviano: i movimenti che le usano
-- restano, e una spesa del 2021 senza categoria sarebbe un buco nello storico.
setCategoryArchived:
UPDATE category SET archived = :archived, updated_at = :updatedAt WHERE id = :id;

-- Quelle che non ha mai usato nessuno invece si cancellano: non c'e' niente da
-- lasciare orfano, e tenerle archiviate sporca l'elenco e basta. Cancellazione
-- logica come tutto il resto, altrimenti l'altro dispositivo non saprebbe che
-- sono sparite e le rimanderebbe indietro alla prima sincronizzazione.
softDeleteCategory:
UPDATE category SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id;

setCategorySortOrder:
UPDATE category SET sort_order = :sortOrder, updated_at = :updatedAt WHERE id = :id;

-- Quanti movimenti usano ogni categoria. Serve prima di archiviarne una:
-- "questa la usi 143 volte" cambia la decisione.
usageByCategory:
SELECT l.category_id AS categoryId, COUNT(*) AS movements
FROM txn_line l
JOIN txn t ON t.id = l.txn_id
WHERE l.ledger_id = :ledgerId AND l.deleted_at IS NULL AND t.deleted_at IS NULL
GROUP BY l.category_id;

-- La ricategorizzazione in blocco lavora sulle righe e non sulle transazioni:
-- una spesa divisa ha righe in categorie diverse, e spostarle tutte insieme
-- rovinerebbe proprio i casi per cui lo split esiste.
recategoriseLines:
UPDATE txn_line SET category_id = :categoryId, updated_at = :updatedAt
WHERE id IN ?;

selectAllTags:
SELECT * FROM tag
WHERE ledger_id = :ledgerId AND deleted_at IS NULL AND archived = 0
ORDER BY name;

-- Anche quelli archiviati: la schermata dei tag deve poterli riattivare.
selectEveryTag:
SELECT * FROM tag
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY archived, name COLLATE NOCASE;

selectTagById:
SELECT * FROM tag WHERE id = :id;

insertTag:
INSERT INTO tag VALUES ?;

updateTag:
UPDATE tag SET name = :name, color = :color, updated_at = :updatedAt WHERE id = :id;

setTagArchived:
UPDATE tag SET archived = :archived, updated_at = :updatedAt WHERE id = :id;

usageByTag:
SELECT tt.tag_id AS tagId, COUNT(*) AS movements
FROM txn_tag tt
JOIN txn t ON t.id = tt.txn_id
WHERE t.ledger_id = :ledgerId AND tt.deleted_at IS NULL AND t.deleted_at IS NULL
GROUP BY tt.tag_id;
""",
    "Txn": """
selectAllTxns:
SELECT * FROM txn WHERE ledger_id = :ledgerId;

selectAllTxnLines:
SELECT * FROM txn_line WHERE ledger_id = :ledgerId;

selectAllTxnTags:
SELECT tt.* FROM txn_tag tt JOIN txn t ON t.id = tt.txn_id WHERE t.ledger_id = :ledgerId;

insertTxn:
INSERT INTO txn VALUES ?;

insertTxnLine:
INSERT INTO txn_line VALUES ?;

selectTxnById:
SELECT * FROM txn WHERE id = :id;

selectLinesOfTxn:
SELECT * FROM txn_line
WHERE txn_id = :txnId AND deleted_at IS NULL
ORDER BY sort_order;

selectTxnsBetween:
SELECT * FROM txn
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
  AND txn_date >= :fromDate AND txn_date <= :toDate
ORDER BY txn_date DESC, txn_time DESC, created_at DESC;

selectTxnsOfBatch:
SELECT * FROM txn WHERE import_batch_id = :batchId;

softDeleteTxn:
UPDATE txn SET deleted_at = :deletedAt, updated_at = :updatedAt WHERE id = :id;

softDeleteLinesOfTxn:
UPDATE txn_line SET deleted_at = :deletedAt, updated_at = :updatedAt WHERE txn_id = :txnId;

updateTxn:
UPDATE txn
SET kind = :kind, txn_date = :txnDate, txn_time = :txnTime, note = :note,
    person_id = :personId, updated_at = :updatedAt
WHERE id = :id;

-- Le righe di una transazione in modifica si aggiornano al loro posto.
--
-- Prima si cancellavano tutte e si riscrivevano da capo, che con due o tre
-- righe costava meno codice. Non si puo' piu': un credito e' attaccato a una
-- riga, e cancellarla per rifarla lo staccherebbe. Con le chiavi esterne
-- attive non lo staccherebbe nemmeno, fallirebbe e basta.
updateTxnLine:
UPDATE txn_line
SET account_id = :accountId, category_id = :categoryId, amount = :amount,
    currency = :currency, amount_base = :amountBase, base_currency = :baseCurrency,
    applied_rate = :appliedRate, reference_rate = :referenceRate,
    entered_amount = :enteredAmount, entered_currency = :enteredCurrency,
    direction = :direction, line_note = :lineNote, sort_order = :sortOrder,
    updated_at = :updatedAt
WHERE id = :id;

-- Una riga che sparisce da una transazione modificata: resta con la data di
-- cancellazione, perche' qualcosa potrebbe ancora puntarci.
softDeleteLine:
UPDATE txn_line SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id;

hardDeleteTagsOfTxn:
DELETE FROM txn_tag WHERE txn_id = :txnId;

-- Un tag tolto da un movimento non sparisce: resta con la data di
-- cancellazione, come tutto il resto. Sparendo davvero, la sincronizzazione
-- successiva non troverebbe niente da propagare e l'altro dispositivo
-- rimanderebbe indietro il tag che si era appena tolto.
softDeleteTxnTag:
UPDATE txn_tag SET deleted_at = :deletedAt, updated_at = :deletedAt
WHERE txn_id = :txnId AND tag_id = :tagId;

recentNotes:
SELECT t.note AS note, l.category_id AS categoryId, l.account_id AS accountId,
       l.amount AS amount, MAX(t.txn_date) AS lastDate, COUNT(*) AS uses
FROM txn t
JOIN txn_line l ON l.txn_id = t.id
WHERE t.ledger_id = :ledgerId
  AND t.deleted_at IS NULL AND l.deleted_at IS NULL
  AND t.kind = :kind
  AND t.note IS NOT NULL AND t.note != ''
GROUP BY t.note
ORDER BY uses DESC, lastDate DESC
LIMIT :limit;

lastUsedFor:
SELECT l.account_id AS accountId, l.category_id AS categoryId
FROM txn t
JOIN txn_line l ON l.txn_id = t.id
WHERE t.ledger_id = :ledgerId AND t.kind = :kind
  AND t.deleted_at IS NULL AND l.deleted_at IS NULL
ORDER BY t.created_at DESC
LIMIT 1;

-- Le categorie usate piu' spesso da una data in poi, per proporle in cima al
-- selettore.
mostUsedCategories:
SELECT l.category_id AS categoryId, COUNT(*) AS uses
FROM txn t
JOIN txn_line l ON l.txn_id = t.id
WHERE t.ledger_id = :ledgerId AND t.kind = :kind
  AND t.deleted_at IS NULL AND l.deleted_at IS NULL
  AND l.category_id IS NOT NULL
  AND t.txn_date >= :fromDay
GROUP BY l.category_id
-- A parita' di uso vince la piu' recente, poi l'id: un ordine stabile, se no
-- con il LIMIT una categoria entra ed esce dai chip da un'apertura all'altra.
ORDER BY uses DESC, MAX(t.txn_date) DESC, l.category_id
LIMIT :limit;

-- La data dell'ultimo movimento inserito, per il tasto "come l'ultima".
-- L'ordine e' per created_at e non per txn_date: "l'ultima" e' quella che si
-- e' appena scritta, anche se era datata il mese scorso.
lastEnteredDate:
SELECT txn_date FROM txn
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY created_at DESC
LIMIT 1;

insertTxnTag:
INSERT OR REPLACE INTO txn_tag VALUES ?;

tagsOfTxn:
SELECT t.* FROM tag t
JOIN txn_tag tt ON tt.tag_id = t.id
WHERE tt.txn_id = :txnId AND tt.deleted_at IS NULL AND t.deleted_at IS NULL;

-- I tag di tutti i movimenti di un periodo in un colpo solo. Un elenco di
-- duecento righe che chiedesse i propri tag una alla volta farebbe duecento
-- interrogazioni, e si sentirebbe scorrendo.
tagsOfTxnsBetween:
SELECT tt.txn_id AS txnId, t.id AS tagId, t.name AS name, t.color AS color
FROM txn t2
JOIN txn_tag tt ON tt.txn_id = t2.id
JOIN tag t ON t.id = tt.tag_id
WHERE t2.ledger_id = :ledgerId AND t2.deleted_at IS NULL
  AND t2.txn_date >= :fromDate AND t2.txn_date <= :toDate
  AND tt.deleted_at IS NULL AND t.deleted_at IS NULL
ORDER BY t.name COLLATE NOCASE;

countTxnsOfBatch:
SELECT COUNT(*) FROM txn WHERE import_batch_id = :batchId AND deleted_at IS NULL;

linesBetween:
SELECT l.id AS lineId, l.txn_id AS txnId, l.account_id AS accountId,
       l.category_id AS categoryId, l.amount AS amount, l.currency AS currency,
       l.amount_base AS amountBase, l.direction AS direction,
       l.entered_amount AS enteredAmount, l.entered_currency AS enteredCurrency,
       t.kind AS kind, t.txn_date AS txnDate, t.txn_time AS txnTime, t.note AS note
FROM txn_line l
JOIN txn t ON t.id = l.txn_id
WHERE l.ledger_id = :ledgerId
  AND l.deleted_at IS NULL AND t.deleted_at IS NULL
  AND t.txn_date >= :fromDate AND t.txn_date <= :toDate
ORDER BY t.txn_date DESC, t.txn_time DESC, t.created_at DESC;

-- Le stesse, ma su tutto il registro. La migrazione dei rimborsi storici
-- guarda cinque anni in una volta per abbinare un'entrata alla spesa che
-- copriva: chiederli anno per anno vorrebbe dire scrivere un ciclo attorno
-- alla stessa cosa, e chiederli movimento per movimento sono duemila query.
allLines:
SELECT l.id AS lineId, l.txn_id AS txnId, l.account_id AS accountId,
       l.category_id AS categoryId, l.amount AS amount, l.currency AS currency,
       l.amount_base AS amountBase, l.direction AS direction,
       t.kind AS kind, t.txn_date AS txnDate, t.txn_time AS txnTime, t.note AS note
FROM txn_line l
JOIN txn t ON t.id = l.txn_id
WHERE l.ledger_id = :ledgerId
  AND l.deleted_at IS NULL AND t.deleted_at IS NULL
ORDER BY t.txn_date DESC, t.created_at DESC;

spendingByCategoryBetween:
SELECT l.category_id AS categoryId, COUNT(*) AS movements, SUM(l.amount_base) AS total
FROM txn_line l
JOIN txn t ON t.id = l.txn_id
WHERE l.ledger_id = :ledgerId
  AND l.deleted_at IS NULL AND t.deleted_at IS NULL
  AND t.txn_date >= :fromDate AND t.txn_date <= :toDate
  AND t.kind = :kind
GROUP BY l.category_id;

-- Tutto quello che c'e' su una riga, per l'export.
--
-- `linesBetween` non basta e non va allargata: la home la chiama per disegnare
-- un elenco, e portarsi dietro i tassi di cambio e la nota di riga a ogni
-- scorrimento sarebbe pagare tutto l'anno per una funzione che si usa due
-- volte. Qui invece manca deliberatamente il DESC: un foglio si legge dal
-- vecchio al nuovo, e un estratto conto con il saldo progressivo si puo'
-- calcolare solo in quel verso.
exportLinesBetween:
SELECT l.id AS lineId, l.txn_id AS txnId, l.account_id AS accountId,
       l.category_id AS categoryId, l.amount AS amount, l.currency AS currency,
       l.amount_base AS amountBase, l.base_currency AS baseCurrency,
       l.applied_rate AS appliedRate, l.reference_rate AS referenceRate,
       l.entered_amount AS enteredAmount, l.entered_currency AS enteredCurrency,
       l.direction AS direction, l.line_note AS lineNote, l.sort_order AS sortOrder,
       t.kind AS kind, t.txn_date AS txnDate, t.txn_time AS txnTime,
       t.note AS note, t.person_id AS personId
FROM txn_line l
JOIN txn t ON t.id = l.txn_id
WHERE l.ledger_id = :ledgerId
  AND l.deleted_at IS NULL AND t.deleted_at IS NULL
  AND t.txn_date >= :fromDate AND t.txn_date <= :toDate
ORDER BY t.txn_date, t.txn_time, t.created_at, l.sort_order;

selectAllAttachments:
SELECT * FROM attachment WHERE ledger_id = :ledgerId;

insertAttachment:
INSERT INTO attachment VALUES ?;
""",
    "Views": """
accountBalance:
SELECT * FROM v_account_balance WHERE ledger_id = :ledgerId;

-- La schermata di un conto ne guarda uno alla volta: chiedere il saldo di
-- tutto il registro per poi scartarne diciannove sarebbe sprecato.
balanceOfAccount:
SELECT * FROM v_account_balance WHERE account_id = :accountId;

personBalance:
SELECT * FROM v_person_balance WHERE ledger_id = :ledgerId;
""",
    "Sync": """
enqueue:
INSERT INTO sync_outbox (ledger_id, entity, entity_id, operation, payload, queued_at)
VALUES (:ledgerId, :entity, :entityId, :operation, :payload, :queuedAt);

selectPending:
SELECT * FROM sync_outbox WHERE ledger_id = :ledgerId ORDER BY queued_at LIMIT :limit;

deleteFromOutbox:
DELETE FROM sync_outbox WHERE id = :id;

markAttempt:
UPDATE sync_outbox SET attempts = attempts + 1, last_error = :error WHERE id = :id;

-- Quello che e' gia' in coda e non va rimesso: la coda si riempie
-- confrontando updated_at con il segnalibro, e fra un giro e l'altro la stessa
-- riga puo' ricapitare. Due voci per la stessa cosa sarebbero due scritture
-- identiche pagate due volte sul piano gratuito.
pendingIdsOf:
SELECT entity_id FROM sync_outbox WHERE ledger_id = :ledgerId AND entity = :entity;

-- Non conta le righe bloccate (vedi sotto): un documento che il server
-- rifiuta in modo definitivo non e' "ancora da mandare", non partira' mai
-- piu' da solo. Contarlo lo stesso e' il "111 che non scende mai" segnalato
-- da chi usa l'app - il correttivo del 29/8 le ha rese visibili altrove ma
-- non le aveva tolte da qui.
countPending:
SELECT COUNT(*) FROM sync_outbox WHERE ledger_id = :ledgerId AND attempts < :soglia;

-- Quante volte una riga ha gia' fallito, per non insistere all'infinito su
-- qualcosa che il server rifiuta sempre.
selectStuck:
SELECT * FROM sync_outbox WHERE ledger_id = :ledgerId AND attempts >= :soglia;

-- L'ultimo errore visibile anche prima che una riga sia dichiarata bloccata:
-- aspettare cinque giri falliti per dire perche' non parte niente e' un'attesa
-- che non serve a nessuno, ne' a chi guarda le impostazioni ne' a chi deve
-- capire un difetto segnalato.
selectPeggiore:
SELECT * FROM sync_outbox WHERE ledger_id = :ledgerId AND attempts > 0
ORDER BY attempts DESC, queued_at ASC LIMIT 1;

resetAllAttempts:
UPDATE sync_outbox SET attempts = 0, last_error = NULL WHERE ledger_id = :ledgerId;

deleteAllFromOutbox:
DELETE FROM sync_outbox WHERE ledger_id = :ledgerId;

-- ------------------------------------------------------------ i segnalibri
syncState:
SELECT * FROM sync_state WHERE ledger_id = :ledgerId AND entity = :entity;

setSyncState:
INSERT OR REPLACE INTO sync_state (
    ledger_id, entity, last_pulled_at, last_pushed_at,
    last_pulled_cursor, last_pulled_id, last_pushed_id
)
VALUES (
    :ledgerId, :entity, :lastPulledAt, :lastPushedAt,
    :lastPulledCursor, :lastPulledId, :lastPushedId
);

-- ---------------------------------------------------------- le ricevute
-- Che cosa il server ha gia' delle righe che stiamo per spedire.
--
-- Si chiedono in blocco e non una per una: il lotto ne guarda duecento, e
-- duecento interrogazioni per decidere se spedire sono piu' lavoro di quello
-- che si voleva risparmiare.
acksOf:
SELECT entity_id, updated_at FROM sync_ack
WHERE ledger_id = :ledgerId AND entity = :entity AND entity_id IN :ids;

setAck:
INSERT OR REPLACE INTO sync_ack (ledger_id, entity, entity_id, updated_at)
VALUES (:ledgerId, :entity, :entityId, :updatedAt);

-- Riporta i segnalibri all'inizio, per tutti i tipi di dato.
--
-- Serve dopo uno svuotamento: senza, il motore direbbe "ho gia' visto tutto
-- fino a ieri" e il dispositivo appena svuotato resterebbe vuoto per sempre.
azzeraSyncState:
DELETE FROM sync_state WHERE ledger_id = :ledgerId;

-- ------------------------------------------------------------- i conflitti
insertConflict:
INSERT OR REPLACE INTO sync_conflict VALUES ?;

selectConflicts:
SELECT * FROM sync_conflict
WHERE ledger_id = :ledgerId AND reviewed_at IS NULL
ORDER BY detected_at DESC;

countConflicts:
SELECT COUNT(*) FROM sync_conflict WHERE ledger_id = :ledgerId AND reviewed_at IS NULL;

markConflictReviewed:
UPDATE sync_conflict SET reviewed_at = :reviewedAt WHERE id = :id;

-- -------------------------------------------------------------- i dispositivi
upsertDevice:
INSERT OR REPLACE INTO device VALUES ?;

selectDevices:
SELECT * FROM device ORDER BY last_seen_at DESC;

-- ------------------------------------------------------- i differiti in entrata
insertDeferred:
INSERT OR REPLACE INTO sync_deferred VALUES ?;

selectDeferred:
SELECT * FROM sync_deferred WHERE ledger_id = :ledgerId ORDER BY queued_at LIMIT :limite;

deleteDeferred:
DELETE FROM sync_deferred WHERE ledger_id = :ledgerId AND entity = :entity AND entity_id = :entityId;

markDeferredAttempt:
UPDATE sync_deferred SET attempts = attempts + 1, last_error = :error
WHERE ledger_id = :ledgerId AND entity = :entity AND entity_id = :entityId;

countDeferred:
SELECT COUNT(*) FROM sync_deferred WHERE ledger_id = :ledgerId;
""",
    "Ledger": """
selectLedgers:
SELECT * FROM ledger WHERE deleted_at IS NULL ORDER BY created_at;

insertLedger:
INSERT INTO ledger VALUES ?;

-- Quando il registro e' stato svuotato dappertutto, per l'ultima volta.
--
-- Si scrive dopo aver onorato uno svuotamento deciso altrove, o dopo averne
-- deciso uno qui: e' il confronto fra questo valore e quello sul documento del
-- registro che dice "c'e' qualcosa da fare".
setWipedAt:
UPDATE ledger SET wiped_at = :wipedAt, updated_at = :updatedAt WHERE id = :id;

setOwner:
UPDATE ledger SET owner_uid = :ownerUid, updated_at = :updatedAt, modified_by = :modifiedBy
WHERE id = :id;

-- Il ripristino da un backup JSON riporta nome e valuta base del registro
-- di origine, ma non tocca proprieta' e stato della sincronizzazione: sono
-- un backup locale, non un dispositivo che si unisce a un registro cloud.
-- Senza questo, la valuta base resterebbe quella del registro attuale
-- mentre gli importi ripristinati sono gia' convertiti secondo quella vecchia:
-- ogni cifra in valuta base finirebbe silenziosamente storta.
restoreLedgerMeta:
UPDATE ledger SET name = :name, base_currency = :baseCurrency, updated_at = :updatedAt
WHERE id = :id;

-- Buttare via un registro vuoto per adottare quello che l'account usa gia'
-- altrove. Cancellazione **vera** e non logica, ed e' l'unico posto in tutta
-- l'applicazione: qui non c'e' niente da propagare, perche' questo registro
-- non e' mai esistito per nessun altro dispositivo. Una cancellazione logica
-- lascerebbe in giro un secondo albero di categorie predefinite che
-- ricomparirebbe in ogni elenco costruito senza filtrare il registro.
hardDeleteLedgerLines:
DELETE FROM txn_line WHERE ledger_id = :ledgerId;

hardDeleteLedgerTxns:
DELETE FROM txn WHERE ledger_id = :ledgerId;

hardDeleteLedgerAccounts:
DELETE FROM account WHERE ledger_id = :ledgerId;

hardDeleteLedgerClaims:
DELETE FROM claim WHERE ledger_id = :ledgerId;

hardDeleteLedgerSettlements:
DELETE FROM claim_settlement WHERE ledger_id = :ledgerId;

hardDeleteLedgerBudgets:
DELETE FROM budget WHERE ledger_id = :ledgerId;

hardDeleteLedgerGoals:
DELETE FROM savings_goal WHERE ledger_id = :ledgerId;

hardDeleteLedgerRecurrences:
DELETE FROM recurrence WHERE ledger_id = :ledgerId;

hardDeleteLedgerTemplates:
DELETE FROM txn_template WHERE ledger_id = :ledgerId;

hardDeleteLedgerCategoryPlans:
DELETE FROM category_plan WHERE ledger_id = :ledgerId;

hardDeleteLedgerTxnTags:
DELETE FROM txn_tag WHERE txn_id IN (SELECT id FROM txn WHERE ledger_id = :ledgerId);

hardDeleteLedgerAttachments:
DELETE FROM attachment WHERE ledger_id = :ledgerId;

hardDeleteLedgerValuations:
DELETE FROM valuation WHERE ledger_id = :ledgerId;

hardDeleteLedgerPeople:
DELETE FROM person WHERE ledger_id = :ledgerId;

hardDeleteLedgerImportBatches:
DELETE FROM import_batch WHERE ledger_id = :ledgerId;

hardDeleteLedgerNotificationSettings:
DELETE FROM notification_setting WHERE ledger_id = :ledgerId;

hardDeleteLedgerContents:
DELETE FROM category WHERE ledger_id = :ledgerId;

hardDeleteLedgerTypes:
DELETE FROM account_type WHERE ledger_id = :ledgerId;

hardDeleteLedgerTags:
DELETE FROM tag WHERE ledger_id = :ledgerId;

hardDeleteLedgerMembers:
DELETE FROM ledger_member WHERE ledger_id = :ledgerId;

hardDeleteLedger:
DELETE FROM ledger WHERE id = :id;

insertMember:
INSERT OR REPLACE INTO ledger_member VALUES ?;

selectMember:
SELECT * FROM ledger_member
WHERE ledger_id = :ledgerId AND uid = :uid AND deleted_at IS NULL;

selectMembers:
SELECT * FROM ledger_member
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY joined_at;
""",
    "Currency": """
selectAllCurrencies:
SELECT * FROM currency ORDER BY code;

selectActiveCurrencies:
SELECT * FROM currency WHERE is_active = 1 ORDER BY code;

selectCurrencyByCode:
SELECT * FROM currency WHERE code = :code;

upsertCurrency:
INSERT OR REPLACE INTO currency VALUES ?;

rateOn:
SELECT * FROM exchange_rate
WHERE rate_date <= :onDate AND from_currency = :from AND to_currency = :to
ORDER BY rate_date DESC LIMIT 1;

upsertRate:
INSERT OR REPLACE INTO exchange_rate VALUES ?;
""",
    "Claim": """
selectAllClaims:
SELECT * FROM claim WHERE ledger_id = :ledgerId;

selectAllSettlements:
SELECT * FROM claim_settlement WHERE ledger_id = :ledgerId;

insertClaim:
INSERT INTO claim VALUES ?;

insertSettlement:
INSERT INTO claim_settlement VALUES ?;

openClaimsOfPerson:
SELECT * FROM claim
WHERE ledger_id = :ledgerId AND person_id = :personId
  AND deleted_at IS NULL AND status IN ('open', 'partial')
ORDER BY opened_date;

settlementsOfClaim:
SELECT * FROM claim_settlement
WHERE claim_id = :claimId AND deleted_at IS NULL
ORDER BY settled_date;

-- Tutte le saldature vive del registro. L'elenco dei crediti deve dire per
-- ognuno da quale entrata e' rientrato, e chiederlo credito per credito
-- vorrebbe dire una query per riga.
allSettlements:
SELECT * FROM claim_settlement
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY settled_date;

selectClaimById:
SELECT * FROM claim WHERE id = :id;

-- Il credito di una riga: ce n'e' al massimo uno, perche' nasce dalla riga.
claimOfLine:
SELECT * FROM claim WHERE txn_line_id = :lineId AND deleted_at IS NULL;

-- I crediti con intorno il movimento da cui nascono: la schermata deve dire
-- "20 euro del 3 marzo, cena", non solo "20 euro".
claimsWithContext:
SELECT c.id AS claimId, c.person_id AS personId, c.expected_amount AS expected,
       c.currency AS currency, c.status AS status, c.opened_date AS openedDate,
       c.notes AS claimNotes, c.txn_line_id AS lineId,
       t.id AS txnId, t.txn_date AS txnDate, t.note AS txnNote
FROM claim c
JOIN txn_line l ON l.id = c.txn_line_id
JOIN txn t ON t.id = l.txn_id
WHERE c.ledger_id = :ledgerId
  AND c.deleted_at IS NULL AND l.deleted_at IS NULL AND t.deleted_at IS NULL
ORDER BY t.txn_date DESC;

-- Quanto e' gia' rientrato di ogni credito, tutti insieme.
settledByClaim:
SELECT claim_id AS claimId, CAST(COALESCE(SUM(amount), 0) AS INTEGER) AS settled
FROM claim_settlement
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
GROUP BY claim_id;

updateClaim:
UPDATE claim
SET person_id = :personId, expected_amount = :expectedAmount, notes = :notes,
    updated_at = :updatedAt
WHERE id = :id;

setClaimStatus:
UPDATE claim SET status = :status, closed_date = :closedDate, updated_at = :updatedAt
WHERE id = :id;

softDeleteClaim:
UPDATE claim SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id;

-- Quando una transazione perde delle righe, i crediti attaccati a quelle righe
-- non hanno piu' un movimento da cui nascere: se restassero, continuerebbero a
-- contare nel saldo della persona senza comparire da nessuna parte.
softDeleteClaimsOfLines:
UPDATE claim SET deleted_at = :deletedAt, updated_at = :deletedAt
WHERE txn_line_id IN ?;

softDeleteClaimsOfTxn:
UPDATE claim SET deleted_at = :deletedAt, updated_at = :deletedAt
WHERE txn_line_id IN (SELECT id FROM txn_line WHERE txn_id = :txnId);

-- Le saldature fatte da una certa entrata. Cancellando quell'entrata il
-- credito deve riaprirsi: i soldi non sono piu' rientrati.
settlementsOfTxn:
SELECT * FROM claim_settlement WHERE txn_id = :txnId AND deleted_at IS NULL;

softDeleteSettlementsOfTxn:
UPDATE claim_settlement SET deleted_at = :deletedAt, updated_at = :deletedAt
WHERE txn_id = :txnId;

softDeleteSettlement:
UPDATE claim_settlement SET deleted_at = :deletedAt, updated_at = :deletedAt
WHERE id = :id;
""",
    "Person": """
selectAllPeople:
SELECT * FROM person WHERE ledger_id = :ledgerId;

selectPeople:
SELECT * FROM person
WHERE ledger_id = :ledgerId AND deleted_at IS NULL AND archived = 0
ORDER BY name;

-- Anche gli archiviati: la schermata deve poterli riattivare.
selectEveryPerson:
SELECT * FROM person
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY archived, name;

selectPersonById:
SELECT * FROM person WHERE id = :id;

insertPerson:
INSERT INTO person VALUES ?;

updatePerson:
UPDATE person SET name = :name, notes = :notes, color = :color, updated_at = :updatedAt
WHERE id = :id;

setPersonArchived:
UPDATE person SET archived = :archived, updated_at = :updatedAt WHERE id = :id;
""",
    "ImportBatch": """
insertBatch:
INSERT INTO import_batch VALUES ?;

selectBatches:
SELECT * FROM import_batch
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY imported_at DESC;

-- Anche i lotti cancellati: il backup deve poter ricostruire un movimento
-- il cui import_batch_id punta a un lotto che nel frattempo e' stato tolto
-- dall'elenco, altrimenti la transazione non avrebbe piu' a chi appoggiarsi.
selectAllBatches:
SELECT * FROM import_batch WHERE ledger_id = :ledgerId;

markBatchReverted:
UPDATE import_batch SET reverted_at = :revertedAt, updated_at = :updatedAt WHERE id = :id;

setBatchCounts:
UPDATE import_batch
SET row_count = :rowCount, skipped_count = :skippedCount, updated_at = :updatedAt
WHERE id = :id;
""",
    "Recurrence": """
selectRecurrences:
SELECT * FROM recurrence
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY next_date, name;

selectRecurrenceById:
SELECT * FROM recurrence WHERE id = :id;

insertRecurrence:
INSERT INTO recurrence VALUES ?;

updateRecurrence:
UPDATE recurrence
SET name = :name, template_json = :templateJson, rule = :rule, next_date = :nextDate,
    end_date = :endDate, auto_create = :autoCreate, remind_days = :remindDays,
    active = :active, max_occurrences = :maxOccurrences, updated_at = :updatedAt
WHERE id = :id;

-- Quando una scadenza e' stata evasa: si segna quando, si sposta avanti, e si
-- conta - ma solo se e' stata evasa davvero e non saltata: occurrencesDone e'
-- gia' quello nuovo, calcolato da chi chiama, perche' "quante se ne saltano"
-- e "quante se ne pagano" sono domande diverse e solo la seconda ha un limite.
markRecurrenceRun:
UPDATE recurrence
SET last_run_date = :lastRunDate, next_date = :nextDate,
    occurrences_done = :occurrencesDone, updated_at = :updatedAt
WHERE id = :id;

setRecurrenceActive:
UPDATE recurrence SET active = :active, updated_at = :updatedAt WHERE id = :id;

softDeleteRecurrence:
UPDATE recurrence SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id;
""",
    "Budget": """
-- Il piano (tipo di spesa e obiettivo) di ogni categoria che ne ha uno.
selectCategoryPlans:
SELECT * FROM category_plan
WHERE ledger_id = :ledgerId AND deleted_at IS NULL;

selectCategoryPlan:
SELECT * FROM category_plan WHERE id = :id;

-- Un piano per categoria, con lo stesso id: si scrive sempre per intero.
upsertCategoryPlan:
INSERT INTO category_plan VALUES ?
ON CONFLICT(id) DO UPDATE SET
    spend_type = excluded.spend_type, goal_amount = excluded.goal_amount,
    goal_start = excluded.goal_start, goal_date = excluded.goal_date,
    updated_at = excluded.updated_at, deleted_at = excluded.deleted_at,
    modified_by = excluded.modified_by;

-- Anche quelli spenti: la schermata li elenca sotto, e uno spento che
-- sparisse dall'elenco si potrebbe solo ricreare da capo.
selectBudgets:
SELECT * FROM budget
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY active DESC, name COLLATE NOCASE;

selectBudgetById:
SELECT * FROM budget WHERE id = :id;

insertBudget:
INSERT INTO budget VALUES ?;

updateBudget:
UPDATE budget
SET name = :name, category_id = :categoryId, amount = :amount, currency = :currency,
    period = :period, start_date = :startDate, end_date = :endDate,
    rollover = :rollover, updated_at = :updatedAt
WHERE id = :id;

setBudgetActive:
UPDATE budget SET active = :active, updated_at = :updatedAt WHERE id = :id;

softDeleteBudget:
UPDATE budget SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id;

-- Prima quelli ancora da raggiungere: un obiettivo centrato e' una cosa da
-- rileggere una volta, uno aperto e' quello che si guarda tutti i mesi.
selectGoals:
SELECT * FROM savings_goal
WHERE ledger_id = :ledgerId AND deleted_at IS NULL
ORDER BY achieved_at IS NOT NULL, target_date, name COLLATE NOCASE;

selectGoalById:
SELECT * FROM savings_goal WHERE id = :id;

insertGoal:
INSERT INTO savings_goal VALUES ?;

updateGoal:
UPDATE savings_goal
SET name = :name, target_amount = :targetAmount, currency = :currency,
    account_id = :accountId, target_date = :targetDate, updated_at = :updatedAt
WHERE id = :id;

-- Quando e' stato centrato, e non se: la data serve a dire "ce l'hai fatta a
-- marzo" invece di una spunta che non ricorda quando.
setGoalAchieved:
UPDATE savings_goal SET achieved_at = :achievedAt, updated_at = :updatedAt WHERE id = :id;

softDeleteGoal:
UPDATE savings_goal SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id;
""",
    "Notification": """
selectAllSettings:
SELECT * FROM notification_setting WHERE ledger_id = :ledgerId;

selectSettings:
SELECT * FROM notification_setting
WHERE ledger_id = :ledgerId AND deleted_at IS NULL;

upsertSetting:
INSERT OR REPLACE INTO notification_setting VALUES ?;
""",
    "Valuation": """
selectAllValuations:
SELECT * FROM valuation WHERE ledger_id = :ledgerId;

insertValuation:
INSERT INTO valuation VALUES ?;
""",
}

# Le query della sincronizzazione si ricavano dalle colonne dello schema
# invece di essere trascritte: undici tabelle per tre query con l'elenco
# completo dei campi ripetuto ogni volta e' esattamente il posto dove una
# colonna nuova viene dimenticata, e in una sincronizzazione un campo che
# non viaggia e' un dato perso su un dispositivo e vivo sull'altro.
import sync_queries

QUERIES["Sync"] = (
    QUERIES["Sync"].rstrip()
    + "\n\n-- ----------------------------------- le tabelle da sincronizzare\n"
    + sync_queries.genera(schema)
    + "\n"
)

import wipe_queries

# Lo svuotamento va in coda a Ledger.sq, accanto al registro di cui fa parte, e
# si genera per la stessa ragione delle altre: venticinque DELETE trascritti a
# mano sono una tabella dimenticata che dopo un "cancella tutto" resta li' con
# dentro dei dati veri.
QUERIES["Ledger"] = (
    QUERIES["Ledger"].rstrip()
    + "\n\n-- ------------------------------------- svuotare tutto e ripartire\n"
    + wipe_queries.genera(schema)
    + "\n"
)

HEADER = (u"-- MyBudget - %s\n"
          u"-- Generato da tools/genera_sq.py a partire da docs/schema.sql.\n"
          u"-- Non modificare a mano: correggere lo schema e rigenerare.\n\n")

os.makedirs(OUT, exist_ok=True)
for old in os.listdir(OUT):
    if old.endswith('.sq'):
        os.remove(os.path.join(OUT, old))

total_obj = 0
for fname, _ in GROUPS:
    parts = files[fname]
    if not parts:
        continue
    body = HEADER % fname + '\n\n'.join(parts) + '\n'
    q = QUERIES.get(fname)
    if q:
        body += '\n-- ---------------------------------------------------------------- query\n' + q.strip() + '\n'
    io.open(os.path.join(OUT, fname + '.sq'), 'w', encoding='utf-8', newline='\n').write(body)
    total_obj += len(parts)
    print("  %-14s %2d oggetti%s" % (fname + '.sq', len(parts), '  + query' if q else ''))

print("\ntotale oggetti collocati: %d su %d" % (total_obj, len([b for b in blocks if obj_name(b)[0]])))
if orphans:
    print("NON COLLOCATI:", orphans)

# Le tabelle dei dati, per Modifiche: una lista scritta a mano si
# dimenticava la tabella nuova (e' successo con txn_template), e una tabella
# dimenticata smette di aggiornare le schermate senza nessun errore. Le
# tabelle della sincronizzazione restano fuori: scrivono a ogni giro anche
# quando non arriva niente, e farebbero rileggere tutto per nulla.
TABELLE_KT = os.path.join(ROOT, "core", "src", "commonMain", "kotlin", "it", "mybudget", "core", "db", "TabelleDati.kt")
tabelle_dati = sorted(t for fname, tables in GROUPS if fname not in ("Sync", "Views") for t in tables)
righe_kt = ['    "%s",' % t for t in tabelle_dati]
io.open(TABELLE_KT, 'w', encoding='utf-8', newline='\n').write(
    u"package it.mybudget.core.db\n\n"
    u"// Generato da tools/genera_sq.py a partire da docs/schema.sql: non modificare a mano.\n\n"
    u"/** Le tabelle con i dati dell'utente, senza quelle della sincronizzazione. */\n"
    u"val TABELLE_DATI: Array<String> = arrayOf(\n" + "\n".join(righe_kt) + u"\n)\n"
)
print("TabelleDati.kt: %d tabelle" % len(tabelle_dati))
