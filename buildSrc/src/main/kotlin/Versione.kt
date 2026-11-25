import org.gradle.api.Project

/**
 * La versione dell'app sta solo nel file RELEASE: da li' la leggono APK, EXE e
 * AppConfig, e il workflow che pubblica la release. Una versione sola da
 * cambiare, invece di tre che possono restare indietro.
 *
 * Due forme: `MAJOR.MINOR.PATCH` per una release, `MAJOR.MINOR.PATCH-alpha.N`
 * per una versione di prova che la precede (2.0.0-alpha.1 viene prima di 2.0.0).
 */
fun Project.versioneApp(): String = rootProject.file("RELEASE").readText().trim()

private class Versione(val major: Int, val minor: Int, val patch: Int, val alpha: Int?)

private fun leggi(testo: String): Versione {
    val forma = Regex("""(\d+)\.(\d+)\.(\d+)(?:-alpha\.(\d+))?""").matchEntire(testo)
        ?: error("Versione non valida in RELEASE: $testo (atteso 1.2.3 o 1.2.3-alpha.4)")
    val (major, minor, patch, alpha) = forma.destructured
    val v = Versione(major.toInt(), minor.toInt(), patch.toInt(), alpha.ifEmpty { null }?.toInt())
    require(listOf(v.major, v.minor, v.patch).all { it in 0..99 } && (v.alpha ?: 1) in 1..99) {
        "Versione fuori intervallo in RELEASE: $testo"
    }
    return v
}

/**
 * Il versionCode Android: cresce sempre insieme alla versione, che e' quello
 * che Android chiede per installare un aggiornamento sopra il precedente.
 * 1.6.0 -> 10600; una prova sta appena sotto la sua release: 2.0.0-alpha.3 -> 19903.
 */
fun codiceVersione(versione: String): Int {
    val v = leggi(versione)
    val release = v.major * 10_000 + v.minor * 100 + v.patch
    return if (v.alpha == null) release else release - 100 + v.alpha
}

/**
 * La versione per l'installer Windows, che vuole solo numeri (al massimo
 * 255.255.65535) e aggiorna solo verso numeri piu' alti. Una prova di X.Y.0
 * diventa un numero appena sotto: 2.0.0-alpha.3 -> 1.255.3, 2.1.0-alpha.3 ->
 * 2.0.1003. Cosi' la release vera si installa sopra le prove.
 */
fun versioneInstaller(versione: String): String {
    val v = leggi(versione)
    val alpha = v.alpha ?: return "${v.major}.${v.minor}.${v.patch}"
    require(v.patch == 0) { "Le versioni di prova sono previste solo per X.Y.0: $versione" }
    return if (v.minor == 0) "${v.major - 1}.255.$alpha" else "${v.major}.${v.minor - 1}.${1000 + alpha}"
}
