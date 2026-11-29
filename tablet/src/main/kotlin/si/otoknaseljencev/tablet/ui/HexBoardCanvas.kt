package si.otoknaseljencev.tablet.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.BuildingType
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.PortType
import si.otoknaseljencev.shared.model.TileType
import si.otoknaseljencev.shared.protocol.ValidBuildTargets
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

@Composable
fun HexBoardCanvas(
    state: GameState,
    validTargets: ValidBuildTargets,
    onVertexTap: (Int) -> Unit,
    onEdgeTap: (Int) -> Unit,
    onTileTap: (HexCoord) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val pulseTransition = rememberInfiniteTransition(label = "target_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val rolledFlash = remember { Animatable(0f) }
    val rolledNumber = state.lastDiceRoll?.takeIf { it.sum != 7 }?.sum
    LaunchedEffect(state.lastDiceRoll?.rollSequence) {
        val roll = state.lastDiceRoll ?: return@LaunchedEffect
        rolledFlash.snapTo(0f)
        if (roll.sum != 7) {
            delay(450L)
            repeat(3) {
                rolledFlash.animateTo(1f, animationSpec = tween(210))
                rolledFlash.animateTo(0f, animationSpec = tween(210))
            }
        }
    }

    Canvas(
        modifier = modifier.pointerInput(validTargets, canvasSize) {
            detectTapGestures { tapOffset ->
                if (canvasSize.width == 0 || canvasSize.height == 0) return@detectTapGestures
                val hexSizePx = computeHexSizePx(canvasSize.width.toFloat(), canvasSize.height.toFloat())
                val centerX = canvasSize.width / 2f
                val centerY = canvasSize.height / 2f
                val ux = ((tapOffset.x - centerX) / hexSizePx).toDouble()
                val uy = ((tapOffset.y - centerY) / hexSizePx).toDouble()

                if (validTargets.vertices.isNotEmpty()) {
                    val nearestVertex = validTargets.vertices
                        .mapNotNull { vId -> BoardTopology.vertices[vId] }
                        .minByOrNull { v -> hypot(v.x - ux, v.y - uy) }
                    if (nearestVertex != null && hypot(nearestVertex.x - ux, nearestVertex.y - uy) <= 0.55) {
                        onVertexTap(nearestVertex.id)
                        return@detectTapGestures
                    }
                }

                if (validTargets.edges.isNotEmpty()) {
                    val nearestEdge = validTargets.edges
                        .mapNotNull { eId -> BoardTopology.edges[eId] }
                        .minByOrNull { e ->
                            val v1 = BoardTopology.vertices.getValue(e.v1)
                            val v2 = BoardTopology.vertices.getValue(e.v2)
                            pointToSegmentDist(ux, uy, v1.x, v1.y, v2.x, v2.y)
                        }
                    if (nearestEdge != null) {
                        val v1 = BoardTopology.vertices.getValue(nearestEdge.v1)
                        val v2 = BoardTopology.vertices.getValue(nearestEdge.v2)
                        if (pointToSegmentDist(ux, uy, v1.x, v1.y, v2.x, v2.y) <= 0.45) {
                            onEdgeTap(nearestEdge.id)
                            return@detectTapGestures
                        }
                    }
                }

                if (validTargets.tiles.isNotEmpty()) {
                    val nearestTile = validTargets.tiles.minByOrNull { coord ->
                        val (tx, ty) = coord.toPixel(1.0)
                        hypot(tx - ux, ty - uy)
                    }
                    if (nearestTile != null) {
                        val (tx, ty) = nearestTile.toPixel(1.0)
                        if (hypot(tx - ux, ty - uy) <= 0.9) {
                            onTileTap(nearestTile)
                        }
                    }
                }
            }
        }
    ) {
        canvasSize = IntSize(size.width.toInt(), size.height.toInt())
        val hexSizePx = computeHexSizePx(size.width, size.height)
        val center = Offset(size.width / 2f, size.height / 2f)

        fun toScreen(ux: Double, uy: Double): Offset =
            Offset(center.x + (ux * hexSizePx).toFloat(), center.y + (uy * hexSizePx).toFloat())

        // Ocean backdrop glow
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF145277), Color(0xFF0A2438)),
                center = center,
                radius = min(size.width, size.height) * 0.65f
            )
        )

        // Coastline sand halo behind tiles
        for (tile in state.tiles) {
            val path = buildHexPath(tile.coord, hexSizePx * 1.07f, center)
            drawPath(path, color = Color(0xFFD6B97A).copy(alpha = 0.55f))
        }

        // 1. Tiles
        for (tile in state.tiles) {
            val hexPath = buildHexPath(tile.coord, hexSizePx * 0.97f, center)
            drawPath(hexPath, color = tileFillColor(tile.type))
            drawPath(
                hexPath,
                color = Color(0xFF1A2833).copy(alpha = 0.7f),
                style = Stroke(width = 2.5f)
            )
            val (tx, ty) = tile.coord.toPixel(1.0)
            val tileCenter = toScreen(tx, ty)
            drawTerrainAccent(tile.type, tileCenter, hexSizePx)

            // Rolled number flash highlight
            val flashAlpha = rolledFlash.value
            val isRolledTile = rolledNumber != null &&
                tile.numberToken == rolledNumber &&
                tile.coord != state.robber.tileCoord
            if (isRolledTile && flashAlpha > 0.01f) {
                drawPath(
                    hexPath,
                    color = Color(0xFFFFEE58).copy(alpha = 0.42f * flashAlpha)
                )
                drawPath(
                    buildHexPath(tile.coord, hexSizePx * 0.91f, center),
                    color = Color(0xFFFFF59D).copy(alpha = 0.95f * flashAlpha),
                    style = Stroke(width = 7f)
                )
            }

            // Valid robber highlight
            if (tile.coord in validTargets.tiles) {
                val targetPath = buildHexPath(tile.coord, hexSizePx * 0.90f, center)
                drawPath(
                    targetPath,
                    color = Color(0xFFFFD54F).copy(alpha = pulse),
                    style = Stroke(width = 6f)
                )
            }

            // Number token
            tile.numberToken?.let { number ->
                val isRobbed = state.robber.tileCoord == tile.coord
                if (isRolledTile && flashAlpha > 0.01f) {
                    drawCircle(
                        color = Color(0xFFFFF59D).copy(alpha = 0.85f * flashAlpha),
                        radius = hexSizePx * (0.32f + 0.08f * flashAlpha),
                        center = tileCenter,
                        style = Stroke(width = 4.5f)
                    )
                }
                drawNumberToken(
                    center = tileCenter,
                    number = number,
                    radius = hexSizePx * 0.30f,
                    dimmed = isRobbed,
                    textMeasurer = textMeasurer
                )
            }
        }

        // 2. Harbors
        for (port in state.ports) {
            val edge = BoardTopology.edges[port.edgeId] ?: continue
            val v1 = BoardTopology.vertices.getValue(edge.v1)
            val v2 = BoardTopology.vertices.getValue(edge.v2)
            val p1 = toScreen(v1.x, v1.y)
            val p2 = toScreen(v2.x, v2.y)
            val mid = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)
            val outVec = mid - center
            val outLen = hypot(outVec.x.toDouble(), outVec.y.toDouble()).toFloat().coerceAtLeast(1f)
            val badgePos = mid + Offset(outVec.x / outLen, outVec.y / outLen) * (hexSizePx * 0.64f)

            drawLine(Color(0xFF8D6E63), p1, badgePos, strokeWidth = 4f)
            drawLine(Color(0xFF8D6E63), p2, badgePos, strokeWidth = 4f)

            val badgeRadius = hexSizePx * 0.30f
            drawCircle(color = portBadgeColor(port.type), radius = badgeRadius, center = badgePos)
            drawCircle(
                color = Color(0xFFF6E7C1),
                radius = badgeRadius,
                center = badgePos,
                style = Stroke(width = 2.5f)
            )
            val shortLabel = when (port.type) {
                PortType.SPLOSNO_3_1 -> "3:1"
                PortType.LES_2_1 -> "2:1\nLes"
                PortType.GLINA_2_1 -> "2:1\nGlina"
                PortType.VOLNA_2_1 -> "2:1\nVolna"
                PortType.ZITO_2_1 -> "2:1\nŽito"
                PortType.RUDA_2_1 -> "2:1\nRuda"
            }
            val layout = textMeasurer.measure(
                text = shortLabel,
                style = TextStyle(
                    color = Color.White,
                    fontSize = (hexSizePx * 0.16f).coerceIn(8f, 13f).sp,
                    fontWeight = FontWeight.Bold
                )
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    badgePos.x - layout.size.width / 2f,
                    badgePos.y - layout.size.height / 2f
                )
            )
        }

        // 3. Valid Edge Targets
        for (edgeId in validTargets.edges) {
            val edge = BoardTopology.edges[edgeId] ?: continue
            val v1 = BoardTopology.vertices.getValue(edge.v1)
            val v2 = BoardTopology.vertices.getValue(edge.v2)
            drawLine(
                color = Color(0xFFFFE082).copy(alpha = pulse),
                start = toScreen(v1.x, v1.y),
                end = toScreen(v2.x, v2.y),
                strokeWidth = hexSizePx * 0.16f,
                cap = StrokeCap.Round
            )
        }

        // 4. Placed Roads
        for (road in state.roads) {
            val edge = BoardTopology.edges[road.edgeId] ?: continue
            val v1 = BoardTopology.vertices.getValue(edge.v1)
            val v2 = BoardTopology.vertices.getValue(edge.v2)
            val p1 = toScreen(v1.x, v1.y)
            val p2 = toScreen(v2.x, v2.y)
            val color = state.players[road.playerId]?.barva?.colorHex?.let { Color(it) } ?: Color.Gray
            drawLine(Color.Black.copy(alpha = 0.7f), p1, p2, strokeWidth = hexSizePx * 0.17f, cap = StrokeCap.Round)
            drawLine(color, p1, p2, strokeWidth = hexSizePx * 0.115f, cap = StrokeCap.Round)
        }

        // 5. Valid Vertex Targets
        for (vId in validTargets.vertices) {
            val v = BoardTopology.vertices[vId] ?: continue
            val pos = toScreen(v.x, v.y)
            drawCircle(
                color = Color(0xFFFFD54F).copy(alpha = 0.45f * pulse),
                radius = hexSizePx * 0.25f,
                center = pos
            )
            drawCircle(
                color = Color(0xFFFFF59D).copy(alpha = pulse),
                radius = hexSizePx * 0.15f,
                center = pos,
                style = Stroke(width = 3f)
            )
        }

        // 6. Placed Buildings (Settlements & Cities)
        for (building in state.buildings) {
            val v = BoardTopology.vertices[building.vertexId] ?: continue
            val pos = toScreen(v.x, v.y)
            val color = state.players[building.playerId]?.barva?.colorHex?.let { Color(it) } ?: Color.Gray
            if (building.type == BuildingType.NASELJE) {
                drawSettlement(pos, hexSizePx * 0.19f, color)
            } else {
                drawCity(pos, hexSizePx * 0.23f, color)
            }
        }

        // 7. Robber Figure
        val (rx, ry) = state.robber.tileCoord.toPixel(1.0)
        val robberCenter = toScreen(rx, ry) + Offset(hexSizePx * 0.22f, -hexSizePx * 0.08f)
        drawRobberPawn(robberCenter, hexSizePx * 0.24f)
    }
}

private fun computeHexSizePx(width: Float, height: Float): Float =
    min(width / 9.85f, height / 9.15f)

private fun buildHexPath(coord: HexCoord, hexSizePx: Float, center: Offset): Path {
    val (cx, cy) = coord.toPixel(hexSizePx.toDouble())
    return Path().apply {
        for (i in 0 until 6) {
            val (dx, dy) = coord.cornerOffset(i, hexSizePx.toDouble())
            val px = center.x + (cx + dx).toFloat()
            val py = center.y + (cy + dy).toFloat()
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }
}

private fun tileFillColor(type: TileType): Color = when (type) {
    TileType.GOZD -> Color(0xFF2D6A4F)
    TileType.HRIB -> Color(0xFFB55239)
    TileType.PASNIK -> Color(0xFF74C655)
    TileType.NJIVA -> Color(0xFFE0A82E)
    TileType.GORA -> Color(0xFF6B7280)
    TileType.PUSCAVA -> Color(0xFFD9C08B)
}

private fun portBadgeColor(type: PortType): Color = when (type) {
    PortType.SPLOSNO_3_1 -> Color(0xFF37474F)
    PortType.LES_2_1 -> Color(0xFF2D6A4F)
    PortType.GLINA_2_1 -> Color(0xFFB55239)
    PortType.VOLNA_2_1 -> Color(0xFF558B2F)
    PortType.ZITO_2_1 -> Color(0xFFC48B14)
    PortType.RUDA_2_1 -> Color(0xFF546E7A)
}

private fun DrawScope.drawTerrainAccent(type: TileType, center: Offset, hexSizePx: Float) {
    val accent = Color.White.copy(alpha = 0.16f)
    when (type) {
        TileType.GORA -> {
            val peak = Path().apply {
                moveTo(center.x - hexSizePx * 0.42f, center.y + hexSizePx * 0.25f)
                lineTo(center.x - hexSizePx * 0.10f, center.y - hexSizePx * 0.42f)
                lineTo(center.x + hexSizePx * 0.12f, center.y - hexSizePx * 0.05f)
                lineTo(center.x + hexSizePx * 0.28f, center.y - hexSizePx * 0.30f)
                lineTo(center.x + hexSizePx * 0.45f, center.y + hexSizePx * 0.25f)
                close()
            }
            drawPath(peak, color = accent)
        }
        TileType.GOZD -> {
            val treeOffsets = listOf(
                Offset(-hexSizePx * 0.34f, -hexSizePx * 0.18f),
                Offset(hexSizePx * 0.32f, -hexSizePx * 0.16f),
                Offset(0f, -hexSizePx * 0.44f)
            )
            for (off in treeOffsets) {
                val p = center + off
                val tri = Path().apply {
                    moveTo(p.x, p.y - hexSizePx * 0.16f)
                    lineTo(p.x - hexSizePx * 0.12f, p.y + hexSizePx * 0.10f)
                    lineTo(p.x + hexSizePx * 0.12f, p.y + hexSizePx * 0.10f)
                    close()
                }
                drawPath(tri, color = accent)
            }
        }
        TileType.NJIVA -> {
            for (i in -2..2) {
                val x = center.x + i * hexSizePx * 0.16f
                drawLine(
                    color = accent,
                    start = Offset(x, center.y - hexSizePx * 0.45f),
                    end = Offset(x, center.y + hexSizePx * 0.45f),
                    strokeWidth = 3f
                )
            }
        }
        TileType.HRIB -> {
            drawArc(
                color = accent,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(center.x - hexSizePx * 0.45f, center.y - hexSizePx * 0.1f),
                size = Size(hexSizePx * 0.9f, hexSizePx * 0.6f)
            )
        }
        TileType.PASNIK -> {
            drawCircle(accent, radius = hexSizePx * 0.12f, center = center + Offset(-hexSizePx * 0.35f, -hexSizePx * 0.22f))
            drawCircle(accent, radius = hexSizePx * 0.10f, center = center + Offset(hexSizePx * 0.32f, -hexSizePx * 0.28f))
        }
        TileType.PUSCAVA -> {
            drawCircle(Color(0xFF9C7A3C).copy(alpha = 0.25f), radius = hexSizePx * 0.35f, center = center)
        }
    }
}

private fun DrawScope.drawNumberToken(
    center: Offset,
    number: Int,
    radius: Float,
    dimmed: Boolean,
    textMeasurer: TextMeasurer
) {
    drawCircle(
        color = if (dimmed) Color(0xFFBDBDBD) else Color(0xFFF7EED6),
        radius = radius,
        center = center
    )
    drawCircle(
        color = Color(0xFF4E342E),
        radius = radius,
        center = center,
        style = Stroke(width = 2.2f)
    )

    val isHot = number == 6 || number == 8
    val textColor = if (isHot) Color(0xFFC62828) else Color(0xFF212121)
    val layout = textMeasurer.measure(
        text = number.toString(),
        style = TextStyle(
            color = textColor,
            fontSize = (radius * 0.92f).coerceIn(10f, 22f).sp,
            fontWeight = if (isHot) FontWeight.ExtraBold else FontWeight.Bold
        )
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(
            center.x - layout.size.width / 2f,
            center.y - layout.size.height / 2f - radius * 0.14f
        )
    )

    val pips = (6 - abs(7 - number)).coerceAtLeast(1)
    val spacing = radius * 0.24f
    val startX = center.x - ((pips - 1) * spacing) / 2f
    val pipY = center.y + radius * 0.52f
    for (i in 0 until pips) {
        drawCircle(
            color = textColor,
            radius = radius * 0.08f,
            center = Offset(startX + i * spacing, pipY)
        )
    }
}

private fun DrawScope.drawSettlement(center: Offset, r: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - r)
        lineTo(center.x + r * 0.95f, center.y - r * 0.15f)
        lineTo(center.x + r * 0.75f, center.y + r * 0.85f)
        lineTo(center.x - r * 0.75f, center.y + r * 0.85f)
        lineTo(center.x - r * 0.95f, center.y - r * 0.15f)
        close()
    }
    drawPath(path, color = color)
    drawPath(path, color = Color.White, style = Stroke(width = 2.5f, join = StrokeJoin.Round))
}

private fun DrawScope.drawCity(center: Offset, r: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x - r, center.y + r * 0.85f)
        lineTo(center.x - r, center.y - r * 0.2f)
        lineTo(center.x - r * 0.3f, center.y - r * 0.2f)
        lineTo(center.x - r * 0.3f, center.y - r * 0.95f)
        lineTo(center.x + r * 0.35f, center.y - r * 1.2f)
        lineTo(center.x + r, center.y - r * 0.95f)
        lineTo(center.x + r, center.y + r * 0.85f)
        close()
    }
    drawPath(path, color = color)
    drawPath(path, color = Color.White, style = Stroke(width = 2.8f, join = StrokeJoin.Round))
}

private fun DrawScope.drawRobberPawn(center: Offset, r: Float) {
    val body = Path().apply {
        moveTo(center.x - r * 0.65f, center.y + r * 0.9f)
        lineTo(center.x - r * 0.4f, center.y - r * 0.2f)
        lineTo(center.x + r * 0.4f, center.y - r * 0.2f)
        lineTo(center.x + r * 0.65f, center.y + r * 0.9f)
        close()
    }
    drawPath(body, color = Color(0xFF1F242D))
    drawPath(body, color = Color(0xFFE0E0E0), style = Stroke(width = 2f))
    drawCircle(color = Color(0xFF1F242D), radius = r * 0.42f, center = Offset(center.x, center.y - r * 0.55f))
    drawCircle(color = Color(0xFFE0E0E0), radius = r * 0.42f, center = Offset(center.x, center.y - r * 0.55f), style = Stroke(width = 2f))
}

private fun pointToSegmentDist(
    px: Double,
    py: Double,
    x1: Double,
    y1: Double,
    x2: Double,
    y2: Double
): Double {
    val dx = x2 - x1
    val dy = y2 - y1
    val lenSq = dx * dx + dy * dy
    if (lenSq == 0.0) return hypot(px - x1, py - y1)
    val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0.0, 1.0)
    return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
}
