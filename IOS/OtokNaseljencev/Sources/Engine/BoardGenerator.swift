import Foundation

enum BoardGenerator {
    private static let tileTypeCounts: [(TileType, Int)] = [
        (.GOZD, 4),
        (.HRIB, 3),
        (.PASNIK, 4),
        (.NJIVA, 4),
        (.GORA, 3),
        (.PUSCAVA, 1)
    ]

    private static let numberTokens: [Int] = [
        2, 3, 3, 4, 4, 5, 5, 6, 6, 8, 8, 9, 9, 10, 10, 11, 11, 12
    ]

    private static let portCounts: [(PortType, Int)] = [
        (.TRI_ZA_ENO, 4),
        (.LES_2_1, 1),
        (.GLINA_2_1, 1),
        (.VOLNA_2_1, 1),
        (.ZITO_2_1, 1),
        (.RUDA_2_1, 1)
    ]

    static func generateTiles(topology: BoardTopology = .shared) -> [Tile] {
        var tilePool: [TileType] = []
        for (type, count) in tileTypeCounts {
            tilePool.append(contentsOf: Array(repeating: type, count: count))
        }
        tilePool.shuffle()

        let nonDesertIndices = tilePool.indices.filter { tilePool[$0] != .PUSCAVA }
        var assignedTokens = assignTokensWithoutAdjacentHotNumbers(
            nonDesertTileIds: nonDesertIndices,
            topology: topology
        )

        if assignedTokens == nil {
            var shuffled = numberTokens.shuffled()
            var fallback: [Int: Int] = [:]
            for idx in nonDesertIndices {
                fallback[idx] = shuffled.removeFirst()
            }
            assignedTokens = fallback
        }

        return topology.tiles.enumerated().map { idx, tInfo in
            let type = tilePool[idx]
            let token = type == .PUSCAVA ? nil : assignedTokens?[idx]
            return Tile(
                id: tInfo.id,
                coord: tInfo.coord,
                type: type,
                numberToken: token
            )
        }
    }

    private static func assignTokensWithoutAdjacentHotNumbers(
        nonDesertTileIds: [Int],
        topology: BoardTopology
    ) -> [Int: Int]? {
        for _ in 0..<40 {
            let shuffled = numberTokens.shuffled()
            var result: [Int: Int] = [:]
            var used = Array(repeating: false, count: shuffled.count)
            if backtrack(
                pos: 0,
                tileIds: nonDesertTileIds,
                tokens: shuffled,
                used: &used,
                result: &result,
                topology: topology
            ) {
                return result
            }
        }
        return nil
    }

    private static func backtrack(
        pos: Int,
        tileIds: [Int],
        tokens: [Int],
        used: inout [Bool],
        result: inout [Int: Int],
        topology: BoardTopology
    ) -> Bool {
        if pos == tileIds.count {
            return true
        }
        let tileId = tileIds[pos]
        let neighbors = topology.tiles[tileId].neighborTileIds

        for idx in tokens.indices where !used[idx] {
            let candidate = tokens[idx]
            let isHot = candidate == 6 || candidate == 8
            if isHot {
                let conflict = neighbors.contains { nId in
                    if let nTok = result[nId] {
                        return nTok == 6 || nTok == 8
                    }
                    return false
                }
                if conflict { continue }
            }
            used[idx] = true
            result[tileId] = candidate
            if backtrack(
                pos: pos + 1,
                tileIds: tileIds,
                tokens: tokens,
                used: &used,
                result: &result,
                topology: topology
            ) {
                return true
            }
            result.removeValue(forKey: tileId)
            used[idx] = false
        }
        return false
    }

    static func generatePorts(topology: BoardTopology = .shared) -> [Port] {
        var types: [PortType] = []
        for (pType, count) in portCounts {
            types.append(contentsOf: Array(repeating: pType, count: count))
        }
        types.shuffle()

        let coastalEdges = topology.coastalEdgesInOrder
        return topology.defaultHarborCoastalIndices.enumerated().compactMap { idx, coastalIdx in
            guard coastalEdges.indices.contains(coastalIdx), types.indices.contains(idx) else {
                return nil
            }
            return Port(edgeId: coastalEdges[coastalIdx], type: types[idx])
        }
    }

    static func generateDevCardDeck() -> [DevCardType] {
        var deck: [DevCardType] = []
        deck.append(contentsOf: Array(repeating: .VITEZ, count: 14))
        deck.append(contentsOf: Array(repeating: .GRADNJA_CEST, count: 2))
        deck.append(contentsOf: Array(repeating: .LETO_OBILJA, count: 2))
        deck.append(contentsOf: Array(repeating: .MONOPOL, count: 2))
        deck.append(contentsOf: Array(repeating: .TOCKA_ZMAGE, count: 5))
        return deck.shuffled()
    }
}
