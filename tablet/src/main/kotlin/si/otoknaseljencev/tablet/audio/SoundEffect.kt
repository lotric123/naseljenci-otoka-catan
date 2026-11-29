package si.otoknaseljencev.tablet.audio

import si.otoknaseljencev.shared.model.ResourceType

enum class SoundEffect {
    DICE_ROLL,
    RESOURCE_LES,
    RESOURCE_GLINA,
    RESOURCE_VOLNA,
    RESOURCE_ZITO,
    RESOURCE_RUDA,
    BUILD_ROAD,
    BUILD_SETTLEMENT,
    BUILD_CITY,
    BUY_DEV_CARD,
    PLAY_KNIGHT,
    PLAY_DEV_CARD,
    ROBBER_SEVEN,
    ROBBER_MOVE,
    DISCARD,
    TRADE_PROPOSED,
    TRADE_COMPLETE,
    END_TURN,
    UNDO,
    GAME_START,
    VICTORY,
    ERROR;

    companion object {
        fun forResource(resource: ResourceType): SoundEffect = when (resource) {
            ResourceType.LES -> RESOURCE_LES
            ResourceType.GLINA -> RESOURCE_GLINA
            ResourceType.VOLNA -> RESOURCE_VOLNA
            ResourceType.ZITO -> RESOURCE_ZITO
            ResourceType.RUDA -> RESOURCE_RUDA
        }
    }
}
