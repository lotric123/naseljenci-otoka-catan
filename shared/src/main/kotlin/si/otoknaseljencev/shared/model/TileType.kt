package si.otoknaseljencev.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class TileType(val labelSl: String, val resource: ResourceType?) {
    GOZD("Gozd", ResourceType.LES),
    HRIB("Hrib", ResourceType.GLINA),
    PASNIK("Pašnik", ResourceType.VOLNA),
    NJIVA("Njiva", ResourceType.ZITO),
    GORA("Gora", ResourceType.RUDA),
    PUSCAVA("Puščava", null)
}
