package si.otoknaseljencev.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class ResourceType(val labelSl: String, val pluralSl: String) {
    LES("Les", "lesa"),
    GLINA("Glina", "gline"),
    VOLNA("Volna", "volne"),
    ZITO("Žito", "žita"),
    RUDA("Ruda", "rude")
}
