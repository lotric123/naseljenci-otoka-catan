package si.otoknaseljencev.tablet.ui

import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.SeatPosition
import si.otoknaseljencev.shared.model.TileType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class BoardRotationMode(val shortLabelSl: String) {
    FOLLOW_PLAYER("Pogled"),
    FIXED("Fiksno");

    fun next(): BoardRotationMode = when (this) {
        FOLLOW_PLAYER -> FIXED
        FIXED -> FOLLOW_PLAYER
    }
}

enum class RoadOrientation(val assetKey: String) {
    NAVPICNA("navpicna"),
    DESNO_DOL("desno_dol"),
    DESNO_GOR("desno_gor")
}

data class BoardSafeInsets(
    val topPx: Float = 0f,
    val bottomPx: Float = 0f,
    val leftPx: Float = 0f,
    val rightPx: Float = 0f
)

/**
 * Geometric projection helpers for rendering the hex board in a bird's-eye isometric
 * perspective where tiles and pieces remain anchored while the viewpoint tilts and faces
 * the currently active player.
 */
object BoardProjection {

    /**
     * Exact vertical foreshortening ratio matching the pre-rendered 800x512 isometric hex PNGs:
     * width = sqrt(3) * R, height = 2 * R * ISO_SCALE_Y, so (2 * ISO_SCALE_Y) / sqrt(3) = 512 / 800 = 0.64.
     */
    const val ISO_SCALE_Y: Double = 0.32 * 1.7320508075688772 // 0.64 * sqrt(3) / 2 ≈ 0.55425626

    const val WATER_ASSET_PATH: String = "gfx/morje_voda.png"
    const val WATER_ANIM_ASSET_PATH: String = "gfx/anime/morje_voda.webp"
    const val ROBBER_ANIM_ASSET_PATH: String = "gfx/anime/ropar.webp"

    private const val HALF_W: Float = 5.05f
    private const val HALF_H: Float = 2.85f

    fun assetPathFor(type: TileType): String = when (type) {
        TileType.GOZD -> "gfx/gozd_les.png"
        TileType.HRIB -> "gfx/hribi_opeka.png"
        TileType.PASNIK -> "gfx/pasniki_ovce.png"
        TileType.NJIVA -> "gfx/polja_zito.png"
        TileType.GORA -> "gfx/gore_ruda.png"
        TileType.PUSCAVA -> "gfx/puscava.png"
    }

    fun animAssetPathFor(type: TileType): String = when (type) {
        TileType.GOZD -> "gfx/anime/gozd_les.webp"
        TileType.HRIB -> "gfx/anime/hribi_opeka.webp"
        TileType.PASNIK -> "gfx/anime/pasniki_ovce.webp"
        TileType.NJIVA -> "gfx/anime/polja_zito.webp"
        TileType.GORA -> "gfx/anime/gore_ruda.webp"
        TileType.PUSCAVA -> "gfx/anime/puscava.webp"
    }

    fun colorAssetKey(color: PlayerColor): String = when (color) {
        PlayerColor.RDECA -> "rdeca"
        PlayerColor.MODRA -> "modra"
        PlayerColor.ORANZNA -> "oranzna"
        PlayerColor.ZELENA -> "bela"
    }

    fun settlementAnimAssetPath(color: PlayerColor): String =
        "gfx/anime/naselje_${colorAssetKey(color)}.webp"

    fun cityAnimAssetPath(color: PlayerColor): String =
        "gfx/anime/mesto_${colorAssetKey(color)}.webp"

    fun roadAnimAssetPath(orientation: RoadOrientation, color: PlayerColor): String =
        "gfx/anime/cesta_${orientation.assetKey}_${colorAssetKey(color)}.webp"

    fun classifyRoadOrientation(dx: Double, dy: Double): RoadOrientation = when {
        abs(dx) < 0.25 -> RoadOrientation.NAVPICNA
        dx * dy > 0.0 -> RoadOrientation.DESNO_DOL
        else -> RoadOrientation.DESNO_GOR
    }

    /**
     * All 18 ocean hexes surrounding the radius-2 island (hex distance 3), sorted back-to-front.
     */
    val seaRingCoords: List<HexCoord> = buildList {
        for (q in -3..3) {
            for (r in -3..3) {
                val s = -q - r
                if (maxOf(abs(q), abs(r), abs(s)) == 3) {
                    add(HexCoord(q, r))
                }
            }
        }
    }.sortedWith(compareBy<HexCoord> { it.r }.thenBy { it.q })

    fun computeHexSizePx(
        width: Float,
        height: Float,
        rotationDeg: Float = 0f,
        insets: BoardSafeInsets = BoardSafeInsets()
    ): Float {
        val usableW = (width - insets.leftPx - insets.rightPx).coerceAtLeast(1f)
        val usableH = (height - insets.topPx - insets.bottomPx).coerceAtLeast(1f)
        if (width <= 0f || height <= 0f) return 1f
        val rad = Math.toRadians(rotationDeg.toDouble())
        val c = abs(cos(rad)).toFloat()
        val s = abs(sin(rad)).toFloat()
        val rotHalfW = HALF_W * c + HALF_H * s
        val rotHalfH = HALF_W * s + HALF_H * c
        return min((usableW * 0.5f) / rotHalfW, (usableH * 0.5f) / rotHalfH)
    }

    fun computeBoardCenter(
        width: Float,
        height: Float,
        insets: BoardSafeInsets = BoardSafeInsets()
    ): Pair<Float, Float> {
        val cx = insets.leftPx + (width - insets.leftPx - insets.rightPx) * 0.5f
        val cy = insets.topPx + (height - insets.topPx - insets.bottomPx) * 0.5f
        return cx to cy
    }

    fun targetPerspectiveTilt(seat: SeatPosition, mode: BoardRotationMode): Pair<Float, Float> {
        if (mode == BoardRotationMode.FIXED) return 0f to 0f
        return when (seat) {
            SeatPosition.SPODAJ -> 9f to 0f
            SeatPosition.ZGORAJ -> -9f to 0f
            SeatPosition.LEVO -> 0f to 7f
            SeatPosition.DESNO -> 0f to -7f
        }
    }

    fun targetViewFacing(seat: SeatPosition, mode: BoardRotationMode): Float = when (mode) {
        BoardRotationMode.FIXED -> 0f
        BoardRotationMode.FOLLOW_PLAYER -> seat.rotationDegrees
    }

    fun viewerDepthKey(x: Float, y: Float, viewFacingDeg: Float): Float {
        val rad = Math.toRadians(viewFacingDeg.toDouble())
        return (x * (-sin(rad)) + y * cos(rad)).toFloat()
    }

    /**
     * Computes sprite-local `(scaleX, scaleY)` required so a rotated `800×512` isometric hex
     * sprite completely covers its unrotated isometric hex silhouette on screen at any angle,
     * with zero distortion (`1.0, 1.0`) at `0°`/`180°` and zero transparent corner gaps.
     */
    fun tileSpriteTransformScale(rotationDeg: Float, overlapScale: Float = 1.008f): Pair<Float, Float> {
        val halfW = 400.0
        val halfH = 256.0
        val rad = Math.toRadians(rotationDeg.toDouble())
        val cosA = cos(rad)
        val sinA = sin(rad)
        val stretchV = 1.0 + 0.36 * (sinA * sinA)

        val cornersX = doubleArrayOf(0.0, halfW, halfW, 0.0, -halfW, -halfW)
        val cornersY = doubleArrayOf(-halfH, -halfH * 0.5, halfH * 0.5, halfH, halfH * 0.5, -halfH * 0.5)

        var maxReq = 1.0
        for (i in 0 until 6) {
            val cx = cornersX[i]
            val cy = cornersY[i]
            val u = cx * cosA + cy * sinA
            val v = -cx * sinA + cy * cosA
            val req1 = abs(u) / halfW
            val req2 = abs(u) / (2.0 * halfW) + abs(v) / (halfH * stretchV)
            if (req1 > maxReq) maxReq = req1
            if (req2 > maxReq) maxReq = req2
        }

        val sx = (maxReq * overlapScale).toFloat()
        val sy = (maxReq * stretchV * overlapScale).toFloat()
        return sx to sy
    }

    fun boardToLocalIso(
        ux: Double,
        uy: Double,
        hexSizePx: Float,
        centerX: Float,
        centerY: Float
    ): Pair<Float, Float> {
        val lx = centerX + (ux * hexSizePx).toFloat()
        val ly = centerY + (uy * hexSizePx * ISO_SCALE_Y).toFloat()
        return lx to ly
    }

    fun boardToScreen(
        ux: Double,
        uy: Double,
        hexSizePx: Float,
        centerX: Float,
        centerY: Float,
        rotationDeg: Float
    ): Pair<Float, Float> {
        val lx = ux * hexSizePx
        val ly = uy * hexSizePx * ISO_SCALE_Y
        val rad = Math.toRadians(rotationDeg.toDouble())
        val cosA = cos(rad)
        val sinA = sin(rad)
        val sx = centerX + (lx * cosA - ly * sinA).toFloat()
        val sy = centerY + (lx * sinA + ly * cosA).toFloat()
        return sx to sy
    }

    fun screenToBoard(
        sx: Float,
        sy: Float,
        hexSizePx: Float,
        centerX: Float,
        centerY: Float,
        rotationDeg: Float
    ): Pair<Double, Double> {
        val dx = (sx - centerX).toDouble()
        val dy = (sy - centerY).toDouble()
        val rad = Math.toRadians(-rotationDeg.toDouble())
        val cosA = cos(rad)
        val sinA = sin(rad)
        val lx = dx * cosA - dy * sinA
        val ly = dx * sinA + dy * cosA
        val ux = lx / hexSizePx.toDouble()
        val uy = ly / (hexSizePx.toDouble() * ISO_SCALE_Y)
        return ux to uy
    }

    fun shortestRotationDelta(currentDeg: Float, targetDeg: Float): Float {
        val currentMod = ((currentDeg % 360f) + 360f) % 360f
        var delta = targetDeg - currentMod
        if (delta > 180f) delta -= 360f
        if (delta <= -180f) delta += 360f
        return delta
    }
}
