import XCTest
@testable import OtokNaseljencev

final class GameEngineAndProjectionTests: XCTestCase {

    func testBoardTopologyCounts() {
        let topo = BoardTopology.shared
        XCTAssertEqual(topo.tiles.count, 19)
        XCTAssertEqual(topo.vertices.count, 54)
        XCTAssertEqual(topo.edges.count, 72)
        XCTAssertEqual(topo.coastalEdgesInOrder.count, 30)
    }

    func testBoardGeneratorHasNoAdjacentHotNumbers() {
        let topo = BoardTopology.shared
        for _ in 0..<10 {
            let tiles = BoardGenerator.generateTiles(topology: topo)
            XCTAssertEqual(tiles.count, 19)
            XCTAssertEqual(tiles.filter { $0.type == .PUSCAVA }.count, 1)
            for tile in tiles where tile.numberToken == 6 || tile.numberToken == 8 {
                for nId in topo.tiles[tile.id].neighborTileIds {
                    let nTok = tiles[nId].numberToken
                    XCTAssertFalse(nTok == 6 || nTok == 8, "Adjacent 6/8 tiles detected: \(tile.id) and \(nId)")
                }
            }
        }
    }

    func testSetupSnakeOrderAndSecondSettlementResources() {
        let engine = GameEngine.shared
        var state = engine.createLobbyState()
        guard case let .success(s1) = engine.addPlayer(state, name: "Ana", seat: .SPODAJ, color: .RDECA),
              case let .success(s2) = engine.addPlayer(s1, name: "Bor", seat: .ZGORAJ, color: .MODRA),
              case let .success(started) = engine.startGame(s2) else {
            return XCTFail("Failed to setup lobby")
        }
        state = started
        XCTAssertEqual(state.phase, .ZACETNA_POSTAVITEV_NASELJA)
        XCTAssertEqual(state.setupOrderIndices, [0, 1, 1, 0])

        // Ana 1st settlement & road
        let p0 = state.players[0].id
        let p1 = state.players[1].id
        let vA1 = 10
        let eA1 = BoardTopology.shared.vertices[vA1].adjacentEdgeIds[0]
        guard case let .success(st1) = engine.applyCommand(state, command: .buildSettlement(playerId: p0, vertexId: vA1)),
              case let .success(st2) = engine.applyCommand(st1, command: .buildRoad(playerId: p0, edgeId: eA1)) else {
            return XCTFail("Ana 1st setup failed")
        }
        XCTAssertEqual(st2.activePlayer?.id, p1)

        // Bor 1st settlement & road
        let vB1 = 22
        let eB1 = BoardTopology.shared.vertices[vB1].adjacentEdgeIds[0]
        guard case let .success(st3) = engine.applyCommand(st2, command: .buildSettlement(playerId: p1, vertexId: vB1)),
              case let .success(st4) = engine.applyCommand(st3, command: .buildRoad(playerId: p1, edgeId: eB1)) else {
            return XCTFail("Bor 1st setup failed")
        }
        XCTAssertEqual(st4.activePlayer?.id, p1) // Snake keeps Bor active

        // Bor 2nd settlement grants starting resources
        let vB2 = 34
        let eB2 = BoardTopology.shared.vertices[vB2].adjacentEdgeIds[0]
        guard case let .success(st5) = engine.applyCommand(st4, command: .buildSettlement(playerId: p1, vertexId: vB2)),
              case let .success(st6) = engine.applyCommand(st5, command: .buildRoad(playerId: p1, edgeId: eB2)) else {
            return XCTFail("Bor 2nd setup failed")
        }
        XCTAssertEqual(st6.activePlayer?.id, p0)

        // Ana 2nd settlement & road transitions to MET_KOCK turn 1
        let vA2 = 44
        let eA2 = BoardTopology.shared.vertices[vA2].adjacentEdgeIds[0]
        guard case let .success(st7) = engine.applyCommand(st6, command: .buildSettlement(playerId: p0, vertexId: vA2)),
              case let .success(st8) = engine.applyCommand(st7, command: .buildRoad(playerId: p0, edgeId: eA2)) else {
            return XCTFail("Ana 2nd setup failed")
        }
        XCTAssertEqual(st8.phase, .MET_KOCK)
        XCTAssertEqual(st8.turnNumber, 1)
        XCTAssertEqual(st8.activePlayer?.id, p0)
    }

    func testLongestRoadBlockedByOpponentSettlement() {
        let topo = BoardTopology.shared
        // Build a straight 3-edge chain on vertices v0-v1-v2-v3
        var chosenEdges: [EdgeInfo] = []
        var visitedV: Set<Int> = []
        var curV = topo.vertices[20].id
        visitedV.insert(curV)
        for _ in 0..<4 {
            if let nextEdge = topo.vertices[curV].adjacentEdgeIds.map({ topo.edges[$0] }).first(where: { e in
                let other = e.v1 == curV ? e.v2 : e.v1
                return !visitedV.contains(other)
            }) {
                chosenEdges.append(nextEdge)
                curV = nextEdge.v1 == curV ? nextEdge.v2 : nextEdge.v1
                visitedV.insert(curV)
            }
        }
        XCTAssertEqual(chosenEdges.count, 4)
        let roads = chosenEdges.map { Road(edgeId: $0.id, ownerId: "p1") }

        let unbroken = LongestRoadCalculator.calculate(playerId: "p1", roads: roads, buildings: [], topology: topo)
        XCTAssertEqual(unbroken, 4)

        let middleVertex = chosenEdges[1].v1 == chosenEdges[2].v1 || chosenEdges[1].v1 == chosenEdges[2].v2
            ? chosenEdges[1].v1 : chosenEdges[1].v2
        let split = LongestRoadCalculator.calculate(
            playerId: "p1",
            roads: roads,
            buildings: [Building(vertexId: middleVertex, ownerId: "p2", type: .NASELJE)],
            topology: topo
        )
        XCTAssertEqual(split, 2)
    }

    func testWireProtocolEncodesDictionaryAsJsonObjectWithTypeDiscriminator() throws {
        let cmd = ClientCommand.proposeTrade(
            playerId: "p1",
            toPlayerId: nil,
            offer: [.LES: 2, .GLINA: 1],
            request: [.ZITO: 1]
        )
        let data = try WireJson.encoder.encode(cmd)
        let jsonString = String(data: data, encoding: .utf8) ?? ""
        XCTAssertTrue(jsonString.contains("\"type\":\"ProposeTrade\""))
        XCTAssertTrue(jsonString.contains("\"offer\":{"))
        XCTAssertTrue(jsonString.contains("\"LES\":2"))

        let decoded = try WireJson.decoder.decode(ClientCommand.self, from: data)
        XCTAssertEqual(decoded, cmd)
    }

    func testProjectionScreenToBoardRoundTripAtAllSeatAngles() {
        let center = CGPoint(x: 600, y: 400)
        let hexSize = 55.0
        for rot in [0.0, 90.0, -90.0, 180.0, 45.0] {
            let tilt = 0.26
            let bx = 1.45
            let by = -0.92
            let screen = BoardProjection.boardToScreen(
                bx: bx,
                by: by,
                center: center,
                hexSizePx: hexSize,
                tilt: tilt,
                viewRotationDeg: rot
            )
            let (rx, ry) = BoardProjection.screenToBoard(
                point: screen,
                center: center,
                hexSizePx: hexSize,
                tilt: tilt,
                viewRotationDeg: rot
            )
            XCTAssertEqual(rx, bx, accuracy: 0.0001)
            XCTAssertEqual(ry, by, accuracy: 0.0001)
        }
    }
}
