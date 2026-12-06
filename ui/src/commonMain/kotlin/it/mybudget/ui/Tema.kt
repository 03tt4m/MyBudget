package it.mybudget.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** I colori delle fette e delle categorie nei grafici, uguali su telefono e desktop. */
val COLORI_GRAFICO = listOf(
    Color(0xFF3B82F6), // Blu
    Color(0xFF10B981), // Smeraldo
    Color(0xFFF59E0B), // Ambra
    Color(0xFFEF4444), // Corallo
    Color(0xFFA16207), // Bronzo
    Color(0xFFEC4899), // Rosa
    Color(0xFF06B6D4), // Ciano
    Color(0xFF84CC16), // Lime
    Color(0xFFF97316), // Arancio
    Color(0xFF0369A1), // Blu profondo
    Color(0xFF14B8A6), // Turchese
    Color(0xFF64748B), // Ardesia
)

/** Il cobalto della 2.1 (Stitch, "Nordic Mist & Cobalt Ink"): il colore di partenza su tutte e due le app. */
val COBALTO = Color(0xFF1E3A8A)

/** Il colore di partenza quando non se ne sceglie uno. */
val SEME_PREDEFINITO = COBALTO

/** Il blu dell'app Android 2.0: resta fra i colori da scegliere e fa da base ai grigi dello stile "Grigio neutro". */
val BLU_ANDROID = Color(0xFF3F5BA9)

/**
 * Lo schema dei colori: **grigi neutri** per sfondi, schede e bordi, e il solo
 * colore scelto per gli accenti.
 *
 * Va definito per intero. Material, per ogni ruolo che non si dice, usa il
 * proprio viola predefinito: tenendo solo qualche valore (primario e
 * contenitori) sfondo, schede, bordi e testi secondari restavano lilla.
 *
 * Sullo scuro il colore va schiarito prima di usarlo: un blu che sul bianco si
 * legge benissimo, sul nero diventa una macchia.
 */
fun schemaDa(seme: Color, scuro: Boolean): ColorScheme =
    if (scuro) {
        val chiaro = lerp(seme, Color.White, 0.38f)
        darkColorScheme(
            primary = chiaro,
            onPrimary = lerp(seme, Color.Black, 0.72f),
            primaryContainer = lerp(seme, Color.Black, 0.48f),
            onPrimaryContainer = lerp(seme, Color.White, 0.78f),
            secondary = lerp(chiaro, Color.Gray, 0.35f),
            onSecondary = Color(0xFF1B1B1B),
            secondaryContainer = lerp(seme, Color.Black, 0.58f),
            onSecondaryContainer = lerp(seme, Color.White, 0.74f),
            tertiary = chiaro,
            onTertiary = Color(0xFF1B1B1B),
            tertiaryContainer = lerp(seme, Color.Black, 0.58f),
            onTertiaryContainer = lerp(seme, Color.White, 0.74f),
            inversePrimary = seme,
            background = Color(0xFF1C1C1C),
            onBackground = Color(0xFFE6E6E6),
            surface = Color(0xFF1C1C1C),
            onSurface = Color(0xFFE6E6E6),
            surfaceVariant = Color(0xFF2E2E2E),
            onSurfaceVariant = Color(0xFFC4C4C4),
            surfaceTint = chiaro,
            surfaceDim = Color(0xFF161616),
            surfaceBright = Color(0xFF383838),
            surfaceContainerLowest = Color(0xFF141414),
            surfaceContainerLow = Color(0xFF222222),
            surfaceContainer = Color(0xFF262626),
            surfaceContainerHigh = Color(0xFF2C2C2C),
            surfaceContainerHighest = Color(0xFF323232),
            outline = Color(0xFF8C8C8C),
            outlineVariant = Color(0xFF464646),
            inverseSurface = Color(0xFFE6E6E6),
            inverseOnSurface = Color(0xFF2E2E2E),
        )
    } else {
        lightColorScheme(
            primary = seme,
            onPrimary = Color.White,
            primaryContainer = lerp(seme, Color.White, 0.82f),
            onPrimaryContainer = lerp(seme, Color.Black, 0.55f),
            secondary = lerp(seme, Color.Gray, 0.35f),
            onSecondary = Color.White,
            secondaryContainer = lerp(seme, Color.White, 0.86f),
            onSecondaryContainer = lerp(seme, Color.Black, 0.6f),
            tertiary = seme,
            onTertiary = Color.White,
            tertiaryContainer = lerp(seme, Color.White, 0.86f),
            onTertiaryContainer = lerp(seme, Color.Black, 0.6f),
            inversePrimary = lerp(seme, Color.White, 0.5f),
            // Lo sfondo e' un grigio chiaro; le schede, piu' chiare, ci stanno sopra.
            background = Color(0xFFEDEDED),
            onBackground = Color(0xFF1C1C1C),
            surface = Color(0xFFEDEDED),
            onSurface = Color(0xFF1C1C1C),
            surfaceVariant = Color(0xFFE0E0E0),
            onSurfaceVariant = Color(0xFF4A4A4A),
            surfaceTint = seme,
            surfaceDim = Color(0xFFD9D9D9),
            surfaceBright = Color(0xFFF7F7F7),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF5F5F5),
            surfaceContainer = Color(0xFFF1F1F1),
            surfaceContainerHigh = Color(0xFFEAEAEA),
            surfaceContainerHighest = Color(0xFFF8F8F8),
            outline = Color(0xFF7A7A7A),
            outlineVariant = Color(0xFFC8C8C8),
            inverseSurface = Color(0xFF2E2E2E),
            inverseOnSurface = Color(0xFFF0F0F0),
        )
    }

/**
 * Sfondi, schede e bordi grigi neutri sopra uno schema che arriva da fuori.
 *
 * Il colore di sistema (Material You) li ricava dallo sfondo del telefono, e con
 * uno sfondo viola tutta l'app diventava lilla. Del colore di sistema resta solo
 * l'accento; i grigi sono quelli dell'app.
 */
fun conSfondiGrigi(colori: ColorScheme, scuro: Boolean): ColorScheme {
    val g = schemaDa(BLU_ANDROID, scuro)
    return colori.copy(
        background = g.background, onBackground = g.onBackground,
        surface = g.surface, onSurface = g.onSurface,
        surfaceVariant = g.surfaceVariant, onSurfaceVariant = g.onSurfaceVariant,
        surfaceDim = g.surfaceDim, surfaceBright = g.surfaceBright,
        surfaceContainerLowest = g.surfaceContainerLowest, surfaceContainerLow = g.surfaceContainerLow,
        surfaceContainer = g.surfaceContainer, surfaceContainerHigh = g.surfaceContainerHigh,
        surfaceContainerHighest = g.surfaceContainerHighest,
        outline = g.outline, outlineVariant = g.outlineVariant,
        inverseSurface = g.inverseSurface, inverseOnSurface = g.inverseOnSurface,
    )
}

/**
 * I colori che dicono cosa fanno i soldi. Non dipendono dall'accento scelto:
 * con l'accento verde un'entrata deve restare un'entrata e un'uscita rossa,
 * come in tutte e tre le app di riferimento.
 */
@Immutable
data class ColoriSoldi(
    val entrata: Color,
    val uscita: Color,
    val giroconto: Color,
    val avviso: Color,
) {
    companion object {
        val Chiaro = ColoriSoldi(
            entrata = Color(0xFF1E8E5A),
            uscita = Color(0xFFD93B3B),
            giroconto = Color(0xFF4F6B8F),
            avviso = Color(0xFFB7791F),
        )
        val Scuro = ColoriSoldi(
            entrata = Color(0xFF5CBF8E),
            uscita = Color(0xFFF07A70),
            giroconto = Color(0xFF9AB0CC),
            avviso = Color(0xFFF0B54A),
        )
    }
}

/**
 * Le coppie di colori fra cui si sceglie per entrate e uscite, ognuna nella
 * versione per il chiaro e per lo scuro. Il nome (`name`) e' quello salvato
 * nelle preferenze: non va cambiato.
 */
enum class PaletteSoldi(val etichetta: String, val nota: String, val chiaro: ColoriSoldi, val scuro: ColoriSoldi) {
    NORDICO(
        "Smeraldo e cremisi", "Quelli della 2.1: verde pieno entra, rosso deciso esce.",
        ColoriSoldi(entrata = Color(0xFF15803D), uscita = Color(0xFFDC2626), giroconto = Color(0xFF4F6B8F), avviso = Color(0xFFB45309)),
        ColoriSoldi(entrata = Color(0xFF4ADE80), uscita = Color(0xFFFCA5A5), giroconto = Color(0xFF9AB0CC), avviso = Color(0xFFFBBF24)),
    ),
    VERDE_ROSSO(
        "Verde e rosso", "Il classico della 2.0: verde entra, rosso esce.",
        ColoriSoldi.Chiaro, ColoriSoldi.Scuro,
    ),
    MENTA_ARANCIO(
        "Menta e arancio", "Più morbido, quello del Cruscotto di Windows.",
        ColoriSoldi(entrata = Color(0xFF127A55), uscita = Color(0xFFB4441B), giroconto = Color(0xFF4F6B8F), avviso = Color(0xFF9A6A00)),
        ColoriSoldi(entrata = Color(0xFF7BE0B0), uscita = Color(0xFFFFAA6B), giroconto = Color(0xFF9AB0CC), avviso = Color(0xFFFFD36B)),
    ),
    BLU_ARANCIO(
        "Blu e arancio", "Si distinguono anche con il daltonismo rosso-verde.",
        ColoriSoldi(entrata = Color(0xFF1F5FBF), uscita = Color(0xFFC25A00), giroconto = Color(0xFF5C6B7A), avviso = Color(0xFF8A6D00)),
        ColoriSoldi(entrata = Color(0xFF7FB2FF), uscita = Color(0xFFFFA552), giroconto = Color(0xFFA8B4C0), avviso = Color(0xFFFFD36B)),
    ),
    SOBRIO(
        "Sobrio", "Le uscite nel colore del testo, solo le entrate colorate.",
        ColoriSoldi(entrata = Color(0xFF1E8E5A), uscita = Color(0xFF1B1F24), giroconto = Color(0xFF5C6B7A), avviso = Color(0xFFB7791F)),
        ColoriSoldi(entrata = Color(0xFF5CBF8E), uscita = Color(0xFFE6E8EB), giroconto = Color(0xFFA8B4C0), avviso = Color(0xFFF0B54A)),
    );

    fun colori(scuro: Boolean): ColoriSoldi = if (scuro) this.scuro else chiaro

    companion object {
        fun da(nome: String?, predefinita: PaletteSoldi): PaletteSoldi = entries.firstOrNull { it.name == nome } ?: predefinita
    }
}

val LocalColoriSoldi = staticCompositionLocalOf { ColoriSoldi.Chiaro }

/** `MaterialTheme.soldi.entrata`, accanto a `MaterialTheme.colorScheme`. */
val MaterialTheme.soldi: ColoriSoldi
    @Composable @ReadOnlyComposable get() = LocalColoriSoldi.current

/**
 * Il verde dei soldi che entrano. Segue il tema dell'app, non quello del
 * sistema: con l'app forzata sullo scuro e il telefono sul chiaro, prima
 * usciva il verde pensato per lo sfondo chiaro.
 */
@Composable
@ReadOnlyComposable
fun verde(): Color = LocalColoriSoldi.current.entrata

/**
 * Angoli tondi come nelle app di riferimento: schede e fogli piu' morbidi del
 * Material di base, campi e chip un po' meno.
 */
val FormeMyBudget = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Cifre a larghezza fissa ("tnum") in tutti gli stili: in una colonna di
 * importi le virgole restano allineate, e un saldo che cambia non fa ballare
 * il testo intorno. Sul testo normale non cambia niente.
 */
val TipografiaMyBudget: Typography = Typography().let { t ->
    fun TextStyle.tab() = copy(fontFeatureSettings = "tnum")
    Typography(
        displayLarge = t.displayLarge.tab(), displayMedium = t.displayMedium.tab(), displaySmall = t.displaySmall.tab(),
        headlineLarge = t.headlineLarge.tab(), headlineMedium = t.headlineMedium.tab(), headlineSmall = t.headlineSmall.tab(),
        titleLarge = t.titleLarge.tab(), titleMedium = t.titleMedium.tab(), titleSmall = t.titleSmall.tab(),
        bodyLarge = t.bodyLarge.tab(), bodyMedium = t.bodyMedium.tab(), bodySmall = t.bodySmall.tab(),
        labelLarge = t.labelLarge.tab(), labelMedium = t.labelMedium.tab(), labelSmall = t.labelSmall.tab(),
    )
}

// ------------------------------------------------------------ Stili grafici
//
// Dalla 2.1 l'aspetto non e' piu' legato alla piattaforma: lo stile si sceglie
// nelle impostazioni, uguale su telefono e computer. Il predefinito e' quello
// disegnato in Stitch ("Nordic Mist & Cobalt Ink"); gli altri due sono quelli
// della 2.0, rimasti come opzioni per chi ci si era abituato.

/**
 * Lo stile delle superfici e dei caratteri. Il nome (`name`) finisce nelle
 * preferenze: non va cambiato.
 */
enum class StileGrafico(val etichetta: String, val nota: String) {
    NORDICO("Nordic Mist", "Il predefinito della 2.1: superfici fredde, schede bianche, Bricolage Grotesque e Inter."),
    CRUSCOTTO("Cruscotto", "Quello di Windows 2.0: pagina quasi nera, schede un tono sopra, Space Grotesk."),
    GRIGIO("Grigio neutro", "Quello di Android 2.0: grigi puri e il carattere di sistema.");

    companion object {
        fun da(nome: String?): StileGrafico = entries.firstOrNull { it.name == nome } ?: NORDICO
    }
}

/**
 * I caratteri dello stile: chi carica i file dei font e' la piattaforma, qui si
 * dice solo quale va dove. `null` = carattere di sistema.
 */
data class CaratteriStile(val titoli: FontFamily? = null, val testo: FontFamily? = null)

private fun Color.versoBianco(quanto: Float) = lerp(this, Color.White, quanto)
private fun Color.versoNero(quanto: Float) = lerp(this, Color.Black, quanto)

/**
 * Lo schema "Nordic Mist & Cobalt Ink" uscito da Stitch.
 *
 * Con il cobalto (il predefinito) i valori sono esattamente quelli del design
 * system; con un altro colore cambiano solo accento e contenitori, le superfici
 * restano le stesse. Sullo scuro la pagina e' quasi nera e le schede salgono di
 * tono; l'AMOLED porta la pagina a nero pieno come nelle bozze.
 */
fun schemaNordico(seme: Color, scuro: Boolean): ColorScheme {
    val cobalto = seme == COBALTO
    val chiaroDiSuo = seme.luminance() > 0.45f
    return if (scuro) {
        val accento = if (cobalto) Color(0xFFB6C4FF) else if (chiaroDiSuo) seme else seme.versoBianco(0.62f)
        darkColorScheme(
            primary = accento,
            onPrimary = if (cobalto) Color(0xFF05297A) else accento.versoNero(0.78f),
            primaryContainer = if (cobalto) Color(0xFF1E3A8A) else seme.versoNero(0.35f),
            onPrimaryContainer = if (cobalto) Color(0xFFDCE1FF) else accento.versoBianco(0.7f),
            secondary = if (cobalto) Color(0xFFBDC5EB) else lerp(accento, Color.Gray, 0.3f),
            onSecondary = if (cobalto) Color(0xFF262F4D) else accento.versoNero(0.8f),
            secondaryContainer = if (cobalto) Color(0xFF3D4565) else lerp(seme.versoNero(0.45f), Color(0xFF262A36), 0.5f),
            onSecondaryContainer = if (cobalto) Color(0xFFDCE1FF) else accento.versoBianco(0.7f),
            tertiary = Color(0xFF89CEFF), onTertiary = Color(0xFF00344D),
            tertiaryContainer = Color(0xFF004565), onTertiaryContainer = Color(0xFFC9E6FF),
            error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
            inversePrimary = seme,
            background = Color(0xFF0A0B0F), onBackground = Color(0xFFF1F2F7),
            surface = Color(0xFF0A0B0F), onSurface = Color(0xFFF1F2F7),
            surfaceVariant = Color(0xFF1E212B), onSurfaceVariant = Color(0xFFA8AAB8),
            surfaceTint = accento,
            surfaceDim = Color(0xFF000000), surfaceBright = Color(0xFF2A2D38),
            // Le schede disegnate a mano (Panoramica, Cruscotto) usano surfaceContainerLow: e' il tono delle schede.
            surfaceContainerLowest = Color(0xFF0A0B0F), surfaceContainerLow = Color(0xFF161820),
            surfaceContainer = Color(0xFF161820), surfaceContainerHigh = Color(0xFF1E212B),
            // Le Card di Material prendono questo: le schede delle bozze sono un tono sopra la pagina.
            surfaceContainerHighest = Color(0xFF161820),
            outline = Color(0xFF7D8091), outlineVariant = Color(0xFF232632),
            inverseSurface = Color(0xFFF1F2F7), inverseOnSurface = Color(0xFF161820),
            scrim = Color.Black,
        )
    } else {
        val accento = if (cobalto) Color(0xFF00236F) else if (chiaroDiSuo) seme.versoNero(0.5f) else seme
        lightColorScheme(
            primary = accento, onPrimary = Color.White,
            primaryContainer = if (cobalto) Color(0xFF1E3A8A) else accento.versoNero(0.2f),
            onPrimaryContainer = if (cobalto) Color(0xFFDCE1FF) else accento.versoBianco(0.85f),
            secondary = if (cobalto) Color(0xFF555D7E) else lerp(accento, Color.Gray, 0.4f),
            onSecondary = Color.White,
            secondaryContainer = if (cobalto) Color(0xFFD0D8FF) else seme.versoBianco(0.8f),
            onSecondaryContainer = if (cobalto) Color(0xFF111A37) else accento.versoNero(0.55f),
            tertiary = Color(0xFF002E44), onTertiary = Color.White,
            tertiaryContainer = Color(0xFF004565), onTertiaryContainer = Color(0xFFC9E6FF),
            error = Color(0xFFBA1A1A), onError = Color.White,
            errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF93000A),
            inversePrimary = Color(0xFFB6C4FF),
            background = Color(0xFFF4F6FA), onBackground = Color(0xFF1A1B21),
            surface = Color(0xFFF4F6FA), onSurface = Color(0xFF1A1B21),
            surfaceVariant = Color(0xFFE9E7EF), onSurfaceVariant = Color(0xFF444651),
            surfaceTint = accento,
            surfaceDim = Color(0xFFDAD9E1), surfaceBright = Color.White,
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
            surfaceContainer = Color(0xFFEEEDF4), surfaceContainerHigh = Color(0xFFE9E7EF),
            // Le Card di Material prendono questo: bianche come le schede delle bozze.
            surfaceContainerHighest = Color.White,
            outline = Color(0xFF757682), outlineVariant = Color(0xFFD5D8E2),
            inverseSurface = Color(0xFF1A1B21), inverseOnSurface = Color(0xFFF1F2F7),
        )
    }
}

/**
 * Lo schema "Cruscotto" della 2.0 su Windows: pagina quasi nera, schede un tono
 * sopra, un accento solo. Il chiaro e' lo stesso disegno con le superfici
 * invertite. Un colore chiaro (il menta) sul bianco diventa un verde leggibile.
 */
fun schemaCruscotto(seme: Color, scuro: Boolean): ColorScheme {
    val chiaroDiSuo = seme.luminance() > 0.45f
    return if (scuro) {
        val accento = if (chiaroDiSuo) seme else seme.versoBianco(0.38f)
        darkColorScheme(
            primary = accento, onPrimary = Color(0xFF0E1116),
            primaryContainer = lerp(accento, Color(0xFF0E1116), 0.72f), onPrimaryContainer = accento.versoBianco(0.55f),
            secondary = lerp(accento, Color.Gray, 0.35f), onSecondary = Color(0xFF0E1116),
            secondaryContainer = Color(0xFF222832), onSecondaryContainer = Color(0xFFE8EAED),
            tertiary = accento, onTertiary = Color(0xFF0E1116),
            tertiaryContainer = lerp(accento, Color(0xFF0E1116), 0.72f), onTertiaryContainer = accento.versoBianco(0.55f),
            inversePrimary = seme.versoNero(0.4f),
            background = Color(0xFF0E1116), onBackground = Color(0xFFE8EAED),
            surface = Color(0xFF0E1116), onSurface = Color(0xFFE8EAED),
            surfaceVariant = Color(0xFF252C36), onSurfaceVariant = Color(0xFF9AA3AE),
            surfaceTint = accento,
            surfaceDim = Color(0xFF0B0D11), surfaceBright = Color(0xFF2A313C),
            surfaceContainerLowest = Color(0xFF0B0D11), surfaceContainerLow = Color(0xFF171B22),
            surfaceContainer = Color(0xFF1C222B), surfaceContainerHigh = Color(0xFF222832),
            surfaceContainerHighest = Color(0xFF171B22),
            outline = Color(0xFF5C6672), outlineVariant = Color(0xFF2A313C),
            inverseSurface = Color(0xFFE8EAED), inverseOnSurface = Color(0xFF171B22),
        )
    } else {
        val accento = if (chiaroDiSuo) seme.versoNero(0.5f) else seme
        lightColorScheme(
            primary = accento, onPrimary = Color.White,
            primaryContainer = accento.versoBianco(0.84f), onPrimaryContainer = accento.versoNero(0.55f),
            secondary = lerp(accento, Color.Gray, 0.35f), onSecondary = Color.White,
            secondaryContainer = Color(0xFFE6E9EE), onSecondaryContainer = Color(0xFF121417),
            tertiary = accento, onTertiary = Color.White,
            tertiaryContainer = accento.versoBianco(0.84f), onTertiaryContainer = accento.versoNero(0.55f),
            inversePrimary = seme.versoBianco(0.4f),
            background = Color(0xFFF3F5F8), onBackground = Color(0xFF121417),
            surface = Color(0xFFF3F5F8), onSurface = Color(0xFF121417),
            surfaceVariant = Color(0xFFE6E9EE), onSurfaceVariant = Color(0xFF4A5260),
            surfaceTint = accento,
            surfaceDim = Color(0xFFE2E5EA), surfaceBright = Color.White,
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
            surfaceContainer = Color(0xFFF8F9FB), surfaceContainerHigh = Color(0xFFEDEFF3),
            surfaceContainerHighest = Color.White,
            outline = Color(0xFF7A828E), outlineVariant = Color(0xFFD5D9DF),
            inverseSurface = Color(0xFF171B22), inverseOnSurface = Color(0xFFE8EAED),
        )
    }
}

/** Lo schema dello [stile] con il colore [seme]. */
fun schemaPer(stile: StileGrafico, seme: Color, scuro: Boolean): ColorScheme = when (stile) {
    StileGrafico.NORDICO -> schemaNordico(seme, scuro)
    StileGrafico.CRUSCOTTO -> schemaCruscotto(seme, scuro)
    StileGrafico.GRIGIO -> schemaDa(seme, scuro)
}

/** Le superfici dello [stile] sopra uno schema che arriva da fuori (Material You): dell'altro resta l'accento. */
fun conSuperficiDi(stile: StileGrafico, colori: ColorScheme, scuro: Boolean): ColorScheme {
    val g = schemaPer(stile, BLU_ANDROID, scuro)
    return colori.copy(
        background = g.background, onBackground = g.onBackground,
        surface = g.surface, onSurface = g.onSurface,
        surfaceVariant = g.surfaceVariant, onSurfaceVariant = g.onSurfaceVariant,
        surfaceDim = g.surfaceDim, surfaceBright = g.surfaceBright,
        surfaceContainerLowest = g.surfaceContainerLowest, surfaceContainerLow = g.surfaceContainerLow,
        surfaceContainer = g.surfaceContainer, surfaceContainerHigh = g.surfaceContainerHigh,
        surfaceContainerHighest = g.surfaceContainerHighest,
        outline = g.outline, outlineVariant = g.outlineVariant,
        inverseSurface = g.inverseSurface, inverseOnSurface = g.inverseOnSurface,
    )
}

/**
 * La scala tipografica del design system 2.1: Bricolage Grotesque 700 per
 * titoli e cifre grandi, Inter per tutto il resto, cifre tabulari ovunque.
 * Le misure sono quelle di Stitch (display 44/36/32, headline 28/22/20,
 * title 18/16/14, body 15/14/12, label 14/12/11).
 */
fun tipografiaNordica(titoli: FontFamily?, testo: FontFamily?): Typography {
    fun stile(famiglia: FontFamily?, peso: FontWeight, dim: Int, riga: Int, spaziatura: Float) = TextStyle(
        fontFamily = famiglia, fontWeight = peso, fontSize = dim.sp, lineHeight = riga.sp,
        letterSpacing = spaziatura.sp, fontFeatureSettings = "tnum",
    )
    val b = FontWeight.Bold
    val sb = FontWeight.SemiBold
    val r = FontWeight.Normal
    return Typography(
        displayLarge = stile(titoli, b, 44, 48, -0.5f),
        displayMedium = stile(titoli, b, 36, 42, -0.4f),
        displaySmall = stile(titoli, b, 32, 36, -0.4f),
        headlineLarge = stile(titoli, b, 28, 34, -0.3f),
        headlineMedium = stile(titoli, b, 22, 28, -0.2f),
        headlineSmall = stile(titoli, b, 20, 26, -0.2f),
        titleLarge = stile(testo, sb, 18, 24, -0.1f),
        titleMedium = stile(testo, sb, 16, 22, 0f),
        titleSmall = stile(testo, sb, 14, 20, 0f),
        bodyLarge = stile(testo, r, 15, 22, 0f),
        bodyMedium = stile(testo, r, 14, 20, 0f),
        bodySmall = stile(testo, r, 12, 16, 0f),
        labelLarge = stile(testo, sb, 14, 20, 0f),
        labelMedium = stile(testo, sb, 12, 16, 0.2f),
        labelSmall = stile(testo, sb, 11, 14, 0.4f),
    )
}

/** Quella del Cruscotto 2.0: la scala Material con titoli e cifre grandi nel carattere [titoli]. */
fun tipografiaCruscotto(titoli: FontFamily?, testo: FontFamily? = null): Typography = TipografiaMyBudget.let { t ->
    fun TextStyle.base() = if (testo != null) copy(fontFamily = testo) else this
    fun TextStyle.grottesco() = copy(fontFamily = titoli, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
    Typography(
        displayLarge = t.displayLarge.grottesco(), displayMedium = t.displayMedium.grottesco(), displaySmall = t.displaySmall.grottesco(),
        headlineLarge = t.headlineLarge.grottesco(), headlineMedium = t.headlineMedium.grottesco(), headlineSmall = t.headlineSmall.grottesco(),
        titleLarge = t.titleLarge.grottesco(), titleMedium = t.titleMedium.base(), titleSmall = t.titleSmall.base(),
        bodyLarge = t.bodyLarge.base(), bodyMedium = t.bodyMedium.base(), bodySmall = t.bodySmall.base(),
        labelLarge = t.labelLarge.base(), labelMedium = t.labelMedium.base(), labelSmall = t.labelSmall.base(),
    )
}

/** La tipografia dello [stile] con i [caratteri] che la piattaforma ha caricato. */
fun tipografiaPer(stile: StileGrafico, caratteri: CaratteriStile): Typography = when (stile) {
    StileGrafico.NORDICO -> tipografiaNordica(caratteri.titoli, caratteri.testo)
    StileGrafico.CRUSCOTTO -> tipografiaCruscotto(caratteri.titoli, caratteri.testo)
    StileGrafico.GRIGIO -> TipografiaMyBudget
}

/** Le forme dello [stile]: schede a 16 nel 2.1, a 14 nella 2.0. */
fun formePer(stile: StileGrafico): Shapes = when (stile) {
    StileGrafico.NORDICO -> FormeMyBudget
    else -> FormeMyBudget.copy(medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(if (stile == StileGrafico.CRUSCOTTO) 18.dp else 20.dp))
}

/** Lo stile in uso, per i pochi componenti che disegnano diversamente (bordi sottili delle schede del 2.1). */
val LocalStileGrafico = staticCompositionLocalOf { StileGrafico.NORDICO }

/**
 * Il tema comune alle due app. Le scelte che dipendono dalla piattaforma - da
 * dove arriva il colore, come si sa se il sistema e' scuro, quali file di font
 * caricare - restano a chi chiama; qui si mettono insieme.
 *
 * [schemaDiSistema] e' lo schema Material You del telefono, se scelto: se ne
 * tiene l'accento e si rimettono le superfici dello stile.
 *
 * AMOLED: solo lo sfondo va a nero pieno. Le schede restano un tono sopra,
 * altrimenti sparirebbero dentro la pagina.
 */
@Composable
fun TemaBase(
    scuro: Boolean,
    seme: Color = SEME_PREDEFINITO,
    amoled: Boolean = false,
    schemaDiSistema: ColorScheme? = null,
    palette: PaletteSoldi = PaletteSoldi.NORDICO,
    stile: StileGrafico = StileGrafico.NORDICO,
    caratteri: CaratteriStile = CaratteriStile(),
    content: @Composable () -> Unit,
) {
    var colori = schemaDiSistema?.let { conSuperficiDi(stile, it, scuro) } ?: schemaPer(stile, seme, scuro)
    if (amoled) colori = colori.copy(background = Color.Black, surface = Color.Black, surfaceDim = Color.Black)
    CompositionLocalProvider(
        LocalColoriSoldi provides palette.colori(scuro),
        LocalStileGrafico provides stile,
    ) {
        MaterialTheme(colorScheme = colori, shapes = formePer(stile), typography = tipografiaPer(stile, caratteri), content = content)
    }
}
