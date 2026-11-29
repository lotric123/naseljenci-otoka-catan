package si.otoknaseljencev.shared.engine

import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.Building
import si.otoknaseljencev.shared.model.Road

/**
 * Computes the longest continuous simple path of roads for a player.
 * A trail cannot pass through a vertex occupied by an opponent's building
 * (though it may start or end at such a vertex).
 */
object LongestRoadCalculator {

    fun calculate(
        playerId: String,
        roads: List<Road>,
        buildings: List<Building>
    ): Int {
        val playerEdgeIds = roads.filter { it.playerId == playerId }.map { it.edgeId }
        if (playerEdgeIds.isEmpty()) return 0

        val blockedVertices = buildings
            .filter { it.playerId != playerId }
            .map { it.vertexId }
            .toSet()

        val adjacency = mutableMapOf<Int, MutableList<Pair<Int, Int>>>()
        val playerVertices = linkedSetOf<Int>()
        for (edgeId in playerEdgeIds) {
            val edge = BoardTopology.edges[edgeId] ?: continue
            adjacency.getOrPut(edge.v1) { mutableListOf() }.add(edge.v2 to edgeId)
            adjacency.getOrPut(edge.v2) { mutableListOf() }.add(edge.v1 to edgeId)
            playerVertices.add(edge.v1)
            playerVertices.add(edge.v2)
        }

        val usedEdges = HashSet<Int>(playerEdgeIds.size)
        var maxLength = 0

        fun dfs(currentVertex: Int, currentLen: Int) {
            if (currentLen > maxLength) {
                maxLength = currentLen
            }
            // Cannot continue through an opponent's building if we already traversed at least 1 edge to reach it
            if (currentLen > 0 && currentVertex in blockedVertices) {
                return
            }
            val neighbors = adjacency[currentVertex] ?: return
            for ((nextVertex, edgeId) in neighbors) {
                if (edgeId !in usedEdges) {
                    usedEdges.add(edgeId)
                    dfs(nextVertex, currentLen + 1)
                    usedEdges.remove(edgeId)
                }
            }
        }

        for (startVertex in playerVertices) {
            dfs(startVertex, 0)
        }

        return maxLength
    }
}
