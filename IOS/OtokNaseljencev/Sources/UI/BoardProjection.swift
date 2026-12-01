import CoreGraphics
import Foundation

enum BoardRotationMode: String, CaseIterable {
    case followActivePlayer = "FOLLOW_ACTIVE"
    case fixed = "FIXED"

    var labelSl: String {
        switch self {
        case .followActivePlayer: return "Pogled"
        case .fixed: return "Fiksno"
        }
    }
}

enum RoadOrientation {
    case vertical
    case downRight
    case downLeft
}

struct BoardSafeInsets {
    var top: Double = 24
    var bottom: Double = 24
    var left: Double = 24
    var right: Double = 24
}

enum BoardProjection {
    static let isoScaleY: Double = 0.32 * 1.7320508075688772

    static let seaRingCoords: [HexCoord] = {
        var ring: [HexCoord] = []
        for r in -3...3 {
            for q in -3...3 {
                let dist = max(abs(q), abs(r), abs(q + r))
                if dist == 3 {
                    ring.append(HexCoord(q: q, r: r))
                }
            }
        }
        return ring
    }()

    static func targetViewFacing(mode: BoardRotationMode, activeSeat: SeatPosition?) -> Double {
        guard mode == .followActivePlayer, let seat = activeSeat else { return 0.0 }
        switch seat {
        case .SPODAJ: return 0.0
        case .LEVO: return -90.0
        case .ZGORAJ: return 180.0
        case .DESNO: return 90.0
        }
    }

    static func targetPerspectiveTilt(mode: BoardRotationMode, activeSeat: SeatPosition?) -> Double {
        guard mode == .followActivePlayer, let seat = activeSeat else { return 0.28 }
        switch seat {
        case .SPODAJ: return 0.28
        case .LEVO, .DESNO: return 0.24
        case .ZGORAJ: return 0.26
        }
    }

    static func shortestRotationDelta(from currentDeg: Double, to targetDeg: Double) -> Double {
        var diff = (targetDeg - currentDeg).truncatingRemainder(dividingBy: 360.0)
        if diff > 180.0 { diff -= 360.0 }
        if diff < -180.0 { diff += 360.0 }
        return diff
    }

    static func computeHexSizePx(
        width: Double,
        height: Double,
        rotationDeg: Double,
        safeInsets: BoardSafeInsets
    ) -> Double {
        let usableW = max(160.0, width - safeInsets.left - safeInsets.right)
        let usableH = max(160.0, height - safeInsets.top - safeInsets.bottom)

        let rad = rotationDeg * .pi / 180.0
        let c = abs(cos(rad))
        let s = abs(sin(rad))

        let baseSpanX = 3.5 * HexCoord.sqrt3 + 1.0
        let baseSpanY = 6.2
        let rotSpanX = baseSpanX * c + baseSpanY * s
        let rotSpanY = (baseSpanX * s + baseSpanY * c) * isoScaleY

        let byWidth = usableW / max(1.0, rotSpanX * 1.18)
        let byHeight = usableH / max(1.0, rotSpanY * 1.25)
        return max(18.0, min(byWidth, byHeight))
    }

    static func computeBoardCenter(
        width: Double,
        height: Double,
        safeInsets: BoardSafeInsets
    ) -> CGPoint {
        let cx = safeInsets.left + max(0.0, width - safeInsets.left - safeInsets.right) * 0.5
        let cy = safeInsets.top + max(0.0, height - safeInsets.top - safeInsets.bottom) * 0.5
        return CGPoint(x: cx, y: cy)
    }

    static func boardToScreen(
        bx: Double,
        by: Double,
        center: CGPoint,
        hexSizePx: Double,
        tilt: Double,
        viewRotationDeg: Double
    ) -> CGPoint {
        let rad = viewRotationDeg * .pi / 180.0
        let cosA = cos(rad)
        let sinA = sin(rad)
        let rx = bx * cosA - by * sinA
        let ry = bx * sinA + by * cosA

        let k = tilt / 4.0
        let denom = max(0.45, 1.0 - k * ry)
        let persp = 1.0 / denom

        return CGPoint(
            x: center.x + rx * hexSizePx * persp,
            y: center.y + ry * hexSizePx * isoScaleY * persp
        )
    }

    static func perspectiveScaleAt(
        bx: Double,
        by: Double,
        tilt: Double,
        viewRotationDeg: Double
    ) -> Double {
        let rad = viewRotationDeg * .pi / 180.0
        let ry = bx * sin(rad) + by * cos(rad)
        let denom = max(0.45, 1.0 - (tilt / 4.0) * ry)
        return 1.0 / denom
    }

    static func screenToBoard(
        point: CGPoint,
        center: CGPoint,
        hexSizePx: Double,
        tilt: Double,
        viewRotationDeg: Double
    ) -> (Double, Double) {
        let dx = (point.x - center.x) / max(1.0, hexSizePx)
        let dy = (point.y - center.y) / max(1.0, hexSizePx * isoScaleY)

        let k = tilt / 4.0
        let ry = dy / max(0.25, 1.0 + k * dy)
        let denom = max(0.45, 1.0 - k * ry)
        let persp = 1.0 / denom
        let rx = dx / persp

        let rad = viewRotationDeg * .pi / 180.0
        let cosA = cos(rad)
        let sinA = sin(rad)
        let bx = rx * cosA + ry * sinA
        let by = -rx * sinA + ry * cosA
        return (bx, by)
    }

    static func viewerDepthKey(
        bx: Double,
        by: Double,
        viewRotationDeg: Double
    ) -> Double {
        let rad = viewRotationDeg * .pi / 180.0
        return bx * sin(rad) + by * cos(rad)
    }

    static func roadOrientation(
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        viewRotationDeg: Double
    ) -> RoadOrientation {
        let dx = x2 - x1
        let dy = y2 - y1
        let rad = viewRotationDeg * .pi / 180.0
        let rx = dx * cos(rad) - dy * sin(rad)
        let ry = dx * sin(rad) + dy * cos(rad)

        var angleDeg = atan2(ry, rx) * 180.0 / .pi
        angleDeg = angleDeg.truncatingRemainder(dividingBy: 180.0)
        if angleDeg < 0 { angleDeg += 180.0 }

        if abs(angleDeg - 90.0) < 22.0 {
            return .vertical
        } else if angleDeg < 90.0 {
            return .downRight
        } else {
            return .downLeft
        }
    }

    static func tileSpriteTransformScale(
        imageAspect: Double,
        hexWidth: Double,
        hexHeight: Double,
        rotationDeg: Double
    ) -> Double {
        let rad = rotationDeg * .pi / 180.0
        let c = abs(cos(rad))
        let s = abs(sin(rad))
        let effW = max(1.0, hexWidth)
        let effH = max(1.0, hexHeight)
        let baseScale = max(effW / max(0.1, imageAspect), effH)
        let rotMultiplier = max(1.0, c + s * 0.72)
        return baseScale * rotMultiplier
    }

    static func staticTileAssetPath(for type: TileType) -> String {
        switch type {
        case .GOZD: return "gfx/gozd_les.png"
        case .HRIB: return "gfx/hribi_opeka.png"
        case .PASNIK: return "gfx/pasniki_ovce.png"
        case .NJIVA: return "gfx/polja_zito.png"
        case .GORA: return "gfx/gore_ruda.png"
        case .PUSCAVA: return "gfx/puscava.png"
        }
    }

    static func animatedTileAssetPath(for type: TileType) -> String {
        switch type {
        case .GOZD: return "gfx/anime/gozd_les.webp"
        case .HRIB: return "gfx/anime/hribi_opeka.webp"
        case .PASNIK: return "gfx/anime/pasniki_ovce.webp"
        case .NJIVA: return "gfx/anime/polja_zito.webp"
        case .GORA: return "gfx/anime/gore_ruda.webp"
        case .PUSCAVA: return "gfx/anime/puscava.webp"
        }
    }

    static func colorSuffix(for color: PlayerColor) -> String {
        switch color {
        case .RDECA: return "rdeca"
        case .MODRA: return "modra"
        case .ORANZNA: return "oranzna"
        case .ZELENA: return "bela"
        }
    }

    static func animatedBuildingAssetPath(type: BuildingType, color: PlayerColor) -> String {
        let suffix = colorSuffix(for: color)
        switch type {
        case .NASELJE: return "gfx/anime/naselje_\(suffix).webp"
        case .MESTO: return "gfx/anime/mesto_\(suffix).webp"
        }
    }

    static func animatedRoadAssetPath(orientation: RoadOrientation, color: PlayerColor) -> String {
        let suffix = colorSuffix(for: color)
        switch orientation {
        case .vertical: return "gfx/anime/cesta_navpicna_\(suffix).webp"
        case .downRight: return "gfx/anime/cesta_desno_dol_\(suffix).webp"
        case .downLeft: return "gfx/anime/cesta_desno_gor_\(suffix).webp"
        }
    }
}
