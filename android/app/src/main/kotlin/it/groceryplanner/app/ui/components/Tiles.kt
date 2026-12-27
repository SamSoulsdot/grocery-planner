package it.groceryplanner.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.groceryplanner.app.ui.theme.Glaze
import it.groceryplanner.app.ui.theme.LocalGlaze
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Una fila di piastrelle dipinte, come sopra il piano della cucina. È solo decorazione. */
@Composable
fun TileBand(modifier: Modifier = Modifier, rows: Int = 1, side: Dp = 44.dp) {
    val glaze = LocalGlaze.current
    Canvas(modifier.fillMaxWidth().height(side * rows)) {
        // Un numero intero di piastrelle: nessuna resta tagliata sul bordo.
        val columns = ceil(size.width / side.toPx()).roundToInt().coerceAtLeast(1)
        val width = size.width / columns
        val height = size.height / rows
        clipRect {
            for (row in 0 until rows) for (column in 0 until columns) translate(column * width, row * height) { tile(Size(width, height), glaze) }
        }
    }
}

/**
 * Fiore a otto petali con un quarto di cerchio a ogni angolo: accostate, quattro piastrelle
 * completano un cerchio, come nei pavimenti di maiolica.
 */
private fun DrawScope.tile(tile: Size, glaze: Glaze) {
    val gap = 0.75.dp.toPx()
    val center = Offset(tile.width / 2, tile.height / 2)
    val unit = minOf(tile.width, tile.height)
    drawRoundRect(glaze.tileWhite, Offset(gap, gap), Size(tile.width - gap * 2, tile.height - gap * 2), CornerRadius(2.dp.toPx()))
    clipRect(gap, gap, tile.width - gap, tile.height - gap) {
        for (corner in listOf(Offset.Zero, Offset(tile.width, 0f), Offset(0f, tile.height), Offset(tile.width, tile.height))) {
            drawCircle(glaze.tileBlue, unit * 0.27f, corner)
            drawCircle(glaze.tileWhite, unit * 0.205f, corner)
            drawCircle(glaze.lemon, unit * 0.13f, corner)
        }
    }
    val petal = petal(center, unit)
    val leaf = petal(center, unit * 0.74f)
    for (turn in 0 until 4) {
        rotate(turn * 90f, center) { drawPath(petal, glaze.tileBlue) }
        rotate(45f + turn * 90f, center) { drawPath(leaf, glaze.tileLeaf) }
    }
    drawCircle(glaze.tileWhite, unit * 0.115f, center)
    drawCircle(glaze.lemon, unit * 0.08f, center)
    drawCircle(glaze.tileBlue, unit * 0.115f, center, style = Stroke(unit * 0.022f))
}

private fun petal(center: Offset, unit: Float) = Path().apply {
    val tip = center.y - unit * 0.47f
    val base = center.y - unit * 0.09f
    val belly = unit * 0.15f
    moveTo(center.x, base)
    quadraticTo(center.x - belly, (tip + base) / 2, center.x, tip)
    quadraticTo(center.x + belly, (tip + base) / 2, center.x, base)
    close()
}
