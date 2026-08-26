# MyBudget

App di gestione delle spese personali per **Android** e **Windows 11**, con
accesso Google, sincronizzazione fra dispositivi e import dello storico da
Excel. Progettata per costare zero in esercizio e per non affidare i propri
dati finanziari a terzi non necessari.

## Documentazione

| Documento | Contenuto |
|---|---|
| [`docs/spec.html`](docs/spec.html) | Specifica funzionale e tecnica completa |
| [`docs/categorie.html`](docs/categorie.html) | Proposta dell'albero delle categorie, dai dati storici |
| [`docs/schema.sql`](docs/schema.sql) | Schema del database locale, verificato |
| [`docs/regole-categorie.json`](docs/regole-categorie.json) | Regole di categorizzazione, consumate dall'importer |
| [`tools/categorizza_storico.py`](tools/categorizza_storico.py) | Script di analisi che ha prodotto l'albero |

## Stato

| Modulo | Stato |
|---|---|
| 00 · Fondamenta | in corso |
| 01 · Import dello storico | da fare |
| 02 · Nucleo transazioni | da fare |
| 03 · Sincronizzazione | da fare |
| 04 · Consultazione | da fare |
| 05 · Crediti verso persone | da fare |
| 06 · Export | da fare |
| 07 · Comfort | da fare |
| 08 · Estensioni | da fare |
| 09 · Condivisione | da fare |

## Architettura in breve

```
core/          Kotlin Multiplatform — dominio, repository, sync, import, export
androidApp/    Jetpack Compose
desktopApp/    Compose Desktop (Windows)
docs/          Specifica e schema
```

SQLite locale come fonte di verita' su entrambe le piattaforme, sincronizzato
verso Cloud Firestore. Nessun codice server: la logica sta sul client, la
sicurezza nelle Firestore Security Rules.

## Vincoli di progetto

- Piano **Firebase Spark**: niente Cloud Functions, niente Cloud Storage.
  Gli allegati vanno su Google Drive.
- Distribuzione via **APK** e installer Windows, fuori dagli store.
- Nessun collegamento bancario automatico: inserimento manuale per scelta.
- Multi-utente non attivo, ma previsto dal modello dati fin dall'inizio.
