import Foundation

enum LongestRoadCalculator {
    static func calculate(
        playerId: String,
        roads: [Road],
        buildings: [Building],
        topology: BoardTopology = .shared
    ) -> Int {
        let playerEdgeIds = roads.filter { $0.ownerId == playerId }.map { $0.edgeId }
        guard !playerEdgeIds.isEmpty else { return 0 }

        var buildingOwnerByVertex: [Int: String] = [:]
        for building in buildings {
            buildingOwnerByVertex[building.vertexId] = building.ownerId
        }

        var edgesByVertex: [Int: [EdgeInfo]] = [:]
        var involvedVertices: Set<Int> = []
        for edgeId in playerEdgeIds {
            let edge = topology.edges[edgeId]
            edgesByVertex[edge.v1, default: []].append(edge)
            edgesByVertex[edge.v2, default: []].append(edge)
            involvedVertices.insert(edge.v1)
            involvedVertices.insert(edge.v2)
        }

        var best = 0
        var visitedEdges: Set<Int> = []

        func dfs(currentVertex: Int, length: Int) {
            if length > best {
                best = length
            }
            if length > 0,
               let owner = buildingOwnerByVertex[currentVertex],
               owner != playerId {
                return
            }
            for edge in edgesByVertex[currentVertex] ?? [] {
                if visitedEdges.contains(edge.id) { continue }
                visitedEdges.insert(edge.id)
                let nextVertex = (edge.v1 == currentVertex) ? edge.v2 : edge.v1
                dfs(currentVertex: nextVertex, length: length + 1)
                visitedEdges.remove(edge.id)
            }
        }

        for startVertex in involvedVertices {
            dfs(currentVertex: startVertex, length: 0)
        }
        return best
    }
}
