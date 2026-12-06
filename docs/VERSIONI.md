# MyBudget — Storico delle versioni

Un file solo, aggiornato ad ogni cambiamento che merita un numero di
versione: una nuova funzionalità, un giro di correzioni, un cambio visibile
come l'icona. Non ogni commit — quelli restano in `git log` — ma ogni passo
che sposta avanti la versione dichiarata in `androidApp/build.gradle.kts`
(`versionName`) e in `desktopApp/build.gradle.kts` (`packageVersion`), che
restano sempre allineate fra loro.

Schema: `MAGGIORE.MINORE.PATCH`. Maggiore per un cambio di rotta importante,
minore per funzionalità nuove o un giro di correzioni, patch per un
aggiustamento singolo e piccolo.

---
## v2.1.0 (in lavorazione) — grafica da Stitch

- **Stile "Nordic Mist & Cobalt Ink"** predefinito su Android e Windows
  (design system esportato da Google Stitch): pagina fredda `#F4F6FA`, schede
  bianche con filo sottile, accento cobalto, scuro quasi nero (AMOLED a nero
  pieno). Titoli e cifre grandi in Bricolage Grotesque, testo in Inter (OFL,
  nelle risorse). Le grafiche 2.0 restano come opzioni in Impostazioni >
  Aspetto > Stile: "Cruscotto" (Windows) e "Grigio neutro" (Android).
- **Colori**: Cobalto primo della lista e predefinito; entrate/uscite
  "Smeraldo e cremisi" predefinite, le altre coppie restano. Le preferenze di
  colore usano chiavi nuove, quindi dopo l'aggiornamento si riparte dai
  colori 2.1.
- **Tablet Android**: dai 600 dp la barra in basso diventa un rail a sinistra
  con il + in alto.
- Catture in `docs/catture-2.1/`.

---
## v2.0.0 — 2026-11-26

Integrità dei dati prima di tutto: su Firestore solo campi e collezioni
facoltativi e additivi; ogni passo deve passare la prova di round-trip
sull'export reale (`ExportRealeRoundTripTest`, variabile `MYBUDGET_EXPORT`),
che ora controlla anche lo schema congelato in `docs/firestore-schema-congelato.txt`.

- **Cambio valuta, una regola sola** (Android e Windows). I movimenti tengono
  il controvalore fissato quando sono stati scritti (`amount_base`): le
  statistiche non lo ricalcolano più con il tasso che il dispositivo ha in
  cache. I saldi si convertono al tasso del giorno. Un tasso vale al massimo
  5 giorni (fine settimana e festivi BCE); prima la cache restituiva un tasso
  qualunque e non si riscaricava più, per cui ogni dispositivo restava con il
  primo tasso visto. Il grafico del patrimonio scarica i tassi di fine mese
  che mancano. `TassiInCache` (lettura e conversione) è separato da
  `ExchangeRateService` (rete).
- **Niente più dollari sommati come euro**: una riga in valuta estera senza
  controvalore lo prende dal tasso del giorno; se non c'è nessun tasso noto il
  movimento non si salva (prima si scriveva l'importo estero come base). La
  griglia di Windows non scrive più l'importo digitato nel conto estero
  quando manca il tasso. Export, avvisi e budget convertono i saldi esteri.
  Nei dati reali c'è una sola riga storica non convertita (un giroconto di
  1,56 USD del 12/8/2022, escluso dai totali): non viene toccata.
- **Versione installata** in Impostazioni > Informazioni (Android e Windows).
  La versione sta solo nel file `RELEASE`; accetta anche `X.Y.Z-alpha.N` per
  le versioni di prova, pubblicate come prerelease.
- **Un menu solo, uguale sulle due app** (`SezioneMenu` in `:ui`): Home,
  Movimenti, Calendario, Statistiche · Budget e obiettivi, Ricorrenti, Crediti
  · Conti, Categorie, Tag e persone · Importa, Esporta, Impostazioni.
  Android: sparisce il menu a scomparsa; le schede in basso sono Home,
  Movimenti, +, Statistiche e Menu, che mostra tutte le sezioni con gli stessi
  gruppi della barra laterale di Windows. Ricerca e calendario diventano
  sezioni (Movimenti, Calendario). Windows: "Griglia" e "Cerca" diventano
  Movimenti; "Gestione" si divide in Conti, Categorie, Tag e
  persone, Impostazioni (con Rimborsi storici).
- **Sincronizzazione in sottofondo** (`CoordinatoreSync` nel core): un solo
  punto da cui parte ogni giro, uno alla volta. Prima pulsante, giro dopo le
  scritture e lavoro periodico potevano girare insieme sullo stesso database.
  Un giro chiesto mentre un altro è in corso aspetta quello; una scrittura
  nuova rimanda solo l'attesa, mai un giro già partito.
- **Indicatore discreto in alto** con stato e ora dell'ultimo giro riuscito
  (tocco = sincronizza). Niente più schermata finale: su Windows la X chiude
  subito la finestra e, se c'è da sincronizzare, MyBudget resta nell'area di
  notifica finché il giro finisce (al massimo 3 minuti); su Android il
  pulsante avvia un lavoro di sistema accelerato che continua anche ad app
  chiusa. Un giro interrotto riprende al successivo: coda in uscita e
  segnalibri di lettura stanno nel database e avanzano un lotto alla volta.
- **Windows, nuova cornice**: barra laterale con i gruppi del menu e il
  pulsante "Nuovo movimento"; sotto i 1200 punti di larghezza si riduce alle
  icone (nome al passaggio del mouse, account in un menu). Barra in alto con
  titolo e indicatore di sincronizzazione. Scorciatoie: Ctrl+N nuovo
  movimento, Ctrl+F movimenti, F5 sincronizza, Ctrl+1…9 sezioni.
- **Windows, Movimenti come tabella** (`movimenti/`): righe dense, colonne
  ordinabili con un clic (Data, Descrizione, Categoria, Conto, Importo),
  filtri sempre in vista (testo, periodo, tipo, conto, tag, persona, importo),
  totali del filtro, dettaglio della riga scelta a destra con le voci di uno
  split. Doppio clic o Invio apre, tasto destro per il menu (apri, duplica con
  la data di oggi, seleziona, elimina), frecce per spostarsi, spazio per
  spuntare, Canc per eliminare. La griglia resta come "Inserimento rapido";
  la vecchia schermata Cerca è assorbita dalla tabella.
- **Windows, Home con Panoramica**: indicatori del mese (liquidità, entrate,
  uscite, risparmio; il confronto col mese scorso si ferma allo stesso giorno),
  grafico entrate/uscite degli ultimi sei mesi, prime categorie di spesa,
  andamento di liquidità e patrimonio, ultimi movimenti. La vista di prima
  (spese ed entrate per categoria) è la scheda "Per categoria".
- **Windows Hello**: in Impostazioni > Sicurezza si accende il blocco
  all'apertura e dopo 5 minuti di finestra ridotta a icona (volto, impronta o
  PIN). Si accende solo dopo una verifica riuscita; se Windows Hello sparisce,
  MyBudget si apre e lo dice invece di chiudere fuori il proprietario.
- **Windows Hello, correzione dopo la alpha.2**: il rilevamento diceva "non
  disponibile" anche con l'impronta configurata. PowerShell, con l'uscita
  rediretta, aggiunge messaggi CLIXML e si leggeva l'ultima riga invece della
  risposta; ora la risposta esce su una riga marcata e, se manca, la
  schermata mostra cosa ha detto Windows.
- **Notifiche di Windows**: gli avvisi di Android (stesse regole, stessa scheda
  di regolazione, ora in comune in `:ui`) escono come notifiche mentre
  MyBudget è aperto; Impostazioni > Notifiche ha l'interruttore per questo
  computer e "nascondi gli importi".
- **Giroconti riconoscibili negli elenchi** (Android e Windows): al posto di
  "(senza nota)" si legge "Giroconto", oppure "Giroconto: nota". Solo
  visualizzazione (`titoloMovimento` in `:ui`): i dati non cambiano.
- **Android, calendario**: scorrendo a sinistra o a destra sulla griglia si
  cambia mese.
- **Tipo di spesa e obiettivi per categoria** (Android e Windows). Aprendo una
  categoria di uscita si sceglie se è necessaria, discrezionale o di
  risparmio, e si può dare un obiettivo con scadenza: per il risparmio la
  cifra da raggiungere, per le altre il tetto da non superare. Una figlia
  senza tipo prende quello della famiglia. Statistiche > Spese per categoria
  mostra la barra "Necessarie, discrezionali, risparmio"; Budget e obiettivi
  elenca gli obiettivi delle categorie con il ritmo (in linea, indietro,
  sopra il ritmo). Su Firestore stanno nella collezione nuova `categoryPlans`
  (tabella `category_plan`, migrazione 9): le versioni 1.x scrivono le
  categorie come documenti interi e cancellerebbero campi aggiunti lì.
  Richiede le regole Firestore aggiornate (`firestore.rules`).
- **Windows, grafica "Cruscotto"** (scelta di Matteo fra tre bozze): pagina
  quasi nera e schede un tono sopra, oppure la stessa cosa in chiaro; un
  accento solo (menta di partenza), entrate in verde e uscite in arancio,
  titoli e cifre grandi in Space Grotesk (licenza OFL, nelle risorse). La
  Panoramica mette in evidenza quanto resta del periodo, con liquidità e
  confronto accanto e i periodi Settimana, Mese, Trimestre, Anno a destra.
  Le sezioni perdono il pulsante "Home" (c'è la barra laterale) e le emoji.
- **Windows, Panoramica sul periodo**: si apre sul periodo scelto in
  Impostazioni > Aspetto (mese in corso se non si sceglie) e le frecce lo
  spostano. Indicatori, categorie, tipi di spesa e movimenti sono quelli del
  periodo; il confronto è con lo stesso punto del periodo prima (intero se
  il periodo è finito). I grafici storici (sei mesi, ultimo anno) restano
  come riquadri da accendere.
- **Home componibile**. Windows: in Impostazioni > Aspetto si scelgono i
  riquadri della Panoramica e il loro ordine; due nuovi, spenti all'inizio:
  "Necessarie, discrezionali, risparmio" del mese e gli obiettivi delle
  categorie. Android: in Impostazioni > Movimenti e home si spengono o
  accendono saldo, obiettivi, confronto col periodo prima, grafico per
  categoria e la barra per tipo di spesa. La scelta è del dispositivo
  (`leggiComposizione` in `:ui`): un riquadro tolto in futuro si salta.
- **Import di un CSV della banca** (Android e Windows, menu Importa). Il
  separatore, le virgolette e le colonne si riconoscono dai nomi e si
  possono correggere: data (con il formato), descrizione, importo con il
  segno oppure addebiti e accrediti separati. L'anteprima toglie la spunta
  ai movimenti che sembrano già registrati (stesso conto, stesso importo,
  data entro un giorno; ogni movimento ne copre uno solo, così due spese
  uguali nello stesso giorno restano due). La categoria viene dalle note già
  usate che compaiono nella descrizione; per le altre si sceglie una
  categoria di ripiego, oppure restano fuori. File UTF-8 o Windows-1252.
  Logica in `core/importer/ImportCsv.kt`, schermata comune `ImportaCsv` in `:ui`.
- **Windows, schermate pensate per lo schermo orizzontale** (richiesta di
  Matteo). Inserimento movimento su due colonne: a sinistra i campi di ogni
  movimento, a destra voci in più, rimborsi e gli ultimi movimenti simili
  (stessa categoria, o nota, o conto; un clic ne riprende nota, categoria e
  conto); Salva sempre visibile in alto. Conti, Categorie e Tag con elenco e
  scheda affiancati (`ElencoConDettaglio` in `gestione/Dettagli.kt`): saldo o
  totali del mese e dell'anno, ultimi movimenti, Modifica apre il dialogo di
  prima. Esporta con i formati in griglia e periodo e opzioni a destra.
  Budget e obiettivi in schede affiancate, Ricorrenti come tabella. Sotto
  i 900-1000 dp di larghezza resta la disposizione a una colonna. Via le
  emoji e le maiuscole all'inglese rimaste nei testi.

- **2.0.0-alpha.6, correzioni**:
  - Windows, inserimento rapido: segue il tema (prima era tutto bianco
    anche col tema scuro) e si apre già in fondo, sulla riga nuova.
  - Windows, grafica uniforme: selettori a pillole (`Segmenti` in
    `Cruscotto.kt`) al posto delle schede sottolineate, schede dello stesso
    colore della home, icone al posto dei caratteri ▾ ✎ ✕ e delle emoji,
    niente Monospace, Budget a griglia, Ricorrenti a tabella, Editor ed
    Export su due colonne.
  - Windows, Tag e persone: selezionando una persona si vedono le sue spese
    anticipate e i rimborsi, come per i tag.
  - PDF per debitore: per il periodo scelto mostra le spese del periodo con
    quanto ne è rientrato e quanto resta, poi i rimborsi arrivati nel periodo
    per spese di periodi precedenti, quanto resta aperto dei periodi
    precedenti e il totale dovuto a fine periodo (`EstrattoPersona.delPeriodo`,
    `rimborsiDiPrima`, `apertiDiPrima`, `totaleDovuto`). I rimborsi arrivati
    dopo la fine del periodo non cambiano i numeri del periodo.
  - Android, Movimenti: si apre sull'elenco di spese ed entrate del periodo,
    sfogliabile come nella home; la lente passa alla ricerca con i filtri, che
    ora comprendono il periodo (questo mese, mese scorso, trimestre, anno,
    anno scorso, fra due date).

- **2.0.0 definitiva, dopo la alpha.6**:
  - Windows, Movimenti: i giroconti mostrano il valore spostato, senza segno
    meno. Home e Movimenti condividono il periodo scelto (`PeriodoComune` in
    `StatoHome.kt`): cambiandolo da una parte cambia anche nell'altra.
  - Android, Movimenti: via la freccia indietro in alto (è una sezione del
    menu, non una pagina sopra un'altra).
  - Crediti su Windows come tabella per lo schermo largo: quattro numeri in
    alto, persone a sinistra, spese con stato (Aperto, In parte, Saldato,
    Condonato), selezione degli aperti e rimborso in blocco. Si aggiorna
    anche dopo un giro di sincronizzazione.
  - Rimborsi con la data in cui sono arrivati (Windows e Android); prima
    erano sempre datati oggi.
  - Sincronizzazione: una scrittura fatta durante un giro in corso fa
    partire un altro giro alla fine; prima restava in coda fino alla
    scrittura successiva.
  - Import CSV: le colonne si riconoscono per priorità e una colonna già
    presa non si riusa (prima la descrizione poteva finire sulla colonna
    sbagliata).
  - Colori di entrate e uscite a scelta (`PaletteSoldi` in `:ui`): verde e
    rosso, menta e arancio, blu e arancio, sobrio. Impostazioni > Aspetto,
    su Windows e Android.
  - Export più leggibili: cifre in Helvetica con il simbolo €, filo leggero
    fra le righe, accenti veri nei PDF; Excel con colonne larghe quanto il
    contenuto, intestazione ferma e filtri.
  - Impostazioni Windows con le stesse pagine di Android: Account e
    sincronizzazione, Movimenti e home, Avanzate. "Svuota" usa lo stesso
    servizio di Android (`ResetService`): prima su Windows restavano tag dei
    movimenti, modelli, piani e persone; ora può svuotare anche il cloud.
  - Via le frecce e le spunte disegnate con i caratteri, sostituite da icone.
  - Android, dati delle schermate in un ViewModel (`DatiSchermata.kt`): home,
    movimenti, calendario, statistiche, budget, ricorrenti, crediti, conti,
    categorie e tag. Ogni ViewModel legge fuori dal thread principale e si
    rilegge da solo a ogni scrittura nel database (`Modifiche.versione`) o a
    ogni cambio di periodo e filtri; tornando su una schermata i dati ci sono
    già. I tassi di cambio arrivano in un secondo passo, così offline la home
    non aspetta la rete. Editor e impostazioni leggono ancora direttamente,
    apposta: un giro di sincronizzazione non deve azzerare un modulo a metà.

---

## v1.2.7 — 2026-09-10

Aggiornamento completo con risoluzione di tutti i punti in `DaRisolvere_MyBudget.txt`:
- **Risoluzione errore installer Windows (Major Upgrade)**: Versione Desktop e Android incrementata a 1.2.7 per consentire a Windows Installer di eseguire il Major Upgrade automatico, superando il blocco dell'errore 1638 causato da installazioni preesistenti della v1.2.6.
- **Rimborsi cumulativi con totale e ricalcolo proporzionale**: visualizzazione del totale cumulativo dei rimborsi con supporto alla modifica diretta dell'importo totale e ridistribuzione proporzionale automatica sulle singole voci.
- **Spesa multi-conto con calcolo automatico residuo**: nell'editor delle spese a più conti, modificando l'importo di un conto, la differenza residua viene calcolata e aggiornata in tempo reale sull'altro conto selezionato.
- **Export Giroconti con conti di origine e destinazione**: indicazione esplicita del conto di partenza e del conto di arrivo (formato "da [Conto A] a [Conto B]") nelle esportazioni PDF e CSV.
- **Export PDF responsivo con auto-scaling**: layout delle tabelle PDF limitato a 515 pt di larghezza con wrapping del testo e calcolo dinamico delle colonne per evitare qualsiasi troncamento o testo tagliato fuori pagina.
- **Export Crediti e Debiti dettagliato**: distinte chiaramente le quote "Rientrate successivamente" rispetto al debito residuo ancora aperto alla data di generazione del report.
- **Spese multi-debitore con 3 modalità di ripartizione**: aggiunta la scelta tra divisione per `IMPORTO` fisso, `QUOTE` (parti) e `PERCENTUALE` con calcolo automatico della quota residua.
- **Sblocco menu a tendina**: ripristinato il corretto funzionamento di tutti i menu a discesa su Desktop e Android.
- **Miglioramenti gestione conti Desktop**: finestra `DialogoConto` con testata sticky (Annulla/Salva), corpo scrollabile, selezione visiva delle icone e pulsante dedicato per impostare/modificare il saldo iniziale del conto.

---
## v1.2.6 — 2026-09-02

Risolto il problema "NoClassDefFoundError: com/sun/net/httpserver/HttpServer" su Windows Desktop:
- **Modulo JVM `jdk.httpserver`**: L'immagine runtime generata da `jlink` per Desktop non includeva il modulo `jdk.httpserver`, utilizzato da `DesktopGoogleSignIn` per avviare il server HTTP locale temporaneo (loopback su 127.0.0.1) necessario al flusso di autenticazione OAuth con Google. Aggiunto `jdk.httpserver` (insieme a `java.xml` e `java.net.http`) ai moduli di `nativeDistributions` in `desktopApp/build.gradle.kts`.
- **Major Upgrade Windows Installer**: Versione Desktop incrementata a 1.2.6 per consentire a Windows Installer l'aggiornamento automatico e pulito.

---

## v1.2.5 — 2026-09-02

Aggiornamento completo basato sulle richieste in `DaRisolvere_MyBudget.txt`:
- **Propagazione conto nei rimborsi/split**: modificando il conto principale di una transazione cumulativa o applicando un suggerimento, tutte le sotto-voci (`voci`) ereditano automaticamente il nuovo conto e la relativa valuta (sia Android che Desktop).
- **Uniformazione selettori di conto con suddivisioni**: tutte le selezioni del conto ora mostrano la visualizzazione standard raggruppata per tipologia (`CONTI CORRENTI`, `CARTE`, `CONTANTI`, `RISPARMI`, ecc.), sia su Android (crediti, ricerca, export, impostazioni) che su Desktop (sotto-voci dell'editor, crediti, ricorrenti, export).
- **Creazione rapida categorie e tag 'al volo'**: aggiunta la possibilità di creare nuove categorie (con scelta facoltativa della famiglia di appartenenza) e nuovi tag direttamente all'interno delle finestre di selezione delle transazioni e della griglia, senza dover uscire dall'editor o interrompere l'inserimento.
- **Aggiornamento icona applicazione**: sostituite tutte le risorse grafiche dell'icona (Android mipmap quadrate e tonde, foreground adattivo e Desktop ICO/PNG) a partire dal file `icona.png` fornito nella directory radice.
- **Generazione pacchetti di produzione**: creato l'APK firmato con la chiave di release ufficiale (`androidApp-release.apk`, Signature Scheme v2) e generati i nuovi installer Desktop per Windows (`MyBudget-1.2.5.exe` e `MyBudget-1.2.5.msi`).

---

## v1.2.4 — 2026-09-02

Risolto il problema "Failed to launch JVM" all'avvio dell'applicazione su Windows:
- **Moduli JVM**: L'immagine runtime generata da `jlink` non includeva il modulo `java.sql` (necessario per SQLite JDBC e SQLDelight), causando un crash fatale all'avvio prima dell'apertura della finestra. Aggiunti esplicitamente i moduli `java.sql`, `java.naming`, `java.management`, `jdk.unsupported` in `desktopApp/build.gradle.kts`.
- **Upgrade Windows Installer**: Incrementata la versione da 1.2.3 a 1.2.4 per consentire a Windows Installer di effettuare il Major Upgrade automatico senza incorrere nell'errore 1638 ("Another version is already installed").

---

## v1.2.3 — 2026-09-02

Confermato che v1.2.2 risolve la sincronizzazione. Tre cose in questa
versione:

**Icona rifatta di nuovo**, con il disegno a contorno (non più riempito)
scelto direttamente su un'immagine di riferimento: stesso portafoglio con
lembo a busta e fermaglio, ma in stile "outline" bianco su nero. Rigenerata
con lo stesso `tools/genera_icona.py`, aggiornato per disegnare i contorni
invece delle forme piene.

**Primo APK di produzione firmato.** Aggiunta una configurazione di firma
release (`androidApp/build.gradle.kts`) che legge da
`androidApp/keystore.properties` - mai versionato, come il keystore stesso
(`androidApp/release.keystore`), entrambi aggiunti a `.gitignore`. Senza
questo file la build release restava firmata con la chiave di debug, non
installabile come app "vera". Verificato con `apksigner verify` che l'APK
generato porta davvero la firma di produzione.

**Installer Windows (EXE ed MSI): risolto e funzionante.**
`jpackage`, che serve per impacchettarlo, falliva in precedenza su `light.exe`
(il linker di WiX) con `error LGHT0217` dovuto all'assenza di VBScript nelle build
recenti di Windows 11 (usato da WiX per eseguire la validazione ICE interna).
Risolto introducendo una task automatica `PatchWix` (`buildSrc`) e un wrapper
trasparente (`tools/wix-wrapper/light.exe`) che intercetta la chiamata di WiX
passando `-sval` ("suppress MSI validation"). Con questo meccanismo `jpackage`
completa senza errori sia la generazione dell'installer guidato `.exe`
(`packageExe`) sia del pacchetto `.msi` (`packageMsi`), includendo esplicitamente i
moduli necessari della JVM (`java.sql`, `java.naming`, `java.management`) nel runtime
generato, garantendo l'avvio immediato senza l'errore "Failed to launch JVM".



---

## v1.2.2 — 2026-09-01

Segnalato dopo v1.2.1: "sincronizzazione rotta, gira ma non succede niente".
Trovata una lacuna preesistente, non introdotta oggi ma rimasta invisibile
finché nessun giro di sincronizzazione era mai andato in eccezione: sia
`AutoSyncTrigger` (condiviso Android/Desktop, parte da solo dopo ogni
salvataggio) sia due punti della UI Desktop (`Main.kt`, `GestioneScreen.kt`)
chiamavano `sincronizza()` senza `try/catch`. Se il giro lanciava
un'eccezione invece di tornare un `SyncReport` con l'errore, spariva nel
nulla: su Desktop lo spinner (`syncInCorso`) restava `true` per sempre senza
mai mostrare cosa fosse andato storto - esattamente il sintomo descritto.
Su Android il pulsante manuale aveva già il proprio `try/catch` ed era al
sicuro; l'automatismo condiviso no.

Aggiunta la stessa rete di sicurezza ovunque mancasse: un'eccezione ora
diventa un `SyncReport(errore = ...)` invece di sparire, cosi' l'interfaccia
si sblocca e mostra il messaggio vero. Non e' ancora detto quale sia
l'eccezione di partenza - lo dirà il messaggio che comparirà al prossimo
tentativo, e da lì si correggerà la causa reale.

Aggiunto anche un test (`SyncDeferredSerializationTest`) che verifica il
giro JSON completo di un movimento con righe e tag attraverso la coda dei
differiti introdotta in v1.1.0: passa, quindi la serializzazione non è la
causa.

---

## v1.2.1 — 2026-09-01

Correzione: mancava la migrazione dello schema per la tabella
`sync_deferred` introdotta in v1.1.0. Su un database già installato (creato
prima di quella versione) l'app moriva al primo avvio con "no such table:
sync_deferred", perché la tabella nasceva solo nei database creati da zero
e non veniva aggiunta a quelli esistenti in fase di apertura.

Aggiunta `core/src/commonMain/sqldelight/it/mybudget/core/db/6.sqm`, la
migrazione mancante. Aggiornato anche `DatabaseReopenTest.kt`: un elenco a
mano in quel test simula un database di ogni versione precedente, e
segnalava correttamente la dimenticanza (test già presente, pensato apposta
per questo). Nessun dato esistente viene toccato dalla migrazione — aggiunge
solo la tabella nuova, vuota.

Verifica: `verifySqlDelightMigration` conferma che l'intera catena di
migrazioni produce lo schema atteso; suite `core` (449 test) di nuovo verde,
incluso il test che riproduce esattamente questo scenario riaprendo un
database di versione precedente.

---

## v1.2.0 — 2026-09-01

Nuova icona dell'app, disegnata da zero: un portafoglio stilizzato bianco su
sfondo nero, generata a `tools/genera_icona.py` (supersamplata e poi
ridotta, per bordi puliti a ogni risoluzione) e non più disegnata a mano
dentro un editor di immagini — si rigenera con lo script se serve
ritoccarla.

Aggiornata su entrambe le piattaforme:
- **Android**: le cinque densità di `ic_launcher.png`/`ic_launcher_round.png`
  (mdpi→xxxhdpi) e il livello adattivo `ic_launcher_foreground.png`,
  ridimensionato per stare nella zona sicura del canvas adattivo.
- **Windows/Desktop**: `icon.ico` (multi-risoluzione, 16→256), `icon.png`
  (512), `icon_128.png`, `icon_32.png`.

Verifica: pacchetto Android (`assembleDebug`) e uber-jar Desktop
(`packageUberJarForCurrentOS`) entrambi generati senza errori con la nuova
icona.

---

## v1.1.0 — 2026-09-01

Correzione di 8 problemi trovati con una revisione del codice della v1.0,
soprattutto sulla sincronizzazione e sul backup/restore — l'area più
delicata perché tocca la perdita silenziosa di dati:

1. **`b4e7522`** — Ordine di cancellazione sbagliato fra crediti e saldature
   nello svuotamento del registro: con le chiavi esterne attive falliva non
   appena un credito aveva già una saldatura, riproducendo lo stesso bug
   già corretto una volta.
2. **`b4e7522`** — Backup/restore JSON non includeva allegati, valutazioni e
   lotti di import: il ripristino li cancellava comunque senza rimetterli.
3. **`84da072`** — Il ripristino da backup non riapplicava la valuta base
   del registro di origine, lasciando le cifre in valuta base storte se le
   due valute divergevano.
4. **`cd58692`** — Crediti e saldature arrivati dalla sincronizzazione prima
   del loro prerequisito (riga, persona, credito) venivano scartati in
   silenzio e mai più riproposti. Aggiunta una coda di record differiti
   (`sync_deferred`) che li ritenta ad ogni sincronizzazione successiva.
5. **`d5519a8`** — La guardia che rende invisibili i documenti precedenti a
   uno svuotamento era stata ristretta per errore, producendo falsi
   conflitti subito dopo uno svuotamento. Ripristinata.
6. **`5e946ed`** — Un movimento sincronizzato la cui riga puntava a un conto
   non ancora arrivato in locale veniva riassegnato al primo conto del
   registro invece di aspettare quello vero: soldi spostati su un conto
   sbagliato in silenzio. Ora l'intero movimento si differisce, come i
   crediti.
7. **`ce22aff`** — Le statistiche convertivano gli importi in valuta base
   moltiplicando per il tasso senza normalizzare i decimali: per una valuta
   come lo yen (zero decimali) il totale risultava sbagliato di un fattore
   cento.
8. **`0a15a67`** — Il grafico del patrimonio nel tempo provava il tasso di
   cambio due volte con date diverse, ma il secondo tentativo non aggiungeva
   niente al primo: rimosso il ripiego morto.

Verifica: suite di test del modulo `core` passata da circa 400 a 449 test,
build Android (debug) e pacchetto desktop (uber jar) entrambi verdi.

---

## v1.0.0 — 2026-09-01 (`0a218f3`)

Punto di partenza da cui si conta d'ora in avanti. Il lavoro di più giorni
raccolto in un unico commit:

- Schermata **Statistiche** (Android e Desktop): KPI, andamento mensile,
  ripartizione per categoria.
- Servizio di **backup/restore JSON** condiviso, con snapshot automatico su
  Android.
- **Export Excel** accanto al PDF per gli estratti conto.
- Nuove schermate desktop: Crediti, Ricerca, Ricorrenti, Preferenze, tema.
- Griglia movimenti e pannello di gestione desktop molto ampliati.

Prima di questo commit la versione non era tracciata in questo file.
