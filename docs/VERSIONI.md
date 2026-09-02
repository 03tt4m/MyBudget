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

**Installer Windows (MSI): non ancora possibile in questo ambiente.**
`jpackage`, che serve per impacchettarlo, non era nel JDK usato finora
(quello di Android Studio, che non lo include) - risolto registrando anche
il JDK 21 completo già presente sul sistema e abbassando
`gradle/gradle-daemon-jvm.properties` da 25 a 21 (versione già usata dal
resto del progetto) perché Gradle lo trovasse. Con questo `jpackage` parte
davvero, arriva fino a `light.exe` (il linker di WiX) e fallisce li' con
`error LGHT0217` sulle azioni ICE09/ICE32/ICE61: non è .NET Framework 3.5
(già presente, verificato) ma **VBScript**, che Windows 11 nelle build più
recenti disattiva di default per motivi di sicurezza - e WiX 3 lo usa per
validare il pacchetto MSI. Anche questo è un componente di Windows da
riattivare a parte (Impostazioni → App → Funzionalità facoltative →
Altre funzionalità di Windows → VBScript, richiede permessi di
amministratore, per cui non lo si fa da qui). Fino ad allora restano
disponibili due alternative che non richiedono installazione: il jar
eseguibile (`packageUberJarForCurrentOS`) e l'immagine applicativa nativa
(`createDistributable`, un `MyBudget.exe` con il proprio runtime già dentro,
si copia la cartella e si lancia).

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
