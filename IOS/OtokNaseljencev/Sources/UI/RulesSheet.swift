import SwiftUI

struct RulesSheet: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ruleSection(
                    title: "1. Cilj igre",
                    body: "Prvi igralec, ki na svoji potezi zbere vsaj 10 točk zmage (naselja = 1, mesta = 2, Najdaljša cesta = +2, Največja vojska = +2, skrite karte Točke zmage = +1), takoj zmaga."
                )
                ruleSection(
                    title: "2. Povezava igralcev",
                    body: "Vsak igralec lahko igra prek spletnega brskalnika na svojem telefonu (prek prikazane QR kode ali URL-ja) ali neposredno na tablici z gumbom Igraj na tablici. Mizo lahko dopolnite z boti."
                )
                ruleSection(
                    title: "3. Začetna postavitev",
                    body: "Vrstni red gre naprej in nato vzvratno (kača). Vsak igralec postavi 2 začetni naselji in 2 cesti. Ob postavitvi drugega naselja prejmete začetne surovine s sosednjih polj."
                )
                ruleSection(
                    title: "4. Poteza in kocki",
                    body: "Na začetku poteze aktivni igralec vrže kocki. Vsota določi polja, ki prinesejo surovine vsem naseljem (1 karta) in mestom (2 karti) ob teh poljih, razen če na polju stoji ropar."
                )
                ruleSection(
                    title: "5. Sedmica in ropar",
                    body: "Ob metu 7 morajo vsi igralci z več kot 7 kartami odvreči polovico kart (zaokroženo navzdol). Nato aktivni igralec prestavi roparja na drugo polje in ukrade 1 naključno surovino igralcu ob tistem polju."
                )
                ruleSection(
                    title: "6. Gradnja in stroški",
                    body: "Cesta: 1 les + 1 glina (omejitev 15).\nNaselje: 1 les + 1 glina + 1 ovce + 1 žito (pravilo razdalje vsaj 2 križišči, omejitev 5).\nMesto: 2 žita + 3 kamni (nadgradnja naselja, omejitev 4).\nRazvojna karta: 1 ovca + 1 žito + 1 kamen."
                )
                ruleSection(
                    title: "7. Trgovanje in posebna priznanja",
                    body: "Na svoji potezi lahko menjaš z banko (4:1, oziroma 3:1 ali 2:1 na zasedenih pristaniščih) ali ponudiš menjavo soigralcem. Najdaljša neprekinjena cesta (vsaj 5 cest) in Največja vojska (vsaj 3 odigrani vitezi) prineseta +2 točki."
                )
            }
            .navigationTitle("Pravila igre")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Zapri") { dismiss() }
                }
            }
        }
    }

    private func ruleSection(title: String, body: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.headline)
                .foregroundColor(AppTheme.goldAccent)
            Text(body)
                .font(.subheadline)
        }
        .padding(.vertical, 4)
    }
}
