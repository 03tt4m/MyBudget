# MyBudget

App di gestione delle spese personali per **Android** e **Windows 11**, con
accesso Google, sincronizzazione fra dispositivi e import dello storico da
Excel. Progettata per costare zero in esercizio e per non affidare i propri
dati finanziari a terzi non necessari.

## Documentazione

| Documento | Contenuto |
|---|---|
| [`instructions.md`](instructions.md) | **Cosa resta da fare**, per Android e per Windows |
| [`docs/spec.html`](docs/spec.html) | Specifica funzionale e tecnica completa |
| [`docs/categorie.html`](docs/categorie.html) | Albero definitivo delle categorie, dai dati storici |
| [`docs/firebase.html`](docs/firebase.html) | Procedura di configurazione del progetto Firebase |
| [`firebase/firestore.rules`](firebase/firestore.rules) | Regole di sicurezza: senza codice server, sono l'unica difesa |
| [`docs/schema.sql`](docs/schema.sql) | Schema del database locale, verificato |
| [`docs/regole-categorie.json`](docs/regole-categorie.json) | Regole di categorizzazione, consumate dall'importer |
| [`tools/categorizza_storico.py`](tools/categorizza_storico.py) | Script di analisi che ha prodotto l'albero |

## Stato

**Aggiornamento del 27 ottobre 2026 (versione 1.3.0).** L'app Windows è stata
riprogettata da capo per la velocità: il registro intero sta in memoria e ogni
vista è un calcolo su quella copia, invece di una serie di interrogazioni al
database; le letture e le scritture lunghe girano fuori dal thread
dell'interfaccia. Ha tutte le funzioni di prima e ne guadagna alcune (vedi
`docs/riprogettazione-desktop.md`); la prima versione è archiviata in
`archivio/desktopApp-1.2.8-vecchia.zip`. Su Android, stessa palette senza viola
con sfondo grigio e selezione multipla di crediti e movimenti.

Stato al 29 agosto 2026, prima della riprogettazione. In una riga: **Android è un'app finita che si usa
tutti i giorni, si sincronizza da sola, sa portarsi via i propri dati e sa
tenere dei budget; Windows adesso fa quasi tutto quello che fa Android —
home, editor da tastiera, griglia per l'inserimento veloce, gestione di
conti/categorie/tag/persone, export e budget — oltre a importare e
sincronizzare; restano solo i dettagli desktop più piccoli (Windows Hello,
avvio automatico, trascinamento file) e l'installer MSI, mai provato perché
richiede un JDK completo che questa macchina non ha; e la sincronizzazione,
messa alla prova sul campo per la prima volta il 29 agosto, ha mostrato due
difetti veri — corretti lo stesso giorno, vedi `instructions.md` — e adesso ha
anche un risolutore di conflitti.**

| Modulo | Stato |
|---|---|
| 00 · Fondamenta | **fatto** — accesso Google, blocco con impronta o codice |
| 01 · Import dello storico | **fatto** — motore condiviso, schermata Windows. Si importa solo da Windows, per scelta |
| 02 · Nucleo transazioni | **fatto su Android** — inserimento, modifica, calcolatrice, split, tag |
| 03 · Sincronizzazione | **provata sul campo, due difetti veri corretti il 29/8** — conflitti e righe bloccate visibili, sincronizzazione dopo ogni operazione. Il segnalibro è una posizione, non un istante: vedi `SegnalibroTest` |
| 04 · Consultazione | **fatto su Android** — home, periodi, drill-down, ricerca con filtri, torta, confronto col periodo prima, patrimonio nel tempo |
| 05 · Crediti verso persone | **fatto su Android** — il rimborso è un'entrata vera |
| 06 · Export | **fatto** — Excel compatibile e completo, estratto conto (per periodo, conto, tipologia o conti scelti), report analitico ed estratto per debitore in PDF e Excel, tutto senza librerie esterne. Fatto anche su Windows |
| 07 · Comfort | parziale — notifiche e ricorrenti fatti, widget da fare |
| 08 · Estensioni | **budget e obiettivi fatti su Android**; investimenti e allegati rinviati a una versione dopo |
| 09 · Condivisione | da fare |

**Cosa manca e in che ordine affrontarlo**, per Android e per Windows, sta in
[`instructions.md`](instructions.md), nella sezione *I prossimi passi*.

Il core è coperto da 423 test che girano su JVM. L'app Windows ne ha altri 40
(regole dell'editor e della griglia, scritture di gestione, confronto della
fotografia in memoria con il database, colori, e prove che compongono davvero le
schermate e ci cliccano sopra). L'app Android non ha test automatici, per
scelta: si compila, girano i test del dominio, e l'APK si prova sul telefono.

## Requisiti

- **Android 15** (API 35) o successivo. Il pavimento è alto per scelta: sotto,
  SQLite non conosce `ON CONFLICT DO UPDATE` e la sincronizzazione dovrebbe
  scrivere ogni riga in tre query invece di una. `androidMinSdk` sta in
  `gradle/libs.versions.toml`, ma **non si abbassa da solo**: va abbassato
  insieme al dialetto SQLDelight in `core/build.gradle.kts`, altrimenti
  l'UPSERT esplode a runtime sul telefono vecchio invece che in compilazione.
- **Windows 11**, tramite installer EXE (`gradlew :desktopApp:packageExe`).
- Un progetto **Firebase** configurato secondo [`docs/firebase.html`](docs/firebase.html).
  Senza, l'app funziona lo stesso: i dati restano sul dispositivo e la
  sincronizzazione si spegne.

## Architettura in breve

```
core/          Kotlin Multiplatform — dominio, database, sync, import, export
androidApp/    Jetpack Compose
desktopApp/    Compose Desktop (Windows)
docs/          Specifica, schema e albero delle categorie
tools/         Script di generazione e analisi dello storico
```

Versioni: Kotlin 2.4.10, AGP 9.3.2, Compose Multiplatform 1.12.0,
SQLDelight 2.3.2, Gradle 9.7.1. Si compila con il JDK di Android Studio.

## Come si costruisce

```
gradlew :core:jvmTest                  # i test del dominio
gradlew :androidApp:assembleRelease    # APK di produzione (firmato con release.keystore)
gradlew :androidApp:assembleDebug      # APK di debug
gradlew :desktopApp:run                # app Windows (sviluppo)
gradlew :desktopApp:packageExe         # installer Windows (.exe con procedura guidata)
```

Prima serve `local.properties` con `sdk.dir` che punta all'SDK Android;
non e' versionato perche' dipende dalla macchina.

Le interfacce non hanno test automatici e non si provano sull'emulatore: si
compila, girano i test del dominio, e l'APK di debug si installa sul telefono
per la prova vera.

Non serve impostare `JAVA_HOME`: `gradle/gradle-daemon-jvm.properties` chiede
un JDK 25 e `gradle.properties` dice dove cercarlo, cosi' Gradle usa quello di
Android Studio invece della prima Java che trova sul PATH. Su una macchina
diversa, se quel percorso non esiste, basta impostare `JAVA_HOME` a un JDK 21
o superiore.

## Generazione, non trascrizione

Quattro cose non vanno scritte a mano, perche' esiste gia' una fonte:

- I file `.sq` di SQLDelight si ricavano da `docs/schema.sql` con
  `python tools/genera_sq.py`.
- Gli adattatori della sincronizzazione si ricavano dallo stesso schema con
  `python tools/genera_adattatori.py`. Scritti a mano sarebbero nove classi che
  elencano ognuna tutte le proprie colonne, e un campo dimenticato non farebbe
  fallire niente: smetterebbe soltanto di viaggiare.
- Le categorie predefinite si ricavano dall'albero calcolato sullo storico
  con `python tools/genera_default.py`.
- Le regole di mappatura dell'import si ricavano dalle stesse regole Python
  con `python tools/genera_mappatura.py`.

Se una di queste va cambiata, si corregge la fonte e si rigenera. Ogni file
generato ha in cima la riga che dice da dove viene.

SQLite locale come fonte di verita' su entrambe le piattaforme, sincronizzato
verso Cloud Firestore. Nessun codice server: la logica sta sul client, la
sicurezza nelle Firestore Security Rules.

**Lo schema del database e' congelato.** Sui dispositivi ci sono dati veri: da
`1.sqm` in avanti ogni modifica alle tabelle richiede una migrazione, perche'
una colonna aggiunta al solo `CREATE` non comparirebbe mai in un registro che
esiste gia'.

## Vincoli di progetto

- Piano **Firebase Spark**: niente Cloud Functions, niente Cloud Storage.
  Gli allegati vanno su Google Drive.
- Distribuzione via **APK** e installer Windows, fuori dagli store.
- Nessun collegamento bancario automatico: inserimento manuale per scelta.
- Multi-utente non attivo, ma previsto dal modello dati fin dall'inizio.

## Licenza

Distribuito sotto **GNU Affero General Public License v3.0** — vedi [`LICENSE`](LICENSE).

E' la scelta coerente con il motivo per cui questo progetto esiste: chiunque
prenda questo codice e lo offra come servizio deve rendere disponibili le
proprie modifiche. Un'app che custodisce i conti di qualcuno dovrebbe essere
ispezionabile da chi la usa.

