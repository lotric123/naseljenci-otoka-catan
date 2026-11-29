package si.otoknaseljencev.shared.engine

import si.otoknaseljencev.shared.model.ResourceType

object BuildCosts {
    const val MAX_ROADS = 15
    const val MAX_SETTLEMENTS = 5
    const val MAX_CITIES = 4

    val ROAD: Map<ResourceType, Int> = mapOf(
        ResourceType.LES to 1,
        ResourceType.GLINA to 1
    )

    val SETTLEMENT: Map<ResourceType, Int> = mapOf(
        ResourceType.LES to 1,
        ResourceType.GLINA to 1,
        ResourceType.VOLNA to 1,
        ResourceType.ZITO to 1
    )

    val CITY: Map<ResourceType, Int> = mapOf(
        ResourceType.ZITO to 2,
        ResourceType.RUDA to 3
    )

    val DEV_CARD: Map<ResourceType, Int> = mapOf(
        ResourceType.VOLNA to 1,
        ResourceType.ZITO to 1,
        ResourceType.RUDA to 1
    )

    fun hasResources(hand: Map<ResourceType, Int>, cost: Map<ResourceType, Int>): Boolean =
        cost.all { (res, needed) -> (hand[res] ?: 0) >= needed }

    fun addResources(
        hand: Map<ResourceType, Int>,
        delta: Map<ResourceType, Int>
    ): Map<ResourceType, Int> = ResourceType.entries.associateWith { res ->
        (hand[res] ?: 0) + (delta[res] ?: 0)
    }

    fun addResource(
        hand: Map<ResourceType, Int>,
        resource: ResourceType,
        count: Int
    ): Map<ResourceType, Int> = addResources(hand, mapOf(resource to count))

    fun subtractResources(
        hand: Map<ResourceType, Int>,
        cost: Map<ResourceType, Int>
    ): Map<ResourceType, Int> = ResourceType.entries.associateWith { res ->
        ((hand[res] ?: 0) - (cost[res] ?: 0)).coerceAtLeast(0)
    }
}
