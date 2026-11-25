package it.mybudget.next

import it.mybudget.ui.*

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import it.mybudget.ui.COLORI
import it.mybudget.ui.coloreDaHex
import it.mybudget.ui.schemaDa
import kotlin.test.Test
import kotlin.test.assertTrue

/** Niente viola: gli sfondi sono grigi neutri e nessuna palette ha tonalità violette. */
class ColoriTest {
    private fun hsb(c: Color): FloatArray {
        val argb = c.toArgb()
        return java.awt.Color.RGBtoHSB((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF, null)
    }

    private fun eViolaOMagenta(c: Color): Boolean {
        val (h, s) = hsb(c).let { it[0] * 360f to it[1] }
        return s > 0.2f && h in 255f..335f
    }

    @Test
    fun `sfondi e superfici sono grigi neutri in chiaro e in scuro`() {
        val semi = PreferenzeDesktop.COLORI.mapNotNull { coloreDaHex(it.hex) } + Color(0xFF0078D4)
        for (seme in semi) for (scuro in listOf(false, true)) {
            val s = schemaDa(seme, scuro)
            val neutri = mapOf(
                "background" to s.background, "surface" to s.surface, "surfaceVariant" to s.surfaceVariant,
                "onSurface" to s.onSurface, "onSurfaceVariant" to s.onSurfaceVariant,
                "outline" to s.outline, "outlineVariant" to s.outlineVariant,
                "surfaceContainer" to s.surfaceContainer, "surfaceContainerHigh" to s.surfaceContainerHigh,
                "surfaceContainerHighest" to s.surfaceContainerHighest, "surfaceContainerLow" to s.surfaceContainerLow,
                "inverseSurface" to s.inverseSurface,
            )
            for ((nome, colore) in neutri) {
                assertTrue(hsb(colore)[1] < 0.05f, "$nome non è grigio (seme $seme, scuro=$scuro)")
            }
        }
    }

    @Test
    fun `lo sfondo chiaro e' un grigio, non il bianco`() {
        val s = schemaDa(Color(0xFF0078D4), scuro = false)
        val luminosita = hsb(s.background)[2]
        assertTrue(luminosita in 0.85f..0.97f, "sfondo troppo bianco o troppo scuro: $luminosita")
    }

    @Test
    fun `nessuna palette contiene viola o magenta`() {
        val tutte = COLORI.mapNotNull { coloreDaHex(it) } + PreferenzeDesktop.COLORI.mapNotNull { coloreDaHex(it.hex) }
        tutte.forEach { assertTrue(!eViolaOMagenta(it), "colore violetto in palette: $it") }
    }
}
