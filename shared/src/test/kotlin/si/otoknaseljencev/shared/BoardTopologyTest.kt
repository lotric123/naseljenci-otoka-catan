package si.otoknaseljencev.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import si.otoknaseljencev.shared.engine.BoardGenerator
import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.TileType
import kotlin.random.Random

class BoardTopologyTest {

    @Test
    fun standardBoardHasExactTileVertexAndEdgeCounts() {
        assertEquals(19, BoardTopology.tiles.size)
        assertEquals(54, BoardTopology.vertices.size)
        assertEquals(72, BoardTopology.edges.size)
        assertEquals(30, BoardTopology.coastalEdgesOrdered.size)
    }

    @Test
    fun everyTileHasSixDistinctVerticesAndSixEdges() {
        for (tile in BoardTopology.tiles) {
            val verts = BoardTopology.tileVertices.getValue(tile)
            val edges = BoardTopology.tileEdges.getValue(tile)
            assertEquals(6, verts.distinct().size)
            assertEquals(6, edges.distinct().size)
        }
    }

    @Test
    fun vertexAndEdgeAdjacenciesAreSymmetric() {
        for ((vId, vInfo) in BoardTopology.vertices) {
            assertTrue(vInfo.adjacentVertices.size in 2..3)
            assertEquals(vInfo.adjacentVertices.size, vInfo.adjacentEdges.size)
            for (neighborId in vInfo.adjacentVertices) {
                assertTrue(vId in BoardTopology.vertices.getValue(neighborId).adjacentVertices)
            }
        }
        for ((eId, eInfo) in BoardTopology.edges) {
            assertTrue(eId in BoardTopology.vertices.getValue(eInfo.v1).adjacentEdges)
            assertTrue(eId in BoardTopology.vertices.getValue(eInfo.v2).adjacentEdges)
        }
    }

    @Test
    fun generatedBoardHasValidCountsAndNoAdjacentSixEight() {
        repeat(20) { seed ->
            val rng = Random(seed)
            val tiles = BoardGenerator.generateTiles(rng)
            val ports = BoardGenerator.generatePorts(rng)
            val deck = BoardGenerator.generateDevCardDeck(rng)

            assertEquals(19, tiles.size)
            assertEquals(1, tiles.count { it.type == TileType.PUSCAVA && it.numberToken == null })
            assertEquals(18, tiles.count { it.type != TileType.PUSCAVA && it.numberToken != null })
            assertEquals(9, ports.size)
            assertEquals(25, deck.size)

            val byCoord = tiles.associateBy { it.coord }
            for (tile in tiles) {
                if (tile.numberToken == 6 || tile.numberToken == 8) {
                    for (neighbor in tile.coord.neighbors()) {
                        val nToken = byCoord[neighbor]?.numberToken
                        assertTrue("Adjacent 6/8 found at ${tile.coord} and $neighbor", nToken != 6 && nToken != 8)
                    }
                }
            }
            // No two harbors share a vertex
            val allHarborVertices = ports.flatMap { it.vertexIds }
            assertEquals(allHarborVertices.size, allHarborVertices.distinct().size)
        }
    }

    @Test
    fun centerTileIsAtOriginWithSixNeighbors() {
        val center = HexCoord(0, 0)
        assertTrue(center in BoardTopology.tiles)
        assertTrue(center.neighbors().all { it in BoardTopology.tiles })
    }
}
