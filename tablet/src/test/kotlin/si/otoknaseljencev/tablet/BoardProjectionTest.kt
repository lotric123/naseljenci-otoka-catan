package si.otoknaseljencev.tablet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.PlayerColor
import si.otoknaseljencev.shared.model.SeatPosition
import si.otoknaseljencev.shared.model.TileType
import si.otoknaseljencev.tablet.ui.BoardProjection
import si.otoknaseljencev.tablet.ui.BoardRotationMode
import si.otoknaseljencev.tablet.ui.BoardSafeInsets
import si.otoknaseljencev.tablet.ui.RoadOrientation
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class BoardProjectionTest {

    @Test
    fun allGfxTileAndWaterAssetsExistAndHavePngHeader() {
        val assetsRoot = listOf(
            File("src/main/assets"),
            File("tablet/src/main/assets")
        ).firstOrNull { it.isDirectory }
        assertTrue("Missing assets directory", assetsRoot != null)

        val expectedPaths = TileType.entries.map { BoardProjection.assetPathFor(it) } +
            BoardProjection.WATER_ASSET_PATH

        for (relPath in expectedPaths) {
            val file = File(assetsRoot!!, relPath)
            assertTrue("Missing PNG asset: ${file.path}", file.exists() && file.length() > 100L)
            val header = file.inputStream().use { stream ->
                ByteArray(4).also { buf -> stream.read(buf) }
            }
            assertEquals("Invalid PNG magic byte 0 for $relPath", 0x89.toByte(), header[0])
            assertEquals("Invalid PNG magic byte 1 for $relPath", 'P'.code.toByte(), header[1])
            assertEquals("Invalid PNG magic byte 2 for $relPath", 'N'.code.toByte(), header[2])
            assertEquals("Invalid PNG magic byte 3 for $relPath", 'G'.code.toByte(), header[3])
        }
    }

    @Test
    fun all28AnimatedWebpTileAndPieceAssetsExistAndHaveWebpAnimHeader() {
        val assetsRoot = listOf(
            File("src/main/assets"),
            File("tablet/src/main/assets")
        ).firstOrNull { it.isDirectory }
        assertTrue("Missing assets directory", assetsRoot != null)

        val expectedPaths = buildList {
            addAll(TileType.entries.map { BoardProjection.animAssetPathFor(it) })
            add(BoardProjection.WATER_ANIM_ASSET_PATH)
            add(BoardProjection.ROBBER_ANIM_ASSET_PATH)
            for (color in PlayerColor.entries) {
                add(BoardProjection.settlementAnimAssetPath(color))
                add(BoardProjection.cityAnimAssetPath(color))
                for (orientation in RoadOrientation.entries) {
                    add(BoardProjection.roadAnimAssetPath(orientation, color))
                }
            }
        }
        assertEquals(28, expectedPaths.size)

        for (relPath in expectedPaths) {
            val file = File(assetsRoot!!, relPath)
            assertTrue("Missing animated WebP asset: ${file.path}", file.exists() && file.length() > 100L)
            val bytes = file.inputStream().use { stream ->
                ByteArray(30).also { buf -> stream.read(buf) }
            }
            assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
            assertEquals("WEBP", String(bytes, 8, 4, Charsets.US_ASCII))
            assertEquals("VP8X", String(bytes, 12, 4, Charsets.US_ASCII))
            val vp8xFlags = bytes[20].toInt() and 0xFF
            assertTrue("Missing alpha flag in $relPath", (vp8xFlags and 0x10) != 0)
            assertTrue("Missing animation flag in $relPath", (vp8xFlags and 0x02) != 0)
        }
    }

    @Test
    fun seaRingHas18DisjointOuterHexes() {
        val sea = BoardProjection.seaRingCoords.toSet()
        val land = BoardTopology.tiles.toSet()
        assertEquals(18, BoardProjection.seaRingCoords.size)
        assertEquals(18, sea.size)
        assertTrue("Sea ring must not overlap land tiles", sea.intersect(land).isEmpty())
    }

    @Test
    fun boardToScreenAndScreenToBoardRoundTripAcrossAngles() {
        val angles = listOf(0f, 45f, 90f, 180f, 270f)
        val hexSize = 72f
        val cx = 640f
        val cy = 400f
        val testPoints = listOf(
            0.0 to 0.0,
            1.73205 to -1.5,
            -2.59807 to 2.0,
            0.866025 to 3.0
        )

        for (angle in angles) {
            for ((ux, uy) in testPoints) {
                val (sx, sy) = BoardProjection.boardToScreen(ux, uy, hexSize, cx, cy, angle)
                val (rx, ry) = BoardProjection.screenToBoard(sx, sy, hexSize, cx, cy, angle)
                assertTrue("X round-trip mismatch at $angle deg", abs(ux - rx) < 1e-3)
                assertTrue("Y round-trip mismatch at $angle deg", abs(uy - ry) < 1e-3)
            }
        }
    }

    @Test
    fun shortestRotationDeltaTakesShortestArc() {
        assertEquals(90f, BoardProjection.shortestRotationDelta(270f, 0f), 1e-4f)
        assertEquals(-90f, BoardProjection.shortestRotationDelta(0f, 270f), 1e-4f)
        assertEquals(90f, BoardProjection.shortestRotationDelta(90f, 180f), 1e-4f)
        assertEquals(180f, BoardProjection.shortestRotationDelta(0f, 180f), 1e-4f)
        assertEquals(0f, BoardProjection.shortestRotationDelta(360f, 0f), 1e-4f)
    }

    @Test
    fun viewTiltFacingAndRoadClassificationWorkAsExpected() {
        assertEquals(9f to 0f, BoardProjection.targetPerspectiveTilt(SeatPosition.SPODAJ, BoardRotationMode.FOLLOW_PLAYER))
        assertEquals(-9f to 0f, BoardProjection.targetPerspectiveTilt(SeatPosition.ZGORAJ, BoardRotationMode.FOLLOW_PLAYER))
        assertEquals(0f to 7f, BoardProjection.targetPerspectiveTilt(SeatPosition.LEVO, BoardRotationMode.FOLLOW_PLAYER))
        assertEquals(0f to -7f, BoardProjection.targetPerspectiveTilt(SeatPosition.DESNO, BoardRotationMode.FOLLOW_PLAYER))
        assertEquals(0f to 0f, BoardProjection.targetPerspectiveTilt(SeatPosition.LEVO, BoardRotationMode.FIXED))

        assertEquals(90f, BoardProjection.targetViewFacing(SeatPosition.LEVO, BoardRotationMode.FOLLOW_PLAYER), 1e-4f)
        assertEquals(0f, BoardProjection.targetViewFacing(SeatPosition.LEVO, BoardRotationMode.FIXED), 1e-4f)

        assertEquals(RoadOrientation.NAVPICNA, BoardProjection.classifyRoadOrientation(0.0, 1.0))
        assertEquals(RoadOrientation.DESNO_DOL, BoardProjection.classifyRoadOrientation(0.866, 0.5))
        assertEquals(RoadOrientation.DESNO_GOR, BoardProjection.classifyRoadOrientation(0.866, -0.5))

        // Bottom player sees higher y in front; Top player sees lower y in front
        assertTrue(BoardProjection.viewerDepthKey(0f, 100f, 0f) > BoardProjection.viewerDepthKey(0f, -100f, 0f))
        assertTrue(BoardProjection.viewerDepthKey(0f, -100f, 180f) > BoardProjection.viewerDepthKey(0f, 100f, 180f))
    }

    @Test
    fun safeInsetsIncreaseBoardSizeWhenEdgesEmptyAndShiftCenter() {
        val w = 1280f
        val h = 800f
        val allOccupied = BoardSafeInsets(topPx = 100f, bottomPx = 100f, leftPx = 100f, rightPx = 100f)
        val topBottomEmpty = BoardSafeInsets(topPx = 16f, bottomPx = 16f, leftPx = 100f, rightPx = 100f)

        val sizeAll = BoardProjection.computeHexSizePx(w, h, 90f, allOccupied)
        val sizeExpanded = BoardProjection.computeHexSizePx(w, h, 90f, topBottomEmpty)
        assertTrue("Expected larger hex size when top/bottom are empty ($sizeExpanded > $sizeAll)", sizeExpanded > sizeAll)

        val asymmetric = BoardSafeInsets(topPx = 100f, bottomPx = 20f, leftPx = 40f, rightPx = 120f)
        val (cx, cy) = BoardProjection.computeBoardCenter(w, h, asymmetric)
        assertEquals(600f, cx, 1e-4f)
        assertEquals(440f, cy, 1e-4f)
    }

    @Test
    fun tileSpriteTransformScaleCoversAllHexCornersAtEveryAngle() {
        val (sx0, sy0) = BoardProjection.tileSpriteTransformScale(0f, 1.0f)
        assertEquals(1.0f, sx0, 1e-4f)
        assertEquals(1.0f, sy0, 1e-4f)
        val (sx180, sy180) = BoardProjection.tileSpriteTransformScale(180f, 1.0f)
        assertEquals(1.0f, sx180, 1e-4f)
        assertEquals(1.0f, sy180, 1e-4f)

        val cornersX = doubleArrayOf(0.0, 400.0, 400.0, 0.0, -400.0, -400.0)
        val cornersY = doubleArrayOf(-256.0, -128.0, 128.0, 256.0, 128.0, -128.0)

        for (deg in 0..360 step 5) {
            val (sx, sy) = BoardProjection.tileSpriteTransformScale(deg.toFloat(), 1.0f)
            val rad = Math.toRadians(deg.toDouble())
            val cosA = cos(rad)
            val sinA = sin(rad)
            for (i in 0 until 6) {
                val cx = cornersX[i]
                val cy = cornersY[i]
                val u = (cx * cosA + cy * sinA) / sx
                val v = (-cx * sinA + cy * cosA) / sy
                assertTrue("Corner $i out of width at $deg deg: |u|=$u", abs(u) <= 400.0 + 1e-2)
                assertTrue(
                    "Corner $i outside hex slope at $deg deg: edge=${abs(u) / 800.0 + abs(v) / 256.0}",
                    abs(u) / 800.0 + abs(v) / 256.0 <= 1.0 + 1e-3
                )
            }
        }
    }
}
