import Foundation

enum SoundEffect: String, CaseIterable {
    case dosezekPosebnaKarta = "dosezek_posebna_karta"
    case gradnjaCesta = "gradnja_cesta"
    case gradnjaMesto = "gradnja_mesto"
    case gradnjaVas = "gradnja_vas"
    case kartaRazvojaNakup = "karta_razvoja_nakup"
    case kartaRazvojaPosebna = "karta_razvoja_posebna"
    case kartaRazvojaVitez = "karta_razvoja_vitez"
    case kockeMet = "kocke_met"
    case kockeSedmica = "kocke_sedmica"
    case potezaKonec = "poteza_konec"
    case potezaZacetek = "poteza_zacetek"
    case roparKraja = "ropar_kraja"
    case roparOdmetKart = "ropar_odmet_kart"
    case roparPremik = "ropar_premik"
    case surovinaGlina = "surovina_glina"
    case surovinaKamen = "surovina_kamen"
    case surovinaLes = "surovina_les"
    case surovinaOvce = "surovina_ovce"
    case surovinaPrejemKart = "surovina_prejem_kart"
    case surovinaZito = "surovina_zito"
    case trgovanjePonudba = "trgovanje_ponudba"
    case trgovanjeSprejeto = "trgovanje_sprejeto"
    case trgovanjeZavrnjeno = "trgovanje_zavrnjeno"
    case uiKlik = "ui_klik"
    case uiNapaka = "ui_napaka"
    case zmagaFanfare = "zmaga_fanfare"

    static func forResource(_ resource: ResourceType) -> SoundEffect {
        switch resource {
        case .LES: return .surovinaLes
        case .GLINA: return .surovinaGlina
        case .VOLNA: return .surovinaOvce
        case .ZITO: return .surovinaZito
        case .RUDA: return .surovinaKamen
        }
    }
}
