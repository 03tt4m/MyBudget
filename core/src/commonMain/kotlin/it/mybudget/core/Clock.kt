package it.mybudget.core

import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * L'ora di sistema in millisecondi epoch, uguale su ogni piattaforma.
 *
 * `System.currentTimeMillis()` esiste solo sulla JVM (Android e Windows via
 * JDBC): da quando il core compila anche per Windows nativo - la UI in
 * WinUI3 parla con una libreria Kotlin/Native, non con una JVM - serve un
 * orologio che non presupponga `java.lang.System`.
 */
@OptIn(ExperimentalTime::class)
fun oraDiSistema(): Long = Clock.System.now().toEpochMilliseconds()
