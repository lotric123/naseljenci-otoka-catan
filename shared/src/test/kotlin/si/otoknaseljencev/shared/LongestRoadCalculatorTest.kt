package si.otoknaseljencev.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import si.otoknaseljencev.shared.engine.LongestRoadCalculator
import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.Building
import si.otoknaseljencev.shared.model.BuildingType
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.Road

class LongestRoadCalculatorTest {

    @Test
    fun calculatesLoopAndBranchingCorrectly() {
        // The 6 edges of center hex (0,0) form a 6-edge cycle
        val centerEdges = BoardTopology.tileEdges.getValue(HexCoord(0, 0))
        val roads = centerEdges.map { Road(it, "p1") }

        assertEquals(6, LongestRoadCalculator.calculate("p1", roads, emptyList()))

        // Add one spur off a vertex of the cycle -> simple path length becomes 7
        val cycleVertices = BoardTopology.tileVertices.getValue(HexCoord(0, 0)).toSet()
        val spurEdge = BoardTopology.edges.values.first { edge ->
            edge.id !in centerEdges && (edge.v1 in cycleVertices || edge.v2 in cycleVertices)
        }
        val extendedRoads = roads + Road(spurEdge.id, "p1")
        assertEquals(7, LongestRoadCalculator.calculate("p1", extendedRoads, emptyList()))
    }

    @Test
    fun opponentSettlementSplitsContinuousRoad() {
        // Build a 6-edge chain along the boundary of center tile
        val centerVertices = BoardTopology.tileVertices.getValue(HexCoord(0, 0))
        // Walk vertices 0 -> 1 -> 2 -> 3 -> 4 -> 5 -> 0
        val chainEdges = (0 until 6).map { i ->
            val vA = centerVertices[i]
            val vB = centerVertices[(i + 1) % 6]
            BoardTopology.edgeBetween(vA, vB)!!
        }
        // Take 5 edges in a line: 0-1, 1-2, 2-3, 3-4, 4-5
        val openChain = chainEdges.take(5).map { Road(it, "p1") }
        assertEquals(5, LongestRoadCalculator.calculate("p1", openChain, emptyList()))

        // Opponent places settlement on vertex centerVertices[2] -> splits into lengths 2 and 3
        val buildings = listOf(Building(centerVertices[2], "p2", BuildingType.NASELJE))
        assertEquals(3, LongestRoadCalculator.calculate("p1", openChain, buildings))
    }
}
