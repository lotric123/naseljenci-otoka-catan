package si.otoknaseljencev.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class PortType(
    val ratio: Int,
    val resource: ResourceType?,
    val labelSl: String
) {
    SPLOSNO_3_1(3, null, "3:1"),
    LES_2_1(2, ResourceType.LES, "2:1 Les"),
    GLINA_2_1(2, ResourceType.GLINA, "2:1 Glina"),
    VOLNA_2_1(2, ResourceType.VOLNA, "2:1 Volna"),
    ZITO_2_1(2, ResourceType.ZITO, "2:1 Žito"),
    RUDA_2_1(2, ResourceType.RUDA, "2:1 Ruda")
}

@Serializable
data class Port(
    val id: Int,
    val edgeId: Int,
    val vertexIds: List<Int>,
    val type: PortType
)

@Serializable
data class Tile(
    val coord: HexCoord,
    val type: TileType,
    val numberToken: Int?
)

@Serializable
data class Road(
    val edgeId: Int,
    val playerId: String
)

@Serializable
enum class BuildingType(val labelSl: String) {
    NASELJE("Naselje"),
    MESTO("Mesto")
}

@Serializable
data class Building(
    val vertexId: Int,
    val playerId: String,
    val type: BuildingType
)

@Serializable
data class Robber(
    val tileCoord: HexCoord
)

@Serializable
enum class DevCardType(val titleSl: String, val descriptionSl: String) {
    VITEZ(
        "Vitez",
        "Prestavi roparja na drugo polje in ukradi 1 naključno surovino sosednjemu igralcu."
    ),
    GRADNJA_CEST(
        "Gradnja cest",
        "Brezplačno postavi do 2 cesti na igralno ploščo."
    ),
    LETO_OBILJA(
        "Leto obilja",
        "Takoj prejmi 2 poljubni surovini iz zaloge."
    ),
    MONOPOL(
        "Monopol",
        "Izberi vrsto surovine; vsi ostali igralci ti morajo izročiti vse svoje karte te surovine."
    ),
    TOCKA_ZMAGE(
        "Točka zmage",
        "Prinaša +1 skrito točko zmage (samodejno se prišteje k skupnim točkam)."
    )
}

@Serializable
data class DevCardInHand(
    val id: String,
    val type: DevCardType,
    val boughtOnTurn: Int
)
