# MyBudget — cosa resta da fare

Stato al 26 agosto 2026. Questo documento elenca il lavoro rimanente, diviso
fra Android, Windows e la parte condivisa. È pensato per essere aggiornato:
quando una voce è fatta, si sposta nella sezione "Fatto" in fondo con una riga
che dice cosa è cambiato.

**Come leggerlo.** Ogni voce ha una stima grossolana in giornate di lavoro
(S = mezza giornata o meno, M = uno o due giorni, L = più di due) e una nota
su cosa la blocca o cosa sblocca. Le priorità sono indicate con ⭐ per quelle
che cambiano davvero l'uso quotidiano.

---

## Dove siamo adesso

| Modulo | Android | Windows | Core condiviso |
|---|---|---|---|
| Fondamenta, database, accesso Google | fatto | fatto | fatto |
| Import dello storico | **manca l'interfaccia** | fatto | fatto |
| Home, periodi, drill-down | fatto | **manca** | fatto |
| Inserimento e modifica movimenti | fatto | **manca** | fatto |
| Gestione conti | **manca** | **manca** | parziale |
| Gestione categorie e tag | **manca** | **manca** | parziale |
| Crediti verso persone | **manca** | **manca** | solo tabelle |
| Export Excel e PDF | **manca** | **manca** | **manca** |
| Sincronizzazione | **manca** | **manca** | **manca** |
| Notifiche | **manca** | non previsto | solo tabella |
| Ricorrenti | **manca** | **manca** | solo tabella |
| Budget e obiettivi | **manca** | **manca** | solo tabelle |
| Investimenti | **manca** | **manca** | solo tabella |
| Allegati su Drive | **manca** | **manca** | **manca** |
| Impostazioni e temi | **manca** | **manca** | **manca** |

Il database prevede già tutto: `claim`, `valuation`, `recurrence`, `budget`,
`notification_setting`, `sync_outbox` e le altre esistono e sono verificate,
ma nessuno le legge ancora. Le funzioni si costruiscono sopra tabelle che
non vanno più cambiate.

---

## 1. Android

L'obiettivo dichiarato è chiudere Android prima di cominciare Windows.
L'ordine sotto è quello consigliato.

### 1.1 ⭐ Gestione conti — M

**Perché per primo.** I venti conti importati sono tutti senza saldo iniziale,
quindi Intesa Sanpaolo risulta a −2.970 € e gli altri sono sfalsati. Finché
non si sistema, i saldi mostrati sono sbagliati e non ci si può fidare di
nessun totale patrimoniale.

Da costruire:

- Elenco conti con saldo corrente, raggruppati per tipo.
- Tre sezioni separate come concordato: **attivi**, **conti chiusi**,
  **buoni e crediti esauriti**. Le ultime due si popolano dalle spunte
  `archived` e `closed`, che sono indipendenti e reversibili.
- Schermata del singolo conto: nome, tipo, valuta, colore, icona, note.
- Le due spunte "conta nella liquidità disponibile" e "conta nel patrimonio
  netto", precompilate dal tipo ma modificabili.
- **Saldo iniziale, nei tre modi concordati:**
  1. inserirlo direttamente con la sua data;
  2. dichiarare il saldo di oggi e far calcolare all'app quello iniziale
     percorrendo lo storico all'indietro;
  3. lasciarlo com'è, con il conto marcato `needs_opening_balance`.
- Creazione di un conto nuovo.
- Archiviazione e chiusura, entrambe reversibili.
- Soglia di avviso saldo basso (`low_balance_alert`), che serve poi alle
  notifiche.

Nel core esiste già `setOpeningBalance`, `setAccountArchived` e
`setAccountClosed`. Manca il calcolo a ritroso dal saldo odierno, che è una
funzione da aggiungere a un `AccountService` nuovo.

### 1.2 ⭐ Rettifica di cassa — S

Dipende da 1.1. Dal conto, un'azione "ho contato, ci sono X euro" che crea
una transazione di tipo `adjustment` con la differenza, sulla categoria di
sistema. È il caso del riconteggio dei contanti a fine mese, e nello storico
compare sette volte scritto a mano in tre modi diversi.

### 1.3 Gestione categorie e tag — M

- Albero a due livelli: creare, rinominare, spostare fra famiglie, archiviare.
- Colore e icona per famiglia.
- Riordino manuale (`sort_order` esiste già).
- Tag: creare, rinominare, archiviare, colore.
- **Modifica in blocco**: selezionare più movimenti e ricategorizzarli in una
  volta. Serve concretamente per smaltire i 60 acquisti online finiti in
  "Da categorizzare" perché il commento non diceva cosa fosse.

### 1.4 ⭐ Crediti verso persone — L

Metà delle entrate storiche (316 su 596) sono rimborsi, quindi è la funzione
che manca di più rispetto a come usi davvero l'app.

- Anagrafica persone ed enti (CRI, famiglia, amici).
- Sull'editor: spunta "da farsi rimborsare", con persona e importo atteso.
  Si applica alla singola **riga**, non alla transazione, così di una spesa
  mista si marca solo la parte giusta.
- Schermata Crediti: totale per persona, e sotto le singole voci che lo
  compongono, come richiesto.
- Su un'entrata: collegare uno o più crediti aperti, anche saldandoli
  parzialmente.
- Migrazione dello storico: proporre di trasformare le 316 entrate
  "Rimborso*" in saldature, agganciandole alle spese corrispondenti dove
  possibile. Da fare come lotto annullabile, sullo stesso meccanismo
  dell'import.

Tabelle `person`, `claim` e `claim_settlement` esistono e sono testate.

### 1.5 Import dello storico su Android — S

Il motore è condiviso e funziona. Manca solo il selettore file
(`ActivityResultContracts.OpenDocument`) e il riuso della schermata di
anteprima già scritta per Windows. Serve se un domani reimporti un export
stando col telefono in mano.

### 1.6 Impostazioni — M

- Tema chiaro, scuro o automatico.
- **Colore principale scelto a mano** oppure preso dal sistema (Material You),
  come concordato. Va salvato nelle preferenze e sincronizzato.
- Periodo predefinito della home (ora è fisso su "Mese").
- Valuta base.
- Blocco con impronta digitale.
- Voce per revocare l'accesso dell'app dall'account Google.
- Export dei dati e cancellazione del registro.

### 1.7 Notifiche — M

Tutte e dieci quelle concordate, ognuna attivabile separatamente con la
propria frequenza. La tabella `notification_setting` ha già i campi.
Da implementare con `WorkManager`, senza server:

| Notifica | Quando |
|---|---|
| Promemoria inserimento | ogni giorno all'ora scelta |
| Ricorrente in scadenza | N giorni prima |
| Silenzio prolungato | nessun movimento da N giorni |
| Credito fermo | rimborso atteso da N giorni |
| Riepilogo di periodo | fine settimana o fine mese |
| Conto sotto soglia | saldo sotto `low_balance_alert` |
| Spesa fuori scala | importo molto sopra la media della categoria |
| Buono dimenticato | gift card con saldo ferma da mesi |
| Valutazione investimenti | promemoria periodico |
| Riconteggio contanti | promemoria mensile |

### 1.8 Widget e inserimento rapido — M

- Widget in schermata home con il totale del periodo e accesso diretto
  all'inserimento.
- Scorciatoia lunga sull'icona dell'app.
- Condivisione da altre app verso una nuova spesa.

### 1.9 Rifiniture della home — S

- Grafico a torta o a barre sopra l'elenco delle categorie.
- Confronto col periodo precedente ("−12% rispetto a luglio").
- Ricerca testuale su tutto lo storico.
- Filtri avanzati: intervallo di importo, tag, persona.
- Sezione patrimonio: liquidità, patrimonio netto, andamento nel tempo.

### 1.10 Split multi-riga nell'editor — M

Il modello dati regge già gli split e l'import li ricostruisce, ma
l'interfaccia crea sempre una riga sola. Serve poter aggiungere righe a mano,
con conti e categorie diversi, e vedere il totale aggiornarsi.

---

## 2. Windows

Da cominciare quando Android è chiuso. La logica è già tutta nel core: quello
che segue è quasi solo interfaccia.

### 2.1 ⭐ Home in modalità normale — M

Le stesse funzioni della home Android, con lo spazio di un monitor:

- Elenco e dettaglio affiancati invece che in sequenza.
- Selettore di periodo e navigazione avanti/indietro.
- Entrate e uscite separate, ripartizione per categoria.
- Filtro per conto.
- Grafici più grandi, con lo spazio per starci davvero.

Riusa `HomeRepository`, `Period` e `DateRange` senza modifiche.

### 2.2 ⭐ Modalità griglia — L

È la ragione principale per cui l'app Windows esiste: inserire venti movimenti
di fila senza toccare il mouse.

- Tabella che si comporta come un foglio di calcolo.
- Modifica diretta nelle celle, spostamento con Tab ed Enter.
- Colonne configurabili, ordinabili, ridimensionabili.
- Filtro per colonna.
- Selezione multipla e modifica in blocco.
- **Incolla di più righe da Excel**, con anteprima prima di scrivere.
- Annullamento dell'ultima operazione.

### 2.3 Inserimento e modifica — M

L'equivalente dell'editor Android, ma pensato per la tastiera: campi in
sequenza raggiungibili con Tab, importo che accetta espressioni digitate
("12,50+8"), invio per salvare. Niente tastierino a schermo, che su desktop
non serve.

### 2.4 Gestione conti, categorie, tag, persone — M

Le stesse schermate di Android, in forma tabellare. Su desktop conviene
tenerle tutte in una finestra sola con schede laterali.

### 2.5 Dettagli desktop — S

- Trascinamento di un file Excel sulla finestra per avviare l'import.
- Scorciatoie da tastiera per le azioni frequenti.
- Colore principale dal tema di Windows o scelto a mano.
- Sblocco con Windows Hello.
- Avvio automatico opzionale.
- Installer MSI: `gradlew :desktopApp:packageMsi` è già configurato ma non è
  mai stato provato.

---

## 3. Parte condivisa

Vale per entrambe le piattaforme e va scritta una volta sola nel core.

### 3.1 ⭐⭐ Sincronizzazione — L

È il pezzo più grosso rimasto, e l'unico che giustifica l'account Google che
adesso non fa niente.

- Motore offline-first: ogni modifica locale entra in `sync_outbox`.
- Invio verso Firestore via REST, con l'idToken già gestito da
  `AuthRepository.validIdToken()`.
- Ricezione delle modifiche altrui da `sync_state.last_pulled_at` in poi.
- Risoluzione conflitti: vince la scrittura più recente, ma la versione
  scartata finisce in `sync_conflict` e viene mostrata. Una modifica non deve
  mai sparire in silenzio.
- Cancellazioni logiche già propagabili: il modello è pronto.
- Indicatore di stato e sincronizzazione manuale forzata.
- Registrazione del dispositivo in `device`.

**Attenzione al piano gratuito.** L'import iniziale sono 2.400 scritture
contro un limite di 20.000 al giorno: sta dentro, ma va fatto a lotti e non
tutto insieme, e va evitato di risincronizzare tutto a ogni avvio.

Il lato Windows non ha un SDK Firebase e deve usare le API REST: è la parte
con più lavoro non banale del progetto.

### 3.2 ⭐ Export — M

- **Excel compatibile**: i tre fogli Spese, Entrate, Bonifici con le colonne
  identiche all'export attuale, così si può sempre tornare indietro.
- **Excel completo**: tutti i campi nuovi, sottocategorie, tag, split riga per
  riga, crediti, tassi applicati.
- **Estratto conto PDF** impaginato come quello di Revolut: intestazione con
  conto, periodo e valuta, saldo iniziale, movimenti con saldo progressivo,
  saldo finale, totali.
- **Report analitico PDF**: andamento, ripartizione per categoria con
  confronto sul periodo precedente, patrimonio netto, crediti aperti.

Per il PDF su entrambe le piattaforme senza librerie pesanti conviene
generare l'impaginato a mano: su Android c'è `PdfDocument`, su JVM serve una
libreria o un generatore minimale come già fatto per l'XLSX.

### 3.3 Cambio valuta automatico — S

- Tassi BCE da un'API pubblica senza chiave, una volta al giorno.
- Cache in `exchange_rate`, così funziona anche offline.
- Nell'editor: inserendo un importo in valuta diversa da quella del conto,
  proporre la conversione e permettere di correggerla, memorizzando il
  **tasso realmente applicato** accanto a quello di riferimento.

### 3.4 Ricorrenti — M

- Modello di transazione più regola di ripetizione (`RRULE`).
- Creazione automatica oppure solo promemoria, a scelta.
- Elenco delle prossime scadenze.
- Riconoscimento dei ricorrenti nello storico: affitto, SIM Vodafone,
  abbonamenti. Ce ne sono parecchi già individuabili.

### 3.5 Investimenti e patrimonio — M

- Valutazioni manuali datate (`valuation`), come concordato: aggiorni tu il
  valore ogni tanto, nessun collegamento a quotazioni.
- Registrazione degli interessi come entrata normale.
- Andamento del patrimonio netto nel tempo, distinto dalla liquidità.

### 3.6 Budget e obiettivi — M

Secondari per tua scelta, ma le tabelle ci sono.

- Budget per categoria, mensile o su periodo custom.
- Rollover del residuo, opzionale.
- Avvisi a 80%, 100% e sforamento.
- Obiettivi di risparmio con avanzamento.
- Previsione di fine mese sul ritmo di spesa corrente.

### 3.7 Allegati su Google Drive — M

- Cartella dedicata dell'app nel tuo Drive, gratis nei 15 GB.
- Caricamento, scaricamento, cache locale.
- Riferimenti già previsti in `attachment`.
- Da decidere insieme: se tenere gli allegati anche offline e per quanto.

### 3.8 Condivisione multi-utente — L

Ultimo, come previsto. Il modello dati e le regole Firestore lo reggono già.

- Invito di un altro account al registro.
- Ruoli proprietario, editor, sola lettura.
- Revoca dell'accesso.
- Indicazione di chi ha inserito cosa (`modified_by` c'è già).

---

## 4. Debito tecnico e cose da non dimenticare

- **Migrazioni SQLDelight.** `verifyMigrations` è spento in
  `core/build.gradle.kts`. Va riacceso alla prima build che finisce sul
  telefono con dentro dati veri: da quel momento ogni modifica alle tabelle
  richiede un `.sqm`. Se ci si dimentica, il primo aggiornamento cancella
  cinque anni di movimenti.
- **Test su Android.** Il core è coperto da 102 test ma girano solo su JVM.
  Le due interfacce non hanno test automatici: finora sono state verificate a
  mano sull'emulatore.
- **Query sul thread principale.** La home e l'editor leggono il database in
  modo sincrono dentro `remember`. Con 2.400 movimenti regge, ma va spostato
  su un ViewModel con coroutine prima che l'archivio cresca.
- **Aggiornamento della home.** Adesso passa da un contatore `revisione`
  incrementato a mano dopo un salvataggio. Con i `Flow` di SQLDelight
  diventerebbe automatico.
- **Cifratura.** Scartata per ora, ma tutto ciò che va in cloud deve passare
  da un solo punto di serializzazione, così aggiungerla dopo non richiede di
  riscrivere l'app.
- **Firma dell'APK.** Adesso è di debug. Per le build definitive serve una
  keystore vera, custodita fuori dalla repository, e l'impronta SHA-1
  corrispondente va aggiunta al progetto Firebase accanto a quella di debug.
- **Le tre categorie mancanti.** Hai detto che ce ne sono, senza specificare
  quali. Vanno aggiunte all'albero prima o poi.

---

## 5. Come si lavora su questo progetto

**Non si trascrive, si genera.** Tre cose hanno una sola fonte e vanno
rigenerate invece che modificate a mano:

```
python tools/genera_sq.py          # i file .sq da docs/schema.sql
python tools/genera_default.py     # le categorie predefinite dall'albero
python tools/genera_mappatura.py   # le regole di import dalle regole Python
```

Se una di queste va cambiata, si corregge la fonte e si rigenera.

**Comandi utili:**

```
gradlew :core:jvmTest              # i test del dominio
gradlew :androidApp:assembleDebug  # APK di debug
gradlew :desktopApp:run            # app Windows
gradlew :desktopApp:packageMsi     # installer Windows
```

Non serve impostare `JAVA_HOME`: il progetto sceglie da sé la JVM tramite
`gradle/gradle-daemon-jvm.properties`.

**Cosa non va versionato**, ed è già escluso: `google-services.json`,
`secrets.properties`, `local.properties`, le keystore e qualunque `.xlsx`
tranne il campione di test, che è inventato riga per riga.

---

## Fatto

- **Fondamenta** — struttura Gradle multipiattaforma, core Kotlin
  Multiplatform, SQLite via SQLDelight su 26 tabelle, categorie e tipi di
  conto predefiniti generati dall'albero calcolato sullo storico.
- **Accesso Google** — Firebase Auth via REST su entrambe le piattaforme,
  Credential Manager su Android, OAuth con PKCE su loopback per Windows,
  rinnovo automatico dei token, errori tradotti in frasi comprensibili.
- **Import dello storico** — lettore `.xlsx` scritto da zero senza
  dipendenze, anteprima con rilevamento delle anomalie, lotto annullabile.
  Provato sui 2.421 movimenti veri: zero righe scartate, 25 acquisti spezzati
  a mano riuniti, totali coincidenti al centesimo.
- **Home Android** — otto periodi di calendario, entrate e uscite separate,
  ripartizione per categoria, filtro per conto, drill-down cronologico.
- **Inserimento e modifica Android** — tastierino con le quattro operazioni,
  suggerimenti dallo storico che portano con sé conto e categoria,
  validazioni che rifiutano invece di correggere in silenzio.
- **Regole di sicurezza Firestore** — scritte e pubblicate, con le collezioni
  elencate una per una invece di un jolly.
