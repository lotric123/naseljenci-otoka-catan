package si.otoknaseljencev.tablet.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.TileType

sealed interface PieceSpriteKey {
    data object Robber : PieceSpriteKey
    data class Settlement(val color: PlayerColor) : PieceSpriteKey
    data class City(val color: PlayerColor) : PieceSpriteKey
    data class Road(val orientation: RoadOrientation, val color: PlayerColor) : PieceSpriteKey
}

/**
 * Decodes and steps the pre-rendered animated WebP terrain tiles (`assets/gfx/anime/`) and
 * lazily decodes placed piece animations (settlements, cities, roads, robber) off the main
 * thread using double-buffered software bitmaps so Compose Canvas runs with zero recomposition.
 */
class TileAnimationController(context: Context) {

    companion object {
        private const val TILE_W = 400
        private const val TILE_H = 256
        private const val ROBBER_W = 160
        private const val ROBBER_H = 180
        private const val SETTLEMENT_SIZE = 224
        private const val CITY_SIZE = 256
        private const val ROAD_VERT_W = 96
        private const val ROAD_VERT_H = 216
        private const val ROAD_DIAG_W = 294
        private const val ROAD_DIAG_H = 134
        private const val FRAME_STEP_MS = 63L
    }

    private val appContext = context.applicationContext
    private val _frameTick = mutableLongStateOf(0L)
    val frameTick: State<Long> = _frameTick

    @Volatile
    private var tileSlots: Map<TileType, AnimatedSlot> = emptyMap()

    @Volatile
    private var waterSlot: AnimatedSlot? = null

    @Volatile
    private var pieceSlots: Map<PieceSpriteKey, AnimatedSlot> = emptyMap()

    fun tileFrame(type: TileType): ImageBitmap? = tileSlots[type]?.currentImage()

    fun waterFrame(): ImageBitmap? = waterSlot?.currentImage()

    fun robberFrame(): ImageBitmap? = pieceSlots[PieceSpriteKey.Robber]?.currentImage()

    fun settlementFrame(color: PlayerColor): ImageBitmap? =
        pieceSlots[PieceSpriteKey.Settlement(color)]?.currentImage()

    fun cityFrame(color: PlayerColor): ImageBitmap? =
        pieceSlots[PieceSpriteKey.City(color)]?.currentImage()

    fun roadFrame(orientation: RoadOrientation, color: PlayerColor): ImageBitmap? =
        pieceSlots[PieceSpriteKey.Road(orientation, color)]?.currentImage()

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun runLoop(
        isActiveProvider: () -> Boolean,
        neededPiecesProvider: () -> Set<PieceSpriteKey> = { emptySet() }
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return

        val decodeDispatcher = Dispatchers.Default.limitedParallelism(1)
        val loadedTiles = withContext(decodeDispatcher) {
            buildMap {
                for (type in TileType.entries) {
                    decodeAnimatedSlot(BoardProjection.animAssetPathFor(type), TILE_W, TILE_H)?.let {
                        put(type, it)
                    }
                }
            }
        }
        val loadedWater = withContext(decodeDispatcher) {
            decodeAnimatedSlot(BoardProjection.WATER_ANIM_ASSET_PATH, TILE_W, TILE_H)
        }

        val mutablePieceSlots = mutableMapOf<PieceSpriteKey, AnimatedSlot>()
        val failedKeys = mutableSetOf<PieceSpriteKey>()

        withContext(decodeDispatcher) {
            decodePieceKey(PieceSpriteKey.Robber)?.let {
                mutablePieceSlots[PieceSpriteKey.Robber] = it
            } ?: failedKeys.add(PieceSpriteKey.Robber)
        }

        tileSlots = loadedTiles
        waterSlot = loadedWater
        pieceSlots = mutablePieceSlots.toMap()
        _frameTick.longValue = _frameTick.longValue + 1L

        val baseSlots = loadedTiles.values + listOfNotNull(loadedWater)
        while (currentCoroutineContext().isActive) {
            delay(FRAME_STEP_MS)
            if (!isActiveProvider()) continue

            val needed = neededPiecesProvider() + PieceSpriteKey.Robber
            val missing = needed.filter { it !in mutablePieceSlots && it !in failedKeys }

            withContext(decodeDispatcher) {
                if (missing.isNotEmpty()) {
                    var added = false
                    for (key in missing) {
                        val decoded = decodePieceKey(key)
                        if (decoded != null) {
                            mutablePieceSlots[key] = decoded
                            added = true
                        } else {
                            failedKeys.add(key)
                        }
                    }
                    if (added) {
                        pieceSlots = mutablePieceSlots.toMap()
                    }
                }

                for (slot in baseSlots) {
                    runCatching { slot.renderNextAndSwap() }
                }
                for (key in needed) {
                    val slot = mutablePieceSlots[key] ?: continue
                    runCatching { slot.renderNextAndSwap() }
                }
            }
            _frameTick.longValue = _frameTick.longValue + 1L
        }
    }

    fun release() {
        val slots = tileSlots.values + listOfNotNull(waterSlot) + pieceSlots.values
        tileSlots = emptyMap()
        waterSlot = null
        pieceSlots = emptyMap()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            for (slot in slots) {
                runCatching { slot.stop() }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodePieceKey(key: PieceSpriteKey): AnimatedSlot? = when (key) {
        PieceSpriteKey.Robber ->
            decodeAnimatedSlot(BoardProjection.ROBBER_ANIM_ASSET_PATH, ROBBER_W, ROBBER_H)
        is PieceSpriteKey.Settlement ->
            decodeAnimatedSlot(
                BoardProjection.settlementAnimAssetPath(key.color),
                SETTLEMENT_SIZE,
                SETTLEMENT_SIZE
            )
        is PieceSpriteKey.City ->
            decodeAnimatedSlot(
                BoardProjection.cityAnimAssetPath(key.color),
                CITY_SIZE,
                CITY_SIZE
            )
        is PieceSpriteKey.Road -> {
            val (w, h) = when (key.orientation) {
                RoadOrientation.NAVPICNA -> ROAD_VERT_W to ROAD_VERT_H
                RoadOrientation.DESNO_DOL, RoadOrientation.DESNO_GOR -> ROAD_DIAG_W to ROAD_DIAG_H
            }
            decodeAnimatedSlot(
                BoardProjection.roadAnimAssetPath(key.orientation, key.color),
                w,
                h
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeAnimatedSlot(assetPath: String, width: Int, height: Int): AnimatedSlot? =
        runCatching {
            val source = ImageDecoder.createSource(appContext.assets, assetPath)
            val drawable = ImageDecoder.decodeDrawable(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize(width, height)
            }
            val anim = drawable as? AnimatedImageDrawable ?: return null
            anim.setBounds(0, 0, width, height)
            anim.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            anim.start()
            AnimatedSlot(anim, width, height).also { it.renderNextAndSwap() }
        }.getOrNull()

    private class AnimatedSlot(
        private val drawable: AnimatedImageDrawable,
        width: Int,
        height: Int
    ) {
        private val frontBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        private val backBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        private val frontImg = frontBmp.asImageBitmap()
        private val backImg = backBmp.asImageBitmap()
        private val frontCanvas = Canvas(frontBmp)
        private val backCanvas = Canvas(backBmp)

        @Volatile
        private var useBackAsFront = false

        fun currentImage(): ImageBitmap = if (useBackAsFront) backImg else frontImg

        fun renderNextAndSwap() {
            val useFrontBuffer = useBackAsFront
            val targetBmp = if (useFrontBuffer) frontBmp else backBmp
            val targetCanvas = if (useFrontBuffer) frontCanvas else backCanvas
            targetBmp.eraseColor(Color.TRANSPARENT)
            drawable.draw(targetCanvas)
            useBackAsFront = !useFrontBuffer
        }

        @RequiresApi(Build.VERSION_CODES.P)
        fun stop() {
            drawable.stop()
        }
    }
}
