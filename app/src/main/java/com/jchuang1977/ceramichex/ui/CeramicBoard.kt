package com.jchuang1977.ceramichex.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.jchuang1977.ceramichex.R
import com.jchuang1977.ceramichex.game.CAPACITY
import com.jchuang1977.ceramichex.game.CeramicGame
import com.jchuang1977.ceramichex.game.GameState
import com.jchuang1977.ceramichex.game.Glaze
import com.jchuang1977.ceramichex.game.SIDE_COUNT
import com.jchuang1977.ceramichex.game.TilePosition
import kotlin.math.cos
import kotlin.math.sin

private val glazeColors = listOf(
    Color(0xFF72AA94), Color(0xFFCF8068), Color(0xFF778CB4), Color(0xFFD1A85E), Color(0xFFAB819F),
)
private val glazeShadows = listOf(
    Color(0xFF2F5A4D), Color(0xFF773D2D), Color(0xFF34496E), Color(0xFF76531D), Color(0xFF653E60),
)

@Composable
internal fun CeramicBoard(
    game: GameState,
    preview: Boolean,
    flash: () -> Float,
    modifier: Modifier = Modifier,
) {
    val angle by animateFloatAsState(game.turns * 60f, tween(108), label = "Board rotation")
    val topToClockwise = (0 until SIDE_COUNT).map { game.stacks[game.sideFor(it)].size }
    val description = if (topToClockwise.all { it == 0 }) stringResource(R.string.board_empty)
    else stringResource(R.string.board_state, topToClockwise.joinToString("、"))
    val firstTime = game.incoming.minOfOrNull { it.ticksLeft }
    val firstTiles = game.incoming.filter { it.ticksLeft == firstTime }
    val matching = remember(game.stacks, game.turns, firstTiles.map { it.lane to it.glaze }, preview) {
        if (preview) CeramicGame.previewMatches(game) else emptySet()
    }

    Canvas(modifier.semantics { contentDescription = description }) {
        val half = size.minDimension * 0.49f
        if (half <= 0f) return@Canvas
        val origin = center
        val core = half * 0.238f
        val pitch = half * 0.086f
        val rim = core + (CAPACITY + 0.36f) * pitch
        val start = half * 0.9f
        drawKiln(origin, half, core, rim, start, flash())

        if (preview) {
            for (tile in firstTiles) {
                val side = game.sideFor(tile.lane)
                val layer = game.stacks[side].size
                val direction = vector(tile.lane * 60f - 90f)
                val radial = core + (layer + 0.74f) * pitch
                val matches = TilePosition(side, layer) in matching
                drawTile(origin, direction, radial, half, pitch, tile.glaze, ghost = true, marked = matches)
            }
        }

        drawCore(origin, core, angle)
        game.stacks.forEachIndexed { side, stack ->
            val direction = vector(side * 60f - 90f + angle)
            stack.forEachIndexed { layer, glaze ->
                val marked = TilePosition(side, layer) in matching
                val radial = core + (layer + 0.74f) * pitch
                drawTile(origin, direction, radial, half, pitch, glaze, marked = marked)
            }
            if (stack.size >= CAPACITY) {
                val tangent = Offset(-direction.y, direction.x)
                val stripe = origin + direction * rim
                drawLine(Terracotta, stripe - tangent * half * 0.18f,
                    stripe + tangent * half * 0.18f, half * 0.017f, StrokeCap.Round)
            }
        }

        for (tile in game.incoming.asReversed()) {
            val side = game.sideFor(tile.lane)
            val target = core + (game.stacks[side].size + 0.74f) * pitch
            val radius = target + (start - target) * tile.ticksLeft / tile.travelTicks
            drawTile(origin, vector(tile.lane * 60f - 90f), radius, half, pitch, tile.glaze)
        }
    }
}

private fun DrawScope.drawKiln(
    origin: Offset,
    half: Float,
    core: Float,
    rim: Float,
    start: Float,
    flash: Float,
) {
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFFF9F2DF), Kiln, Paper), origin, half),
        radius = half,
        center = origin,
    )
    drawCircle(Bisque.copy(alpha = 0.46f), radius = half * 0.91f, center = origin, style = Stroke(half * 0.004f))
    drawCircle(Bisque.copy(alpha = 0.25f), radius = half * 0.96f, center = origin, style = Stroke(half * 0.004f))
    for (lane in 0 until SIDE_COUNT) {
        val normal = vector(lane * 60f - 90f)
        val tangent = Offset(-normal.y, normal.x)
        drawLine(Bisque.copy(alpha = 0.67f), origin + normal * core, origin + normal * start,
            half * 0.005f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(half * 0.018f, half * 0.018f)))
        val mark = origin + normal * (start + half * 0.032f)
        drawLine(MutedInk.copy(alpha = 0.55f), mark - tangent * half * 0.027f,
            mark + tangent * half * 0.027f, half * 0.007f, StrokeCap.Round)
    }
    drawPath(hexagon(origin, rim * 1.1547f, 0f), Terracotta.copy(alpha = 0.48f), style = Stroke(
        half * 0.006f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(half * 0.021f, half * 0.023f)),
    ))
    if (flash > 0f) {
        drawCircle(Teal.copy(alpha = flash * 0.35f), radius = core + (rim - core) * (1f - flash),
            center = origin, style = Stroke(half * 0.025f * flash))
    }
}

private fun DrawScope.drawCore(origin: Offset, core: Float, angle: Float) {
    val radius = core * 1.14f
    val outer = hexagon(origin + Offset(0f, core * 0.08f), radius * 1.06f, angle)
    drawPath(outer, Bisque)
    drawPath(hexagon(origin, radius, angle), Color(0xFFDBCAA9))
    drawPath(hexagon(origin, radius * 0.94f, angle),
        Brush.linearGradient(listOf(Color(0xFFFFF4D8), Color(0xFFE0CCA4)),
            origin - Offset(core, core), origin + Offset(core, core)))
    drawPath(hexagon(origin, radius * 0.79f, angle), Bisque, style = Stroke(core * 0.018f))
    drawPath(hexagon(origin, radius * 0.47f, angle), Teal.copy(alpha = 0.82f), style = Stroke(core * 0.025f))
    drawPath(hexagon(origin, radius * 0.30f, angle), Teal)
    drawCircle(Highlight, core * 0.067f, origin)
    for (side in 0 until SIDE_COUNT) {
        val point = origin + vector(side * 60f + angle - 90f) * core * 0.63f
        drawCircle(MutedInk.copy(alpha = 0.49f), core * 0.034f, point)
    }
}

private fun DrawScope.drawTile(
    origin: Offset,
    normal: Offset,
    radial: Float,
    half: Float,
    pitch: Float,
    glaze: Glaze,
    ghost: Boolean = false,
    marked: Boolean = false,
) {
    val tangent = Offset(-normal.y, normal.x)
    val tileCenter = origin + normal * radial
    val width = (radial * 0.43f).coerceAtMost(half * 0.26f)
    val height = pitch * 0.34f
    val edge = glazeShadows[glaze.ordinal]
    val color = glazeColors[glaze.ordinal]
    val top = tileCenter + normal * height
    val bottom = tileCenter - normal * height
    val silhouette = Path().apply {
        moveTo((bottom - tangent * width * 0.87f).x, (bottom - tangent * width * 0.87f).y)
        val bottomRight = bottom + tangent * width * 0.87f
        val topRight = top + tangent * width
        val topLeft = top - tangent * width
        lineTo(bottomRight.x, bottomRight.y)
        lineTo(topRight.x, topRight.y)
        lineTo(topLeft.x, topLeft.y)
        close()
    }
    drawPath(silhouette, color.copy(alpha = if (ghost) 0.19f else 1f))
    drawPath(silhouette, when {
        marked -> if (ghost) Teal else Highlight
        ghost -> edge.copy(alpha = 0.54f)
        else -> edge
    }, style = Stroke(if (marked) half * 0.012f else half * 0.006f))
    if (ghost) return

    drawLine(Color.White.copy(alpha = 0.37f), top - tangent * width * 0.80f - normal * height * 0.24f,
        top + tangent * width * 0.80f - normal * height * 0.24f, half * 0.004f, StrokeCap.Round)
    for (mark in -1..1) {
        val point = tileCenter + tangent * (mark * width * 0.34f)
        val ink = edge.copy(alpha = 0.83f)
        val line = half * 0.007f
        when (glaze) {
            Glaze.JADE -> drawLine(ink, point - tangent * height * 0.43f - normal * height * 0.36f,
                point + tangent * height * 0.43f + normal * height * 0.36f, line, StrokeCap.Round)
            Glaze.CORAL -> drawCircle(ink, line, point)
            Glaze.INDIGO -> drawLine(ink, point - tangent * height * 0.47f,
                point + tangent * height * 0.47f, line, StrokeCap.Round)
            Glaze.OCHRE -> drawLine(ink, point - normal * height * 0.41f,
                point + normal * height * 0.41f, line, StrokeCap.Round)
            Glaze.PLUM -> {
                drawCircle(ink, line * 1.17f, point, style = Stroke(line * 0.56f))
                drawCircle(ink, line * 0.40f, point)
            }
        }
    }
}

private fun vector(degrees: Float): Offset {
    val radians = Math.toRadians(degrees.toDouble())
    return Offset(cos(radians).toFloat(), sin(radians).toFloat())
}

private fun hexagon(origin: Offset, radius: Float, angle: Float) = Path().apply {
    for (vertex in 0 until SIDE_COUNT) {
        val point = origin + vector(vertex * 60f - 120f + angle) * radius
        if (vertex == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
    }
    close()
}
