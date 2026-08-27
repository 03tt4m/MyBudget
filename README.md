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

| Modulo | Stato |
|---|---|
| 00 · Fondamenta | **fatto** — login Google incluso |
| 01 · Import dello storico | **fatto** — motore condiviso, schermata Windows. Si importa solo da Windows, per scelta |
| 02 · Nucleo transazioni | **fatto su Android** — inserimento, modifica, calcolatrice |
| 03 · Sincronizzazione | da fare |
| 04 · Consultazione | **fatto su Android** — home, periodi, drill-down |
| 05 · Crediti verso persone | **fatto su Android** — il rimborso è un'entrata vera |
| 06 · Export | da fare |
| 07 · Comfort | da fare |
| 08 · Estensioni | da fare |
| 09 · Condivisione | da fare |

Cosa resta, in ordine, sta in [`instructions.md`](instructions.md).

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
gradlew :core:jvmTest              # i test del dominio
gradlew :androidApp:assembleDebug  # APK di debug
gradlew :desktopApp:run            # app Windows
gradlew :desktopApp:packageMsi     # installer Windows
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

Due cose non vanno scritte a mano, perche' esiste gia' una fonte:

- I file `.sq` di SQLDelight si ricavano da `docs/schema.sql` con
  `python tools/genera_sq.py`.
- Le categorie predefinite si ricavano dall'albero calcolato sullo storico
  con `python tools/genera_default.py`.
- Le regole di mappatura dell'import si ricavano dalle stesse regole Python
  con `python tools/genera_mappatura.py`.

Se una di queste due va cambiata, si corregge la fonte e si rigenera.

SQLite locale come fonte di verita' su entrambe le piattaforme, sincronizzato
verso Cloud Firestore. Nessun codice server: la logica sta sul client, la
sicurezza nelle Firestore Security Rules.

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
