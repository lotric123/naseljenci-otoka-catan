import Foundation

enum BuildCosts {
    static let maxRoads = 15
    static let maxSettlements = 5
    static let maxCities = 4

    static let road: [ResourceType: Int] = [
        .LES: 1,
        .GLINA: 1
    ]

    static let settlement: [ResourceType: Int] = [
        .LES: 1,
        .GLINA: 1,
        .VOLNA: 1,
        .ZITO: 1
    ]

    static let city: [ResourceType: Int] = [
        .ZITO: 2,
        .RUDA: 3
    ]

    static let devCard: [ResourceType: Int] = [
        .VOLNA: 1,
        .ZITO: 1,
        .RUDA: 1
    ]

    static func hasResources(_ hand: [ResourceType: Int], cost: [ResourceType: Int]) -> Bool {
        for (res, need) in cost {
            if (hand[res] ?? 0) < need {
                return false
            }
        }
        return true
    }

    static func subtractResources(_ hand: [ResourceType: Int], cost: [ResourceType: Int]) -> [ResourceType: Int] {
        var result = normalizedHand(hand)
        for (res, need) in cost {
            result[res] = max(0, (result[res] ?? 0) - need)
        }
        return result
    }

    static func addResources(_ hand: [ResourceType: Int], delta: [ResourceType: Int]) -> [ResourceType: Int] {
        var result = normalizedHand(hand)
        for (res, amount) in delta where amount > 0 {
            result[res] = (result[res] ?? 0) + amount
        }
        return result
    }

    static func normalizedHand(_ hand: [ResourceType: Int]) -> [ResourceType: Int] {
        var result: [ResourceType: Int] = [:]
        for res in ResourceType.allCases {
            result[res] = max(0, hand[res] ?? 0)
        }
        return result
    }
}
