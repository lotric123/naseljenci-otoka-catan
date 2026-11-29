package si.otoknaseljencev.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class PlayerColor(val labelSl: String, val colorHex: Long) {
    RDECA("Rdeča", 0xFFE53935),
    MODRA("Modra", 0xFF1E88E5),
    ORANZNA("Oranžna", 0xFFFB8C00),
    ZELENA("Zelena", 0xFF43A047)
}

@Serializable
enum class SeatPosition(val rotationDegrees: Float, val labelSl: String) {
    SPODAJ(0f, "Spodaj"),
    LEVO(90f, "Levo"),
    ZGORAJ(180f, "Zgoraj"),
    DESNO(270f, "Desno")
}

@Serializable
enum class BotDifficulty(val labelSl: String) {
    LAHKA("Lahka"),
    SREDNJA("Srednja"),
    TEZKA("Težka")
}

@Serializable
data class PlayerState(
    val id: String,
    val ime: String,
    val barva: PlayerColor,
    val smerSedenja: SeatPosition,
    val surovine: Map<ResourceType, Int> = ResourceType.entries.associateWith { 0 },
    val razvojneKarte: List<DevCardInHand> = emptyList(),
    val odigraniVitezi: Int = 0,
    val javneTockeZmage: Int = 0,
    val skriteTockeZmage: Int = 0,
    val imaNajdaljsoCesto: Boolean = false,
    val imaNajvecjoVojsko: Boolean = false,
    val povezan: Boolean = true,
    val botDifficulty: BotDifficulty? = null
) {
    val isBot: Boolean get() = botDifficulty != null

    fun totalResources(): Int = surovine.values.sum()

    fun resourceCount(type: ResourceType): Int = surovine[type] ?: 0

    fun totalVictoryPoints(): Int = javneTockeZmage + skriteTockeZmage
}
