-- =============================================================================
--  MyBudget — schema del database locale (SQLite / SQLDelight)
--  v1 — 2026-08-26
--
--  Principi:
--   * Importi come INTEGER in unita' minime (12,10 EUR -> 1210).
--   * Ogni entita' sincronizzabile porta updated_at / deleted_at / modified_by.
--   * Cancellazioni SEMPRE logiche: la sync deve poterle propagare.
--   * Chiavi primarie TEXT (UUID) generate dal client, mai autoincrement:
--     due dispositivi offline devono poter creare record senza collidere.
--   * Le date sono INTEGER: giorni epoch per le date pure, millisecondi
--     epoch UTC per gli istanti. Niente stringhe, niente ambiguita' di fuso.
-- =============================================================================

PRAGMA foreign_keys = ON;

-- -----------------------------------------------------------------------------
-- Registro: contenitore di tutto e futura unita' di condivisione.
-- -----------------------------------------------------------------------------
CREATE TABLE ledger (
    id            TEXT    NOT NULL PRIMARY KEY,
    name          TEXT    NOT NULL,
    base_currency TEXT    NOT NULL DEFAULT 'EUR',
    owner_uid     TEXT    NOT NULL,
    created_at    INTEGER NOT NULL,
    updated_at    INTEGER NOT NULL,
    -- Quando il registro e' stato svuotato dappertutto, per l'ultima volta.
    -- Il valore vero sta sul documento del registro sul server: qui si tiene
    -- l'ultimo che questo dispositivo ha gia' onorato, e trovarne uno piu'
    -- avanti vuol dire "svuotati, e' stato deciso altrove".
    wiped_at      INTEGER,
    deleted_at    INTEGER,
    modified_by   TEXT
);

CREATE TABLE ledger_member (
    ledger_id   TEXT    NOT NULL REFERENCES ledger(id),
    uid         TEXT    NOT NULL,
    email       TEXT,
    display_name TEXT,
    role        TEXT    NOT NULL DEFAULT 'owner',  -- owner | editor | viewer
    joined_at   INTEGER NOT NULL,
    updated_at  INTEGER NOT NULL,
    deleted_at  INTEGER,
    modified_by TEXT,
    PRIMARY KEY (ledger_id, uid)
);

-- -----------------------------------------------------------------------------
-- Valute e tassi. I tassi sono cache locale dei valori BCE: servono offline.
-- -----------------------------------------------------------------------------
CREATE TABLE currency (
    code      TEXT NOT NULL PRIMARY KEY,   -- ISO 4217
    name      TEXT NOT NULL,
    symbol    TEXT,
    decimals  INTEGER NOT NULL DEFAULT 2,
    is_active INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE exchange_rate (
    rate_date     INTEGER NOT NULL,        -- giorni epoch
    from_currency TEXT    NOT NULL,
    to_currency   TEXT    NOT NULL,
    rate          REAL    NOT NULL,
    source        TEXT    NOT NULL DEFAULT 'ECB',
    fetched_at    INTEGER NOT NULL,
    PRIMARY KEY (rate_date, from_currency, to_currency)
);

-- -----------------------------------------------------------------------------
-- Tipi di conto: tabella dati e non enum, cosi' se ne aggiungono senza
-- toccare il codice. is_system protegge quelli su cui l'app fa affidamento.
-- -----------------------------------------------------------------------------
CREATE TABLE account_type (
    id                TEXT    NOT NULL PRIMARY KEY,
    ledger_id         TEXT    NOT NULL REFERENCES ledger(id),
    name              TEXT    NOT NULL,
    icon              TEXT,
    color             TEXT,
    default_liquid    INTEGER NOT NULL DEFAULT 1,   -- conta nella liquidita' disponibile
    default_net_worth INTEGER NOT NULL DEFAULT 1,   -- conta nel patrimonio netto
    allows_negative   INTEGER NOT NULL DEFAULT 0,   -- carte di credito, debiti
    is_system         INTEGER NOT NULL DEFAULT 0,
    sort_order        INTEGER NOT NULL DEFAULT 0,
    updated_at        INTEGER NOT NULL,
    deleted_at        INTEGER,
    modified_by       TEXT
);

-- -----------------------------------------------------------------------------
-- Conti.
--   opening_balance / opening_date  = il punto di partenza dichiarato.
--   needs_opening_balance           = "saldo iniziale non ancora deciso".
--                                     Finche' e' 1 il conto parte da zero e
--                                     puo' tranquillamente andare in negativo:
--                                     nessun vincolo lo impedisce, ne' qui ne'
--                                     nell'applicazione. Serve solo a ricordare
--                                     quali conti restano da sistemare.
--   archived / closed               = due spunte INDIPENDENTI nelle impostazioni
--                                     del conto, entrambe manuali e reversibili.
--                                     archived = fuori dalle liste di
--                                     inserimento; closed = conto chiuso
--                                     definitivamente. Alimentano le due
--                                     sezioni separate dell'interfaccia.
--   cached_balance                  = saldo ricalcolato, solo per velocita':
--                                     la verita' resta la somma delle righe.
-- -----------------------------------------------------------------------------
CREATE TABLE account (
    id                TEXT    NOT NULL PRIMARY KEY,
    ledger_id         TEXT    NOT NULL REFERENCES ledger(id),
    name              TEXT    NOT NULL,
    type_id           TEXT    NOT NULL REFERENCES account_type(id),
    currency          TEXT    NOT NULL REFERENCES currency(code),
    opening_balance   INTEGER NOT NULL DEFAULT 0,
    opening_date      INTEGER NOT NULL,
    needs_opening_balance INTEGER NOT NULL DEFAULT 1,
    counts_liquidity  INTEGER NOT NULL DEFAULT 1,
    counts_net_worth  INTEGER NOT NULL DEFAULT 1,
    archived          INTEGER NOT NULL DEFAULT 0,
    archived_at       INTEGER,
    closed            INTEGER NOT NULL DEFAULT 0,
    closed_at         INTEGER,
    low_balance_alert INTEGER,                       -- soglia di notifica, NULL = spenta
    color             TEXT,
    icon              TEXT,
    notes             TEXT,
    sort_order        INTEGER NOT NULL DEFAULT 0,
    cached_balance    INTEGER NOT NULL DEFAULT 0,
    cached_at         INTEGER,
    updated_at        INTEGER NOT NULL,
    deleted_at        INTEGER,
    modified_by       TEXT
);

CREATE INDEX idx_account_ledger ON account(ledger_id, archived, closed, sort_order);

-- -----------------------------------------------------------------------------
-- Categorie su due livelli. parent_id NULL = categoria di primo livello.
-- kind separa il piano delle uscite da quello delle entrate: "Rimborsi"
-- (uscita) e "Rimborso" (entrata) sono e restano due cose diverse.
-- -----------------------------------------------------------------------------
CREATE TABLE category (
    id          TEXT    NOT NULL PRIMARY KEY,
    ledger_id   TEXT    NOT NULL REFERENCES ledger(id),
    parent_id   TEXT    REFERENCES category(id),
    name        TEXT    NOT NULL,
    kind        TEXT    NOT NULL,                  -- expense | income
    icon        TEXT,
    color       TEXT,
    archived    INTEGER NOT NULL DEFAULT 0,
    sort_order  INTEGER NOT NULL DEFAULT 0,
    updated_at  INTEGER NOT NULL,
    deleted_at  INTEGER,
    modified_by TEXT
);

CREATE INDEX idx_category_parent ON category(ledger_id, kind, parent_id, sort_order);

-- -----------------------------------------------------------------------------
-- Tag: trasversali alle categorie. Risolvono i casi che una tassonomia ad
-- albero non regge, tipo "famiglia" o "viaggio USA 2022".
-- -----------------------------------------------------------------------------
CREATE TABLE tag (
    id          TEXT    NOT NULL PRIMARY KEY,
    ledger_id   TEXT    NOT NULL REFERENCES ledger(id),
    name        TEXT    NOT NULL,
    color       TEXT,
    archived    INTEGER NOT NULL DEFAULT 0,
    updated_at  INTEGER NOT NULL,
    deleted_at  INTEGER,
    modified_by TEXT
);

-- -----------------------------------------------------------------------------
-- Persone ed enti: chi ti deve dei soldi. CRI, famiglia, amici.
-- -----------------------------------------------------------------------------
CREATE TABLE person (
    id          TEXT    NOT NULL PRIMARY KEY,
    ledger_id   TEXT    NOT NULL REFERENCES ledger(id),
    name        TEXT    NOT NULL,
    notes       TEXT,
    color       TEXT,
    archived    INTEGER NOT NULL DEFAULT 0,
    updated_at  INTEGER NOT NULL,
    deleted_at  INTEGER,
    modified_by TEXT
);

-- -----------------------------------------------------------------------------
-- Lotti di import: ogni importazione e' tracciata e annullabile in blocco.
-- -----------------------------------------------------------------------------
CREATE TABLE import_batch (
    id           TEXT    NOT NULL PRIMARY KEY,
    ledger_id    TEXT    NOT NULL REFERENCES ledger(id),
    source       TEXT    NOT NULL,                 -- xlsx_legacy | xlsx_generic | csv
    file_name    TEXT    NOT NULL,
    file_hash    TEXT,
    imported_at  INTEGER NOT NULL,
    row_count    INTEGER NOT NULL DEFAULT 0,
    skipped_count INTEGER NOT NULL DEFAULT 0,
    mapping_json TEXT,
    report_json  TEXT,
    reverted_at  INTEGER,
    updated_at   INTEGER NOT NULL,
    deleted_at   INTEGER,
    modified_by  TEXT
);

-- -----------------------------------------------------------------------------
-- Transazione: l'evento. Data, contesto, note. Nessun importo qui dentro:
-- gli importi stanno nelle righe, ed e' quello che rende gli split, i
-- giroconti e i cambi valuta lo stesso identico meccanismo.
-- -----------------------------------------------------------------------------
CREATE TABLE txn (
    id              TEXT    NOT NULL PRIMARY KEY,
    ledger_id       TEXT    NOT NULL REFERENCES ledger(id),
    kind            TEXT    NOT NULL,              -- expense | income | transfer | adjustment
    txn_date        INTEGER NOT NULL,              -- giorni epoch
    txn_time        INTEGER,                       -- minuti dalla mezzanotte, NULL = ora non registrata
    note            TEXT,
    person_id       TEXT    REFERENCES person(id),
    recurrence_id   TEXT,
    import_batch_id TEXT    REFERENCES import_batch(id),
    created_at      INTEGER NOT NULL,
    updated_at      INTEGER NOT NULL,
    deleted_at      INTEGER,
    modified_by     TEXT
);

CREATE INDEX idx_txn_date   ON txn(ledger_id, txn_date DESC, txn_time DESC);
CREATE INDEX idx_txn_person ON txn(ledger_id, person_id) WHERE person_id IS NOT NULL;
CREATE INDEX idx_txn_batch  ON txn(import_batch_id) WHERE import_batch_id IS NOT NULL;
CREATE INDEX idx_txn_date_active ON txn(ledger_id, deleted_at, txn_date DESC, txn_time DESC);
CREATE INDEX idx_txn_kind_note ON txn(ledger_id, kind, deleted_at, note);

-- -----------------------------------------------------------------------------
-- Riga di transazione: dove stanno davvero i soldi.
--   spesa semplice  -> 1 riga, amount negativo
--   split           -> N righe, conti e/o categorie diversi
--   giroconto       -> 2 righe, una negativa e una positiva
--   rettifica       -> 1 riga, categoria di sistema
--
--   amount          = importo nella valuta DEL CONTO
--   amount_base     = stesso importo convertito nella valuta base del registro
--   applied_rate    = tasso realmente subito
--   reference_rate  = tasso BCE del giorno; la differenza fra i due e'
--                     quanto e' costato il cambio
-- -----------------------------------------------------------------------------
CREATE TABLE txn_line (
    id             TEXT    NOT NULL PRIMARY KEY,
    txn_id         TEXT    NOT NULL REFERENCES txn(id),
    ledger_id      TEXT    NOT NULL REFERENCES ledger(id),
    account_id     TEXT    NOT NULL REFERENCES account(id),
    category_id    TEXT    REFERENCES category(id),
    amount         INTEGER NOT NULL,
    currency       TEXT    NOT NULL REFERENCES currency(code),
    amount_base    INTEGER NOT NULL,
    base_currency  TEXT    NOT NULL,
    applied_rate   REAL,
    reference_rate REAL,
    -- Quanto si e' davvero digitato e in quale moneta, quando e' diversa da
    -- quella del conto (uno scontrino pagato in dollari con una carta in
    -- euro): amount/currency restano nella moneta del conto, che e' l'unica
    -- cosa che il saldo sa sommare, e questi due campi tengono il dato
    -- originale solo per mostrarlo. NULL quando coincide con amount/currency.
    entered_amount   INTEGER,
    entered_currency TEXT    REFERENCES currency(code),
    direction      TEXT    NOT NULL,               -- out | in
    line_note      TEXT,
    sort_order     INTEGER NOT NULL DEFAULT 0,
    updated_at     INTEGER NOT NULL,
    deleted_at     INTEGER,
    modified_by    TEXT
);

CREATE INDEX idx_line_txn      ON txn_line(txn_id, sort_order);
CREATE INDEX idx_line_account  ON txn_line(account_id, deleted_at);
CREATE INDEX idx_line_category ON txn_line(ledger_id, category_id);
CREATE INDEX idx_line_ledger_acc ON txn_line(ledger_id, account_id, deleted_at);
CREATE INDEX idx_line_ledger_cat ON txn_line(ledger_id, category_id, deleted_at);
CREATE INDEX idx_line_txn_active ON txn_line(txn_id, deleted_at);

CREATE TABLE txn_tag (
    txn_id      TEXT    NOT NULL REFERENCES txn(id),
    tag_id      TEXT    NOT NULL REFERENCES tag(id),
    updated_at  INTEGER NOT NULL,
    deleted_at  INTEGER,
    modified_by TEXT,
    PRIMARY KEY (txn_id, tag_id)
);

-- Il movimento viaggia su Firestore come un documento solo, con dentro righe e
-- tag, e la sincronizzazione lo vede cambiato soltanto dal suo updated_at.
-- Chi scrive una riga o un tag lo alza qui, invece di doverselo ricordare in
-- ogni servizio (e' gia' stato dimenticato due volte). Solo in avanti: una
-- riga che arriva dal server con lo stesso istante del movimento non lo tocca,
-- quindi la sincronizzazione non si rimanda indietro i propri documenti.
CREATE TRIGGER trg_line_ins_tocca_txn AFTER INSERT ON txn_line
BEGIN
    UPDATE txn SET updated_at = new.updated_at WHERE id = new.txn_id AND updated_at < new.updated_at;
END;

CREATE TRIGGER trg_line_upd_tocca_txn AFTER UPDATE ON txn_line
BEGIN
    UPDATE txn SET updated_at = new.updated_at WHERE id = new.txn_id AND updated_at < new.updated_at;
END;

CREATE TRIGGER trg_tag_ins_tocca_txn AFTER INSERT ON txn_tag
BEGIN
    UPDATE txn SET updated_at = new.updated_at WHERE id = new.txn_id AND updated_at < new.updated_at;
END;

CREATE TRIGGER trg_tag_upd_tocca_txn AFTER UPDATE ON txn_tag
BEGIN
    UPDATE txn SET updated_at = new.updated_at WHERE id = new.txn_id AND updated_at < new.updated_at;
END;

-- -----------------------------------------------------------------------------
-- Allegati su Google Drive: qui resta solo il riferimento, mai il file.
-- -----------------------------------------------------------------------------
CREATE TABLE attachment (
    id             TEXT    NOT NULL PRIMARY KEY,
    txn_id         TEXT    NOT NULL REFERENCES txn(id),
    ledger_id      TEXT    NOT NULL REFERENCES ledger(id),
    drive_file_id  TEXT,
    file_name      TEXT    NOT NULL,
    mime_type      TEXT,
    size_bytes     INTEGER,
    local_path     TEXT,                            -- cache locale in attesa di upload
    uploaded_at    INTEGER,
    updated_at     INTEGER NOT NULL,
    deleted_at     INTEGER,
    modified_by    TEXT
);

-- -----------------------------------------------------------------------------
-- Crediti verso persone. Nascono da una RIGA, non dalla transazione: cosi'
-- di una spesa mista si puo' marcare come rimborsabile solo la parte giusta.
-- -----------------------------------------------------------------------------
CREATE TABLE claim (
    id              TEXT    NOT NULL PRIMARY KEY,
    ledger_id       TEXT    NOT NULL REFERENCES ledger(id),
    txn_line_id     TEXT    NOT NULL REFERENCES txn_line(id),
    person_id       TEXT    NOT NULL REFERENCES person(id),
    expected_amount INTEGER NOT NULL,
    currency        TEXT    NOT NULL REFERENCES currency(code),
    status          TEXT    NOT NULL DEFAULT 'open',  -- open | partial | settled | waived
    opened_date     INTEGER NOT NULL,
    closed_date     INTEGER,
    notes           TEXT,
    updated_at      INTEGER NOT NULL,
    deleted_at      INTEGER,
    modified_by     TEXT
);

CREATE INDEX idx_claim_person ON claim(ledger_id, person_id, status);

-- Una singola entrata puo' chiudere piu' crediti, anche solo in parte.
CREATE TABLE claim_settlement (
    id            TEXT    NOT NULL PRIMARY KEY,
    ledger_id     TEXT    NOT NULL REFERENCES ledger(id),
    claim_id      TEXT    NOT NULL REFERENCES claim(id),
    txn_id        TEXT    REFERENCES txn(id),        -- NULL se saldato senza movimento
    amount        INTEGER NOT NULL,
    settled_date  INTEGER NOT NULL,
    notes         TEXT,
    updated_at    INTEGER NOT NULL,
    deleted_at    INTEGER,
    modified_by   TEXT
);

CREATE INDEX idx_settlement_claim ON claim_settlement(claim_id);

-- -----------------------------------------------------------------------------
-- Valutazioni manuali degli investimenti: il valore di un conto a una data,
-- dichiarato a mano. Gli interessi incassati restano entrate normali.
-- -----------------------------------------------------------------------------
CREATE TABLE valuation (
    id             TEXT    NOT NULL PRIMARY KEY,
    ledger_id      TEXT    NOT NULL REFERENCES ledger(id),
    account_id     TEXT    NOT NULL REFERENCES account(id),
    valuation_date INTEGER NOT NULL,
    value          INTEGER NOT NULL,
    currency       TEXT    NOT NULL REFERENCES currency(code),
    notes          TEXT,
    updated_at     INTEGER NOT NULL,
    deleted_at     INTEGER,
    modified_by    TEXT
);

CREATE INDEX idx_valuation_account ON valuation(account_id, valuation_date DESC);

-- -----------------------------------------------------------------------------
-- Ricorrenti: un modello di transazione piu' la sua regola di ripetizione.
-- template_json contiene la transazione con le sue righe, gia' pronta.
-- -----------------------------------------------------------------------------
CREATE TABLE recurrence (
    id                TEXT    NOT NULL PRIMARY KEY,
    ledger_id         TEXT    NOT NULL REFERENCES ledger(id),
    name              TEXT    NOT NULL,
    template_json     TEXT    NOT NULL,
    rule              TEXT    NOT NULL,               -- RFC 5545 RRULE
    next_date         INTEGER,
    last_run_date     INTEGER,
    end_date          INTEGER,
    auto_create       INTEGER NOT NULL DEFAULT 0,     -- 0 = solo promemoria
    remind_days       INTEGER NOT NULL DEFAULT 1,
    active            INTEGER NOT NULL DEFAULT 1,
    max_occurrences   INTEGER,                        -- NULL = senza limite
    occurrences_done  INTEGER NOT NULL DEFAULT 0,      -- solo scadenze evase, non quelle saltate
    updated_at        INTEGER NOT NULL,
    deleted_at        INTEGER,
    modified_by       TEXT
);

-- -----------------------------------------------------------------------------
-- Budget: secondari rispetto al tracciamento, ma previsti dal modello.
-- -----------------------------------------------------------------------------
CREATE TABLE budget (
    id           TEXT    NOT NULL PRIMARY KEY,
    ledger_id    TEXT    NOT NULL REFERENCES ledger(id),
    name         TEXT    NOT NULL,
    category_id  TEXT    REFERENCES category(id),  -- NULL = budget complessivo
    amount       INTEGER NOT NULL,
    currency     TEXT    NOT NULL REFERENCES currency(code),
    period       TEXT    NOT NULL,                 -- week | month | quarter | year | custom
    start_date   INTEGER NOT NULL,
    end_date     INTEGER,
    rollover     INTEGER NOT NULL DEFAULT 0,
    active       INTEGER NOT NULL DEFAULT 1,
    updated_at   INTEGER NOT NULL,
    deleted_at   INTEGER,
    modified_by  TEXT
);

CREATE TABLE savings_goal (
    id            TEXT    NOT NULL PRIMARY KEY,
    ledger_id     TEXT    NOT NULL REFERENCES ledger(id),
    name          TEXT    NOT NULL,
    target_amount INTEGER NOT NULL,
    currency      TEXT    NOT NULL REFERENCES currency(code),
    account_id    TEXT    REFERENCES account(id),
    target_date   INTEGER,
    achieved_at   INTEGER,
    updated_at    INTEGER NOT NULL,
    deleted_at    INTEGER,
    modified_by   TEXT
);

-- -----------------------------------------------------------------------------
-- Piano di una categoria (2.0, 2026-11-25): che tipo di spesa e' (necessaria,
-- discrezionale, risparmio) e un obiettivo con scadenza. Viaggia nella
-- collezione nuova `categoryPlans` e non in campi nuovi su `categories`: le
-- versioni 1.x riscrivono il documento della categoria per intero, e
-- cancellerebbero in silenzio i campi che non conoscono. Una riga per
-- categoria, con lo stesso id.
-- Obiettivo: per una categoria di risparmio e' la cifra da raggiungere entro
-- goal_date; per le altre e' il tetto da non superare fra goal_start e goal_date.
-- -----------------------------------------------------------------------------
CREATE TABLE category_plan (
    id           TEXT    NOT NULL PRIMARY KEY,           -- = category.id
    ledger_id    TEXT    NOT NULL REFERENCES ledger(id),
    category_id  TEXT    NOT NULL REFERENCES category(id),
    spend_type   TEXT,                                   -- essential | discretionary | savings; NULL = non classificata
    goal_amount  INTEGER,                                -- centesimi, positivo; NULL = nessun obiettivo
    goal_start   INTEGER,                                -- giorni dall'epoca
    goal_date    INTEGER,                                -- scadenza, giorni dall'epoca
    updated_at   INTEGER NOT NULL,
    deleted_at   INTEGER,
    modified_by  TEXT
);

-- -----------------------------------------------------------------------------
-- Modelli di movimento: "Affitto", "Caffe' al bar", gia' compilati e riusati con
-- un tocco. Viaggiano nella collezione `templates` (aggiunta il 2026-11-24, solo
-- additiva: niente di quello che c'era su Firestore cambia).
-- use_count serve a mettere in cima i piu' usati; usarlo alza updated_at, cosi'
-- telefono e computer restano d'accordo anche sull'ordine.
CREATE TABLE txn_template (
    id             TEXT    NOT NULL PRIMARY KEY,
    ledger_id      TEXT    NOT NULL REFERENCES ledger(id),
    name           TEXT    NOT NULL,
    kind           TEXT    NOT NULL,               -- expense | income | transfer
    note           TEXT,
    account_id     TEXT    REFERENCES account(id),
    to_account_id  TEXT    REFERENCES account(id), -- solo giroconti
    category_id    TEXT    REFERENCES category(id),
    amount         INTEGER,                        -- centesimi, positivo; nullo = da scrivere ogni volta
    use_count      INTEGER NOT NULL DEFAULT 0,
    created_at     INTEGER NOT NULL,
    updated_at     INTEGER NOT NULL,
    deleted_at     INTEGER
);

CREATE INDEX idx_template_ledger ON txn_template(ledger_id, deleted_at);

-- -----------------------------------------------------------------------------
-- Notifiche: tutte implementate, tutte spegnibili e regolabili una per una
-- dalle impostazioni. La riga esiste anche quando la notifica e' spenta, cosi'
-- le preferenze si sincronizzano fra telefono e PC invece di ripartire da capo.
--
--   kind            daily_reminder      promemoria giornaliero di inserimento
--                   recurrence_due      ricorrente in scadenza
--                   inactivity          nessun movimento da N giorni
--                   stale_claim         credito non incassato da N giorni
--                   period_summary      riepilogo di fine settimana o mese
--                   low_balance         conto sotto la soglia impostata
--                   outlier_amount      importo fuori scala per la categoria
--                   dormant_gift_card   buono regalo con saldo fermo
--                   valuation_due       aggiornare i valori degli investimenti
--                   cash_count          promemoria riconteggio contanti
--
--   frequency       daily | weekly | monthly | quarterly | yearly | event
--   time_of_day     minuti dalla mezzanotte, ora locale
--   interval_days   ogni quanti giorni, 1 = tutti i giorni (frequenza daily)
--   day_of_week     1=lunedi .. 7=domenica    (frequenze settimanali)
--   day_of_month    1..31, -1 = ultimo giorno (frequenze mensili)
--   threshold       giorni, importo o percentuale secondo il tipo
--
-- day_of_week e day_of_month nulli valgono "il primo giorno utile": l'avviso
-- esce alla prima occasione della settimana o del mese invece che in un giorno
-- deciso. E' come si comportava prima che il giorno si potesse scegliere.
-- -----------------------------------------------------------------------------
CREATE TABLE notification_setting (
    id           TEXT    NOT NULL PRIMARY KEY,
    ledger_id    TEXT    NOT NULL REFERENCES ledger(id),
    kind         TEXT    NOT NULL,
    enabled      INTEGER NOT NULL DEFAULT 0,
    frequency    TEXT    NOT NULL DEFAULT 'daily',
    time_of_day  INTEGER,
    day_of_week  INTEGER,
    day_of_month INTEGER,
    threshold    INTEGER,
    scope_id     TEXT,                              -- conto o categoria, se il tipo lo prevede
    last_fired_at INTEGER,
    updated_at   INTEGER NOT NULL,
    deleted_at   INTEGER,
    modified_by  TEXT,
    -- In fondo e non accanto a time_of_day: sui telefoni dove il registro esiste
    -- gia' questa colonna arriva da 1.sqm, e ALTER TABLE la mette per forza in
    -- coda. L'ordine qui deve essere quello del database vero, altrimenti
    -- l'INSERT per posizione di upsertSetting scriverebbe nella colonna sbagliata.
    interval_days INTEGER,
    UNIQUE (ledger_id, kind, scope_id)
);

-- =============================================================================
--  Sincronizzazione
-- =============================================================================

-- Coda di uscita: ogni modifica locale finisce qui e ci resta finche' il
-- server non l'ha accettata. E' cio' che rende l'app davvero offline-first.
CREATE TABLE sync_outbox (
    id          INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
    ledger_id   TEXT    NOT NULL,
    entity      TEXT    NOT NULL,
    entity_id   TEXT    NOT NULL,
    operation   TEXT    NOT NULL,                  -- upsert | delete
    payload     TEXT,
    queued_at   INTEGER NOT NULL,
    attempts    INTEGER NOT NULL DEFAULT 0,
    last_error  TEXT
);

CREATE INDEX idx_outbox_queue ON sync_outbox(ledger_id, queued_at);

-- Fin dove si e' arrivati, per ogni tipo di dato e in tutte e due le
-- direzioni. Due colonne e non una: il momento in cui si e' letto l'ultima
-- volta dal server e il momento fino a cui si e' spedito sono due cose
-- indipendenti, e con un dispositivo solo acceso solo una delle due si muove.
CREATE TABLE sync_state (
    ledger_id      TEXT NOT NULL,
    entity         TEXT NOT NULL,
    -- L'`updated_at` del client piu' recente che si e' ricevuto: NON e' il
    -- segnalibro delle letture, e' il riferimento su cui si decide se una
    -- modifica e' un conflitto vero o solo una che non avevamo ancora visto.
    last_pulled_at INTEGER NOT NULL DEFAULT 0,
    -- In fondo perche' arriva da 2.sqm: su un telefono dove il registro esiste
    -- gia' ALTER TABLE la mette per forza in coda.
    last_pushed_at INTEGER NOT NULL DEFAULT 0,
    -- Il segnalibro delle letture: l'istante messo dal **server** sull'ultimo
    -- documento letto, come stringa perche' Firestore lo da' con i nanosecondi
    -- e riscriverlo in millisecondi salterebbe delle righe. Vuoto = dall'inizio.
    last_pulled_cursor TEXT,
    -- L'identificatore dell'ultimo letto, per lo spareggio a parita' di
    -- istante: due documenti scritti nello stesso momento sul server sono
    -- rari, ma "rari" e "mai" non sono la stessa cosa quando si perdono dati.
    last_pulled_id TEXT,
    -- Lo stesso spareggio in spedizione, e li' non e' raro per niente:
    -- l'importatore scrive duemilaquattrocento righe con lo stesso istante.
    last_pushed_id TEXT,
    PRIMARY KEY (ledger_id, entity)
);

-- Versione scartata in un conflitto: conservata e mostrata, mai persa in
-- silenzio. E' la differenza fra una sync affidabile e una che fa paura.
-- Che cosa il server ha gia' di ogni riga.
--
-- Una riga per record sincronizzato, con la versione su cui il server e questo
-- dispositivo sono d'accordo. Non e' una terza copia dei dati: sono tre colonne
-- piccole, una ricevuta.
--
-- Serve a **non rimandare indietro quello che e' appena arrivato**. Scrivendo
-- in locale una riga ricevuta, quella riga risulta cambiata e ripartirebbe
-- identica verso il server: una scrittura sprecata per ogni riga ricevuta -
-- duemilaquattrocento sul primo travaso dello storico - e, molto peggio, il
-- segnalibro delle spedizioni finiva sull'orologio dell'**altro** dispositivo.
-- Da quel momento tutto quello che questo scriveva con la propria ora era
-- "prima" del segnalibro e non partiva piu': un dispositivo con l'orologio
-- indietro smetteva di spedire, in silenzio.
CREATE TABLE sync_ack (
    ledger_id  TEXT    NOT NULL,
    entity     TEXT    NOT NULL,
    entity_id  TEXT    NOT NULL,
    updated_at INTEGER NOT NULL,
    PRIMARY KEY (ledger_id, entity, entity_id)
);

CREATE TABLE sync_conflict (
    id           TEXT    NOT NULL PRIMARY KEY,
    ledger_id    TEXT    NOT NULL,
    entity       TEXT    NOT NULL,
    entity_id    TEXT    NOT NULL,
    losing_json  TEXT    NOT NULL,
    winning_json TEXT    NOT NULL,
    detected_at  INTEGER NOT NULL,
    reviewed_at  INTEGER
);

CREATE TABLE device (
    id           TEXT    NOT NULL PRIMARY KEY,
    platform     TEXT    NOT NULL,                 -- android | windows
    label        TEXT,
    last_seen_at INTEGER NOT NULL
);

-- Un documento arrivato dal server che non si e' potuto scrivere subito
-- perche' puntava a qualcosa non ancora arrivato in locale (la riga di un
-- movimento, una persona, un credito). Il cursore di lettura avanza comunque
-- per pagina intera e non lo riproporrebbe mai piu' da solo: senza questa
-- tabella sarebbe perso per sempre invece che solo in ritardo. Si tiene qui
-- il documento cosi' com'e' arrivato, e si ritenta a ogni giro successivo.
CREATE TABLE sync_deferred (
    ledger_id  TEXT    NOT NULL,
    entity     TEXT    NOT NULL,
    entity_id  TEXT    NOT NULL,
    updated_at INTEGER NOT NULL,
    payload    TEXT    NOT NULL,
    queued_at  INTEGER NOT NULL,
    attempts   INTEGER NOT NULL DEFAULT 0,
    last_error TEXT,
    PRIMARY KEY (ledger_id, entity, entity_id)
);

-- =============================================================================
--  Viste di supporto
-- =============================================================================

-- Saldo reale di ogni conto: saldo iniziale piu' la somma delle righe vive.
CREATE VIEW v_account_balance AS
SELECT
    a.id                AS account_id,
    a.ledger_id         AS ledger_id,
    a.currency          AS currency,
    -- CAST esplicito: senza, SQLDelight deduce REAL da SUM() e il saldo
    -- tornerebbe come Double, vanificando il modello a interi.
    CAST(a.opening_balance + COALESCE(SUM(l.amount), 0) AS INTEGER) AS balance
FROM account a
LEFT JOIN txn_line l
       ON l.account_id = a.id
      AND l.deleted_at IS NULL
LEFT JOIN txn t
       ON t.id = l.txn_id
      AND t.deleted_at IS NULL
WHERE a.deleted_at IS NULL
GROUP BY a.id, a.ledger_id, a.currency, a.opening_balance;

-- Quanto ogni persona deve ancora, voce per voce gia' sommata.
CREATE VIEW v_person_balance AS
SELECT
    p.id        AS person_id,
    p.ledger_id AS ledger_id,
    p.name      AS person_name,
    CAST(COALESCE(SUM(c.expected_amount), 0) - COALESCE((
        SELECT SUM(s.amount)
        FROM claim_settlement s
        JOIN claim c2 ON c2.id = s.claim_id
        WHERE c2.person_id = p.id
          AND s.deleted_at IS NULL
          AND c2.deleted_at IS NULL
    ), 0) AS INTEGER) AS outstanding
FROM person p
LEFT JOIN claim c
       ON c.person_id = p.id
      AND c.deleted_at IS NULL
      AND c.status IN ('open', 'partial')
WHERE p.deleted_at IS NULL
GROUP BY p.id, p.ledger_id, p.name;
