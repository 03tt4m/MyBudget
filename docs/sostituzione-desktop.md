# La sostituzione della vecchia app desktop

**Fatta il 27 ottobre 2026** (versione 1.3.0). L'app riprogettata (prima
`desktopNext`) è ora il modulo `desktopApp` e ha preso il posto della prima.
Accesso e sincronizzazione sono stati provati a mano su un account vero prima
della sostituzione.

## Cosa è cambiato

- `desktopApp` contiene la nuova app (pacchetto `it.mybudget.next`);
- il codice della prima versione (1.2.8) è in
  `archivio/desktopApp-1.2.8-vecchia.zip`: il repository non ha commit, quindi
  lo zip è l'unica copia;
- nome (`MyBudget`) e `upgradeUuid` sono gli stessi della prima app: l'installer
  la aggiorna al posto suo, mantiene il collegamento nel menu Start e non tocca
  i dati (`%LOCALAPPDATA%\MyBudget`);
- l'installer è `MyBudget-1.3.0.exe` (`gradlew :desktopApp:packageExe`); il
  formato MSI non è più configurato.

**Non cambiare mai `upgradeUuid`**: trasformerebbe ogni aggiornamento in una
seconda installazione.

## Prima di installare

Fare un backup: Gestione → Backup e dati → Esporta backup.

## Tornare indietro

Lo schema del database non è cambiato: i dati scritti dalla nuova app si
leggono dalla vecchia. Per tornare alla 1.2.8:

1. estrarre `archivio/desktopApp-1.2.8-vecchia.zip` in una cartella
   `desktopApp` (al posto di quella attuale, dopo averla messa da parte);
2. `gradlew :desktopApp:packageExe` (serve ripristinare anche il
   `build.gradle.kts` contenuto nello zip);
3. oppure reinstallare il vecchio `MyBudget-1.2.7.exe` rimasto nella radice.

## Confronto funzione per funzione

Controllo meccanico: ogni testo mostrato all'utente dalla vecchia app è stato
cercato nella nuova. Quelli che non compaiono sono solo parole cambiate (per
esempio «Aspetto & Colori» → «Aspetto»), tranne l'icona della finestra, ora
collegata. Funzioni verificate presenti: home con periodi, conti, sezioni,
categorie, torta, dettaglio, giroconti e patrimonio; editor con split, spesa
su più conti, rimborsi a più persone, valute e tag; griglia con ordinamento,
filtri, selezione, incolla da Excel e annulla; gestione di conti, categorie,
tag e persone; statistiche, ricerca, crediti, ricorrenti, budget, export,
import, conversione dei rimborsi storici; accesso, sincronizzazione, righe
ferme e conflitti; tema e colori; backup, ripristino e svuotamento.

Aggiunte rispetto alla vecchia: movimenti sotto ogni macrocategoria,
riordino dei conti, avviso dei saldi iniziali da fissare, totali per gruppo di
conti, «Dove sta» come elenco invece che come tendina, pulsante Salva sempre
visibile, nessuna persona preselezionata nei rimborsi; poi, su richiesta dopo
la prova: nessun viola, sfondi grigi, selezione multipla di crediti e
movimenti (chiudere più debiti con una persona, eliminare in blocco).

## Misure (copia dei dati reali, 2.894 righe, stesso banco di prova)

Il banco di prova non ha la GPU: misura composizione e calcolo, non il
disegno su schermo. Tempi in millisecondi, schermo ricostruito e fermo;
un clic che non cambia niente costa ~300 in entrambe le app (costo del banco).

| | vecchia | nuova |
|---|---|---|
| home pronta | 758 | 672 |
| due cambi di periodo | ~420 | ~360 |
| due cambi di sezione | ~300-340 | ~310-340 |
| editor nuovo movimento | 307 | 90 |
| griglia, periodo anno | 262 | 158 |

Dove la differenza è netta: l'editor e il calcolo dei totali (13 ms dal
database contro 0,05 dalla memoria). Dopo la prova a mano l'app è risultata
«molto più fluida».
