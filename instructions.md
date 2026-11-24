# MyBudget — cosa resta da fare

**Aggiornamento del 27 ottobre 2026 (v1.3.0).** L'app Windows è stata
riscritta (registro in memoria, I/O fuori dal thread dell'interfaccia) e ha
sostituito la prima: ora è completa quanto Android, schermata Export compresa,
con 40 test propri. Palette senza viola e sfondi grigi su entrambe le app;
selezione multipla di crediti e movimenti (chiudere più debiti, eliminare in
blocco). Dettagli in `docs/riprogettazione-desktop.md` e
`docs/sostituzione-desktop.md`. Ancora aperti: i colori viola già salvati nel
database (conti, categorie, tag) restano finché non si ricolorano, e il
comportamento su telefono vero (colore di sistema ora spento di default) non è
stato provato. Le voci qui sotto su Windows sono quelle del 29 agosto e vanno
rilette con questo in mente.

Stato al 29 agosto 2026. Questo documento elenca il lavoro rimanente, diviso
fra Android, Windows e la parte condivisa. È pensato per essere aggiornato:
quando una voce è fatta, si sposta nella sezione "Fatto" in fondo con una riga
che dice cosa è cambiato.

**Come leggerlo.** Ogni voce ha una stima grossolana in giornate di lavoro
(S = mezza giornata o meno, M = uno o due giorni, L = più di due) e una nota
su cosa la blocca o cosa sblocca. Le priorità sono indicate con ⭐ per quelle
che cambiano davvero l'uso quotidiano.

---

## Dove siamo adesso

**In una riga: Android è un'app finita che si usa tutti i giorni e che adesso
si sincronizza da sola, sa portarsi via i propri dati e sa tenere dei budget;
Windows fa quasi tutto quello che fa Android; e la sincronizzazione, dopo due
difetti veri trovati il 29 agosto sull'account e su "cancella tutto ovunque",
adesso ha anche un risolutore di conflitti e un modo di vedere le righe che il
server rifiuta sempre — ma resta da provare per bene contro un server vero con
due dispositivi che scrivono davvero nello stesso momento.**

| Modulo | Android | Windows | Core condiviso |
|---|---|---|---|
| Fondamenta, database, accesso Google | fatto | fatto | fatto |
| Import dello storico | non previsto | fatto | fatto |
| Home, periodi, drill-down | fatto | fatto | fatto |
| Inserimento e modifica movimenti | fatto | fatto | fatto |
| Gestione conti | fatto | fatto | fatto |
| Gestione categorie e tag | fatto | fatto | fatto |
| Tag sui movimenti | fatto | fatto | fatto |
| Ricerca e filtri sullo storico | fatto | **manca** | fatto |
| Grafici (torta, confronto, patrimonio) | fatto | fatto | fatto |
| Crediti verso persone | fatto | migrazione storico | fatto |
| Split multi-riga nell'editor | fatto | fatto | fatto |
| Ricorrenti | fatto | **manca** | fatto |
| Notifiche | fatto (10 su 11) | non previsto | fatto |
| Impostazioni, temi, blocco | fatto | **manca** | preferenze locali |
| **Sincronizzazione** | alla chiusura, periodica, a mano o dopo ogni operazione | pulsante manuale, dopo ogni operazione, e prima di chiudere | **conflitti e righe bloccate visibili, due difetti veri corretti il 29/8, mai provata su due dispositivi reali insieme** |
| Export Excel e PDF | fatto (6 documenti) | fatto | fatto |
| Budget e obiettivi | fatto | fatto | fatto |
| Investimenti | rinviato | rinviato | solo tabella |
| Allegati su Drive | rinviato | rinviato | rinviato |
| Svuotare e ripartire | fatto, anche dappertutto | **manca la schermata** | fatto |

Il database prevede già tutto: `claim`, `valuation`, `recurrence`, `budget`,
`notification_setting`, `sync_outbox` e le altre esistono e sono verificate.
L'unica che ancora nessuno legge è `valuation`, che aspetta gli investimenti.
Le funzioni si costruiscono sopra tabelle che non vanno più cambiate — e da
`1.sqm` in avanti ogni modifica richiede una migrazione.

---

## I prossimi passi

Un ordine, non un elenco: ogni voce è lì perché sblocca quella dopo.

### Android

1. **Provare la sincronizzazione sul campo, con due dispositivi veri che
   scrivono nello stesso momento.** Finché non gira così non sappiamo se regge
   un conflitto vero, e ogni cosa costruita sopra sarebbe costruita al buio.
   Come farlo sta in 3.1. Due difetti seri sono già stati trovati e corretti
   il 29 agosto proprio provandola a mano (vedi il Fatto) - è il genere di
   cosa che le prove contro un server finto non potevano scoprire da sole. È
   anche il passo che sblocca quella automatica periodica: la cadenza parte da
   "Mai" apposta, perché un giro che parte da solo non può fermarsi a chiedere
   quale dei due archivi tenere.
2. ~~**La schermata dei conflitti**~~ (3.1). Fatta il 29 agosto: sta in fondo,
   nel Fatto.
3. **La firma dell'APK** (sezione 4). Adesso è di debug: è quello che separa
   una build che si prova da una build che si installa e basta.
4. **Widget e inserimento rapido** (1.2).

### Windows

1. **Provare la sincronizzazione da qui, con l'import vero.** È il verso che
   conta: lo storico si importa dal computer e il telefono lo riceve. Il
   pulsante c'è già in home.
2. ~~**Home in modalità normale** (2.1).~~ Fatta: sta in fondo, nel Fatto.
3. ~~**Inserimento e modifica da tastiera** (2.3).~~ Fatta: sta in fondo, nel Fatto.
4. ~~**Modalità griglia** (2.2).~~ Fatta: sta in fondo, nel Fatto. Il 29 agosto
   ha guadagnato uno sfondo bianco fisso più leggibile e il giroconto in una
   finestra a parte invece che dentro le celle. Da provare sul campo prima di
   fidarsene per venti movimenti di fila veri.
5. ~~**Gestione conti, categorie, tag, persone** (2.4).~~ Fatta: sta in fondo,
   nel Fatto.
6. ~~**Export e budget** (2.5).~~ Fatta: sta in fondo, nel Fatto.
7. **Il resto dei dettagli desktop** (2.5): trascinamento di un file Excel
   sulla finestra, scorciatoie da tastiera, colore dal tema di Windows,
   sblocco con Windows Hello, avvio automatico. `packageMsi` **non si può
   ancora provare su questa macchina**: vedi la nota sotto 2.5.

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

Blocco, revoca, export e svuotamento ci sono (in fondo, nel Fatto). Resta una
voce, e resta perché aspetta un altro modulo:

- **Valuta base.** Cambiarla su cinque anni di storico non è un interruttore ma
  una conversione: da affrontare quando ci saranno i tassi di cambio (3.3).
- ~~**Export dei dati e cancellazione del registro.**~~ Fatti tutti e due, e
  nell'ordine giusto: stanno in fondo, nel Fatto. L'export è venuto prima
  apposta - finché non c'era, "cancella tutto" era l'unica porta d'uscita
  dall'app e portava a perdere cinque anni di movimenti senza modo di riaverli.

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

### 2.5 Dettagli desktop — S

- Trascinamento di un file Excel sulla finestra per avviare l'import.
- Scorciatoie da tastiera per le azioni frequenti.
- Colore principale dal tema di Windows o scelto a mano.
- Sblocco con Windows Hello.
- Avvio automatico opzionale.

> ### ⚠️ `packageMsi` non si può provare su questa macchina
>
> Provato il 28 agosto 2026: fallisce con *"'jpackage.exe' is missing"*.
> `packageMsi` chiama `jpackage`, che esiste solo in un **JDK completo**, non
> nel runtime che usa questo progetto per compilare - il JBR di Android
> Studio, che è una JRE senza gli strumenti di packaging. Serve un JDK 21+
> completo installato a parte (Temurin, Oracle, Microsoft Build of OpenJDK)
> e puntarci `packageMsi` con `-Dorg.gradle.java.home` o una proprietà
> dedicata nel `desktopApp/build.gradle.kts`, senza toccare il JDK con cui si
> compila tutto il resto. Non ancora fatto: richiede installare qualcosa su
> questa macchina, ed è una scelta da confermare prima, non da fare di
> propria iniziativa.
- **Export** (3.2) e **budget e obiettivi** (3.6): il motore di tutti e due sta
  nel core condiviso e gira anche di qui, manca solo la schermata. L'export in
  particolare su desktop è più naturale che su telefono, perché il file si
  salva dove si vuole invece di passare per la condivisione.

---

## 3. Parte condivisa

Vale per entrambe le piattaforme e va scritta una volta sola nel core.

### 3.1 ⭐⭐ Sincronizzazione — L, da provare sul campo

**C'è tutto quello che serve perché funzioni, e non è mai stata provata contro
Firestore vero.** Tutte le prove girano contro un server finto: la logica è
coperta, le chiamate REST no.

> ### ✅ Il segnalibro era rotto, ed è stato sistemato
>
> Trovato il 28 agosto 2026 scrivendo due prove apposta, e sistemato lo stesso
> giorno. Resta scritto qui perché è il genere di difetto che torna: le prove
> stanno in `SegnalibroTest`, e sono quattro.
>
> **Il segnalibro era un istante in millisecondi, usato come numero di
> sequenza.** Non lo è: non è unico, e non cresce allo stesso modo su due
> dispositivi. Tre modi di perdere dati in silenzio, una causa sola.
>
> 1. **Righe scritte nello stesso millisecondo.** L'importatore prende l'ora una
>    volta sola e la scrive su tutte le righe: i 2.421 movimenti dello storico
>    hanno lo stesso `updated_at`. Appena il primo partiva, il segnalibro andava
>    a quell'istante e gli altri non erano più "dopo" niente. Su 500 movimenti
>    ne arrivavano **88**, e la sincronizzazione diceva che era andata bene.
> 2. **Un orologio indietro.** Ricevendo qualcosa scritto dal dispositivo avanti,
>    il segnalibro finiva nel futuro, e tutto quello che arrivava con l'ora
>    giusta era "prima": non lo leggeva più nessuno.
> 3. **L'eco spostava il segnalibro delle spedizioni.** Una riga ricevuta veniva
>    riscritta in locale e ripartiva identica; ripartendo, portava il segnalibro
>    sull'orologio dell'**altro** dispositivo. Da lì in poi, quello indietro
>    smetteva di spedire.
>
> Adesso il segnalibro è una **posizione**, e sono tre cose separate:
>
> * **in spedizione**, la coppia `(updated_at, id)`: a parità di millisecondo
>   decide l'identificatore;
> * **in lettura**, l'istante che mette il **server** (`server_at`, scritto con
>   `setToServerValue: REQUEST_TIME`) più `__name__` come spareggio. È l'unico
>   orologio su cui due dispositivi concordano senza doversi parlare;
> * `updated_at` resta e continua a fare il suo mestiere, che è un altro:
>   decidere chi vince un conflitto, cioè *quando l'utente ha cambiato la cosa*.
>
> E **l'eco non c'è più**: una tabella di ricevute (`sync_ack`, tre colonne)
> tiene la versione che il server ha già di ogni riga. Quello che arriva non
> riparte. Sono 2.400 scritture risparmiate sul primo travaso, ed è anche la
> cura del terzo difetto.
>
> **Quello che resta.** Una riga scritta nello stesso millisecondo di una già
> spedita, con un identificatore più piccolo, resterebbe indietro. Perché
> succeda serve una scrittura nello stesso millisecondo di una spedizione già
> completata, sullo stesso tipo di dato: la cura vera sarebbe una sequenza
> locale monotona - una colonna con un trigger, che nessuno può dimenticare di
> aggiornare - e non è scritta.

È il prossimo passo, e va fatto guardando.

Fatto (in fondo, nel Fatto): il motore, il client REST, gli adattatori per tutti
e dodici i tipi di dato, l'accordo su quale registro sia il registro, la
registrazione del dispositivo, il pulsante "Sincronizza" su tutte e due le
applicazioni, e su Android i giri che partono da soli.

**Come provarla, nell'ordine.** Lo storico si importa da Windows, il telefono lo
riceve:

1. Su Windows: accedi con Google, importa lo storico, poi "Sincronizza". Sono
   circa 2.400 scritture contro un limite di 20.000 al giorno: ci stanno, ma
   guarda la console Firebase la prima volta.
2. Sul telefono: accedi **con lo stesso account**, poi Impostazioni →
   Sincronizzazione → "Sincronizza adesso".
3. Se il telefono ha già dei movimenti suoi, si fermerà e lo dirà: due archivi
   non si uniscono di nascosto. Si svuota da Impostazioni → I tuoi dati →
   "Svuota tutto", oppure va deciso quale delle due storie tenere.
4. Poi prova il giro corto: aggiungi una spesa sul telefono, sincronizza,
   sincronizza su Windows, e guarda che arrivi. E il contrario.

Resta:

- ~~**La schermata dei conflitti.**~~ Fatta il 29 agosto, su Android e Windows:
  sta in fondo, nel Fatto.
- ~~**Quando parte da sola.**~~ Fatta: sta in fondo, nel Fatto. Quattro momenti
  ormai - **alla chiusura** dell'app (anche su Windows, dal 29 agosto), più
  l'apertura, un lavoro periodico, e dopo ogni operazione con un ritardo di
  qualche secondo (29 agosto, con debounce - vedi il Fatto). "Dopo ogni
  salvataggio" era stata scartata perché farla partire *subito* avrebbe voluto
  dire un giro di rete per ogni spesa segnata di fila; col ritardo invece
  restano un giro solo, e si guadagna comunque il "vedilo sull'altro
  dispositivo senza premere niente" per cui era stata chiesta.
- **Svuotare anche il server.** Il registro si può svuotare da questo
  dispositivo (in fondo, nel Fatto), e la propagazione agli altri dispositivi -
  rotta fino al 29 agosto da un difetto vero, vedi il Fatto - adesso funziona:
  i documenti vecchi diventano davvero invisibili su ogni dispositivo che
  onora lo svuotamento, invece di tornare indietro alla prima sincronizzazione
  successiva. Quello che **non** è ancora scritto è cancellarli sul serio dal
  server: restano lì, invisibili ma presenti - qualche migliaio di `DELETE`,
  che nel piano gratuito ci starebbero, ma è una pulizia e non una correzione,
  e può aspettare.
- **Le collezioni che nessuno scrive ancora**: valutazioni,
  allegati, lotti di import. Le regole le prevedono già; gli adattatori si
  aggiungono al generatore quando quei moduli esisteranno.
- **L'eco.** Una riga ricevuta risulta "cambiata" e riparte identica verso il
  server: una scrittura sprecata per ogni riga ricevuta. Sul primo giro grosso
  sono 2.400 scritture in più sul telefono. Ci stanno nel limite, ma se dovesse
  diventare un problema si risolve tenendo traccia di quale versione il server
  già conosce.

#### Cancellare tutto dappertutto — fatto

Il registro si svuota da Impostazioni → I tuoi dati, e adesso si sceglie dove:
solo questo dispositivo, oppure dappertutto. Come funziona sta in fondo, nel
Fatto. In una riga: **una scrittura sola**, un `wiped_at` sul documento del
registro, e ogni dispositivo che lo trova più avanti del proprio si svuota da
solo al primo giro.

Le tre cose che avevano fatto scartare il `DELETE` documento per documento
restano vere e vale la pena averle scritte:

- Firestore non ha un "cancella la collezione", e senza Cloud Functions si
  cancella un documento alla volta dal client: ~2.600 richieste.
- Una cancellazione vera **non si propaga**: l'altro dispositivo ha ancora le
  sue righe, non vede cambiare niente, e alla prima modifica le rimanda su.
- I documenti vecchi restano sul server e diventano invisibili, perché ogni
  dispositivo riparte dall'istante dello svuotamento. Si possono cancellare con
  calma in sottofondo, o lasciare lì: 2.400 documenti minuscoli dentro un giga.
  **Questa pulizia non è scritta**, ed è l'unica coda rimasta.

#### Uscire dall'account — fatto

Uscire svuota il registro di questo dispositivo e lascia intatto il server, e la
schermata guarda la coda prima di chiedere conferma: quello che non è ancora
partito muore lì, ed è l'unica cosa che si perde davvero.

---

### 3.2 Export — fatto, con una coda su Windows

I sei documenti sono in fondo, nel Fatto. Resta una cosa sola: **su Windows non
c'è ancora il pulsante**. Il motore sta nel core condiviso e funziona anche di
là; manca la schermata, e arriverà con 2.5 insieme al resto dei dettagli
desktop.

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

### 3.5 Investimenti e patrimonio — M, rinviato a una versione dopo

Deciso il 28 agosto 2026 insieme a 3.7: si fanno dopo. La tabella `valuation`
resta l'unica che nessuno legge ancora, e l'avviso "Valutazione investimenti"
resta elencato negli avvisi come `pronto = false`, che è il modo in cui questo
progetto dice "esiste ma aspetta un altro modulo".

- Valutazioni manuali datate (`valuation`), come concordato: aggiorni tu il
  valore ogni tanto, nessun collegamento a quotazioni.
- Registrazione degli interessi come entrata normale.
- Andamento del patrimonio netto nel tempo, distinto dalla liquidità.

### 3.6 Budget e obiettivi — fatto su Android

Il modulo è in fondo, nel Fatto: tetti per categoria o complessivi, rollover,
avviso di sforamento, obiettivi di risparmio, previsione di fine periodo.
Come per l'export, su Windows manca solo la schermata.

### 3.7 Allegati su Google Drive — M, rinviato a una versione dopo

Deciso il 28 agosto 2026 insieme a 3.5. I riferimenti in `attachment` restano
dove sono, e la collezione `attachments` è già prevista dalle regole: quando
arriverà, l'adattatore si aggiunge al generatore come si è fatto per i budget.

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
- **Test su Android.** Il core è coperto da 423 test che girano solo su JVM.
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
- **Home Windows in modalità normale** (2.1) — stessa logica della home
  Android, riusando `HomeRepository`, `AccountService`, `CategoryService`,
  `Period` e `DateRange` senza modifiche: nessuna riga nuova nel core. La
  differenza è tutta nello spazio di un monitor: barra laterale fissa con
  periodo, filtro conti e sezione, e a fianco elenco delle categorie con la
  torta ed **elenco e dettaglio affiancati** invece che in sequenza — cliccando
  una categoria i suoi movimenti compaiono nel riquadro accanto, non sopra.
  Selezione multipla con casella sempre visibile (niente pressione lunga, che
  su desktop non esiste) e "Sposta in…" per ricategorizzare in blocco.
  Giroconti e patrimonio (con il grafico a due linee) hanno la loro sezione a
  piena larghezza.
- **Inserimento e modifica Android** — tastierino con le quattro operazioni,
  suggerimenti dallo storico che portano con sé conto e categoria,
  validazioni che rifiutano invece di correggere in silenzio.
- **Inserimento e modifica Windows** (2.3) — stessa logica dell'editor
  Android (stesso `TransactionService`, `ClaimService`, `CategoryService`),
  ma pensato per la tastiera: l'importo si digita come un'espressione intera
  ("12,50+8", valutata da sinistra a destra come il tastierino di Android, in
  `valutaEspressione` nel core apposta per essere condivisa), Invio salva, e i
  conti/categorie/valuta/tag/data si scelgono da un menu o da un dialogo
  invece che da una schermata a tutto schermo. Split, crediti da farsi
  rimborsare, saldature di crediti aperti e cambio valuta sono tutti presenti
  fin da questa prima versione. Il "+" e il doppio clic su un movimento in
  home aprono l'editor, nuovo o esistente.
- **Modalità griglia** (2.2) — tabella per inserire e correggere movimenti di
  fila: modifica diretta nelle celle, Tab ed Enter passano al campo dopo e
  salvano da soli quando la riga è completa; una riga vuota resta sempre in
  fondo, pronta per il prossimo movimento. Colonne ordinabili (clic
  sull'intestazione), ridimensionabili (si trascina il bordo), configurabili
  (Valuta e Tag si possono nascondere) e filtrabili una per una. Selezione
  multipla con ricategorizzazione ed eliminazione in blocco. Incolla da
  Excel (Data, Tipo, Conto, Categoria, Importo, Nota separati da tabulazione,
  come li scrive Excel copiando delle celle) con anteprima prima di scrivere
  - i giroconti non si incollano, si aggiungono a mano, perché servono due
  conti e la colonna è una sola. Annullamento a un livello (Ctrl+Z o il
  pulsante) per l'ultima creazione, modifica, cancellazione o incolla.
  **Sola lettura, non modificabile in griglia**: un giroconto già scritto o
  un movimento diviso in più voci - qui comparirebbe un conto solo o una
  categoria sola, e salvandolo si perderebbe il resto. Un clic li apre
  nell'editor completo, che quelli li sa gestire davvero.
- **Gestione conti, categorie, tag, persone su Windows** (2.4) — una finestra
  sola con schede laterali invece di quattro voci di menu separate, perché su
  desktop ci si passa da una all'altra spesso mentre si sistema il registro.
  Stessi motori di Android (`AccountService`, `CategoryService`,
  `ClaimService`): conti raggruppati per tipo con saldo, apertura, soglia di
  avviso, archiviazione e chiusura; albero delle categorie a due livelli con
  archiviazione o cancellazione secondo che abbiano mai avuto movimenti; tag
  e persone con lo stesso disegno. Le persone qui sono anagrafica - nome,
  note, colore, quanto devono ancora - non il flusso di saldatura dei
  crediti, che resta legato ai movimenti nell'editor.
- **Export e budget su Windows** (3.2, 3.6) — le due schermate mancanti,
  motore condiviso con Android e invariato. L'export propone i sei
  documenti con la spiegazione di ognuno, il periodo, e per gli estratti per
  debitore la scelta della persona; il file si salva dove si vuole con la
  finestra nativa di Windows, cosa impossibile sul telefono senza passare
  dalla condivisione. Budget e obiettivi mostrano la barra di avanzamento
  con lo stesso calcolo di Android (soglie tranquillo/vicino/esaurito/
  sforato) e si modificano dallo stesso modulo con cui si creano.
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
- **Revoca dell'accesso** (28 agosto, **corretta il 29** — leggere fino in
  fondo) — accanto a "Esci", che chiude la sessione di questo dispositivo e
  basta. Nata per cancellare **anche** l'account dal progetto Firebase, oltre
  a dire al sistema di dimenticarlo.

  > ### ⚠️ Bloccava fuori dal proprio registro per sempre, e non serviva a niente
  >
  > Successo davvero il 29 agosto: un tocco per sbaglio su un tablet ha
  > cancellato l'account, e rientrando con lo stesso Google è nato un uid
  > **nuovo** - Firebase non lo riconosce più come "lo stesso". Le regole
  > Firestore, giustamente, non lasciano un uid nuovo intestarsi il registro di
  > un altro: il tablet è rimasto bloccato fuori dal proprio registro, con
  > "esci e rientra" - il consiglio dato dal messaggio d'errore - a non
  > funzionare mai, perché rientrare produce sempre un uid diverso. Sbloccato
  > solo a mano, editando `owner_uid` e la sottoraccolta `members` da console
  > Firebase.
  >
  > Peggio: **la cancellazione non comprava nemmeno la sicurezza per cui
  > esisteva.** L'idea era una specie di "kill switch" per un telefono perso,
  > ma senza un server proprio non c'è modo di invalidare da remoto la
  > sessione già aperta su un *altro* dispositivo - serve l'SDK Admin di
  > Firebase, che richiede credenziali privilegiate lato server e questo
  > progetto non ha. Restava solo il rischio, senza il beneficio.
  >
  > Ora "Revoca" non cancella più l'account: chiude la sessione su questo
  > dispositivo **e** dice al sistema di dimenticare l'account scelto, cosa
  > che "Esci" da solo non fa - così il prossimo accesso lo richiede di nuovo
  > invece di riproporlo in automatico. Si rientra sempre con lo stesso
  > account e lo stesso uid. Non protegge più da un dispositivo rubato già
  > sbloccato, ma prima non lo faceva comunque.

  Il dialogo dice prima cosa succede e soprattutto cosa non succede: i
  movimenti non sono nell'account, sono nel telefono, e restano; e adesso dice
  anche che si può sempre rientrare.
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
- **Sincronizzazione automatica su Android** (28 agosto) — tre momenti, con
  WorkManager come gli avvisi. **Alla chiusura dell'app**, che è quello che
  conta: si è appena finito di segnare, quindi c'è davvero qualcosa da mandare,
  ed è acceso di partenza. Poi all'apertura, e a cadenza scelta fra ogni ora,
  ogni sei ore e una volta al giorno, con l'interruttore per aspettare il
  Wi-Fi. Il giro della chiusura non parte dentro l'app che si sta chiudendo ma
  da un lavoro di sistema: da quel momento il processo può essere terminato in
  qualunque istante, e una sincronizzazione interrotta a metà avrebbe spedito
  una parte dei movimenti e non l'altra senza dirlo a nessuno. Due giri a meno
  di cinque minuti l'uno dall'altro diventano uno, perché aprire e chiudere
  l'app dieci volte è una cosa sola. Le due scritture di servizio che preparano
  il registro si fanno una volta per avvio e non a ogni giro: con il pulsante a
  mano non le notava nessuno, da quando i giri sono trenta al giorno sarebbero
  sessanta scritture per non portare niente. Delle strade possibili è stata
  scartata "dopo ogni salvataggio": segnando otto spese di seguito - come si fa
  la sera recuperando la giornata - sarebbero otto giri di rete per portare via
  quello che il nono avrebbe portato tutto insieme, e sul piano gratuito le
  scritture si contano. Parte da **Mai** apposta: un giro automatico non può
  fermarsi a chiedere quale dei due archivi tenere, quindi la sincronizzazione
  si accende dopo averla vista funzionare almeno una volta a mano. Com'è andato
  l'ultimo giro partito da solo resta scritto nelle preferenze e si legge nelle
  impostazioni: l'app era chiusa, e senza lasciarlo scritto una
  sincronizzazione che fallisce da tre giorni sarebbe indistinguibile da una
  mai accesa. Un errore che non migliora riprovando non si riprova, la stessa
  distinzione che fa già il motore.
- **Export** (28 agosto) — i quattro documenti previsti, scritti senza librerie esterne
  come già il lettore `.xlsx`. **Excel compatibile**: i tre fogli Spese,
  Entrate e Bonifici con le colonne identiche all'export da cui è nato questo
  archivio, ed è la porta d'uscita - finché esiste, i cinque anni di storico
  non sono prigionieri di questa app. **Excel completo**: una riga per voce con
  sottocategorie, tag, split, tassi applicati, persona, più i fogli dei conti,
  dei crediti e della ripartizione per categoria. **Estratto conto PDF**: saldo
  iniziale della sera prima del periodo, movimenti col saldo progressivo, saldo
  finale. **Report analitico PDF**: entrate e uscite, ripartizione per categoria
  a confronto col periodo prima, patrimonio, conti, crediti aperti. Lo
  scrittore XLSX e quello PDF sono uno per piattaforma e non due: su Android ci
  sarebbe `PdfDocument`, ma due generatori per lo stesso documento diventano due
  documenti diversi alla prima correzione. Il file esce dalla cache via
  `FileProvider` e si condivide subito, senza permessi sullo spazio del
  telefono. La prova che conta è il giro completo: si importa il campione, si
  riesporta nel formato compatibile e si rilegge il file prodotto con lo stesso
  lettore dell'import - importi, date e note devono tornare identici.
- **Budget e obiettivi** (28 agosto) — tetti per categoria o complessivi, su settimana,
  mese, trimestre, anno o fra due date. Una famiglia comprende le sue
  sottocategorie, i giroconti non contano mai, e due voci della stessa spesa
  sono un movimento solo. Il **riporto** è opzionale e si porta dietro anche il
  rosso: un budget che dimenticasse lo sforamento del mese scorso direbbe che
  va tutto bene ogni primo del mese, e non sarebbe più un metro di niente.
  Previsione di fine periodo sul ritmo corrente - non prima del secondo giorno,
  perché moltiplicare per trenta la spesa di un giorno produce un numero che
  spaventa e non vuol dire niente - e quanto si può spendere al giorno da qui
  alla fine. Gli **obiettivi di risparmio** seguono un conto vero o tutta la
  liquidità, mai un contatore a parte: un salvadanaio da aggiornare a mano dopo
  tre mesi dice una cifra diversa da quella del conto. Un obiettivo centrato
  resta centrato anche se poi quei soldi si spendono, che è il motivo per cui
  li si metteva da parte. **Un budget non blocca niente**: un'app che rifiutasse
  un inserimento sarebbe un'app in cui, il mese in cui si sfora, si smette di
  segnare - e da quel momento il registro mente proprio nel mese in cui
  servirebbe. Undicesimo avviso, "Budget in esaurimento", con la soglia
  regolabile: parla del budget messo peggio e dice se è vicino, finito o
  sforato. Budget e obiettivi viaggiano nella sincronizzazione come tutto il
  resto, con gli adattatori aggiunti al generatore invece che scritti a mano.
- **Estratti conto su misura** (28 agosto) — l'estratto conto non è più di un
  conto solo su un periodo scelto fra sei scorciatoie: sono gli stessi otto
  periodi di calendario della home, con le frecce per arrivare a marzo 2024, più
  l'intervallo fra due date; e i conti si prendono tutti, per tipologia, o
  spuntandoli uno per uno. Con più conti compare la colonna del conto e in fondo
  come si divide il saldo; con uno solo no, perché una colonna che ripete
  duecento volte la stessa parola è spazio tolto alla descrizione. I giroconti
  interni ci sono da tutte e due i lati e si annullano da soli, che è quello che
  è successo davvero. **La valuta**: conti che la condividono usano la loro,
  esatta; mescolandole si tiene quella base e gli altri si nominano nel
  documento invece di sparire, perché un estratto che escludesse in silenzio il
  conto in dollari mostrerebbe un saldo finale che non corrisponde a niente.
- **Estratto per debitore** (28 agosto) — in PDF e in Excel, per qualunque
  periodo. Quello che hai anticipato per una persona e quello che è rientrato,
  in fila, con quanto ti deve dopo ogni riga. **Ci sono anche le spese già
  rimborsate**, ed è la ragione per cui il documento esiste: un elenco dei soli
  crediti aperti risponde a "quanto mi deve adesso", che è un numero già scritto
  nella schermata Crediti; qui la domanda è l'altra - "cosa è successo fra me e
  lui questo mese" - e lì un rimborso arrivato conta quanto uno che manca. In
  cima quanto doveva già prima del periodo, senza il quale un estratto di aprile
  farebbe sembrare saldato tutto quello che era rimasto aperto a marzo; in fondo
  cosa resta aperto. Una pagina per persona, perché è un documento che si manda.
  L'Excel tiene tutti i debitori in un foglio solo, con il riepilogo e gli
  aperti a parte: in Excel la divisione si fa con un filtro, e venti fogli sono
  venti posti in cui guardare per fare una somma. Il totale che ne esce è lo
  stesso della schermata Crediti, ricavato per un'altra strada, e c'è una prova
  che confronta le due.
- **Svuotare il registro e ripartire** (28 agosto) — dalle impostazioni, sotto
  "I tuoi dati" e accanto all'export, che è l'ordine giusto: prima la copia, poi
  la cancellazione. Cancella tutto e riscrive i valori di fabbrica - valute,
  tipi di conto, albero delle categorie, tag - in una transazione sola, perché
  uno svuotamento interrotto a metà lascerebbe un archivio senza conti ma con i
  movimenti. Le venticinque `DELETE` **si generano dallo schema** come le query
  della sincronizzazione, e il generatore si ferma se una tabella non è
  nell'ordine di cancellazione: una tabella dimenticata non farebbe fallire
  niente, resterebbe lì con dentro dei dati veri dopo un "cancella tutto". Il
  registro tiene il suo identificatore, e non è un dettaglio: le categorie
  predefinite hanno identificatori costruiti su di lui, e con un registro nuovo
  quelle che tornano dal server arriverebbero *accanto* alle nuove invece di
  sovrascriverle. Riparte da zero anche il segnalibro della sincronizzazione,
  ed è la cosa che si sarebbe rotta in silenzio: con il segnalibro fermo a ieri
  il motore chiederebbe "cosa è cambiato dopo ieri", si sentirebbe rispondere
  "niente", e il telefono resterebbe vuoto per sempre dopo lo svuotamento fatto
  apposta per riempirlo. **Cancella questo dispositivo, non il server**: la
  schermata lo dice, e dice anche come ricominciare davvero - si spegne prima la
  sincronizzazione. Dietro c'è una spunta "ho già esportato una copia" che non
  raccoglie una promessa: costringe a fermarsi un secondo su un pulsante che non
  si disfa.
- **Il segnalibro diventa una posizione** (28 agosto) — la correzione del
  difetto raccontato in 3.1, con le quattro prove che lo tengono fermo. In
  spedizione il segnalibro è la coppia `(updated_at, id)`: a parità di
  millisecondo decide l'identificatore, e l'import dello storico - che scrive
  duemilaquattrocento righe con lo stesso istante - arriva tutto invece che a
  un lotto. In lettura è l'istante che mette il **server**, scritto con
  `setToServerValue: REQUEST_TIME` e letto con `orderBy server_at, __name__` più
  un cursore: è l'unico orologio su cui due dispositivi concordano senza doversi
  parlare, e con lui uno che va indietro di tre minuti non fa più sparire
  niente. `updated_at` resta dov'era e continua a fare il suo mestiere, che è un
  altro: decidere chi vince un conflitto. Due domande diverse, due campi.
  Migrazione `3.sqm`, e la scrittura passa da `PATCH` a `:commit` perché le
  trasformazioni del server esistono solo lì.
- **L'eco non c'è più** (28 agosto) — era il prezzo dichiarato del "prima si
  ascolta, poi si parla": una riga ricevuta veniva riscritta in locale, quindi
  risultava cambiata, e ripartiva identica verso il server. Adesso c'è una
  tabella di ricevute, `sync_ack`, tre colonne per riga: la versione che il
  server ha già. Quello che arriva non riparte. Sono duemilaquattrocento
  scritture risparmiate sul primo travaso, ma soprattutto è la cura di un
  difetto peggiore del risparmio: ripartendo, l'eco portava il segnalibro delle
  spedizioni sull'orologio dell'**altro** dispositivo, e da quel momento quello
  con l'ora indietro smetteva di spedire in silenzio.
- **Uscire dall'account svuota il telefono** (28 agosto) — i dati restano sul
  server e il registro torna di nessuno, com'era al primo avvio: rientrando si
  riscarica tutto, e rientrando con un altro account l'adozione del registro
  trovato sul server passa liscia invece di sbattere contro un archivio che non
  è suo. La conferma guarda la coda: quello che non è ancora partito muore lì,
  ed è l'unica cosa che si perde davvero, quindi si dice quanto è e si propone
  di sincronizzare prima. Uscendo si spegne anche il lavoro periodico, che senza
  account si sveglierebbe ogni ora per non andare da nessuna parte.
- **Svuotare dappertutto** (28 agosto) — nel dialogo dello svuotamento si sceglie
  dove: solo questo dispositivo, o ovunque. **Ovunque costa una scrittura sola**:
  un `wiped_at` sul documento del registro, e ogni dispositivo che lo trova più
  avanti del proprio si svuota da solo al primo giro, prima di leggere e prima
  di spedire. L'alternativa - cancellare i documenti uno per uno - erano
  duemilaseicento richieste e per giunta non avrebbe funzionato: un documento
  che sparisce non si propaga, perché l'altro dispositivo ha ancora le sue righe
  e non vede cambiare niente. I documenti vecchi restano sul server e diventano
  invisibili, perché tutti ripartono da quell'istante. L'ordine è prima il
  server e poi il telefono: al contrario, una rete che cade in mezzo lascerebbe
  questo vuoto e gli altri pieni, e al primo giro si riempirebbe di nuovo da
  loro. Chi era spento perde quello che non aveva ancora sincronizzato, ed è
  nella natura della cosa: sta scritto nella conferma.
- **Il saldo sbagliato quando si paga in un'altra valuta** (29 agosto) — se si
  sceglieva a mano una valuta diversa da quella del conto - uno scontrino
  pagato in dollari con una carta in euro - l'importo finiva a database così
  com'era digitato, nella valuta scelta per il movimento, e il saldo somma gli
  importi delle righe senza guardare la loro moneta: pagare 10 $ scalava
  10 € invece di 8,59 €, e lo stesso capitava al credito eventualmente legato
  a quella riga. Da qui in avanti `amount`/`currency` di una riga sono sempre
  nella valuta del **conto** scelto, convertiti al momento del salvataggio;
  l'importo digitato, quando differisce, si tiene da parte solo per mostrarlo
  (`entered_amount`/`entered_currency`, migrazione `5.sqm`) - mai per farci la
  somma. Vale per spese, entrate, giroconti e split, su Android e su Windows
  (editor e griglia). Non tocca i dati già scritti: chi ha di questi errori
  nello storico se li corregge a mano, per scelta.
- **Sincronizzazione dopo ogni operazione** (29 agosto) — un giro parte da
  solo qualche secondo dopo un salvataggio, e non a ogni singola scrittura:
  otto spese segnate una via l'altra - come si fa la sera recuperando la
  giornata - restano un giro di rete solo, quello dopo l'ultima, con lo stesso
  ritardo (debounce) che già scartava l'idea a suo tempo su Android. Su
  Windows la chiusura della finestra adesso sincronizza anche lei, prima non
  lo faceva.
- **Le righe bloccate in coda, finalmente visibili** (29 agosto) — un
  documento che il server rifiuta in modo definitivo restava in coda per
  sempre, e il numero mostrato non scendeva mai nonostante ogni giro dicesse
  "riuscito" - il "111 che non scende mai" segnalato da chi usa l'app.
  `selectStuck` esisteva già a database ma nessuna schermata la usava. Ora
  Android e Windows mostrano quali righe sono ferme, con l'ultimo errore e un
  bottone per scartarle: scartare non tocca il dato locale, smette solo di
  tentare di mandarlo.
- **Il risolutore di conflitti** (29 agosto) — le versioni scartate,
  conservate in `sync_conflict` fin dalle fondamenta della sincronizzazione,
  finalmente si vedono: su Android e su Windows un avviso apre l'elenco, e
  aprendone uno si legge la versione vincente accanto a quella persa, con un
  bottone "Segna vista".
- **Il selettore di valuta riusato nella gestione conti** (29 agosto) — prima
  c'era solo nell'editor dei movimenti; i conti mostravano le valute come
  pastiglie in scorrimento orizzontale, senza ricerca, e con venti conti in
  valute diverse era già un nastro scomodo. Stesso componente cercabile
  dell'editor, non una copia: due schermate che cercano la stessa cosa nello
  stesso elenco.
- **"Cancella tutto ovunque" non arrivava agli altri dispositivi** (29 agosto)
  — un difetto vero, distinto da quello raccontato sopra in 3.1, e più serio:
  `preparaRegistro` - la funzione che ad ogni avvio dell'app dice al server chi
  possiede il registro - mandava un `PATCH` **senza la maschera dei campi**.
  Su Firestore un `PATCH` senza `updateMask` non aggiorna, **sostituisce**
  l'intero documento con solo i campi mandati: ogni volta che un dispositivo
  qualsiasi si riavviava - anche quello che aveva appena svuotato - il campo
  `wiped_at` scritto un minuto prima da `segnaSvuotato` spariva dal documento.
  Da quel momento ogni altro dispositivo, sincronizzando, non trovava più
  niente da onorare e continuava a ripescare e mostrare i vecchi dati.
  `segnaSvuotato` la maschera ce l'aveva già; `preparaRegistro` e
  `registraIlRegistro` no, e adesso sì, con delle prove che verificano che
  ogni `PATCH` parziale la porti - così se sparisce di nuovo un test se ne
  accorge subito, invece di scoprirlo mesi dopo su un dato vero. In più, il
  motore adesso ignora esplicitamente qualunque documento arrivato con una
  data precedente all'ultimo svuotamento onorato: prima, un dispositivo che
  si risincronizzava da zero dopo essersi svuotato si ritrovava a riprendersi
  da solo i vecchi documenti dal server, scambiandoli per arrivati ora.
- **"Revoca l'accesso" non cancella più l'account** (29 agosto) — vedi la nota
  nella voce "Revoca dell'accesso" qui sopra: cancellava l'account dal
  progetto Firebase, un tocco per sbaglio ha bloccato un dispositivo fuori dal
  proprio registro per sempre, e la sicurezza per cui esisteva non era
  comunque ottenibile senza un server proprio. Ora è un logout che dimentica
  anche l'account scelto dal selettore di sistema: si rientra sempre con lo
  stesso account.
- **Tentato e abbandonato: la UI Windows in WinUI3/C# nativo** (29 agosto) —
  Matteo aveva chiesto componenti nativi Win32 veri al posto di Compose
  Desktop, per aspetto, accessibilità e integrazione col sistema. Si era
  arrivati a una prima fetta funzionante per davvero: `core` compilato per un
  terzo bersaglio (`mingwX64`) come libreria condivisa, un confine in stile C
  esportato con `@CName`, un'app WinUI3 in C# con due schermate (Conti,
  Movimenti) che leggeva e scriveva il database reale. Abbandonato lo stesso
  giorno: il risultato non convinceva e il doppio linguaggio - due
  manutenzioni per ogni schermata da qui in avanti - non valeva il guadagno.
  Tolto tutto: `windowsApp/`, `core/src/mingwX64Main`, la libreria sqlite3 per
  MinGW, il bersaglio `mingwX64` dal build di `core`. **Non riproporlo senza
  che sia Matteo a richiederlo di nuovo.**
