import SwiftUI

extension Color {
    init(hex: UInt32) {
        let a = Double((hex >> 24) & 0xFF) / 255.0
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: a)
    }
}

enum AppTheme {
    static let deepOcean = Color(hex: 0xFF0A1D2E)
    static let oceanMid = Color(hex: 0xFF0F2D46)
    static let panelNavy = Color(hex: 0xEE102A43)
    static let cardNavy = Color(hex: 0xE616324F)
    static let goldAccent = Color(hex: 0xFFE6B84C)
    static let textPrimary = Color(hex: 0xFFF8FAFC)
    static let textMuted = Color(hex: 0xFFB0C4D8)
    static let successGreen = Color(hex: 0xFF22C55E)
    static let dangerRed = Color(hex: 0xFFEF4444)
    static let activeYellow = Color(hex: 0xFFFACC15)
}

extension PlayerColor {
    var swiftUIColor: Color {
        Color(hex: colorHex)
    }
}

extension ResourceType {
    var swiftUIColor: Color {
        switch self {
        case .LES: return Color(hex: 0xFF2E7D32)
        case .GLINA: return Color(hex: 0xFFD84315)
        case .VOLNA: return Color(hex: 0xFF7CB342)
        case .ZITO: return Color(hex: 0xFFF9A825)
        case .RUDA: return Color(hex: 0xFF607D8B)
        }
    }

    var shortEmoji: String {
        switch self {
        case .LES: return "🌲"
        case .GLINA: return "🧱"
        case .VOLNA: return "🐑"
        case .ZITO: return "🌾"
        case .RUDA: return "🪨"
        }
    }
}
