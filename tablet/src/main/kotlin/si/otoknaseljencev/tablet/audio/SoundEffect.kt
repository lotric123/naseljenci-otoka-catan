package si.otoknaseljencev.tablet.audio

import si.otoknaseljencev.shared.model.ResourceType

enum class SoundEffect(val assetFileName: String) {
    DICE_ROLL("kocke_met.wav"),
    ROBBER_SEVEN("kocke_sedmica.wav"),
    RESOURCE_LES("surovina_les.wav"),
    RESOURCE_GLINA("surovina_glina.wav"),
    RESOURCE_VOLNA("surovina_ovce.wav"),
    RESOURCE_ZITO("surovina_zito.wav"),
    RESOURCE_RUDA("surovina_kamen.wav"),
    RESOURCE_RECEIVE("surovina_prejem_kart.wav"),
    BUILD_ROAD("gradnja_cesta.wav"),
    BUILD_SETTLEMENT("gradnja_vas.wav"),
    BUILD_CITY("gradnja_mesto.wav"),
    BUY_DEV_CARD("karta_razvoja_nakup.wav"),
    PLAY_KNIGHT("karta_razvoja_vitez.wav"),
    PLAY_DEV_CARD("karta_razvoja_posebna.wav"),
    DISCARD("ropar_odmet_kart.wav"),
    ROBBER_MOVE("ropar_premik.wav"),
    ROBBER_STEAL("ropar_kraja.wav"),
    TRADE_PROPOSED("trgovanje_ponudba.wav"),
    TRADE_COMPLETE("trgovanje_sprejeto.wav"),
    TRADE_DECLINED("trgovanje_zavrnjeno.wav"),
    SPECIAL_AWARD("dosezek_posebna_karta.wav"),
    END_TURN("poteza_konec.wav"),
    TURN_START("poteza_zacetek.wav"),
    UI_CLICK("ui_klik.wav"),
    ERROR("ui_napaka.wav"),
    VICTORY("zmaga_fanfare.wav");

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
