# Riprogettazione dell'app desktop

Stato al 27 ottobre 2026: fasi 1-5 fatte nel modulo `desktopNext` (store in
memoria, home, editor, griglia, gestione con aspetto e backup, statistiche,
ricerca, crediti, ricorrenti, budget, export, import, rimborsi storici,
accesso e sincronizzazione). Resta la 6: il confronto funzione per funzione
con la vecchia app, la prova sui dati reali e la sostituzione.

Come sono state portate le schermate della fase 5: la struttura e l'aspetto
sono quelli della vecchia app; cambia dove e quando si legge e si scrive. Le
letture dal database che stavano dentro `remember` (sul thread
dell'interfaccia) ora passano da `rememberCaricato`, e le operazioni lunghe
(export, rimborsi storici, backup) girano fuori dal thread dell'interfaccia.
Ogni scrittura chiama `store.invalida()`, che ricarica il registro e avvisa la
sincronizzazione automatica.

Differenze volute rispetto alla vecchia app: nessuna persona preselezionata in
"da farsi rimborsare"; i campi di testo della griglia esistono solo sulle
righe in modifica; il "genitore" di una nuova categoria si sceglie da un
elenco dentro il dialogo, non da una tendina.

## Perché lagga (misurato il 27/10 su una copia del database reale)

Il database ha 2.894 righe di movimento. Ogni interrogazione della home costa
13-28 ms (`summary`, `transactions`, `transfers`, `overview`, `balanceFor`,
`andamento`), e la home ne lancia una decina a **ogni** cambio di periodo,
conto, sezione o revisione: quasi 200 ms in fila prima che i numeri
compaiano, più la ricomposizione di una schermata monolitica.

Cause, in ordine di peso:

1. **Ogni vista rilegge dal database.** Le stesse righe (poche migliaia) sono
   riletti, rimappati su conti e categorie e riaggregati a ogni interazione.
2. **Letture sul thread dell'interfaccia.** Editor, griglia e gestione
   chiamano `container.accounts.*`, `categories.tree`, `claims.*` dentro
   `remember`: la finestra si blocca finché non finiscono.
3. **Schermate monolitiche.** `HomeScreen` (~1.800 righe), `GrigliaTransazioni`
   (~87 KB) e `GestioneScreen` (~68 KB) ricompongono tutto per un cambio
   piccolo; i divisori trascinabili cambiano stato a ogni pixel.
4. **Aggiornamento a contatore.** `revisione++` invalida tutto, anche quello
   che non è cambiato.

## Idea guida

Il registro intero sta in poche centinaia di KB. Si carica **una volta** in
memoria in uno **store reattivo**, e ogni vista è un calcolo su quella copia:
cambiare periodo, conto o sezione diventa un filtro in memoria (sotto il
millisecondo), non una query. Il database resta l'unica fonte di verità e lo
schema non cambia.

## Architettura

```
core/            invariato (servizi, sync, import, export, test)
desktopApp/      nuova app, modulo separato finché non ha pareggiato la vecchia
  dati/          LedgerStore: snapshot immutabile + StateFlow; scrive passando
                 dai servizi del core, poi ricarica solo le tabelle toccate
  stato/         un ViewModel-like per schermata (StateFlow, Dispatchers.Default)
  ui/            composable piccoli e senza accesso al database
```

- **Snapshot immutabile**: movimenti, righe, conti, categorie, persone, tag.
  Le viste derivano da lì (`derivedStateOf`/`map` su flow, calcolate fuori dal
  thread UI e con `distinctUntilChanged`).
- **Scritture**: sempre tramite i servizi del core (stesse regole, stessi
  test, stessa sincronizzazione), poi invalidazione mirata dello store.
- **Mai I/O in composizione.** Nessun `container.*` dentro `remember`.
- **Elenchi virtualizzati** con chiavi stabili; divisori che aggiornano lo
  stato solo a fine trascinamento.
- **Avvio**: finestra subito, dati in sottofondo con scheletro.

## Fasi

1. **Fondamenta**: `LedgerStore`, misure di riferimento (stesso benchmark),
   guscio con navigazione e tema.
2. **Home**: periodi, conti, uscite/entrate/giroconti/patrimonio, dettaglio
   categoria affiancato, movimenti sotto ogni macrocategoria.
3. **Editor e griglia**: inserimento da tastiera, rimborsi a più persone,
   split, incolla da Excel, annulla.
4. **Gestione**: conti, categorie, tag, persone, nuovo conto con salvataggio.
5. **Resto**: statistiche, ricerca, crediti, ricorrenti, export, budget,
   import, sincronizzazione.
6. **Pareggio e sostituzione**: elenco funzioni vecchia/nuova app, prova sui
   dati reali, poi la nuova prende il posto della vecchia. **Fatta il
   27/10/2026** (v1.3.0): vedi `docs/sostituzione-desktop.md`.

Tutte le fasi sono completate.

Obiettivo misurabile: cambio periodo/sezione < 50 ms percepiti, apertura
editor < 150 ms, scorrimento a 60 fps.

## Rischi

- Funzioni oggi presenti che si perdono nella riscrittura: per questo la
  nuova app nasce accanto alla vecchia e si cambia solo a pareggio raggiunto
  (fase 6).
- Lo store in memoria deve restare coerente con la sincronizzazione che
  scrive da sola: la sync invalida lo store come qualunque altra scrittura.
