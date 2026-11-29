package si.otoknaseljencev.shared.model

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToLong

data class VertexInfo(
    val id: Int,
    val x: Double,
    val y: Double,
    val adjacentTiles: List<HexCoord>,
    val adjacentVertices: List<Int>,
    val adjacentEdges: List<Int>
)

data class EdgeInfo(
    val id: Int,
    val v1: Int,
    val v2: Int,
    val adjacentTiles: List<HexCoord>,
    val adjacentEdges: List<Int>
) {
    fun otherVertex(vertexId: Int): Int = when (vertexId) {
        v1 -> v2
        v2 -> v1
        else -> error("Križišče $vertexId ni del roba $id")
    }

    fun connects(vertexId: Int): Boolean = v1 == vertexId || v2 == vertexId
}

/**
 * Deterministic mathematical topology of the standard 19-tile hex board:
 * 19 tiles, 54 vertices (intersections), 72 edges, 30 coastal edges.
 */
object BoardTopology {

    val tiles: List<HexCoord>
    val vertices: Map<Int, VertexInfo>
    val edges: Map<Int, EdgeInfo>
    val tileVertices: Map<HexCoord, List<Int>>
    val tileEdges: Map<HexCoord, List<Int>>
    val coastalEdgesOrdered: List<Int>

    /** 9 evenly spaced harbor indices along [coastalEdgesOrdered] so no two harbors overlap. */
    val defaultHarborCoastalIndices: List<Int> = listOf(0, 3, 7, 10, 13, 17, 20, 23, 27)

    private data class PointKey(val rx: Long, val ry: Long)

    init {
        val allTiles = buildList {
            for (r in -2..2) {
                for (q in -2..2) {
                    if (abs(q + r) <= 2) {
                        add(HexCoord(q, r))
                    }
                }
            }
        }
        tiles = allTiles

        val pointToCoords = linkedMapOf<PointKey, MutableList<Pair<Double, Double>>>()
        val pointToTiles = linkedMapOf<PointKey, MutableList<HexCoord>>()
        val tileCornerKeys = mutableMapOf<HexCoord, List<PointKey>>()

        for (tile in allTiles) {
            val (cx, cy) = tile.toPixel(1.0)
            val keys = (0 until 6).map { cornerIdx ->
                val (dx, dy) = tile.cornerOffset(cornerIdx, 1.0)
                val px = cx + dx
                val py = cy + dy
                val key = PointKey((px * 1000.0).roundToLong(), (py * 1000.0).roundToLong())
                pointToCoords.getOrPut(key) { mutableListOf() }.add(px to py)
                pointToTiles.getOrPut(key) { mutableListOf() }.add(tile)
                key
            }
            tileCornerKeys[tile] = keys
        }

        val sortedPointKeys = pointToCoords.keys.sortedWith(compareBy({ it.ry }, { it.rx }))
        val keyToVertexId = sortedPointKeys.withIndex().associate { (idx, key) -> key to idx }

        val tempTileVertices = mutableMapOf<HexCoord, List<Int>>()
        for ((tile, keys) in tileCornerKeys) {
            tempTileVertices[tile] = keys.map { keyToVertexId.getValue(it) }
        }
        tileVertices = tempTileVertices

        val edgeToTiles = linkedMapOf<Pair<Int, Int>, MutableSet<HexCoord>>()
        val tempTileEdgePairs = mutableMapOf<HexCoord, List<Pair<Int, Int>>>()
        for ((tile, vIds) in tempTileVertices) {
            val pairs = (0 until 6).map { i ->
                val a = vIds[i]
                val b = vIds[(i + 1) % 6]
                val pair = if (a < b) a to b else b to a
                edgeToTiles.getOrPut(pair) { linkedSetOf() }.add(tile)
                pair
            }
            tempTileEdgePairs[tile] = pairs
        }

        val sortedEdgePairs = edgeToTiles.keys.sortedWith(compareBy({ it.first }, { it.second }))
        val pairToEdgeId = sortedEdgePairs.withIndex().associate { (idx, pair) -> pair to idx }

        tileEdges = tempTileEdgePairs.mapValues { (_, pairs) ->
            pairs.map { pairToEdgeId.getValue(it) }
        }

        val vertexAdjEdges = mutableMapOf<Int, MutableSet<Int>>()
        val vertexAdjVertices = mutableMapOf<Int, MutableSet<Int>>()
        for ((pair, edgeId) in pairToEdgeId) {
            vertexAdjEdges.getOrPut(pair.first) { linkedSetOf() }.add(edgeId)
            vertexAdjEdges.getOrPut(pair.second) { linkedSetOf() }.add(edgeId)
            vertexAdjVertices.getOrPut(pair.first) { linkedSetOf() }.add(pair.second)
            vertexAdjVertices.getOrPut(pair.second) { linkedSetOf() }.add(pair.first)
        }

        val builtVertices = linkedMapOf<Int, VertexInfo>()
        for ((key, vId) in keyToVertexId) {
            val samples = pointToCoords.getValue(key)
            val avgX = samples.map { it.first }.average()
            val avgY = samples.map { it.second }.average()
            builtVertices[vId] = VertexInfo(
                id = vId,
                x = avgX,
                y = avgY,
                adjacentTiles = pointToTiles.getValue(key).toList(),
                adjacentVertices = vertexAdjVertices[vId].orEmpty().sorted(),
                adjacentEdges = vertexAdjEdges[vId].orEmpty().sorted()
            )
        }
        vertices = builtVertices

        val builtEdges = linkedMapOf<Int, EdgeInfo>()
        for ((pair, edgeId) in pairToEdgeId) {
            val adjEdges = (vertexAdjEdges[pair.first].orEmpty() + vertexAdjEdges[pair.second].orEmpty())
                .filter { it != edgeId }
                .sorted()
            builtEdges[edgeId] = EdgeInfo(
                id = edgeId,
                v1 = pair.first,
                v2 = pair.second,
                adjacentTiles = edgeToTiles.getValue(pair).toList(),
                adjacentEdges = adjEdges
            )
        }
        edges = builtEdges

        coastalEdgesOrdered = builtEdges.values
            .filter { it.adjacentTiles.size == 1 }
            .sortedBy { edge ->
                val p1 = builtVertices.getValue(edge.v1)
                val p2 = builtVertices.getValue(edge.v2)
                atan2((p1.y + p2.y) / 2.0, (p1.x + p2.x) / 2.0)
            }
            .map { it.id }
    }

    fun edgeBetween(v1: Int, v2: Int): Int? {
        val a = minOf(v1, v2)
        val b = maxOf(v1, v2)
        return edges.values.firstOrNull { it.v1 == a && it.v2 == b }?.id
    }
}
