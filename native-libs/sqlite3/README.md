# sqlite3 per il target Windows nativo (mingwX64)

Il driver nativo di SQLDelight (`app.cash.sqldelight:native-driver`) collega
`-lsqlite3` in fase di link. Sulla JVM non serve: il driver JDBC porta la sua
copia di SQLite compilata dentro il jar. Su Kotlin/Native no, e MinGW non ha
sqlite3 di serie come Linux o macOS.

## Cosa c'e' qui dentro

- `sqlite3.dll` — il binario ufficiale, scaricato da
  `https://www.sqlite.org/download.html` (pacchetto "Precompiled Binaries for
  Windows", `sqlite-dll-win-x64-*.zip`).
- `sqlite3.def` — l'elenco dei simboli esportati, nello stesso pacchetto.
- `libsqlite3.dll.a` — la libreria di **import** per il linker di MinGW,
  generata da queste due con:

  ```
  dlltool -d sqlite3.def -D sqlite3.dll -l libsqlite3.dll.a -m i386:x86-64
  ```

  (`dlltool` viene dalla toolchain MinGW che Kotlin/Native scarica da solo la
  prima volta, in `%USERPROFILE%\.konan\dependencies\msys2-mingw-w64-x86_64-2\bin`.)

`libsqlite3.dll.a` e' quello che il linker vede quando compila
`:core:linkReleaseSharedMingwX64` — la cartella e' passata come `-L` nel
`build.gradle.kts` di `core`. `sqlite3.dll` invece serve a runtime: la UI
Windows deve trovarlo nella stessa cartella dell'eseguibile insieme a
`mybudgetcore.dll`.

## Aggiornarla

Se un giorno serve una versione piu' recente di SQLite, si rifanno gli stessi
tre passi: scaricare il nuovo pacchetto da sqlite.org, e rigenerare
`libsqlite3.dll.a` con `dlltool` come sopra.
