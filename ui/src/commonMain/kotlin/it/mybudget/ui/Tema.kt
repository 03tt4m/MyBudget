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
import androidx.compose.ui.unit.dp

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

/** Il colore di partenza quando non se ne sceglie uno: il blu dell'app Android. */
val SEME_PREDEFINITO = Color(0xFF3F5BA9)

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
    val g = schemaDa(SEME_PREDEFINITO, scuro)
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
    VERDE_ROSSO(
        "Verde e rosso", "Il classico: verde entra, rosso esce.",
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
    medium = RoundedCornerShape(14.dp),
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

/**
 * Il tema comune alle due app. Le scelte che dipendono dalla piattaforma - da
 * dove arriva il colore, come si sa se il sistema e' scuro - restano a chi
 * chiama; qui si mettono insieme.
 *
 * [schemaDiSistema] e' lo schema Material You del telefono, se scelto: se ne
 * tiene l'accento e si rimettono i grigi dell'app.
 *
 * AMOLED: solo lo sfondo va a nero pieno. Le schede restano il grigio scuro che
 * erano, altrimenti sparirebbero dentro la pagina.
 */
@Composable
fun TemaBase(
    scuro: Boolean,
    seme: Color = SEME_PREDEFINITO,
    amoled: Boolean = false,
    schemaDiSistema: ColorScheme? = null,
    palette: PaletteSoldi = PaletteSoldi.VERDE_ROSSO,
    content: @Composable () -> Unit,
) {
    var colori = schemaDiSistema?.let { conSfondiGrigi(it, scuro) } ?: schemaDa(seme, scuro)
    if (amoled) colori = colori.copy(background = Color.Black, surface = Color.Black)
    CompositionLocalProvider(LocalColoriSoldi provides palette.colori(scuro)) {
        MaterialTheme(colorScheme = colori, shapes = FormeMyBudget, typography = TipografiaMyBudget, content = content)
    }
}
