import Foundation

struct VertexInfo: Hashable {
    let id: Int
    let x: Double
    let y: Double
    var adjacentTileIds: [Int]
    var adjacentVertexIds: [Int]
    var adjacentEdgeIds: [Int]
}

struct EdgeInfo: Hashable {
    let id: Int
    let v1: Int
    let v2: Int
    var adjacentTileIds: [Int]
    let isCoastal: Bool
}

struct TileTopologyInfo: Hashable {
    let id: Int
    let coord: HexCoord
    let vertexIds: [Int]
    let edgeIds: [Int]
    let neighborTileIds: [Int]
}

private struct PointKey: Hashable {
    let rx: Int64
    let ry: Int64

    init(_ x: Double, _ y: Double) {
        self.rx = Int64((x * 1000.0).rounded())
        self.ry = Int64((y * 1000.0).rounded())
    }
}

final class BoardTopology {
    static let shared = BoardTopology()

    let tiles: [TileTopologyInfo]
    let vertices: [VertexInfo]
    let edges: [EdgeInfo]
    let coastalEdgesInOrder: [Int]

    let defaultHarborCoastalIndices: [Int] = [0, 3, 7, 10, 13, 17, 20, 23, 27]

    private init() {
        var coords: [HexCoord] = []
        for r in -2...2 {
            for q in -2...2 {
                if abs(q + r) <= 2 {
                    coords.append(HexCoord(q: q, r: r))
                }
            }
        }

        var pointMap: [PointKey: (Double, Double)] = [:]
        var tileCornerKeys: [[PointKey]] = []

        for coord in coords {
            let (cx, cy) = coord.toPixel(size: 1.0)
            var corners: [PointKey] = []
            for cornerIdx in 0..<6 {
                let (ox, oy) = HexCoord.cornerOffset(index: cornerIdx, size: 1.0)
                let px = cx + ox
                let py = cy + oy
                let pk = PointKey(px, py)
                if pointMap[pk] == nil {
                    pointMap[pk] = (px, py)
                }
                corners.append(pk)
            }
            tileCornerKeys.append(corners)
        }

        let sortedPoints = pointMap.sorted { a, b in
            if a.key.ry != b.key.ry {
                return a.key.ry < b.key.ry
            }
            return a.key.rx < b.key.rx
        }

        var keyToVertexId: [PointKey: Int] = [:]
        for (idx, entry) in sortedPoints.enumerated() {
            keyToVertexId[entry.key] = idx
        }

        let tileVertexLists: [[Int]] = tileCornerKeys.map { keys in
            keys.map { keyToVertexId[$0]! }
        }

        struct RawEdge: Hashable {
            let v1: Int
            let v2: Int
            init(_ a: Int, _ b: Int) {
                if a <= b {
                    self.v1 = a
                    self.v2 = b
                } else {
                    self.v1 = b
                    self.v2 = a
                }
            }
        }

        var edgeTiles: [RawEdge: [Int]] = [:]
        var vertexTiles: [Int: Set<Int>] = [:]

        for (tId, vIds) in tileVertexLists.enumerated() {
            for i in 0..<6 {
                let a = vIds[i]
                let b = vIds[(i + 1) % 6]
                vertexTiles[a, default: []].insert(tId)
                let re = RawEdge(a, b)
                edgeTiles[re, default: []].append(tId)
            }
        }

        let sortedRawEdges = edgeTiles.keys.sorted { a, b in
            if a.v1 != b.v1 {
                return a.v1 < b.v1
            }
            return a.v2 < b.v2
        }

        var rawEdgeToId: [RawEdge: Int] = [:]
        var builtEdges: [EdgeInfo] = []
        builtEdges.reserveCapacity(sortedRawEdges.count)

        var vertexAdjVertices: [Int: Set<Int>] = [:]
        var vertexAdjEdges: [Int: Set<Int>] = [:]

        for (edgeId, re) in sortedRawEdges.enumerated() {
            rawEdgeToId[re] = edgeId
            let tList = edgeTiles[re] ?? []
            builtEdges.append(
                EdgeInfo(
                    id: edgeId,
                    v1: re.v1,
                    v2: re.v2,
                    adjacentTileIds: tList.sorted(),
                    isCoastal: tList.count == 1
                )
            )
            vertexAdjVertices[re.v1, default: []].insert(re.v2)
            vertexAdjVertices[re.v2, default: []].insert(re.v1)
            vertexAdjEdges[re.v1, default: []].insert(edgeId)
            vertexAdjEdges[re.v2, default: []].insert(edgeId)
        }

        var builtVertices: [VertexInfo] = []
        builtVertices.reserveCapacity(sortedPoints.count)
        for (vId, entry) in sortedPoints.enumerated() {
            let coordsPair = entry.value
            builtVertices.append(
                VertexInfo(
                    id: vId,
                    x: coordsPair.0,
                    y: coordsPair.1,
                    adjacentTileIds: (vertexTiles[vId] ?? []).sorted(),
                    adjacentVertexIds: (vertexAdjVertices[vId] ?? []).sorted(),
                    adjacentEdgeIds: (vertexAdjEdges[vId] ?? []).sorted()
                )
            )
        }

        var builtTiles: [TileTopologyInfo] = []
        builtTiles.reserveCapacity(coords.count)
        for (tId, coord) in coords.enumerated() {
            let vIds = tileVertexLists[tId]
            let eIds = (0..<6).map { i in
                rawEdgeToId[RawEdge(vIds[i], vIds[(i + 1) % 6])]!
            }
            var neighbors: Set<Int> = []
            for eId in eIds {
                for otherTile in builtEdges[eId].adjacentTileIds where otherTile != tId {
                    neighbors.insert(otherTile)
                }
            }
            builtTiles.append(
                TileTopologyInfo(
                    id: tId,
                    coord: coord,
                    vertexIds: vIds,
                    edgeIds: eIds,
                    neighborTileIds: neighbors.sorted()
                )
            )
        }

        self.vertices = builtVertices
        self.edges = builtEdges
        self.tiles = builtTiles
        self.coastalEdgesInOrder = builtEdges
            .filter { $0.isCoastal }
            .sorted { edgeA, edgeB in
                let mxA = (builtVertices[edgeA.v1].x + builtVertices[edgeA.v2].x) / 2.0
                let myA = (builtVertices[edgeA.v1].y + builtVertices[edgeA.v2].y) / 2.0
                let mxB = (builtVertices[edgeB.v1].x + builtVertices[edgeB.v2].x) / 2.0
                let myB = (builtVertices[edgeB.v1].y + builtVertices[edgeB.v2].y) / 2.0
                return atan2(myA, mxA) < atan2(myB, mxB)
            }
            .map { $0.id }
    }

    func edgeBetween(_ v1: Int, _ v2: Int) -> EdgeInfo? {
        guard vertices.indices.contains(v1) else { return nil }
        for eId in vertices[v1].adjacentEdgeIds {
            let e = edges[eId]
            if (e.v1 == v1 && e.v2 == v2) || (e.v1 == v2 && e.v2 == v1) {
                return e
            }
        }
        return nil
    }
}
