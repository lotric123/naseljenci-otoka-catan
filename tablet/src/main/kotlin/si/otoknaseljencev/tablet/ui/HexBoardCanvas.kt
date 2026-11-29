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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
            val path = buildHexPath(tile.coord, hexSizePx, hexSizePx * 1.07f, center)
            drawPath(path, color = Color(0xFFD6B97A).copy(alpha = 0.55f))
        }

        // 1. Tiles
        for (tile in state.tiles) {
            val hexPath = buildHexPath(tile.coord, hexSizePx, hexSizePx * 0.97f, center)
            drawPath(hexPath, color = tileFillColor(tile.type))
            val (tx, ty) = tile.coord.toPixel(1.0)
            val tileCenter = toScreen(tx, ty)
            clipPath(hexPath) {
                drawTerrainAccent(tile.type, tileCenter, hexSizePx)
            }
            drawPath(
                hexPath,
                color = Color(0xFF1A2833).copy(alpha = 0.7f),
                style = Stroke(width = 2.5f)
            )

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
                    buildHexPath(tile.coord, hexSizePx, hexSizePx * 0.90f, center),
                    color = Color(0xFFFFF59D).copy(alpha = 0.95f * flashAlpha),
                    style = Stroke(width = 7f)
                )
            }

            // Valid robber highlight
            if (tile.coord in validTargets.tiles) {
                drawPath(
                    hexPath,
                    color = Color(0xFFFFD54F).copy(alpha = 0.22f * pulse)
                )
                val targetPath = buildHexPath(tile.coord, hexSizePx, hexSizePx * 0.89f, center)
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

private fun buildHexPath(
    coord: HexCoord,
    gridHexSizePx: Float,
    cornerRadiusPx: Float,
    center: Offset
): Path {
    val (cx, cy) = coord.toPixel(gridHexSizePx.toDouble())
    return Path().apply {
        for (i in 0 until 6) {
            val (dx, dy) = coord.cornerOffset(i, cornerRadiusPx.toDouble())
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
    when (type) {
        TileType.GOZD -> {
            val treeOffsets = listOf(
                Offset(0f, -hexSizePx * 0.56f),
                Offset(-hexSizePx * 0.48f, -hexSizePx * 0.24f),
                Offset(hexSizePx * 0.48f, -hexSizePx * 0.24f),
                Offset(-hexSizePx * 0.46f, hexSizePx * 0.30f),
                Offset(hexSizePx * 0.46f, hexSizePx * 0.30f),
                Offset(0f, hexSizePx * 0.56f)
            )
            val trunkW = hexSizePx * 0.055f
            val trunkH = hexSizePx * 0.09f
            for (off in treeOffsets) {
                val p = center + off
                drawRect(
                    color = Color(0xFF5D4037),
                    topLeft = Offset(p.x - trunkW / 2f, p.y + hexSizePx * 0.06f),
                    size = Size(trunkW, trunkH)
                )
                val lowerCanopy = Path().apply {
                    moveTo(p.x, p.y - hexSizePx * 0.11f)
                    lineTo(p.x - hexSizePx * 0.14f, p.y + hexSizePx * 0.08f)
                    lineTo(p.x + hexSizePx * 0.14f, p.y + hexSizePx * 0.08f)
                    close()
                }
                drawPath(lowerCanopy, color = Color(0xFF1B4332))
                val upperCanopy = Path().apply {
                    moveTo(p.x, p.y - hexSizePx * 0.18f)
                    lineTo(p.x - hexSizePx * 0.105f, p.y - hexSizePx * 0.01f)
                    lineTo(p.x + hexSizePx * 0.105f, p.y - hexSizePx * 0.01f)
                    close()
                }
                drawPath(upperCanopy, color = Color(0xFF52B788))
            }
        }

        TileType.HRIB -> {
            drawArc(
                color = Color(0xFF8C3B27).copy(alpha = 0.48f),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(center.x - hexSizePx * 0.80f, center.y - hexSizePx * 0.05f),
                size = Size(hexSizePx * 1.15f, hexSizePx * 0.85f)
            )
            drawArc(
                color = Color(0xFFC86446).copy(alpha = 0.45f),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(center.x - hexSizePx * 0.28f, center.y - hexSizePx * 0.16f),
                size = Size(hexSizePx * 1.10f, hexSizePx * 0.85f)
            )
            val brickClusters = listOf(
                Offset(0f, -hexSizePx * 0.54f),
                Offset(-hexSizePx * 0.48f, hexSizePx * 0.12f),
                Offset(hexSizePx * 0.48f, hexSizePx * 0.12f),
                Offset(0f, hexSizePx * 0.54f)
            )
            val bw = hexSizePx * 0.13f
            val bh = hexSizePx * 0.065f
            val gap = hexSizePx * 0.015f
            val brickPositions = listOf(
                Offset(-bw - gap * 0.5f, gap * 0.5f),
                Offset(gap * 0.5f, gap * 0.5f),
                Offset(-bw * 0.5f, -bh - gap * 0.5f)
            )
            for (clusterOff in brickClusters) {
                val base = center + clusterOff
                for ((idx, bOff) in brickPositions.withIndex()) {
                    val topLeft = base + bOff
                    val fill = if (idx == 2) Color(0xFFE06D4F) else Color(0xFFD95338)
                    drawRoundRect(
                        color = fill,
                        topLeft = topLeft,
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                    drawRoundRect(
                        color = Color(0xFFF5DFC6),
                        topLeft = topLeft,
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(2f, 2f),
                        style = Stroke(width = 1.6f)
                    )
                }
            }
        }

        TileType.PASNIK -> {
            drawOval(
                color = Color(0xFF8AD66A).copy(alpha = 0.36f),
                topLeft = center + Offset(-hexSizePx * 0.72f, -hexSizePx * 0.55f),
                size = Size(hexSizePx * 0.90f, hexSizePx * 0.55f)
            )
            drawOval(
                color = Color(0xFF8AD66A).copy(alpha = 0.32f),
                topLeft = center + Offset(-hexSizePx * 0.18f, hexSizePx * 0.10f),
                size = Size(hexSizePx * 0.88f, hexSizePx * 0.58f)
            )
            val grassPos = center + Offset(0f, hexSizePx * 0.58f)
            val grassColor = Color(0xFF2E7D32)
            for (dx in listOf(-hexSizePx * 0.14f, 0f, hexSizePx * 0.14f)) {
                val gx = grassPos.x + dx
                val gy = grassPos.y
                drawLine(grassColor, Offset(gx, gy), Offset(gx - hexSizePx * 0.03f, gy - hexSizePx * 0.09f), strokeWidth = 2.4f, cap = StrokeCap.Round)
                drawLine(grassColor, Offset(gx, gy), Offset(gx + hexSizePx * 0.035f, gy - hexSizePx * 0.08f), strokeWidth = 2.4f, cap = StrokeCap.Round)
            }
            val sheepOffsets = listOf(
                Offset(0f, -hexSizePx * 0.56f),
                Offset(-hexSizePx * 0.46f, -hexSizePx * 0.22f),
                Offset(hexSizePx * 0.46f, -hexSizePx * 0.22f),
                Offset(-hexSizePx * 0.42f, hexSizePx * 0.34f),
                Offset(hexSizePx * 0.42f, hexSizePx * 0.34f)
            )
            val rWool = hexSizePx * 0.072f
            for (off in sheepOffsets) {
                val s = center + off
                // Legs
                drawLine(Color(0xFF263238), Offset(s.x - rWool * 0.7f, s.y + rWool * 0.4f), Offset(s.x - rWool * 0.7f, s.y + rWool * 1.35f), strokeWidth = 2.2f, cap = StrokeCap.Round)
                drawLine(Color(0xFF263238), Offset(s.x + rWool * 0.7f, s.y + rWool * 0.4f), Offset(s.x + rWool * 0.7f, s.y + rWool * 1.35f), strokeWidth = 2.2f, cap = StrokeCap.Round)
                // Wool shadow
                drawCircle(Color(0xFFCFD8DC), radius = rWool * 1.05f, center = Offset(s.x, s.y + 1.5f))
                // Fluffy white wool cluster
                drawCircle(Color(0xFFFAFAFA), radius = rWool, center = Offset(s.x - rWool * 0.65f, s.y))
                drawCircle(Color(0xFFFAFAFA), radius = rWool, center = Offset(s.x + rWool * 0.55f, s.y))
                drawCircle(Color(0xFFFAFAFA), radius = rWool * 1.05f, center = Offset(s.x - rWool * 0.05f, s.y - rWool * 0.45f))
                // Dark head
                drawCircle(Color(0xFF263238), radius = rWool * 0.65f, center = Offset(s.x + rWool * 1.1f, s.y - rWool * 0.1f))
            }
        }

        TileType.NJIVA -> {
            val furrowColor = Color(0xFFB87D14).copy(alpha = 0.28f)
            for (i in -3..3) {
                val x = center.x + i * hexSizePx * 0.19f
                drawLine(
                    color = furrowColor,
                    start = Offset(x, center.y - hexSizePx * 0.78f),
                    end = Offset(x, center.y + hexSizePx * 0.78f),
                    strokeWidth = 2.5f
                )
            }
            val wheatOffsets = listOf(
                Offset(0f, -hexSizePx * 0.56f),
                Offset(-hexSizePx * 0.48f, -hexSizePx * 0.20f),
                Offset(hexSizePx * 0.48f, -hexSizePx * 0.20f),
                Offset(-hexSizePx * 0.46f, hexSizePx * 0.32f),
                Offset(hexSizePx * 0.46f, hexSizePx * 0.32f),
                Offset(0f, hexSizePx * 0.56f)
            )
            val stemColor = Color(0xFF8D5B0C)
            val grainColor = Color(0xFFFFF176)
            val grainOutline = Color(0xFFFFE082)
            for (off in wheatOffsets) {
                val w = center + off
                val h = hexSizePx * 0.14f
                drawLine(
                    color = stemColor,
                    start = Offset(w.x, w.y + h),
                    end = Offset(w.x, w.y - h),
                    strokeWidth = 2.6f,
                    cap = StrokeCap.Round
                )
                for (step in -1..1) {
                    val ky = w.y + step * hexSizePx * 0.065f
                    drawOval(
                        color = grainColor,
                        topLeft = Offset(w.x - hexSizePx * 0.085f, ky - hexSizePx * 0.032f),
                        size = Size(hexSizePx * 0.075f, hexSizePx * 0.045f)
                    )
                    drawOval(
                        color = grainColor,
                        topLeft = Offset(w.x + hexSizePx * 0.01f, ky - hexSizePx * 0.032f),
                        size = Size(hexSizePx * 0.075f, hexSizePx * 0.045f)
                    )
                }
                drawOval(
                    color = grainOutline,
                    topLeft = Offset(w.x - hexSizePx * 0.032f, w.y - h - hexSizePx * 0.045f),
                    size = Size(hexSizePx * 0.064f, hexSizePx * 0.075f)
                )
            }
        }

        TileType.GORA -> {
            val peakOffsets = listOf(
                Offset(0f, -hexSizePx * 0.54f),
                Offset(-hexSizePx * 0.48f, -hexSizePx * 0.16f),
                Offset(hexSizePx * 0.48f, -hexSizePx * 0.16f)
            )
            for (off in peakOffsets) {
                val p = center + off
                val pw = hexSizePx * 0.22f
                val ph = hexSizePx * 0.20f
                val leftFace = Path().apply {
                    moveTo(p.x, p.y - ph)
                    lineTo(p.x - pw, p.y + ph * 0.65f)
                    lineTo(p.x, p.y + ph * 0.65f)
                    close()
                }
                val rightFace = Path().apply {
                    moveTo(p.x, p.y - ph)
                    lineTo(p.x + pw, p.y + ph * 0.65f)
                    lineTo(p.x, p.y + ph * 0.65f)
                    close()
                }
                val snowCap = Path().apply {
                    moveTo(p.x, p.y - ph)
                    lineTo(p.x - pw * 0.42f, p.y - ph * 0.25f)
                    lineTo(p.x - pw * 0.14f, p.y - ph * 0.38f)
                    lineTo(p.x + pw * 0.08f, p.y - ph * 0.22f)
                    lineTo(p.x + pw * 0.42f, p.y - ph * 0.28f)
                    close()
                }
                drawPath(leftFace, color = Color(0xFF475569))
                drawPath(rightFace, color = Color(0xFF94A3B8))
                drawPath(snowCap, color = Color(0xFFF8FAFC))
            }
            val oreOffsets = listOf(
                Offset(-hexSizePx * 0.44f, hexSizePx * 0.34f),
                Offset(hexSizePx * 0.44f, hexSizePx * 0.34f),
                Offset(0f, hexSizePx * 0.56f)
            )
            for (off in oreOffsets) {
                val o = center + off
                val r = hexSizePx * 0.12f
                val rock = Path().apply {
                    moveTo(o.x - r, o.y + r * 0.2f)
                    lineTo(o.x - r * 0.45f, o.y - r * 0.85f)
                    lineTo(o.x + r * 0.55f, o.y - r * 0.7f)
                    lineTo(o.x + r, o.y + r * 0.25f)
                    lineTo(o.x + r * 0.2f, o.y + r * 0.85f)
                    lineTo(o.x - r * 0.6f, o.y + r * 0.75f)
                    close()
                }
                val gleam = Path().apply {
                    moveTo(o.x - r * 0.35f, o.y - r * 0.65f)
                    lineTo(o.x + r * 0.40f, o.y - r * 0.50f)
                    lineTo(o.x + r * 0.05f, o.y + r * 0.05f)
                    close()
                }
                drawPath(rock, color = Color(0xFF334155))
                drawPath(rock, color = Color(0xFFCBD5E1), style = Stroke(width = 1.6f))
                drawPath(gleam, color = Color(0xFF93C5FD))
            }
        }

        TileType.PUSCAVA -> {
            val duneUpper = Path().apply {
                moveTo(center.x - hexSizePx * 0.85f, center.y - hexSizePx * 0.28f)
                quadraticTo(
                    center.x - hexSizePx * 0.25f, center.y - hexSizePx * 0.58f,
                    center.x + hexSizePx * 0.20f, center.y - hexSizePx * 0.32f
                )
                quadraticTo(
                    center.x + hexSizePx * 0.55f, center.y - hexSizePx * 0.12f,
                    center.x + hexSizePx * 0.88f, center.y - hexSizePx * 0.36f
                )
            }
            val duneLower = Path().apply {
                moveTo(center.x - hexSizePx * 0.88f, center.y + hexSizePx * 0.36f)
                quadraticTo(
                    center.x - hexSizePx * 0.30f, center.y + hexSizePx * 0.12f,
                    center.x + hexSizePx * 0.15f, center.y + hexSizePx * 0.42f
                )
                quadraticTo(
                    center.x + hexSizePx * 0.55f, center.y + hexSizePx * 0.65f,
                    center.x + hexSizePx * 0.88f, center.y + hexSizePx * 0.30f
                )
            }
            drawPath(duneUpper, color = Color(0xFFC4A262), style = Stroke(width = hexSizePx * 0.09f, cap = StrokeCap.Round))
            drawPath(duneLower, color = Color(0xFFE8D5A7), style = Stroke(width = hexSizePx * 0.08f, cap = StrokeCap.Round))

            val cactusOffsets = listOf(
                Offset(-hexSizePx * 0.46f, -hexSizePx * 0.16f),
                Offset(hexSizePx * 0.44f, hexSizePx * 0.24f),
                Offset(-hexSizePx * 0.16f, hexSizePx * 0.48f)
            )
            for (off in cactusOffsets) {
                val c = center + off
                val strokeW = hexSizePx * 0.045f
                drawLine(
                    color = Color(0xFF4E7A45),
                    start = Offset(c.x, c.y + hexSizePx * 0.11f),
                    end = Offset(c.x, c.y - hexSizePx * 0.11f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFF6FA362),
                    start = Offset(c.x - hexSizePx * 0.075f, c.y - hexSizePx * 0.03f),
                    end = Offset(c.x - hexSizePx * 0.075f, c.y + hexSizePx * 0.03f),
                    strokeWidth = strokeW * 0.75f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFF6FA362),
                    start = Offset(c.x - hexSizePx * 0.075f, c.y + hexSizePx * 0.03f),
                    end = Offset(c.x, c.y + hexSizePx * 0.03f),
                    strokeWidth = strokeW * 0.75f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFF4E7A45),
                    start = Offset(c.x + hexSizePx * 0.075f, c.y - hexSizePx * 0.06f),
                    end = Offset(c.x + hexSizePx * 0.075f, c.y),
                    strokeWidth = strokeW * 0.75f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFF4E7A45),
                    start = Offset(c.x + hexSizePx * 0.075f, c.y),
                    end = Offset(c.x, c.y),
                    strokeWidth = strokeW * 0.75f,
                    cap = StrokeCap.Round
                )
            }
            for (pOff in listOf(Offset(hexSizePx * 0.42f, -hexSizePx * 0.25f), Offset(-hexSizePx * 0.42f, hexSizePx * 0.30f))) {
                drawCircle(Color(0xFF9C7A3C).copy(alpha = 0.55f), radius = hexSizePx * 0.025f, center = center + pOff)
            }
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
