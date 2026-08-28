# MyBudget — cosa resta da fare

Stato al 28 agosto 2026. Questo documento elenca il lavoro rimanente, diviso
fra Android, Windows e la parte condivisa. È pensato per essere aggiornato:
quando una voce è fatta, si sposta nella sezione "Fatto" in fondo con una riga
che dice cosa è cambiato.

**Come leggerlo.** Ogni voce ha una stima grossolana in giornate di lavoro
(S = mezza giornata o meno, M = uno o due giorni, L = più di due) e una nota
su cosa la blocca o cosa sblocca. Le priorità sono indicate con ⭐ per quelle
che cambiano davvero l'uso quotidiano.

---

## Dove siamo adesso

**In una riga: Android è un'app finita che si usa tutti i giorni, Windows è un
importatore con un pulsante di sincronizzazione, e il pezzo che li unisce è
scritto ma non è mai stato acceso contro un server vero.**

| Modulo | Android | Windows | Core condiviso |
|---|---|---|---|
| Fondamenta, database, accesso Google | fatto | fatto | fatto |
| Import dello storico | non previsto | fatto | fatto |
| Home, periodi, drill-down | fatto | **manca** | fatto |
| Inserimento e modifica movimenti | fatto | **manca** | fatto |
| Gestione conti | fatto | **manca** | fatto |
| Gestione categorie e tag | fatto | **manca** | fatto |
| Tag sui movimenti | fatto | **manca** | fatto |
| Ricerca e filtri sullo storico | fatto | **manca** | fatto |
| Grafici (torta, confronto, patrimonio) | fatto | **manca** | fatto |
| Crediti verso persone | fatto | migrazione storico | fatto |
| Split multi-riga nell'editor | fatto | **manca** | fatto |
| Ricorrenti | fatto | **manca** | fatto |
| Notifiche | fatto (9 su 10) | non previsto | fatto |
| Impostazioni, temi, blocco | fatto | **manca** | preferenze locali |
| **Sincronizzazione** | pulsante manuale | pulsante manuale | **fatto, mai provato** |
| Export Excel e PDF | **manca** | **manca** | **manca** |
| Budget e obiettivi | **manca** | **manca** | solo tabelle |
| Investimenti | **manca** | **manca** | solo tabella |
| Allegati su Drive | **manca** | **manca** | **manca** |

Il database prevede già tutto: `claim`, `valuation`, `recurrence`, `budget`,
`notification_setting`, `sync_outbox` e le altre esistono e sono verificate.
Quelle che ancora nessuno legge sono `valuation`, `budget` e `savings_goal`.
Le funzioni si costruiscono sopra tabelle che non vanno più cambiate — e da
`1.sqm` in avanti ogni modifica richiede una migrazione.

---

## I prossimi passi

Un ordine, non un elenco: ogni voce è lì perché sblocca quella dopo.

### Android

1. **Provare la sincronizzazione sul campo.** È il passo che viene prima di
   tutto: finché non gira contro Firestore vero non sappiamo se regge, e ogni
   cosa costruita sopra sarebbe costruita al buio. Come farlo sta in 3.1.
2. **La schermata dei conflitti** (3.1). Senza, la sincronizzazione chiede di
   fidarsi: le versioni scartate si conservano ma non le vede nessuno.
3. **Decidere quando la sincronizzazione parte da sola** (3.1). Adesso solo a
   mano. Da decidere dopo aver visto quanto costa un giro vero.
4. **La firma dell'APK** (sezione 4). Adesso è di debug: è quello che separa
   una build che si prova da una build che si installa e basta.
5. **Widget e inserimento rapido** (1.2).

### Windows

1. **Provare la sincronizzazione da qui, con l'import vero.** È il verso che
   conta: lo storico si importa dal computer e il telefono lo riceve. Il
   pulsante c'è già in home.
2. **Home in modalità normale** (2.1). Tutta la logica esiste già nel core, e
   adesso comprende anche ricerca, filtri, torta e patrimonio: è interfaccia.
3. **Inserimento e modifica da tastiera** (2.3). Senza, l'app Windows resta un
   importatore e un visualizzatore.
4. **Modalità griglia** (2.2). È la ragione principale per cui l'app Windows
   esiste, ed è anche la più lunga: viene dopo che il resto funziona.
5. **Gestione conti, categorie, tag, persone** (2.4), poi i dettagli desktop
   (2.5), compreso provare `packageMsi` almeno una volta.

---

## 1. Android

**Android è chiuso nelle parti che si usano ogni giorno.** L'obiettivo di
partenza — finirlo prima di cominciare Windows — è raggiunto: quello che resta
qui sotto sono comodità (1.2) e due voci che aspettano un altro modulo (1.1),
e nessuna di loro tocca il core. Da qui in avanti Android e Windows possono
procedere in parallelo.

**L'import dello storico non ci sarà.** Deciso il 27 agosto 2026: si importa
solo da Windows. Un file `.xlsx` da duemila righe si sceglie da un computer, e
la schermata di anteprima con il rilevamento delle anomalie ha bisogno di
spazio per essere letta davvero prima di scrivere. Il motore resta nel core e
funziona su entrambe: se un giorno servisse, manca solo il selettore file.

### 1.1 Quello che restava nelle impostazioni — quasi fatta

Blocco e revoca ci sono (in fondo, nel Fatto). Restano due voci, e restano
perché aspettano un altro modulo, non perché siano state saltate:

- **Valuta base.** Cambiarla su cinque anni di storico non è un interruttore ma
  una conversione: da affrontare quando ci saranno i tassi di cambio (3.3).
- **Export dei dati e cancellazione del registro.** L'export è il modulo 3.2 per
  intero. La cancellazione **non si è fatta apposta**, pur essendo poche righe:
  finché non c'è un export, "cancella tutto" è l'unica porta d'uscita dall'app
  e porta a perdere cinque anni di movimenti senza modo di riaverli. Le due
  voci vanno insieme, e vanno insieme dopo 3.2.

Le preferenze stanno nelle **preferenze locali del dispositivo** e non a
database: sono di come si guarda l'app, non dei soldi, e una tabella nuova
richiederebbe ormai un file di migrazione. Il prezzo è che sul computer il tema
va rimesso una volta.

### 1.2 Widget e inserimento rapido — M

- Widget in schermata home con il totale del periodo e accesso diretto
  all'inserimento.
- Scorciatoia lunga sull'icona dell'app.
- Condivisione da altre app verso una nuova spesa.

### 1.3 Rifiniture della home — fatta

Ricerca, filtri avanzati e sezione patrimonio sono in fondo, nel Fatto. Di
Android restano solo 1.1 e 1.2.

---

## 2. Windows

Adesso Windows sa fare tre cose: importare lo storico, convertire i rimborsi
storici in crediti, e sincronizzare. Tutto il resto è da costruire, ma **è
quasi solo interfaccia**: la logica sta nel core ed è la stessa che usa Android,
compresi i pezzi arrivati per ultimi — ricerca con i filtri, torta delle
categorie, confronto col periodo precedente, andamento del patrimonio.

Non serve più aspettare che Android sia chiuso: Android è finito nelle parti
che si usano ogni giorno, e quello che gli resta (widget, firma dell'APK) non
tocca il core.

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

### 3.1 ⭐⭐ Sincronizzazione — L, da provare sul campo

**C'è tutto quello che serve perché funzioni, e non è mai stata provata contro
Firestore vero.** Tutte le prove girano contro un server finto: la logica è
coperta, le chiamate REST no. È il prossimo passo, e va fatto guardando.

Fatto (in fondo, nel Fatto): il motore, il client REST, gli adattatori per tutti
e dieci i tipi di dato, l'accordo su quale registro sia il registro, la
registrazione del dispositivo, e il pulsante "Sincronizza" su tutte e due le
applicazioni.

**Come provarla, nell'ordine.** Lo storico si importa da Windows, il telefono lo
riceve:

1. Su Windows: accedi con Google, importa lo storico, poi "Sincronizza". Sono
   circa 2.400 scritture contro un limite di 20.000 al giorno: ci stanno, ma
   guarda la console Firebase la prima volta.
2. Sul telefono: accedi **con lo stesso account**, poi Impostazioni →
   Sincronizzazione → "Sincronizza adesso".
3. Se il telefono ha già dei movimenti suoi, si fermerà e lo dirà: due archivi
   non si uniscono di nascosto. Va svuotato reinstallando l'app, oppure va
   deciso quale delle due storie tenere.
4. Poi prova il giro corto: aggiungi una spesa sul telefono, sincronizza,
   sincronizza su Windows, e guarda che arrivi. E il contrario.

Resta:

- **La schermata dei conflitti.** Le versioni scartate si conservano in
  `sync_conflict` e il numero si vede nelle impostazioni, ma non c'è ancora
  niente che le mostri. È la ragione per cui si conservano.
- **Quando parte da sola.** Adesso parte solo a mano. Le tre possibilità sono
  all'avvio, dopo ogni salvataggio, o un lavoro periodico come gli avvisi: la
  terza è quella che si sposa meglio con il piano gratuito, ma va decisa dopo
  aver visto quanto costa un giro vero.
- **Le collezioni che nessuno scrive ancora**: budget, obiettivi, valutazioni,
  allegati, lotti di import. Le regole le prevedono già; gli adattatori si
  aggiungono al generatore quando quei moduli esisteranno.
- **L'eco.** Una riga ricevuta risulta "cambiata" e riparte identica verso il
  server: una scrittura sprecata per ogni riga ricevuta. Sul primo giro grosso
  sono 2.400 scritture in più sul telefono. Ci stanno nel limite, ma se dovesse
  diventare un problema si risolve tenendo traccia di quale versione il server
  già conosce.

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

### 3.4 Riconoscere i ricorrenti nello storico — M

Il modulo dei pagamenti regolari è fatto; resta la parte che li **trova da
soli**. Nei cinque anni importati ce ne sono parecchi già individuabili —
affitto, SIM Vodafone, abbonamenti — riconoscibili da nota e importo che
tornano a distanza regolare. Come per i rimborsi storici, va proposto e non
scritto in automatico: una ricorrenza inventata scrive movimenti che non
esistono.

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

- **Migrazioni SQLDelight.** Lo schema è congelato: ci sono `1.sqm` e `2.sqm`,
  e da qui in avanti **ogni modifica alle tabelle richiede una migrazione** —
  una colonna aggiunta al solo `CREATE` non comparirebbe mai in un registro che
  esiste già, e l'app morirebbe alla prima query. `verifyMigrations` resta
  spento perché vorrebbe l'istantanea `.db` di ogni versione precedente e della
  1 non ne è mai stata generata una; a tenere il punto ci sono le prove in
  `DatabaseReopenTest`, che aprono davvero un registro vecchio e ci scrivono
  dentro. **Quell'elenco va aggiornato a mano a ogni `.sqm` nuovo**:
  dimenticarsene fa fallire il test invece di far scoprire la colonna mancante
  sul telefono.
- **Il minSdk e il dialetto SQLite viaggiano insieme.** Il pavimento è Android
  15 (`androidMinSdk` in `libs.versions.toml`) e il dialetto SQLDelight è la
  3.38 (`core/build.gradle.kts`). Sono in due file diversi e non si controllano
  a vicenda: riabbassare il minSdk senza riabbassare il dialetto non dà nessun
  errore di compilazione, dà un `ON CONFLICT DO UPDATE` che esplode a runtime
  sul telefono vecchio.
- **Test su Android.** Il core è coperto da 358 test che girano solo su JVM.
  Le due interfacce non hanno test automatici, e **non si provano più
  sull'emulatore**: le build le installa e le prova Matteo sul telefono. Vedi
  la sezione 5. Questo significa che un difetto di sola interfaccia — un testo
  che rimanda dove non c'è più niente, un ordinamento rovesciato — non lo trova
  nessuna verifica automatica: va cercato rileggendo il codice che si è
  toccato, e chiedendosi da quali altre schermate ci si arriva.
- **Righe di transazione e chiavi esterne.** Le righe non si cancellano più per
  ricrearle a ogni modifica: si aggiornano al loro posto, e quelle che spariscono
  vengono cancellate in modo logico. È stato necessario per i crediti, che
  puntano a una riga, e varrà anche per gli allegati quando arriveranno. Con le
  chiavi esterne attive il vecchio modo non falliva in silenzio: falliva e basta.
- **Query sul thread principale.** La home, l'editor e i conti leggono il
  database in modo sincrono dentro `remember`. Con 2.400 movimenti regge, ma va
  spostato su un ViewModel con coroutine prima che l'archivio cresca.
- **Aggiornamento delle schermate.** Adesso passa da un contatore `revisione`
  incrementato a mano dopo un salvataggio, sia sulla home sia sui conti. Con i
  `Flow` di SQLDelight diventerebbe automatico.
- **Cifratura.** Scartata per ora, ma tutto ciò che va in cloud deve passare
  da un solo punto di serializzazione, così aggiungerla dopo non richiede di
  riscrivere l'app.
- **Firma dell'APK.** Adesso è di debug. Per le build definitive serve una
  keystore vera, custodita fuori dalla repository, e l'impronta SHA-1
  corrispondente va aggiunta al progetto Firebase accanto a quella di debug.
  Senza, la build definitiva non fa nemmeno l'accesso con Google: Google
  rifiuta la richiesta perché l'impronta non combacia, e il messaggio non lo
  spiega.
- **L'eco della sincronizzazione.** Una riga ricevuta dal server viene
  riscritta in locale, quindi risulta "cambiata" e riparte identica: una
  scrittura sprecata per ogni riga ricevuta. Ci sta nel piano gratuito, ma è il
  primo posto dove guardare se le scritture giornaliere diventassero strette.
- **Le tre categorie mancanti.** Hai detto che ce ne sono, senza specificare
  quali. Adesso si aggiungono dalla schermata Categorie senza toccare il codice:
  resta da dire quali sono.

---

## 5. Come si lavora su questo progetto

**Non si trascrive, si genera.** Quattro cose hanno una sola fonte e vanno
rigenerate invece che modificate a mano:

```
python tools/genera_sq.py           # i file .sq da docs/schema.sql
python tools/genera_adattatori.py   # gli adattatori della sync, dallo schema
python tools/genera_default.py      # le categorie predefinite dall'albero
python tools/genera_mappatura.py    # le regole di import dalle regole Python
```

Se una di queste va cambiata, si corregge la fonte e si rigenera. Un file
generato ha in cima la riga che dice da dove viene: modificarlo a mano vuol
dire perdere la modifica al primo che rigenera.

**Aggiungendo una colonna a una tabella sincronizzata** il giro è: si tocca
`docs/schema.sql`, si scrive il `.sqm` della migrazione, si lanciano i primi
due generatori, si aggiorna l'elenco in `DatabaseReopenTest.riportaIndietro`.
Le query e gli adattatori si riscrivono da soli — ed è il motivo per cui si
generano: un campo dimenticato non farebbe fallire niente, smetterebbe
soltanto di viaggiare.

**Si verifica staticamente, non sull'emulatore.** Dal 27 agosto 2026 la
divisione del lavoro è questa: qui si scrive il codice, si compila e si fanno
girare i test del dominio; le build le installa e le prova Matteo sul
telefono, e riporta cosa non va. L'emulatore Android non si avvia — è lento,
e soprattutto ha dentro lo storico vero, che ogni prova a mano sporca.

Prima di dire che una cosa è fatta, quindi:

```
gradlew :core:jvmTest              # i test del dominio
gradlew :androidApp:assembleDebug  # APK di debug, da consegnare
gradlew build -x lint              # tutto, comprese le due interfacce
gradlew :desktopApp:run            # app Windows
gradlew :desktopApp:packageMsi     # installer Windows
```

Da quando c'è WorkManager (gli avvisi) la prima compilazione su una macchina
nuova ha bisogno della rete: si tira dietro `room-common` e `lifecycle-service`,
che non stanno nella cache di nessun altro modulo.

Quello che i test non coprono va coperto leggendo: cambiando un testo o un
comportamento, cercare **tutti** i punti che ci rimandano. Le voci 1.1 e le
tre correzioni del 27 agosto sono nate tutte così, da una schermata che
parlava di una cosa spostata altrove.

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
- **Gestione conti Android** — elenco con i saldi raggruppati per tipo e le tre
  sezioni concordate, scheda del singolo conto con nome, tipo, valuta, colore,
  icona, note, le due spunte precompilate dal tipo, soglia di avviso,
  archiviazione e chiusura entrambe reversibili. Saldo iniziale nei tre modi,
  compreso il calcolo a ritroso da quanto c'è oggi; una data successiva al
  primo movimento viene rifiutata invece che accettata e sbagliata in silenzio.
  Liquidità e patrimonio netto tenuti distinti, con i conti in valuta diversa
  elencati a parte invece che sommati senza tassi. Provata sui venti conti veri:
  Intesa passa da −2.970 € al saldo giusto e i totali si muovono di conseguenza.
- **Menu laterale** — le sezioni concordate dietro il pulsante a tre linee:
  Home, Conti, Categorie, Tag, Crediti, Pagamenti regolari, Grafici e
  statistiche, Impostazioni. I promemoria non hanno una voce loro: sono un
  elenco di interruttori, e gli interruttori stanno nelle impostazioni. Quelle non ancora costruite ci sono lo stesso e
  aprono una pagina che dice cosa conterranno, invece di comparire dal nulla fra
  sei mesi. L'accesso con Google non è più in cima alla home: sta nelle
  impostazioni, che è dove si tocca una volta e poi mai più.
- **Periodi** — in vista restano i quattro di tutti i giorni (giorno, settimana,
  mese, anno); trimestre, quadrimestre, semestre e "tutti i tempi" stanno dietro
  la voce Periodo, insieme all'intervallo fra due date scelte sul calendario.
  Un intervallo a mano non si scorre avanti e indietro, perché due date scelte
  non hanno un precedente. Il selettore è a schede sottolineate e non a
  pastiglie, così le cinque voci stanno in riga senza tagliarsi. Avanti non si
  va oltre il periodo corrente: ad agosto, settembre non è ancora successo.
- **Filtro conti a tendina** — tutti i conti, quelli di un tipo, o uno solo, con
  il saldo di ognuno accanto mentre si sceglie. Con venti conti la fila di
  pastiglie era diventata un nastro da scorrere. Il saldo dei conti scelti è in
  cima alla home, e chi entra nel totale di "tutti i conti" si decide dentro il
  conto: scegliendo invece un conto preciso il suo saldo si vede comunque,
  perché l'hai chiesto tu.
- **Inserimento riordinato** — conto, categoria e data non sono più pastiglie in
  fila ma tre righe incolonnate, ognuna con quello che chiede a sinistra e la
  risposta a destra. Conto e categoria partono vuoti e vanno scelti: prima
  arrivavano precompilati con quelli dell'ultima volta, ed è così che nello
  storico sono finiti sessanta acquisti nella categoria sbagliata. I due
  selettori mostrano le icone, e i conti nello stesso ordine della sezione Conti.
- **Selettore di data** — al posto della pastiglia che toglieva un giorno a ogni
  tocco: oggi, ieri, come l'ultima inserita, oppure un calendario con il salto
  d'anno. La data proposta arriva dal periodo che si sta guardando: aprendo il
  + mentre si guarda il 10 agosto, il movimento nasce il 10 agosto; su un
  periodo passato è il suo ultimo giorno, su uno corrente è oggi.
- **Crediti verso persone** — anagrafica di persone ed enti, la spunta "da
  farsi rimborsare" sull'editor, la schermata Crediti con il totale per persona
  e sotto le voci che lo compongono, e le saldature anche parziali. Il credito
  nasce da una **riga** e non dalla transazione: di una cena da sessanta pagata
  tutta tu si marca solo la parte degli altri, e il resto resta una spesa
  normale. Lo stato non si sceglie ma si ricalcola da quanto è rientrato, così
  non può succedere che dica una cosa mentre i numeri ne dicono un'altra.
  Cancellando l'entrata che aveva saldato, il credito si riapre: quei soldi non
  sono più rientrati.
- **Categorie e tag** — l'albero a due livelli con creazione, rinomina,
  spostamento fra famiglie, colore e icona, sempre in ordine alfabetico. I due livelli sono
  tenuti dal core e non dall'interfaccia: mettere una categoria dentro una
  sottocategoria, o una di uscita fra le entrate, viene rifiutato con la frase
  che dice perché. Le categorie non si cancellano, si archiviano, e archiviando
  una famiglia si archiviano anche le sue figlie, che da sole non sarebbero più
  raggiungibili. I tag hanno il loro elenco piatto — fra due tag non esiste un
  sopra e un sotto — con colore, archiviazione e il rifiuto dei nomi doppi.
- **Modifica in blocco** — dal dettaglio di una categoria si tiene premuto un
  movimento e si scelgono gli altri, poi "Sposta in…". Serviva per i sessanta
  acquisti online finiti in "Da categorizzare". Lavora sulle righe e non sulle
  transazioni: una spesa divisa ha righe in categorie diverse, e spostarle tutte
  insieme rovinerebbe proprio i casi per cui lo split esiste.
- **I rimborsi sono entrate** (27 agosto) — saldare un credito scrive
  un'entrata sul conto scelto, perché dei soldi che rientrano sono soldi che
  entrano: senza il movimento il saldo restava indietro di quanto ti avevano
  restituito, e 316 delle 596 entrate storiche sono rimborsi. L'entrata è
  **una sola** anche quando i crediti saldati sono cinque, e nasce divisa in
  righe, una per spesa rimborsata con dentro la sua nota. Quello che arriva in
  più del dovuto — ne aspettavi 11,99 e te ne danno 12 — prende una riga a sé
  in fondo invece di gonfiare un credito. Il rimborso si distribuisce dal
  debito più vecchio, che è quello che aspetta da più tempo. Nella schermata
  Crediti i chiusi si vedono raggruppati sotto l'entrata che li ha chiusi, e da
  lì la si apre; quelli senza entrata dietro — i rinunciati, i contanti passati
  di mano — restano in fondo. Modificando a mano l'entrata, le saldature la
  seguono: un credito saldato per 50 sotto un movimento che ne dice 40 sono due
  verità diverse per la stessa cosa.
- **Voci di un movimento** (27 agosto) — un movimento può avere più righe e
  adesso l'editor le mostra tutte. Prima ne leggeva una sola e al salvataggio
  riscriveva quella: bastava aprire uno split ricostruito dall'import, o
  l'entrata di un rimborso, e premere Salva per far sparire il resto insieme a
  dei soldi che erano entrati davvero. La prima riga resta quella grande in
  cima col tastierino, perché è il caso di tutti i giorni; le altre stanno in
  una scheda sotto, si aggiungono, si modificano e si tolgono. Modificando una
  voce in valuta diversa dall'euro il tasso applicato non si perde: l'importo
  in euro si rifà da quello invece di restare fermo su un'altra cifra.
- **Che cosa rimborsa un'entrata** (27 agosto) — aprendo l'entrata di un
  rimborso si vedono le spese che sta rimborsando, ognuna con quanto le è
  andato, e toccandone una ci si arriva. Non si indovina dalle righe, che
  portano un testo: si legge dalle saldature, che sanno quale credito hanno
  chiuso. Quello che avanza è elencato per quello che è — entrato davvero, ma
  non rimborsa niente. I crediti già rimborsati da quell'entrata non ricompaiono
  fra quelli da scegliere: li segue l'importo, e riproporli li conterebbe due
  volte.
- **Pagamenti regolari** (27 agosto) — affitto, SIM, abbonamenti: la parte di
  bilancio che si dimentica più facilmente proprio perché è sempre uguale.
  Ognuno sceglie fra due comportamenti, e la differenza conta: **scrivilo da
  solo** per quello che esce comunque e per l'importo esatto, **ricordamelo**
  per quello che cambia ogni volta — la bolletta — dove un movimento scritto in
  automatico sarebbe un numero inventato che poi va corretto, e nel frattempo ha
  già sporcato i totali.

  Le date sono la parte in cui si sbaglia, e sono sotto test: il 31 in un mese
  che ne ha 30 diventa l'ultimo giorno e **il mese dopo torna il 31**, invece di
  restare inchiodato al 28 per sempre; "l'ultimo del mese" è il 28, il 29 nei
  bisestili, il 30 o il 31 secondo il mese. La regola sta a database in formato
  `RRULE` standard, di cui si usa il sottoinsieme che serve: un domani le
  scadenze si esportano in un calendario senza rifare il modello.

  L'arretrato si recupera: se l'app resta chiusa tre settimane, una ricorrenza
  settimanale ha tre scadenze e vanno scritte tutte e tre, ognuna con la sua
  data. Una scadenza non evasa **non si sposta avanti da sola**: resta lì a
  chiedere, perché spostarla cancellerebbe due mesi di affitto non segnati
  fingendo che sia tutto a posto. Con questo si accende anche la nona notifica,
  che aspettava proprio questo modulo.
- **Avvisi** (27 agosto) — otto dei dieci concordati (nove da quando ci sono i pagamenti regolari), ognuno con il suo
  interruttore e i suoi numeri: promemoria di inserimento, silenzio prolungato,
  credito fermo, riepilogo del mese chiuso, conto sotto soglia, spesa fuori
  scala, buono dimenticato, riconteggio contanti. Gli altri due — ricorrente in
  scadenza e valutazione investimenti — restano elencati e spenti, con scritto
  che aspettano il loro modulo: una voce che compare dal nulla fra sei mesi è
  peggio di una voce che dice cosa aspetta.

  **Decidere sta nel core**, dove si può mettere sotto test: "il conto è sotto
  soglia" e "sono passati cinque giorni" sono domande sui dati. Il telefono
  chiede "c'è qualcosa da dire?" e disegna quello che esce. Un controllo solo
  ogni ora, non dieci risvegli da tenere allineati alle impostazioni; a non
  ripetersi ci pensa `last_fired_at`, senza il quale un controllo orario
  vorrebbe dire ventiquattro notifiche identiche al giorno.

  Due scelte da ricordare: si segna come "già detto" **solo quello che è uscito
  davvero**, altrimenti senza il permesso di sistema un avviso verrebbe
  archiviato senza essere mai comparso; e il permesso si chiede quando si accende
  il primo avviso, non all'avvio, perché un permesso chiesto prima di aver fatto
  niente è un permesso negato.
- **Tema, colore e da cosa si parte** (27 agosto) — chiaro, scuro, automatico e
  AMOLED, che non è un vezzo: su uno schermo di quel tipo il nero vero non
  accende il pixel, e una schermata che si guarda dieci volte al giorno quasi
  sempre di sera fa la differenza sulla batteria. È lo scuro con lo sfondo
  portato a nero pieno, con le schede lasciate grigie perché altrimenti
  sparirebbero dentro la pagina. Il colore principale è quello del sistema
  (Material You, da Android 12) oppure uno di otto scelti: otto e non una ruota
  da sedici milioni, perché da una ruota esce quasi sempre qualcosa che sul
  chiaro o sullo scuro non si legge, e toccherebbe correggerlo di nascosto —
  cioè non dare il colore che si è scelto. Dal colore si ricava tutta la
  tavolozza: impostare il solo `primary` avrebbe lasciato i contenitori viola
  accanto a un verde scelto apposta. E due valori di partenza: il periodo su cui
  si apre la home, che prima ripartiva da "Mese" tutte le volte, e il conto
  proposto sui movimenti nuovi. Quest'ultimo non è l'ultimo usato precompilato
  in silenzio — quello ha riempito lo storico di movimenti sul conto sbagliato —
  ma un conto scelto una volta apposta; la categoria resta vuota comunque.
- **I rimborsi dello storico diventano crediti** (27 agosto) — nell'app
  precedente un anticipo fatto per qualcun altro era un'entrata nella categoria
  "Rimborso*", e sono 279 delle 596 importate: come entrate sono corrette, ma
  non dicono per cosa. La conversione sta su **Windows**, come l'import e per lo
  stesso motivo: è un'operazione una tantum su cinque anni di movimenti, e
  trecento abbinamenti da rivedere prima di scrivere hanno bisogno di un
  monitor. Non scrive niente da sola: propone la spesa con il motivo accanto
  ("stesso importo · 4 giorni prima"), propone chi ha rimborsato prendendo la
  parola che ricorre fra i rimborsi, e scrive solo le righe spuntate. Quello che
  non trova una spesa resta l'entrata che è sempre stato. L'operazione si
  annulla in blocco: gli id di quello che ha scritto stanno in `report_json` del
  lotto, che era già un campo libero — così non serve una colonna nuova, che
  ormai richiederebbe una migrazione vera del database.
- **Eliminare le categorie vuote** (27 agosto) — una categoria che non ha mai
  usato nessuno si cancella, perché non ha niente da lasciare orfano e tenerla
  archiviata sporca l'elenco e basta. Quelle usate restano archiviabili e non
  cancellabili: una spesa del 2021 senza categoria sarebbe un buco nello
  storico. Una famiglia se ne va con le sue figlie, ma solo se sono vuote anche
  loro — cancellare la madre lasciando in giro delle figlie usate le renderebbe
  irraggiungibili senza cancellarle davvero. Le tre categorie su cui l'app fa
  affidamento per scrivere da sola (rettifica di cassa, rimborso, dove atterrano
  gli acquisti importati senza dettaglio) non si cancellano nemmeno da vuote, e
  nemmeno portandosi via la famiglia che le contiene: stanno tutte dentro
  "Altro". Cancellazione logica, così la sparizione arriva anche all'altro
  dispositivo invece di vedersi rimandare indietro la categoria.
- **Cercare la categoria** (27 agosto) — una casella in cima al selettore
  dell'inserimento: settanta categorie sono una lista lunga, e chi sta
  scrivendo una spesa sa già come si chiama quella che vuole. Non guarda
  accenti né maiuscole — sul telefono l'accento è un tasto tenuto premuto, e
  pretenderlo vorrebbe dire non trovare niente proprio quando si ha fretta — e
  dice a quale famiglia appartiene ogni risultato, perché "Farmacia" da solo
  non direbbe se è quella di Salute. Prima escono quelle che cominciano così.
  Senza scriverci niente resta l'albero, che è il modo giusto quando la
  categoria non la si ricorda ma la si riconosce.
- **Il dettaglio prima della modifica** (27 agosto) — aprendo un movimento lo
  si guarda, non lo si modifica: importo, conto, categoria, data, nota, le voci
  se e' diviso, e cosa sta rimborsando se e' un rimborso. Per cambiarlo c'e' un
  pulsante che lo dice. Prima ci si trovava dentro il modulo con i campi pronti
  a essere toccati, ed e' il modo in cui una spesa di due anni fa cambia per
  sbaglio senza che nessuno se ne accorga.
- **Un movimento si conta una volta** (27 agosto) — l'elenco di una categoria
  mostrava le **righe**, quindi un rimborso da centosessanta euro diviso in tre
  voci compariva tre volte di fila, e toccava capire ogni volta che erano la
  stessa cosa. Adesso e' un movimento per riga, con l'importo di tutto e il
  numero di voci accanto. Quello su cui si lavora restano pero' le righe: la
  ricategorizzazione in blocco sposta le voci che stanno dentro la categoria che
  si sta guardando, e di una spesa divisa le altre restano dove sono.
- **Riordino dei conti** (27 agosto) — si tiene premuto un conto e lo si
  trascina dentro il suo gruppo. Non oltre: l'ordine conta fra pari, e un conto
  che scavalcasse l'intestazione finirebbe in una sezione dove il suo posto non
  vuol dire niente. Il trascinamento lavora sulle chiavi e non sugli indici,
  perché in mezzo all'elenco ci sono intestazioni, avvisi e totali.
- **Ordine alfabetico** (27 agosto) — categorie e tag ovunque, dall'albero al
  selettore dell'editor. L'ordine non si sceglie più: con settanta categorie si
  cerca la lettera, e un ordine disposto a mano invecchia male perché ogni voce
  nuova finisce in fondo. Sta nella query e non nel codice di una schermata,
  così vale da qualunque porta si entri.
- **Rettifica di cassa** — "ho contato, ci sono X euro" dalla scheda del conto,
  che scrive la differenza come movimento `adjustment` sulla categoria di
  sistema invece di correggere il saldo iniziale: i soldi non erano sbagliati
  all'inizio, sono spariti per strada. Se il conto torna già, non scrive
  niente.
- **Aspetto in una tendina sola** (28 agosto) — tema e colore principale erano
  due sezioni per la stessa domanda, e la seconda cambiava altezza da sola
  passando dal colore di sistema a quello scelto a mano, facendo saltare la
  pagina sotto il dito. Adesso sono due menu a tendina in una scheda: la
  risposta di adesso si legge sulla riga chiusa invece di doverla cercare fra
  otto alternative aperte. I colori hanno un nome — Blu, Petrolio, Ardesia —
  perché una riga chiusa non può mostrare un colore dicendo "#B4762B". Stesso
  trattamento al periodo di partenza della home, che ora offre tutti e otto i
  periodi e non più i soli quattro sempre in vista: chi guarda sempre il
  trimestre non aveva modo di dirlo.
- **Ogni avviso ha la sua cadenza** (28 agosto) — non è più il tipo di avviso a
  decidere quando parla. Per ognuno si sceglie ogni quanti giorni, oppure un
  giorno della settimana ("tutte le domeniche"), oppure un giorno del mese
  compreso l'ultimo, e in tutti i casi l'ora, a mezz'ore. Il giorno lasciato
  vuoto vale "il primo giorno utile", che è come si comportavano prima e che è
  anche quello che non fa saltare un mese intero se il telefono era spento
  proprio quel giorno. Il 31 in un mese che non ce l'ha diventa l'ultimo giorno,
  altrimenti a febbraio l'avviso non arriverebbe mai. La cadenza è un freno e
  non un motore: dice ogni quanto al massimo si vuol sentire una cosa, mentre
  se ci sia qualcosa da dire lo decide l'avviso come prima.
- **La prima migrazione del database** (28 agosto) — "ogni quanti giorni" aveva
  bisogno di una colonna che non c'era, e sul telefono ci sono cinque anni di
  movimenti: una colonna aggiunta al solo `CREATE` non sarebbe mai comparsa lì
  dentro. `1.sqm` la aggiunge ai registri che esistono già, e lo schema passa
  alla versione 2. Il driver di Windows adesso migra anche i registri creati
  prima che la versione venisse annotata, invece di timbrarli e basta: timbrare
  senza migrare gli avrebbe fatto saltare ogni `ALTER TABLE`, e la colonna
  mancante si sarebbe scoperta alla prima lettura. Due prove aprono un registro
  della prima versione e uno senza numero e controllano che regga quello che ci
  si scrive.
- **Gli avvisi in una cartella** (28 agosto) — dieci schede aperte occupavano
  tre schermate e spingevano i conti fuori dalla pagina; adesso stanno dietro
  una riga che dice quante ne sono accese. E l'interruttore si muove quando lo
  si tocca: l'elenco veniva letto dentro `items` della lista pigra, che non ha
  modo di sapere che il database è cambiato, così l'animazione non partiva
  perché non c'era niente da animare — si vedeva il risultato solo uscendo e
  rientrando nell'app.
- **Un giroconto non parte e arriva sullo stesso conto** (28 agosto) — il
  controllo c'era già al salvataggio, ma arrivava dopo aver compilato tutto.
  Adesso il conto già usato dall'altra parte sparisce dall'elenco di chi lo
  sceglie: un errore che non si può commettere non ha bisogno di un messaggio
  che lo spieghi. Il rifiuto nel core resta come ultima rete, perché la
  schermata non è l'unico modo di scrivere un movimento.
- **Il movimento nuovo nasce del tipo che si stava guardando** (28 agosto) —
  dalle entrate nasce un'entrata, dai giroconti un giroconto. Prima era sempre
  una spesa e il tipo andava corretto a mano tutte le volte, che è la stessa
  distrazione da cui nascono i movimenti sul conto sbagliato. Insieme è stato
  collegato anche il conto predefinito delle impostazioni, che era regolabile
  ma non arrivava all'editor.
- **I tag sui movimenti** (28 agosto) — la schermata Tag creava tag che non si
  potevano attaccare a niente: una sezione del menu che non serviva a nulla. Ora
  l'inserimento ha la sua riga - l'unica che può restare vuota apposta, quindi
  non è in rosso quando manca - con una schermata a scelta multipla e la sua
  ricerca. Si vedono nel dettaglio del movimento e sotto ogni riga del
  drill-down, come pastiglie colorate e non come testo in fila: due o tre tag
  separati da una virgola si leggerebbero come una nota lunga. I tag di un
  elenco si chiedono tutti in una volta, perché duecento righe che chiedono i
  propri tag una alla volta si sentirebbero scorrendo.
- **Un tag tolto se ne va davvero** (28 agosto) — al salvataggio si scrivevano
  solo i tag spuntati e nessuno toglieva gli altri: si toglieva un tag, si
  salvava, e riaprendo il movimento era ancora lì. Cancellazione logica come
  tutto il resto, così la rimozione arriva anche all'altro dispositivo invece di
  vedersi rimandare indietro il tag appena tolto; e rimettendolo torna vivo
  invece di restare sepolto.
- **Cercare una categoria, dappertutto** (28 agosto) — c'era solo
  nell'inserimento; adesso c'è anche nel selettore dello spostamento in blocco e
  nella schermata Categorie. L'ordine — prima quelle che cominciano con quello
  che si è scritto — e la tolleranza agli accenti sono passati nel core, dove
  stanno sotto test: erano scritti a mano in una schermata sola, e tre copie
  della stessa regola diventano tre regole diverse alla prima correzione. Nella
  schermata Categorie il risultato è un elenco piatto e non l'albero potato:
  tolte le figlie che non c'entrano, il conteggio dei movimenti di una famiglia
  direbbe una cifra che non è la sua.
- **Confronto col periodo precedente** (28 agosto) — "−12% rispetto a luglio",
  sotto le pastiglie, con accanto quanto era. Il segno da solo non basta a dire
  se è una buona notizia: spendere il dodici per cento in meno e incassare il
  dodici per cento in meno sono cose opposte, quindi il colore guarda anche di
  quale delle due si sta parlando. Se prima non c'era niente non si scrive
  "+∞%", si dice che non c'era niente. "Tutti i tempi" non ha un prima; un
  intervallo scelto a mano sì, ed è lo stesso numero di giorni subito prima.
- **La torta delle categorie** (28 agosto) — sopra l'elenco, e separata da sola
  fra entrate e uscite perché lo è già la sezione che si sta guardando. Senza
  legenda apposta: gli spicchi sono nello stesso ordine e negli stessi colori
  delle righe sotto, che dicono già nome, importo e movimenti. Nessun "Altro"
  che accorpi le briciole: una fetta senza corrispondenza nell'elenco è proprio
  quello che rende un grafico illeggibile. Il colore di una categoria senza
  colore non è più un ripiego uguale per tutte — nella torta sarebbero diventate
  un blocco solo — ma uno preso dalla tavolozza in base al posto che occupa,
  identico fra spicchio e barretta.
- **Ricerca su tutto lo storico** (28 agosto) — dal pulsante "Cerca" in cima
  alla home. La home risponde a "com'è andato questo mese"; qui si risponde a
  "quanto ho speso in farmacia da quando esiste questo archivio", che è una
  domanda diversa e non si fa scorrendo cinque anni un mese alla volta. Il
  testo si cerca nella nota, nella categoria, nel conto e fra i tag: cercando
  "farmacia" si vogliono anche le spese di quella categoria che come nota
  hanno il nome del negozio, che sono la maggior parte. Chi non ha ancora
  chiesto niente non vede un elenco — duemila movimenti che compaiono da soli
  non sono un risultato — e sopra i risultati c'è quanto pesano, che è metà
  del motivo per cui si cerca.
- **Filtri avanzati** (28 agosto) — tipo, intervallo di importo, tag, persona e
  conto, chiusi dietro una riga che dice quanti ne sono accesi. Due tag scelti
  vogliono dire "uno qualsiasi dei due": chi ne spunta due sta allargando la
  ricerca, non stringendola, e pretenderli entrambi renderebbe la seconda
  spunta un modo di svuotare l'elenco. L'importo guarda la cifra e non il
  segno. La persona segue il credito e non il movimento, perché di una cena
  divisa è marcata solo la parte degli altri. Lo storico si rilegge solo quando
  cambia il conto e non a ogni lettera scritta, altrimenti scrivere una parola
  vorrebbe dire rileggere duemila movimenti otto volte.
- **Sezione patrimonio** (28 agosto) — la quarta pastiglia della home, accanto
  a Uscite, Entrate e Giroconti. Le altre tre raccontano un flusso, questa uno
  stato, e per questo non ha né categorie né movimenti da elencare. Due linee
  sugli ultimi dodici mesi: la liquidità è quello che si può spendere domani,
  il patrimonio anche quello che sta fermo da qualche parte, e viste insieme
  dicono la cosa che nessuna delle due dice da sola. La scala non parte da zero
  ma **i due estremi sono scritti accanto**: partire da zero appiattirebbe in
  una riga dritta la differenza fra quarantottomila e cinquantaduemila, partire
  dal minimo senza dirlo la farebbe sembrare un razzo. I conti chiusi restano
  nella storia anche se escono dai totali di oggi: chiudendo un conto i soldi
  si spostano con un giroconto, e lasciandolo fuori il grafico direbbe che quei
  soldi sono comparsi dal nulla il giorno del trasferimento.
- **Un giroconto vale quanto ha spostato** (28 agosto) — nelle liste che li
  chiedono il suo importo era zero, perché a database le due righe si
  annullano. Vero delle righe, falso del movimento: con zero nessun giroconto
  sarebbe mai rientrato in una ricerca per importo, e in elenco diceva di non
  aver mosso niente.
- **Blocco all'apertura** (28 agosto) — impronta, volto **o codice del
  telefono**, e non la sola impronta: con quella soltanto, un sensore rotto o
  un dito tagliato chiuderebbero fuori dai propri conti senza nessuna via di
  rientro che non sia reinstallare l'app, cioè perdere tutto. Si richiude ogni
  volta che l'app va in secondo piano — sbloccare una volta e restare aperti
  finché il sistema non uccide il processo vorrebbe dire non essere quasi mai
  bloccati — e non c'è nessun "salta": un blocco con accanto una via d'uscita
  non è un blocco, l'unica uscita è chiudere l'app. Accendendo l'interruttore
  non ci si chiude fuori all'istante: comincia dalla prossima apertura, perché
  in quel momento si è già dentro e si è già dimostrato di poterci essere.
  Sotto Android 11 la combinazione con il codice non è supportata e si ripiega
  sulla sola biometria, invece di dire "non si può" a telefoni che invece
  possono. `MainActivity` è diventata una `FragmentActivity`: è l'unico modo di
  ospitare la finestra di `BiometricPrompt`.
- **Revoca dell'accesso** (28 agosto) — accanto a "Esci", che chiude la
  sessione di questo dispositivo e basta. Questa cancella l'account dal
  progetto Firebase **e** dice al sistema di dimenticarlo: cancellare solo lato
  Firebase lascerebbe il selettore di Google pronto a rimettere dentro con lo
  stesso account al primo tocco. La sessione locale si chiude comunque, anche
  se la parte remota fallisce: chi ha premuto "revoca" ha chiesto di tagliare
  il legame, e lasciarlo dentro perché la rete non c'era vorrebbe dire non aver
  fatto niente di quello che ha chiesto. Cosa non è riuscito glielo si dice.
  Il dialogo dice prima cosa succede e soprattutto cosa non succede: i
  movimenti non sono nell'account, sono nel telefono, e restano.
- **Le fondamenta della sincronizzazione** (28 agosto) — il motore, il client
  REST e il modello, con 14 prove. Tre decisioni che sono costate più della
  scrittura:

  *Prima si ascolta, poi si parla.* Spedendo per primi si sovrascriverebbe sul
  server una versione che non si è ancora guardata: il conflitto verrebbe
  distrutto prima che qualcuno se ne accorga, e la modifica fatta sull'altro
  dispositivo sparirebbe in silenzio. Il prezzo è un'eco — una riga ricevuta
  risulta "cambiata" e riparte identica — e si paga volentieri.

  *La coda si riempie guardando `updated_at`, non intercettando le scritture.*
  I punti in cui l'app scrive sono una trentina sparsi in otto servizi, e una
  sincronizzazione che dipende dal fatto che nessuno se ne sia dimenticato uno
  è una sincronizzazione che un giorno perde dei dati in silenzio. Un confronto
  di date non si può dimenticare.

  *Un conflitto c'è solo se hanno scritto tutti e due.* Il confronto è contro
  il punto fino a cui i due si sono già capiti, che è il più avanti fra
  l'ultima cosa letta e l'ultima spedita — non solo la prima: una riga che
  abbiamo appena mandato noi il server la conosce già, e chiamarla conflitto
  sarebbe un allarme inventato. Quando il conflitto c'è, vince il più recente e
  lo scartato si conserva in `sync_conflict`.

  Un errore che non migliora riprovando non si riprova: un documento rifiutato
  dalle regole resta in coda a dire che è fermo, ma non blocca le altre venti
  righe e non brucia il piano gratuito.
- **Seconda migrazione del database** (28 agosto) — `2.sqm` aggiunge
  `last_pushed_at` a `sync_state`. Due segnalibri e non uno: fin dove si è
  letto e fin dove si è spedito sono indipendenti, e con un solo dispositivo
  acceso si muove solo il secondo. La prova che apre un registro vecchio adesso
  disfa tutte le migrazioni, e l'elenco va aggiornato a mano a ogni `.sqm`:
  dimenticarsene fa fallire il test invece di far scoprire la colonna mancante
  sul telefono.
- **La sincronizzazione, tutta** (28 agosto) — adattatori, accordo sul registro,
  aggancio alle due applicazioni. Quattro cose che meritano di essere scritte:

  *Gli adattatori si generano.* Nove classi che elencano ognuna tutte le proprie
  colonne quattro volte sono il posto perfetto per dimenticarne una, e un campo
  dimenticato non fa fallire niente: smette soltanto di viaggiare, e diventa un
  dato vivo su un dispositivo e perso sull'altro che si scopre mesi dopo.
  `tools/genera_adattatori.py` li ricava dallo schema, come già si fa per le
  `.sq` e per le categorie predefinite.

  *Il movimento è un solo documento*, con dentro le sue righe e i suoi tag, ed è
  l'unico scritto a mano. Le regole di sicurezza non prevedono una collezione
  per le righe: spedito come tre documenti, una connessione che cade a metà
  lascerebbe due voci su tre — un movimento che esiste, sembra a posto, e dice
  una cifra sbagliata.

  *Scrivere una riga ricevuta sono due query*, un UPDATE e un INSERT.
  `INSERT OR REPLACE` cancella la riga prima di riscriverla, e con le chiavi
  esterne accese cancellare un conto a cui puntano dei movimenti fallisce;
  `ON CONFLICT DO UPDATE` risolverebbe tutto in una query ma esiste da SQLite
  3.24, e l'app arriva ad Android 8, che ha la 3.18.

  *I due dispositivi devono accordarsi su quale registro sia il registro.* Nasce
  prima dell'accesso — l'app è utilizzabile subito — quindi telefono e computer
  se ne creano ognuno uno con un identificatore casuale. Senza `userIndex`
  ognuno spedirebbe nella propria cartella e vedrebbe sincronizzazioni
  perfettamente riuscite che non portano niente: il modo peggiore di non
  funzionare, perché non sembra un guasto. Il primo che arriva decide; il
  secondo adotta, ma solo se non ha niente da perdere.

  Cinque prove passano un registro intero da un database all'altro attraverso un
  server finto — spesa divisa in due categorie, tag, credito verso una persona,
  giroconto — e controllano che dall'altra parte i saldi coincidano conto per
  conto. Poi una modifica fatta dopo, e una cancellazione che non torna indietro.
- **Il pavimento sale ad Android 15** (28 agosto) — `minSdk` da 26 a 35, e via
  ogni ramo che esisteva solo per i telefoni sotto quella soglia. Nel codice
  Android non resta **nessun** `SDK_INT`: quello che si può chiamare, si chiama.

  *SQLite.* Android 8 porta la 3.18, che non conosce `ON CONFLICT DO UPDATE`:
  scrivere una riga arrivata dal server erano tre query — un SELECT per
  guardare se c'era, poi un UPDATE oppure un INSERT. Adesso il dialetto
  SQLDelight è alla 3.38 e la scrittura è una query sola: sul primo travaso
  dello storico sono 2.400 interrogazioni in meno. Sul computer non c'era il
  problema: JDBC porta la sua SQLite.

  *Biometria.* Impronta e codice del telefono insieme non erano supportati su
  Android 9 e 10, e serviva chiedere al sistema se accettava la combinazione e
  ripiegare sulla sola impronta. Adesso è una costante.

  *Material You* e il *permesso notifiche* non hanno più il loro controllo: il
  primo esiste da Android 12, il secondo da Android 13, e sotto il pavimento
  non c'è più niente. Sparisce anche la riga "Il tuo Android è troppo vecchio"
  dalle impostazioni, che non poteva più comparire a nessuno.

  **Il prezzo, detto una volta:** l'app si installa solo da Android 15 in su.
  Non è un problema per il telefono di adesso, ed è un numero solo in
  `libs.versions.toml` se un domani servisse riabbassarlo — ma il dialetto
  SQLite andrebbe riabbassato con lui, altrimenti l'UPSERT muore sul telefono
  vecchio invece che in compilazione.
