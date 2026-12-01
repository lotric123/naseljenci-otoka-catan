import SwiftUI

struct HexBoardCanvas: View, Animatable {
    let state: GameState
    let interactivePlayerId: String?
    var viewRotationDeg: Double
    var perspectiveTilt: Double
    let safeInsets: BoardSafeInsets
    let onVertexTap: (Int) -> Void
    let onEdgeTap: (Int) -> Void
    let onTileTap: (Int) -> Void

    @ObservedObject private var animations = TileAnimationController.shared
    private let topology = BoardTopology.shared

    var animatableData: AnimatablePair<Double, Double> {
        get { AnimatablePair(viewRotationDeg, perspectiveTilt) }
        set {
            viewRotationDeg = newValue.first
            perspectiveTilt = newValue.second
        }
    }

    var body: some View {
        GeometryReader { geo in
            let w = Double(geo.size.width)
            let h = Double(geo.size.height)
            let hexSize = BoardProjection.computeHexSizePx(
                width: w,
                height: h,
                rotationDeg: viewRotationDeg,
                safeInsets: safeInsets
            )
            let center = BoardProjection.computeBoardCenter(
                width: w,
                height: h,
                safeInsets: safeInsets
            )

            TimelineView(.animation(minimumInterval: 1.0 / 15.0)) { timeline in
                let animTime = timeline.date.timeIntervalSinceReferenceDate
                Canvas { context, _ in
                    drawBoard(
                        context: &context,
                        hexSize: hexSize,
                        center: center,
                        animTime: animTime
                    )
                }
            }
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onEnded { value in
                        handleTap(
                            at: value.location,
                            hexSize: hexSize,
                            center: center
                        )
                    }
            )
        }
    }

    // MARK: - Drawing

    private func drawBoard(
        context: inout GraphicsContext,
        hexSize: Double,
        center: CGPoint,
        animTime: TimeInterval
    ) {
        // 1. Sea Ring
        let seaEntries: [(coord: HexCoord, depth: Double)] = BoardProjection.seaRingCoords.map { coord in
            let (bx, by) = coord.toPixel(size: 1.0)
            return (coord, BoardProjection.viewerDepthKey(bx: bx, by: by, viewRotationDeg: viewRotationDeg))
        }.sorted { $0.depth < $1.depth }

        for entry in seaEntries {
            drawSeaHex(
                coord: entry.coord,
                context: &context,
                hexSize: hexSize,
                center: center,
                animTime: animTime
            )
        }

        // 2. Harbors
        for port in state.ports {
            drawPort(port, context: &context, hexSize: hexSize, center: center)
        }

        // 3. Land Tiles (sorted back-to-front)
        let sortedTiles = state.tiles.map { tile -> (Tile, Double) in
            let (bx, by) = tile.coord.toPixel(size: 1.0)
            return (tile, BoardProjection.viewerDepthKey(bx: bx, by: by, viewRotationDeg: viewRotationDeg))
        }.sorted { $0.1 < $1.1 }

        for (tile, _) in sortedTiles {
            drawLandTile(
                tile,
                context: &context,
                hexSize: hexSize,
                center: center,
                animTime: animTime
            )
        }

        // 4. Number Tokens
        for (tile, _) in sortedTiles {
            if let token = tile.numberToken {
                drawNumberToken(
                    token: token,
                    tile: tile,
                    hasRobber: tile.id == state.robber.tileId,
                    context: &context,
                    hexSize: hexSize,
                    center: center
                )
            }
        }

        // 5. Interactive Road Targets
        let validRoadEdges = computeValidRoadEdges()
        for eId in validRoadEdges {
            drawValidEdgeTarget(eId, context: &context, hexSize: hexSize, center: center)
        }

        // 6. Placed Roads (sorted back-to-front)
        let sortedRoads = state.roads.map { road -> (Road, Double) in
            let edge = topology.edges[road.edgeId]
            let mx = (topology.vertices[edge.v1].x + topology.vertices[edge.v2].x) * 0.5
            let my = (topology.vertices[edge.v1].y + topology.vertices[edge.v2].y) * 0.5
            return (road, BoardProjection.viewerDepthKey(bx: mx, by: my, viewRotationDeg: viewRotationDeg))
        }.sorted { $0.1 < $1.1 }

        for (road, _) in sortedRoads {
            drawRoad(road, context: &context, hexSize: hexSize, center: center, animTime: animTime)
        }

        // 7. Interactive Vertex Targets
        let validVertices = computeValidTargetVertices()
        for vId in validVertices {
            drawValidVertexTarget(vId, context: &context, hexSize: hexSize, center: center)
        }

        // 8. Placed Buildings + Robber (sorted back-to-front)
        enum Piece {
            case building(Building)
            case robber(Robber)
        }
        var pieces: [(Piece, Double)] = state.buildings.map { b in
            let v = topology.vertices[b.vertexId]
            return (.building(b), BoardProjection.viewerDepthKey(bx: v.x, by: v.y, viewRotationDeg: viewRotationDeg))
        }
        if state.tiles.indices.contains(state.robber.tileId) {
            let rTile = state.tiles[state.robber.tileId]
            let (rx, ry) = rTile.coord.toPixel(size: 1.0)
            pieces.append((.robber(state.robber), BoardProjection.viewerDepthKey(bx: rx, by: ry, viewRotationDeg: viewRotationDeg) + 0.05))
        }
        pieces.sort { $0.1 < $1.1 }

        for (piece, _) in pieces {
            switch piece {
            case let .building(b):
                drawBuilding(b, context: &context, hexSize: hexSize, center: center, animTime: animTime)
            case .robber:
                drawRobber(context: &context, hexSize: hexSize, center: center, animTime: animTime)
            }
        }
    }

    private func hexScreenPolygon(coord: HexCoord, hexSize: Double, center: CGPoint) -> (Path, [CGPoint], CGPoint, Double) {
        let (cxBoard, cyBoard) = coord.toPixel(size: 1.0)
        let centerPt = BoardProjection.boardToScreen(
            bx: cxBoard,
            by: cyBoard,
            center: center,
            hexSizePx: hexSize,
            tilt: perspectiveTilt,
            viewRotationDeg: viewRotationDeg
        )
        let persp = BoardProjection.perspectiveScaleAt(
            bx: cxBoard,
            by: cyBoard,
            tilt: perspectiveTilt,
            viewRotationDeg: viewRotationDeg
        )

        var pts: [CGPoint] = []
        pts.reserveCapacity(6)
        var path = Path()
        for i in 0..<6 {
            let (ox, oy) = HexCoord.cornerOffset(index: i, size: 1.0)
            let pt = BoardProjection.boardToScreen(
                bx: cxBoard + ox,
                by: cyBoard + oy,
                center: center,
                hexSizePx: hexSize,
                tilt: perspectiveTilt,
                viewRotationDeg: viewRotationDeg
            )
            pts.append(pt)
            if i == 0 {
                path.move(to: pt)
            } else {
                path.addLine(to: pt)
            }
        }
        path.closeSubpath()
        return (path, pts, centerPt, persp)
    }

    private func drawSeaHex(
        coord: HexCoord,
        context: inout GraphicsContext,
        hexSize: Double,
        center: CGPoint,
        animTime: TimeInterval
    ) {
        let (path, pts, centerPt, persp) = hexScreenPolygon(coord: coord, hexSize: hexSize, center: center)
        let hexW = (pts.map { Double($0.x) }.max() ?? 0) - (pts.map { Double($0.x) }.min() ?? 0)
        let hexH = (pts.map { Double($0.y) }.max() ?? 0) - (pts.map { Double($0.y) }.min() ?? 0)

        context.drawLayer { layer in
            layer.clip(to: path)
            if let img = animations.image(
                forAnimatedPath: "gfx/anime/morje_voda.webp",
                fallbackStaticPath: "gfx/morje_voda.png",
                at: animTime
            ) {
                let aspect = Double(img.size.width / max(1, img.size.height))
                let drawH = BoardProjection.tileSpriteTransformScale(
                    imageAspect: aspect,
                    hexWidth: hexW,
                    hexHeight: hexH,
                    rotationDeg: viewRotationDeg
                ) * 1.08 * min(1.3, max(0.85, persp))
                let drawW = drawH * aspect
                layer.translateBy(x: centerPt.x, y: centerPt.y)
                layer.rotate(by: .degrees(viewRotationDeg))
                layer.draw(
                    Image(uiImage: img),
                    in: CGRect(x: -drawW * 0.5, y: -drawH * 0.5, width: drawW, height: drawH)
                )
            } else {
                layer.fill(path, with: .color(Color(hex: 0xFF145277)))
            }
        }
        context.stroke(path, with: .color(Color(hex: 0x448AB4D8)), lineWidth: 1.0)
    }

    private func drawLandTile(
        _ tile: Tile,
        context: inout GraphicsContext,
        hexSize: Double,
        center: CGPoint,
        animTime: TimeInterval
    ) {
        let (path, pts, centerPt, persp) = hexScreenPolygon(coord: tile.coord, hexSize: hexSize, center: center)
        let hexW = (pts.map { Double($0.x) }.max() ?? 0) - (pts.map { Double($0.x) }.min() ?? 0)
        let hexH = (pts.map { Double($0.y) }.max() ?? 0) - (pts.map { Double($0.y) }.min() ?? 0)

        context.drawLayer { layer in
            layer.clip(to: path)
            let animPath = BoardProjection.animatedTileAssetPath(for: tile.type)
            let staticPath = BoardProjection.staticTileAssetPath(for: tile.type)
            if let img = animations.image(forAnimatedPath: animPath, fallbackStaticPath: staticPath, at: animTime) {
                let aspect = Double(img.size.width / max(1, img.size.height))
                let drawH = BoardProjection.tileSpriteTransformScale(
                    imageAspect: aspect,
                    hexWidth: hexW,
                    hexHeight: hexH,
                    rotationDeg: viewRotationDeg
                ) * 1.12 * min(1.35, max(0.85, persp))
                let drawW = drawH * aspect
                layer.translateBy(x: centerPt.x, y: centerPt.y)
                layer.rotate(by: .degrees(viewRotationDeg))
                layer.draw(
                    Image(uiImage: img),
                    in: CGRect(x: -drawW * 0.5, y: -drawH * 0.5, width: drawW, height: drawH)
                )
            } else {
                layer.fill(path, with: .color(fallbackColor(for: tile.type)))
            }
        }

        let isRobberTarget = state.phase == .PREMIK_ROPARJA && tile.id != state.robber.tileId
        let strokeColor = isRobberTarget ? Color(hex: 0xFFF59E0B) : Color(hex: 0xFFD9C38C)
        context.stroke(path, with: .color(strokeColor), lineWidth: isRobberTarget ? 3.0 : 2.0)
    }

    private func drawNumberToken(
        token: Int,
        tile: Tile,
        hasRobber: Bool,
        context: inout GraphicsContext,
        hexSize: Double,
        center: CGPoint
    ) {
        let (bx, by) = tile.coord.toPixel(size: 1.0)
        let pt = BoardProjection.boardToScreen(
            bx: bx,
            by: by,
            center: center,
            hexSizePx: hexSize,
            tilt: perspectiveTilt,
            viewRotationDeg: viewRotationDeg
        )
        let persp = BoardProjection.perspectiveScaleAt(bx: bx, by: by, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let r = hexSize * 0.31 * persp
        let yOffset = r * 0.14

        // Disc shadow & 3D thickness
        let shadowRect = CGRect(x: pt.x - r, y: pt.y - r * 0.8 + yOffset, width: r * 2, height: r * 1.65)
        context.fill(Path(ellipseIn: shadowRect), with: .color(Color.black.opacity(0.42)))

        let discRect = CGRect(x: pt.x - r, y: pt.y - r * 0.85, width: r * 2, height: r * 1.65)
        let fill = hasRobber ? Color(hex: 0xFFE2E8F0).opacity(0.75) : Color(hex: 0xFFFDF3D7)
        context.fill(Path(ellipseIn: discRect), with: .color(fill))
        context.stroke(Path(ellipseIn: discRect), with: .color(Color(hex: 0xFFB8860B)), lineWidth: 1.8)

        let isHot = token == 6 || token == 8
        let numColor = isHot ? Color(hex: 0xFFDC2626) : Color(hex: 0xFF1E293B)
        let dotsCount = max(1, 6 - abs(7 - token))
        let dots = String(repeating: "•", count: dotsCount)

        let numText = Text("\(token)")
            .font(.system(size: max(11, r * 0.92), weight: .heavy, design: .rounded))
            .foregroundColor(numColor)
        let dotText = Text(dots)
            .font(.system(size: max(7, r * 0.42), weight: .bold))
            .foregroundColor(numColor)

        context.draw(numText, at: CGPoint(x: pt.x, y: pt.y - r * 0.15), anchor: .center)
        context.draw(dotText, at: CGPoint(x: pt.x, y: pt.y + r * 0.42), anchor: .center)
    }

    private func drawPort(_ port: Port, context: inout GraphicsContext, hexSize: Double, center: CGPoint) {
        let edge = topology.edges[port.edgeId]
        let v1 = topology.vertices[edge.v1]
        let v2 = topology.vertices[edge.v2]
        let mx = (v1.x + v2.x) * 0.5
        let my = (v1.y + v2.y) * 0.5
        let dist = hypot(mx, my)
        let ux = mx / max(0.01, dist)
        let uy = my / max(0.01, dist)

        let bx = mx + ux * 0.62
        let by = my + uy * 0.62

        let pV1 = BoardProjection.boardToScreen(bx: v1.x, by: v1.y, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let pV2 = BoardProjection.boardToScreen(bx: v2.x, by: v2.y, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let pPort = BoardProjection.boardToScreen(bx: bx, by: by, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)

        var pier = Path()
        pier.move(to: pV1)
        pier.addLine(to: pPort)
        pier.move(to: pV2)
        pier.addLine(to: pPort)
        context.stroke(pier, with: .color(Color(hex: 0xFFD6B97A)), style: StrokeStyle(lineWidth: 3.5, lineCap: .round))

        let persp = BoardProjection.perspectiveScaleAt(bx: bx, by: by, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let r = hexSize * 0.30 * persp
        let badgeRect = CGRect(x: pPort.x - r, y: pPort.y - r, width: r * 2, height: r * 2)
        context.fill(Path(ellipseIn: badgeRect), with: .color(Color(hex: 0xFF133A56)))
        context.stroke(Path(ellipseIn: badgeRect), with: .color(AppTheme.goldAccent), lineWidth: 2.0)

        let title = port.type.specificResource == nil ? "3:1" : "2:1"
        let sub = port.type.specificResource?.shortEmoji ?? "⚓"
        context.draw(
            Text(title).font(.system(size: max(9, r * 0.62), weight: .bold)).foregroundColor(.white),
            at: CGPoint(x: pPort.x, y: pPort.y - r * 0.28),
            anchor: .center
        )
        context.draw(
            Text(sub).font(.system(size: max(10, r * 0.68))),
            at: CGPoint(x: pPort.x, y: pPort.y + r * 0.30),
            anchor: .center
        )
    }

    private func drawRoad(
        _ road: Road,
        context: inout GraphicsContext,
        hexSize: Double,
        center: CGPoint,
        animTime: TimeInterval
    ) {
        let edge = topology.edges[road.edgeId]
        let v1 = topology.vertices[edge.v1]
        let v2 = topology.vertices[edge.v2]
        let mx = (v1.x + v2.x) * 0.5
        let my = (v1.y + v2.y) * 0.5

        let p1 = BoardProjection.boardToScreen(bx: v1.x, by: v1.y, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let p2 = BoardProjection.boardToScreen(bx: v2.x, by: v2.y, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let pMid = BoardProjection.boardToScreen(bx: mx, by: my, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let persp = BoardProjection.perspectiveScaleAt(bx: mx, by: my, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)

        let ownerColor = state.player(byId: road.ownerId)?.color ?? .RDECA
        let orient = BoardProjection.roadOrientation(x1: v1.x, y1: v1.y, x2: v2.x, y2: v2.y, viewRotationDeg: viewRotationDeg)
        let assetPath = BoardProjection.animatedRoadAssetPath(orientation: orient, color: ownerColor)

        var basePath = Path()
        basePath.move(to: p1)
        basePath.addLine(to: p2)
        context.stroke(basePath, with: .color(Color.black.opacity(0.48)), style: StrokeStyle(lineWidth: max(6, hexSize * 0.16), lineCap: .round))
        context.stroke(basePath, with: .color(ownerColor.swiftUIColor), style: StrokeStyle(lineWidth: max(4, hexSize * 0.10), lineCap: .round))

        if let sprite = animations.image(forAnimatedPath: assetPath, at: animTime) {
            let size = hexSize * 0.92 * persp
            let rect = CGRect(x: pMid.x - size * 0.5, y: pMid.y - size * 0.5, width: size, height: size)
            context.draw(Image(uiImage: sprite), in: rect)
        }
    }

    private func drawBuilding(
        _ building: Building,
        context: inout GraphicsContext,
        hexSize: Double,
        center: CGPoint,
        animTime: TimeInterval
    ) {
        let v = topology.vertices[building.vertexId]
        let pt = BoardProjection.boardToScreen(bx: v.x, by: v.y, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let persp = BoardProjection.perspectiveScaleAt(bx: v.x, by: v.y, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let ownerColor = state.player(byId: building.ownerId)?.color ?? .RDECA

        let shadowW = hexSize * (building.type == .MESTO ? 0.55 : 0.44) * persp
        let shadowRect = CGRect(x: pt.x - shadowW * 0.5, y: pt.y - shadowW * 0.25, width: shadowW, height: shadowW * 0.55)
        context.fill(Path(ellipseIn: shadowRect), with: .color(Color.black.opacity(0.45)))

        let assetPath = BoardProjection.animatedBuildingAssetPath(type: building.type, color: ownerColor)
        if let sprite = animations.image(forAnimatedPath: assetPath, at: animTime) {
            let size = hexSize * (building.type == .MESTO ? 1.05 : 0.88) * persp
            let rect = CGRect(
                x: pt.x - size * 0.5,
                y: pt.y - size * 0.62,
                width: size,
                height: size
            )
            context.draw(Image(uiImage: sprite), in: rect)
        } else {
            let r = hexSize * (building.type == .MESTO ? 0.24 : 0.18) * persp
            let box = CGRect(x: pt.x - r, y: pt.y - r, width: r * 2, height: r * 2)
            let shape = building.type == .MESTO ? Path(box) : Path(ellipseIn: box)
            context.fill(shape, with: .color(ownerColor.swiftUIColor))
            context.stroke(shape, with: .color(.white), lineWidth: 2)
        }
    }

    private func drawRobber(
        context: inout GraphicsContext,
        hexSize: Double,
        center: CGPoint,
        animTime: TimeInterval
    ) {
        guard state.tiles.indices.contains(state.robber.tileId) else { return }
        let tile = state.tiles[state.robber.tileId]
        let (bx, by) = tile.coord.toPixel(size: 1.0)
        let pt = BoardProjection.boardToScreen(bx: bx, by: by, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let persp = BoardProjection.perspectiveScaleAt(bx: bx, by: by, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)

        let shadowW = hexSize * 0.48 * persp
        context.fill(
            Path(ellipseIn: CGRect(x: pt.x - shadowW * 0.5, y: pt.y + shadowW * 0.08, width: shadowW, height: shadowW * 0.48)),
            with: .color(Color.black.opacity(0.55))
        )

        if let sprite = animations.image(forAnimatedPath: "gfx/anime/ropar.webp", at: animTime) {
            let size = hexSize * 0.86 * persp
            context.draw(
                Image(uiImage: sprite),
                in: CGRect(x: pt.x - size * 0.5, y: pt.y - size * 0.65, width: size, height: size)
            )
        } else {
            let r = hexSize * 0.24 * persp
            let circle = Path(ellipseIn: CGRect(x: pt.x - r, y: pt.y - r * 1.4, width: r * 2, height: r * 2))
            context.fill(circle, with: .color(Color(hex: 0xFF1F2937)))
            context.stroke(circle, with: .color(AppTheme.goldAccent), lineWidth: 2.2)
        }
    }

    private func drawValidEdgeTarget(_ edgeId: Int, context: inout GraphicsContext, hexSize: Double, center: CGPoint) {
        let edge = topology.edges[edgeId]
        let v1 = topology.vertices[edge.v1]
        let v2 = topology.vertices[edge.v2]
        let p1 = BoardProjection.boardToScreen(bx: v1.x, by: v1.y, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let p2 = BoardProjection.boardToScreen(bx: v2.x, by: v2.y, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        var path = Path()
        path.move(to: p1)
        path.addLine(to: p2)
        context.stroke(path, with: .color(Color(hex: 0xBBFACC15)), style: StrokeStyle(lineWidth: max(4, hexSize * 0.12), lineCap: .round, dash: [6, 4]))
    }

    private func drawValidVertexTarget(_ vertexId: Int, context: inout GraphicsContext, hexSize: Double, center: CGPoint) {
        let v = topology.vertices[vertexId]
        let pt = BoardProjection.boardToScreen(bx: v.x, by: v.y, center: center, hexSizePx: hexSize, tilt: perspectiveTilt, viewRotationDeg: viewRotationDeg)
        let r = max(6.0, hexSize * 0.16)
        let circle = Path(ellipseIn: CGRect(x: pt.x - r, y: pt.y - r, width: r * 2, height: r * 2))
        context.fill(circle, with: .color(Color(hex: 0x8838BDF8)))
        context.stroke(circle, with: .color(.white), lineWidth: 1.8)
    }

    // MARK: - Interactive Target Computation & Hit Testing

    private func computeValidTargetVertices() -> [Int] {
        guard let pId = interactivePlayerId else { return [] }
        let intent = state.buildIntentByPlayer[pId] ?? .NONE

        if state.phase == .ZACETNA_POSTAVITEV_NASELJA {
            return topology.vertices.map { $0.id }.filter { vId in
                guard !state.buildings.contains(where: { $0.vertexId == vId }) else { return false }
                let adj = topology.vertices[vId].adjacentVertexIds
                return !state.buildings.contains { adj.contains($0.vertexId) }
            }
        }
        guard state.phase == .GLAVNA_FAZA else { return [] }
        if intent == .CITY {
            return state.buildings.filter { $0.ownerId == pId && $0.type == .NASELJE }.map { $0.vertexId }
        }
        if intent == .SETTLEMENT {
            return topology.vertices.map { $0.id }.filter { vId in
                guard !state.buildings.contains(where: { $0.vertexId == vId }) else { return false }
                let adj = topology.vertices[vId].adjacentVertexIds
                guard !state.buildings.contains(where: { adj.contains($0.vertexId) }) else { return false }
                let adjEdges = topology.vertices[vId].adjacentEdgeIds
                return state.roads.contains { $0.ownerId == pId && adjEdges.contains($0.edgeId) }
            }
        }
        return []
    }

    private func computeValidRoadEdges() -> [Int] {
        guard let pId = interactivePlayerId else { return [] }
        let intent = state.buildIntentByPlayer[pId] ?? .NONE

        if state.phase == .ZACETNA_POSTAVITEV_CESTE, let settleV = state.lastSetupSettlementVertexId {
            return topology.vertices[settleV].adjacentEdgeIds.filter { eId in
                !state.roads.contains { $0.edgeId == eId }
            }
        }

        if state.phase == .GRADNJA_CEST_KARTA || (state.phase == .GLAVNA_FAZA && intent == .ROAD) {
            return topology.edges.map { $0.id }.filter { eId in
                !state.roads.contains { $0.edgeId == eId } &&
                GameEngine.shared.isEdgeConnectedToPlayerNetwork(state, edgeId: eId, playerId: pId)
            }
        }
        return []
    }

    private func handleTap(at point: CGPoint, hexSize: Double, center: CGPoint) {
        let (bx, by) = BoardProjection.screenToBoard(
            point: point,
            center: center,
            hexSizePx: hexSize,
            tilt: perspectiveTilt,
            viewRotationDeg: viewRotationDeg
        )

        if state.phase == .PREMIK_ROPARJA {
            if let nearestTile = state.tiles.min(by: {
                let (ax, ay) = $0.coord.toPixel(size: 1.0)
                let (cx, cy) = $1.coord.toPixel(size: 1.0)
                return hypot(ax - bx, ay - by) < hypot(cx - bx, cy - by)
            }) {
                let (tx, ty) = nearestTile.coord.toPixel(size: 1.0)
                if hypot(tx - bx, ty - by) < 0.92 {
                    onTileTap(nearestTile.id)
                }
            }
            return
        }

        let intent = interactivePlayerId.flatMap { state.buildIntentByPlayer[$0] } ?? .NONE

        if state.phase == .ZACETNA_POSTAVITEV_NASELJA || intent == .SETTLEMENT || intent == .CITY {
            if let vId = nearestVertex(bx: bx, by: by, maxDist: 0.42) {
                onVertexTap(vId)
                return
            }
        }

        if state.phase == .ZACETNA_POSTAVITEV_CESTE || state.phase == .GRADNJA_CEST_KARTA || intent == .ROAD {
            if let eId = nearestEdge(bx: bx, by: by, maxDist: 0.40) {
                onEdgeTap(eId)
                return
            }
        }

        // Fallback when intent is NONE in GLAVNA_FAZA
        if state.phase == .GLAVNA_FAZA {
            if let vId = nearestVertex(bx: bx, by: by, maxDist: 0.30) {
                onVertexTap(vId)
            } else if let eId = nearestEdge(bx: bx, by: by, maxDist: 0.28) {
                onEdgeTap(eId)
            }
        }
    }

    private func nearestVertex(bx: Double, by: Double, maxDist: Double) -> Int? {
        var bestId: Int? = nil
        var bestDist = maxDist
        for v in topology.vertices {
            let d = hypot(v.x - bx, v.y - by)
            if d < bestDist {
                bestDist = d
                bestId = v.id
            }
        }
        return bestId
    }

    private func nearestEdge(bx: Double, by: Double, maxDist: Double) -> Int? {
        var bestId: Int? = nil
        var bestDist = maxDist
        for e in topology.edges {
            let mx = (topology.vertices[e.v1].x + topology.vertices[e.v2].x) * 0.5
            let my = (topology.vertices[e.v1].y + topology.vertices[e.v2].y) * 0.5
            let d = hypot(mx - bx, my - by)
            if d < bestDist {
                bestDist = d
                bestId = e.id
            }
        }
        return bestId
    }

    private func fallbackColor(for type: TileType) -> Color {
        switch type {
        case .GOZD: return Color(hex: 0xFF1B4332)
        case .HRIB: return Color(hex: 0xFF9C4221)
        case .PASNIK: return Color(hex: 0xFF4D7C0F)
        case .NJIVA: return Color(hex: 0xFFD97706)
        case .GORA: return Color(hex: 0xFF475569)
        case .PUSCAVA: return Color(hex: 0xFFC2A36B)
        }
    }
}
