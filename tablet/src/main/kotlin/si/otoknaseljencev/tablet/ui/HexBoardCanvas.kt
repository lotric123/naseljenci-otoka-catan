package si.otoknaseljencev.tablet.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.BuildingType
import si.otoknaseljencev.shared.model.GameState
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.PortType
import si.otoknaseljencev.shared.model.SeatPosition
import si.otoknaseljencev.shared.model.TileType
import si.otoknaseljencev.shared.protocol.ValidBuildTargets
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private data class TileSprites(
    val tiles: Map<TileType, ImageBitmap>,
    val water: ImageBitmap?
)

private fun loadTileSprites(context: Context): TileSprites {
    fun decodeAsset(path: String): ImageBitmap? = runCatching {
        context.assets.open(path).use { stream ->
            BitmapFactory.decodeStream(stream)?.asImageBitmap()
        }
    }.getOrNull()

    val tiles = buildMap {
        for (type in TileType.entries) {
            decodeAsset(BoardProjection.assetPathFor(type))?.let { put(type, it) }
        }
    }
    val water = decodeAsset(BoardProjection.WATER_ASSET_PATH)
    return TileSprites(tiles = tiles, water = water)
}

@Composable
fun HexBoardCanvas(
    state: GameState,
    validTargets: ValidBuildTargets,
    onVertexTap: (Int) -> Unit,
    onEdgeTap: (Int) -> Unit,
    onTileTap: (HexCoord) -> Unit,
    modifier: Modifier = Modifier,
    rotationMode: BoardRotationMode = BoardRotationMode.FOLLOW_PLAYER,
    safeInsets: BoardSafeInsets = BoardSafeInsets()
) {
    val context = LocalContext.current
    val sprites = remember(context) { loadTileSprites(context) }
    val animController = remember(context) { TileAnimationController(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }

    val neededPieces = remember(state.buildings, state.roads, state.players) {
        buildSet {
            add(PieceSpriteKey.Robber)
            for (building in state.buildings) {
                val color = state.players[building.playerId]?.barva ?: continue
                if (building.type == BuildingType.NASELJE) {
                    add(PieceSpriteKey.Settlement(color))
                } else {
                    add(PieceSpriteKey.City(color))
                }
            }
            for (road in state.roads) {
                val color = state.players[road.playerId]?.barva ?: continue
                val edge = BoardTopology.edges[road.edgeId] ?: continue
                val v1 = BoardTopology.vertices[edge.v1] ?: continue
                val v2 = BoardTopology.vertices[edge.v2] ?: continue
                val orientation = BoardProjection.classifyRoadOrientation(v2.x - v1.x, v2.y - v1.y)
                add(PieceSpriteKey.Road(orientation, color))
            }
        }
    }
    val latestNeededPieces by rememberUpdatedState(neededPieces)

    DisposableEffect(lifecycleOwner, animController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            animController.release()
        }
    }

    LaunchedEffect(animController) {
        animController.runLoop(
            isActiveProvider = { isResumed },
            neededPiecesProvider = { latestNeededPieces }
        )
    }

    val textMeasurer = rememberTextMeasurer()
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val activeSeat = state.activePlayerId?.let { state.players[it]?.smerSedenja } ?: SeatPosition.SPODAJ
    val (targetTiltX, targetTiltY) = BoardProjection.targetPerspectiveTilt(activeSeat, rotationMode)
    val tiltX by animateFloatAsState(
        targetValue = targetTiltX,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "board_tilt_x"
    )
    val tiltY by animateFloatAsState(
        targetValue = targetTiltY,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "board_tilt_y"
    )

    var continuousViewFacingDeg by remember {
        mutableFloatStateOf(BoardProjection.targetViewFacing(activeSeat, rotationMode))
    }
    LaunchedEffect(activeSeat, rotationMode) {
        val desiredFacing = BoardProjection.targetViewFacing(activeSeat, rotationMode)
        continuousViewFacingDeg += BoardProjection.shortestRotationDelta(
            continuousViewFacingDeg,
            desiredFacing
        )
    }
    val viewFacingDeg by animateFloatAsState(
        targetValue = continuousViewFacingDeg,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "view_facing_deg"
    )
    val latestInsets by rememberUpdatedState(safeInsets)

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

    Box(modifier = modifier.clipToBounds()) {
        // Static un-tilted ocean backdrop so 3D perspective tilt never exposes empty edges
        Canvas(modifier = Modifier.fillMaxSize()) {
            val (cx, cy) = BoardProjection.computeBoardCenter(size.width, size.height, safeInsets)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF0F4C6C), Color(0xFF081E30)),
                    center = Offset(cx, cy),
                    radius = min(size.width, size.height) * 0.72f
                )
            )
        }

        // Fixed board coordinates with bird's-eye 3D perspective tilt toward the active player
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationX = tiltX
                    rotationY = tiltY
                    cameraDistance = 14f * density
                }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(validTargets, canvasSize) {
                        detectTapGestures { tapOffset ->
                            if (canvasSize.width == 0 || canvasSize.height == 0) return@detectTapGestures
                            val insets = latestInsets
                            val w = canvasSize.width.toFloat()
                            val h = canvasSize.height.toFloat()
                            val hexSizePx = BoardProjection.computeHexSizePx(w, h, 0f, insets)
                            val (centerX, centerY) = BoardProjection.computeBoardCenter(w, h, insets)
                            val (ux, uy) = BoardProjection.screenToBoard(
                                sx = tapOffset.x,
                                sy = tapOffset.y,
                                hexSizePx = hexSizePx,
                                centerX = centerX,
                                centerY = centerY,
                                rotationDeg = 0f
                            )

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
                val hexSizePx = BoardProjection.computeHexSizePx(size.width, size.height, 0f, safeInsets)
                val (centerX, centerY) = BoardProjection.computeBoardCenter(size.width, size.height, safeInsets)
                val center = Offset(centerX, centerY)

                fun toIso(ux: Double, uy: Double): Offset {
                    val (lx, ly) = BoardProjection.boardToLocalIso(ux, uy, hexSizePx, center.x, center.y)
                    return Offset(lx, ly)
                }

                // Observe frameTick inside DrawScope only so animation frames redraw without recomposition
                @Suppress("UNUSED_VARIABLE")
                val animTick = animController.frameTick.value

                val isoSpriteW = hexSizePx * SQRT_3_F
                val isoSpriteH = hexSizePx * 2f * BoardProjection.ISO_SCALE_Y.toFloat()
                val depthPx = hexSizePx * 0.13f
                val baseDstW = isoSpriteW.roundToInt().coerceAtLeast(1)
                val baseDstH = isoSpriteH.roundToInt().coerceAtLeast(1)
                val (seaScaleX, seaScaleY) = BoardProjection.tileSpriteTransformScale(
                    rotationDeg = viewFacingDeg,
                    overlapScale = 1.015f
                )
                val (tileScaleX, tileScaleY) = BoardProjection.tileSpriteTransformScale(
                    rotationDeg = viewFacingDeg,
                    overlapScale = 1.008f
                )

                // 1. Outer isometric sea ring (18 tiles)
                val waterSprite = animController.waterFrame() ?: sprites.water
                for (seaCoord in BoardProjection.seaRingCoords) {
                    val (ux, uy) = seaCoord.toPixel(1.0)
                    val seaCenter = toIso(ux, uy)
                    val seaPath = buildIsoHexPath(seaCoord, hexSizePx, hexSizePx * 1.012f, center)
                    if (waterSprite != null) {
                        clipPath(seaPath) {
                            withTransform({
                                rotate(degrees = viewFacingDeg, pivot = seaCenter)
                                scale(scaleX = seaScaleX, scaleY = seaScaleY, pivot = seaCenter)
                            }) {
                                drawImage(
                                    image = waterSprite,
                                    dstOffset = IntOffset(
                                        (seaCenter.x - baseDstW / 2f).roundToInt(),
                                        (seaCenter.y - baseDstH / 2f).roundToInt()
                                    ),
                                    dstSize = IntSize(baseDstW, baseDstH),
                                    alpha = 0.88f,
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                        }
                    } else {
                        drawPath(seaPath, color = Color(0xFF155E7E).copy(alpha = 0.72f))
                    }
                }

                // Sort land tiles back-to-front in fixed isometric coordinates
                val sortedTiles = state.tiles.sortedWith(
                    compareBy({ it.coord.r }, { it.coord.q })
                )

                // 2a. Island drop shadow beneath raised land cluster
                for (tile in sortedTiles) {
                    val shadowPath = buildIsoHexPath(
                        coord = tile.coord,
                        gridHexSizePx = hexSizePx,
                        cornerRadiusPx = hexSizePx * 1.01f,
                        center = center + Offset(0f, depthPx * 1.15f)
                    )
                    drawPath(shadowPath, color = Color.Black.copy(alpha = 0.34f))
                }

                // 2b. Raised 3D cliff bevel + rotated animated terrain tiles + flash/robber highlights
                val flashAlpha = rolledFlash.value

                for (tile in sortedTiles) {
                    val hexPath = buildIsoHexPath(tile.coord, hexSizePx, hexSizePx, center)

                    drawIsoCliffBevel(
                        coord = tile.coord,
                        gridHexSizePx = hexSizePx,
                        cornerRadiusPx = hexSizePx,
                        center = center,
                        depthPx = depthPx
                    )

                    val (tx, ty) = tile.coord.toPixel(1.0)
                    val tileCenter = toIso(tx, ty)
                    val sprite = animController.tileFrame(tile.type) ?: sprites.tiles[tile.type]
                    if (sprite != null) {
                        clipPath(hexPath) {
                            withTransform({
                                rotate(degrees = viewFacingDeg, pivot = tileCenter)
                                scale(scaleX = tileScaleX, scaleY = tileScaleY, pivot = tileCenter)
                            }) {
                                drawImage(
                                    image = sprite,
                                    dstOffset = IntOffset(
                                        (tileCenter.x - baseDstW / 2f).roundToInt(),
                                        (tileCenter.y - baseDstH / 2f).roundToInt()
                                    ),
                                    dstSize = IntSize(baseDstW, baseDstH),
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                        }
                    } else {
                        drawPath(hexPath, color = tileFillColor(tile.type))
                        clipPath(hexPath) {
                            rotate(degrees = viewFacingDeg, pivot = tileCenter) {
                                drawTerrainAccent(tile.type, tileCenter, hexSizePx)
                            }
                        }
                    }

                    drawPath(
                        hexPath,
                        color = Color(0xFF1A2822).copy(alpha = 0.30f),
                        style = Stroke(width = 1.6f)
                    )

                    val isRolledTile = rolledNumber != null &&
                        tile.numberToken == rolledNumber &&
                        tile.coord != state.robber.tileCoord
                    if (isRolledTile && flashAlpha > 0.01f) {
                        drawPath(
                            hexPath,
                            color = Color(0xFFFFEE58).copy(alpha = 0.38f * flashAlpha)
                        )
                        drawPath(
                            buildIsoHexPath(tile.coord, hexSizePx, hexSizePx * 0.90f, center),
                            color = Color(0xFFFFF59D).copy(alpha = 0.95f * flashAlpha),
                            style = Stroke(width = 6.5f)
                        )
                    }

                    if (tile.coord in validTargets.tiles) {
                        drawPath(
                            hexPath,
                            color = Color(0xFFFFD54F).copy(alpha = 0.24f * pulse)
                        )
                        val targetPath = buildIsoHexPath(tile.coord, hexSizePx, hexSizePx * 0.89f, center)
                        drawPath(
                            targetPath,
                            color = Color(0xFFFFD54F).copy(alpha = pulse),
                            style = Stroke(width = 5.5f)
                        )
                    }
                }

                // 3. Harbors (fixed positions, labels rotated in-place toward active viewer)
                for (port in state.ports) {
                    val edge = BoardTopology.edges[port.edgeId] ?: continue
                    val v1 = BoardTopology.vertices.getValue(edge.v1)
                    val v2 = BoardTopology.vertices.getValue(edge.v2)
                    val midUx = (v1.x + v2.x) / 2.0
                    val midUy = (v1.y + v2.y) / 2.0
                    val outLen = hypot(midUx, midUy).coerceAtLeast(1.0)
                    val badgeUx = midUx + (midUx / outLen) * 0.50
                    val badgeUy = midUy + (midUy / outLen) * 0.50

                    val p1 = toIso(v1.x, v1.y)
                    val p2 = toIso(v2.x, v2.y)
                    val badgePos = toIso(badgeUx, badgeUy)

                    drawLine(Color(0xFF5D4037), p1, badgePos, strokeWidth = 5f, cap = StrokeCap.Round)
                    drawLine(Color(0xFF5D4037), p2, badgePos, strokeWidth = 5f, cap = StrokeCap.Round)
                    drawLine(Color(0xFFA1887F), p1, badgePos, strokeWidth = 2f, cap = StrokeCap.Round)
                    drawLine(Color(0xFFA1887F), p2, badgePos, strokeWidth = 2f, cap = StrokeCap.Round)

                    val badgeRadius = hexSizePx * 0.265f
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.35f),
                        radius = badgeRadius,
                        center = badgePos + Offset(0f, 3f)
                    )
                    drawCircle(color = portBadgeColor(port.type), radius = badgeRadius, center = badgePos)
                    drawCircle(
                        color = Color(0xFFF6E7C1),
                        radius = badgeRadius,
                        center = badgePos,
                        style = Stroke(width = 2.4f)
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
                            fontSize = (hexSizePx * 0.145f).coerceIn(7.5f, 12f).sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    rotate(degrees = viewFacingDeg, pivot = badgePos) {
                        drawText(
                            textLayoutResult = layout,
                            topLeft = Offset(
                                badgePos.x - layout.size.width / 2f,
                                badgePos.y - layout.size.height / 2f
                            )
                        )
                    }
                }

                // 4. Number tokens (fixed positions, digits + pips rotated in-place toward active viewer)
                for (tile in sortedTiles) {
                    val number = tile.numberToken ?: continue
                    val (tx, ty) = tile.coord.toPixel(1.0)
                    val tileCenter = toIso(tx, ty)
                    val isRobbed = state.robber.tileCoord == tile.coord
                    val isRolledTile = rolledNumber != null &&
                        number == rolledNumber &&
                        !isRobbed

                    if (isRolledTile && flashAlpha > 0.01f) {
                        drawCircle(
                            color = Color(0xFFFFF59D).copy(alpha = 0.88f * flashAlpha),
                            radius = hexSizePx * (0.28f + 0.07f * flashAlpha),
                            center = tileCenter,
                            style = Stroke(width = 4.2f)
                        )
                    }
                    drawNumberToken(
                        center = tileCenter,
                        number = number,
                        radius = hexSizePx * 0.255f,
                        dimmed = isRobbed,
                        rotationDeg = viewFacingDeg,
                        textMeasurer = textMeasurer
                    )
                }

                // 5. Valid Edge Targets
                for (edgeId in validTargets.edges) {
                    val edge = BoardTopology.edges[edgeId] ?: continue
                    val v1 = BoardTopology.vertices.getValue(edge.v1)
                    val v2 = BoardTopology.vertices.getValue(edge.v2)
                    drawLine(
                        color = Color(0xFFFFE082).copy(alpha = pulse),
                        start = toIso(v1.x, v1.y),
                        end = toIso(v2.x, v2.y),
                        strokeWidth = hexSizePx * 0.15f,
                        cap = StrokeCap.Round
                    )
                }

                // 6. Placed Roads (animated WebP sprites along fixed hex edges, fallback to 3D line)
                for (road in state.roads) {
                    val edge = BoardTopology.edges[road.edgeId] ?: continue
                    val v1 = BoardTopology.vertices.getValue(edge.v1)
                    val v2 = BoardTopology.vertices.getValue(edge.v2)
                    val p1 = toIso(v1.x, v1.y)
                    val p2 = toIso(v2.x, v2.y)
                    val mid = Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f)
                    val playerColor = state.players[road.playerId]?.barva
                    val orientation = BoardProjection.classifyRoadOrientation(v2.x - v1.x, v2.y - v1.y)
                    val roadSprite = playerColor?.let { animController.roadFrame(orientation, it) }

                    if (roadSprite != null) {
                        val (dstW, dstH) = when (orientation) {
                            RoadOrientation.NAVPICNA ->
                                (isoSpriteW * (128f / 800f) * 1.32f).roundToInt().coerceAtLeast(1) to
                                    (isoSpriteH * (288f / 512f) * 1.18f).roundToInt().coerceAtLeast(1)
                            RoadOrientation.DESNO_DOL, RoadOrientation.DESNO_GOR ->
                                (isoSpriteW * (420f / 800f) * 1.24f).roundToInt().coerceAtLeast(1) to
                                    (isoSpriteH * (192f / 512f) * 1.24f).roundToInt().coerceAtLeast(1)
                        }
                        drawImage(
                            image = roadSprite,
                            dstOffset = IntOffset(
                                (mid.x - dstW * 0.5f).roundToInt(),
                                (mid.y - dstH * 0.5f).roundToInt()
                            ),
                            dstSize = IntSize(dstW, dstH),
                            filterQuality = FilterQuality.Medium
                        )
                    } else {
                        val color = playerColor?.colorHex?.let { Color(it) } ?: Color.Gray
                        val shadowOff = Offset(0f, 2.5f)
                        drawLine(Color.Black.copy(alpha = 0.35f), p1 + shadowOff, p2 + shadowOff, strokeWidth = hexSizePx * 0.20f, cap = StrokeCap.Round)
                        drawLine(Color.Black.copy(alpha = 0.82f), p1, p2, strokeWidth = hexSizePx * 0.185f, cap = StrokeCap.Round)
                        drawLine(color, p1, p2, strokeWidth = hexSizePx * 0.13f, cap = StrokeCap.Round)
                        drawLine(Color.White.copy(alpha = 0.32f), p1, p2, strokeWidth = hexSizePx * 0.04f, cap = StrokeCap.Round)
                    }
                }

                // 7. Valid Vertex Targets (foreshortened ellipses lying flat on isometric ground)
                for (vId in validTargets.vertices) {
                    val v = BoardTopology.vertices[vId] ?: continue
                    val pos = toIso(v.x, v.y)
                    val rx = hexSizePx * 0.23f
                    val ry = rx * 0.68f
                    drawOval(
                        color = Color(0xFFFFD54F).copy(alpha = 0.45f * pulse),
                        topLeft = Offset(pos.x - rx, pos.y - ry),
                        size = Size(rx * 2f, ry * 2f)
                    )
                    val irx = hexSizePx * 0.145f
                    val iry = irx * 0.68f
                    drawOval(
                        color = Color(0xFFFFF59D).copy(alpha = pulse),
                        topLeft = Offset(pos.x - irx, pos.y - iry),
                        size = Size(irx * 2f, iry * 2f),
                        style = Stroke(width = 2.8f)
                    )
                }

                // 8. Animated Settlements, Cities & Robber (anchored in place, facing active viewer, depth-sorted)
                val (rx, ry) = state.robber.tileCoord.toPixel(1.0)
                val robberAnchor = toIso(rx, ry) + Offset(hexSizePx * 0.27f, hexSizePx * 0.04f)

                val drawables = buildList<Pair<Float, () -> Unit>> {
                    for (building in state.buildings) {
                        val v = BoardTopology.vertices[building.vertexId] ?: continue
                        val pos = toIso(v.x, v.y)
                        val playerColor = state.players[building.playerId]?.barva
                        val fallbackColor = playerColor?.colorHex?.let { Color(it) } ?: Color.Gray
                        val depth = BoardProjection.viewerDepthKey(pos.x, pos.y, viewFacingDeg)

                        add(depth to {
                            rotate(degrees = viewFacingDeg, pivot = pos) {
                                if (building.type == BuildingType.NASELJE) {
                                    val sprite = playerColor?.let { animController.settlementFrame(it) }
                                    if (sprite != null) {
                                        val sizePx = (isoSpriteW * 0.54f).roundToInt().coerceAtLeast(1)
                                        drawImage(
                                            image = sprite,
                                            dstOffset = IntOffset(
                                                (pos.x - sizePx * 0.49f).roundToInt(),
                                                (pos.y - sizePx * 0.76f).roundToInt()
                                            ),
                                            dstSize = IntSize(sizePx, sizePx),
                                            filterQuality = FilterQuality.Medium
                                        )
                                    } else {
                                        drawSettlement3D(pos, hexSizePx * 0.24f, fallbackColor)
                                    }
                                } else {
                                    val sprite = playerColor?.let { animController.cityFrame(it) }
                                    if (sprite != null) {
                                        val sizePx = (isoSpriteW * 0.66f).roundToInt().coerceAtLeast(1)
                                        drawImage(
                                            image = sprite,
                                            dstOffset = IntOffset(
                                                (pos.x - sizePx * 0.49f).roundToInt(),
                                                (pos.y - sizePx * 0.79f).roundToInt()
                                            ),
                                            dstSize = IntSize(sizePx, sizePx),
                                            filterQuality = FilterQuality.Medium
                                        )
                                    } else {
                                        drawCity3D(pos, hexSizePx * 0.28f, fallbackColor)
                                    }
                                }
                            }
                        })
                    }

                    val robberDepth = BoardProjection.viewerDepthKey(robberAnchor.x, robberAnchor.y, viewFacingDeg)
                    add(robberDepth to {
                        rotate(degrees = viewFacingDeg, pivot = robberAnchor) {
                            val robberSprite = animController.robberFrame()
                            if (robberSprite != null) {
                                val dstW = (isoSpriteW * 0.34f).roundToInt().coerceAtLeast(1)
                                val dstH = (dstW * (288f / 256f)).roundToInt().coerceAtLeast(1)
                                drawImage(
                                    image = robberSprite,
                                    dstOffset = IntOffset(
                                        (robberAnchor.x - dstW * 0.50f).roundToInt(),
                                        (robberAnchor.y - dstH * 0.78f).roundToInt()
                                    ),
                                    dstSize = IntSize(dstW, dstH),
                                    filterQuality = FilterQuality.Medium
                                )
                            } else {
                                drawRobberPawn3D(robberAnchor, hexSizePx * 0.24f)
                            }
                        }
                    })
                }.sortedBy { it.first }

                for ((_, drawAction) in drawables) {
                    drawAction()
                }
            }
        }
    }
}

private const val SQRT_3_F: Float = 1.7320508f

private fun buildIsoHexPath(
    coord: HexCoord,
    gridHexSizePx: Float,
    cornerRadiusPx: Float,
    center: Offset
): Path {
    val (cx, cy) = coord.toPixel(gridHexSizePx.toDouble())
    val isoY = BoardProjection.ISO_SCALE_Y
    return Path().apply {
        for (i in 0 until 6) {
            val (dx, dy) = coord.cornerOffset(i, cornerRadiusPx.toDouble())
            val px = center.x + (cx + dx).toFloat()
            val py = center.y + ((cy + dy) * isoY).toFloat()
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }
}

private fun DrawScope.drawIsoCliffBevel(
    coord: HexCoord,
    gridHexSizePx: Float,
    cornerRadiusPx: Float,
    center: Offset,
    depthPx: Float
) {
    val (cx, cy) = coord.toPixel(gridHexSizePx.toDouble())
    val isoY = BoardProjection.ISO_SCALE_Y

    fun corner(idx: Int): Offset {
        val (dx, dy) = coord.cornerOffset(idx, cornerRadiusPx.toDouble())
        return Offset(
            center.x + (cx + dx).toFloat(),
            center.y + ((cy + dy) * isoY).toFloat()
        )
    }

    val p1 = corner(1) // bottom-right
    val p2 = corner(2) // bottom tip
    val p3 = corner(3) // bottom-left
    val down = Offset(0f, depthPx)

    val leftCliff = Path().apply {
        moveTo(p3.x, p3.y)
        lineTo(p2.x, p2.y)
        lineTo(p2.x + down.x, p2.y + down.y)
        lineTo(p3.x + down.x, p3.y + down.y)
        close()
    }
    val rightCliff = Path().apply {
        moveTo(p2.x, p2.y)
        lineTo(p1.x, p1.y)
        lineTo(p1.x + down.x, p1.y + down.y)
        lineTo(p2.x + down.x, p2.y + down.y)
        close()
    }
    drawPath(leftCliff, color = Color(0xFFB0905A))
    drawPath(rightCliff, color = Color(0xFF6E5430))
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
    val isoY = BoardProjection.ISO_SCALE_Y.toFloat()
    when (type) {
        TileType.GOZD -> {
            val treeOffsets = listOf(
                Offset(0f, -hexSizePx * 0.56f * isoY),
                Offset(-hexSizePx * 0.48f, -hexSizePx * 0.24f * isoY),
                Offset(hexSizePx * 0.48f, -hexSizePx * 0.24f * isoY),
                Offset(-hexSizePx * 0.46f, hexSizePx * 0.30f * isoY),
                Offset(hexSizePx * 0.46f, hexSizePx * 0.30f * isoY),
                Offset(0f, hexSizePx * 0.56f * isoY)
            )
            for (off in treeOffsets) {
                val p = center + off
                val tri = Path().apply {
                    moveTo(p.x, p.y - hexSizePx * 0.14f)
                    lineTo(p.x - hexSizePx * 0.11f, p.y + hexSizePx * 0.07f)
                    lineTo(p.x + hexSizePx * 0.11f, p.y + hexSizePx * 0.07f)
                    close()
                }
                drawPath(tri, color = Color(0xFF1B4332))
            }
        }
        TileType.HRIB -> {
            drawRoundRect(
                color = Color(0xFFD95338),
                topLeft = center + Offset(-hexSizePx * 0.12f, -hexSizePx * 0.35f * isoY),
                size = Size(hexSizePx * 0.24f, hexSizePx * 0.10f),
                cornerRadius = CornerRadius(2f, 2f)
            )
        }
        TileType.PASNIK -> {
            drawCircle(Color(0xFFFAFAFA), radius = hexSizePx * 0.07f, center = center + Offset(-hexSizePx * 0.4f, -hexSizePx * 0.2f * isoY))
            drawCircle(Color(0xFFFAFAFA), radius = hexSizePx * 0.07f, center = center + Offset(hexSizePx * 0.4f, hexSizePx * 0.2f * isoY))
        }
        TileType.NJIVA -> {
            drawLine(
                color = Color(0xFFFFF176),
                start = center + Offset(-hexSizePx * 0.45f, 0f),
                end = center + Offset(hexSizePx * 0.45f, 0f),
                strokeWidth = 3f
            )
        }
        TileType.GORA -> {
            val peak = Path().apply {
                moveTo(center.x, center.y - hexSizePx * 0.42f * isoY)
                lineTo(center.x - hexSizePx * 0.24f, center.y + hexSizePx * 0.22f * isoY)
                lineTo(center.x + hexSizePx * 0.24f, center.y + hexSizePx * 0.22f * isoY)
                close()
            }
            drawPath(peak, color = Color(0xFF94A3B8))
        }
        TileType.PUSCAVA -> {
            drawCircle(Color(0xFF9C7A3C).copy(alpha = 0.35f), radius = hexSizePx * 0.22f, center = center)
        }
    }
}

private fun DrawScope.drawNumberToken(
    center: Offset,
    number: Int,
    radius: Float,
    dimmed: Boolean,
    rotationDeg: Float,
    textMeasurer: TextMeasurer
) {
    drawCircle(
        color = Color.Black.copy(alpha = 0.32f),
        radius = radius * 1.03f,
        center = center + Offset(0f, 3.8f)
    )
    drawCircle(
        color = Color(0xFF3E2723),
        radius = radius,
        center = center + Offset(0f, 2.2f)
    )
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
            fontSize = (radius * 0.94f).coerceIn(9.5f, 20f).sp,
            fontWeight = if (isHot) FontWeight.ExtraBold else FontWeight.Bold
        )
    )
    rotate(degrees = rotationDeg, pivot = center) {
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
}

private fun DrawScope.drawSettlement3D(anchor: Offset, r: Float, color: Color) {
    val shadowW = r * 1.95f
    val shadowH = r * 0.95f
    drawOval(
        color = Color.Black.copy(alpha = 0.36f),
        topLeft = Offset(anchor.x - shadowW * 0.45f, anchor.y - shadowH * 0.35f + 2f),
        size = Size(shadowW, shadowH)
    )

    val center = anchor + Offset(0f, -r * 0.48f)
    val darkWall = Color(
        red = (color.red * 0.72f).coerceIn(0f, 1f),
        green = (color.green * 0.72f).coerceIn(0f, 1f),
        blue = (color.blue * 0.72f).coerceIn(0f, 1f),
        alpha = 1f
    )
    val leftWall = Path().apply {
        moveTo(center.x, center.y - r * 1.05f)
        lineTo(center.x - r * 0.92f, center.y - r * 0.15f)
        lineTo(center.x - r * 0.76f, center.y + r * 0.80f)
        lineTo(center.x + r * 0.05f, center.y + r * 0.80f)
        lineTo(center.x + r * 0.05f, center.y - r * 0.15f)
        close()
    }
    val rightWall = Path().apply {
        moveTo(center.x, center.y - r * 1.05f)
        lineTo(center.x + r * 0.92f, center.y - r * 0.15f)
        lineTo(center.x + r * 0.76f, center.y + r * 0.80f)
        lineTo(center.x + r * 0.05f, center.y + r * 0.80f)
        lineTo(center.x + r * 0.05f, center.y - r * 0.15f)
        close()
    }
    val outline = Path().apply {
        moveTo(center.x, center.y - r * 1.05f)
        lineTo(center.x + r * 0.92f, center.y - r * 0.15f)
        lineTo(center.x + r * 0.76f, center.y + r * 0.80f)
        lineTo(center.x - r * 0.76f, center.y + r * 0.80f)
        lineTo(center.x - r * 0.92f, center.y - r * 0.15f)
        close()
    }
    drawPath(leftWall, color = color)
    drawPath(rightWall, color = darkWall)
    drawPath(outline, color = Color.White, style = Stroke(width = 2.4f, join = StrokeJoin.Round))
}

private fun DrawScope.drawCity3D(anchor: Offset, r: Float, color: Color) {
    val shadowW = r * 2.25f
    val shadowH = r * 1.05f
    drawOval(
        color = Color.Black.copy(alpha = 0.38f),
        topLeft = Offset(anchor.x - shadowW * 0.45f, anchor.y - shadowH * 0.35f + 2.5f),
        size = Size(shadowW, shadowH)
    )

    val center = anchor + Offset(0f, -r * 0.52f)
    val darkWall = Color(
        red = (color.red * 0.70f).coerceIn(0f, 1f),
        green = (color.green * 0.70f).coerceIn(0f, 1f),
        blue = (color.blue * 0.70f).coerceIn(0f, 1f),
        alpha = 1f
    )
    val mainBody = Path().apply {
        moveTo(center.x - r, center.y + r * 0.82f)
        lineTo(center.x - r, center.y - r * 0.22f)
        lineTo(center.x - r * 0.28f, center.y - r * 0.22f)
        lineTo(center.x - r * 0.28f, center.y - r * 0.96f)
        lineTo(center.x + r * 0.35f, center.y - r * 1.24f)
        lineTo(center.x + r, center.y - r * 0.96f)
        lineTo(center.x + r, center.y + r * 0.82f)
        close()
    }
    val shadedTower = Path().apply {
        moveTo(center.x + r * 0.35f, center.y - r * 1.24f)
        lineTo(center.x + r, center.y - r * 0.96f)
        lineTo(center.x + r, center.y + r * 0.82f)
        lineTo(center.x + r * 0.35f, center.y + r * 0.82f)
        close()
    }
    drawPath(mainBody, color = color)
    drawPath(shadedTower, color = darkWall)
    drawPath(mainBody, color = Color.White, style = Stroke(width = 2.6f, join = StrokeJoin.Round))
}

private fun DrawScope.drawRobberPawn3D(anchor: Offset, r: Float) {
    val shadowW = r * 1.55f
    val shadowH = r * 0.78f
    drawOval(
        color = Color.Black.copy(alpha = 0.42f),
        topLeft = Offset(anchor.x - shadowW * 0.45f, anchor.y - shadowH * 0.30f + 2f),
        size = Size(shadowW, shadowH)
    )

    val center = anchor + Offset(0f, -r * 0.55f)
    val body = Path().apply {
        moveTo(center.x - r * 0.65f, center.y + r * 0.88f)
        lineTo(center.x - r * 0.40f, center.y - r * 0.20f)
        lineTo(center.x + r * 0.40f, center.y - r * 0.20f)
        lineTo(center.x + r * 0.65f, center.y + r * 0.88f)
        close()
    }
    drawPath(body, color = Color(0xFF1A2029))
    drawPath(body, color = Color(0xFFE0E0E0), style = Stroke(width = 2f, join = StrokeJoin.Round))
    drawCircle(color = Color(0xFF1A2029), radius = r * 0.42f, center = Offset(center.x, center.y - r * 0.56f))
    drawCircle(color = Color(0xFFE0E0E0), radius = r * 0.42f, center = Offset(center.x, center.y - r * 0.56f), style = Stroke(width = 2f))
    drawCircle(color = Color.White.copy(alpha = 0.28f), radius = r * 0.12f, center = Offset(center.x - r * 0.14f, center.y - r * 0.68f))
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
