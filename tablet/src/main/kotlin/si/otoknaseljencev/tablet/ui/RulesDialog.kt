package si.otoknaseljencev.tablet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

@Composable
fun RulesDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .widthIn(max = 760.dp)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        title = {
            Text(
                text = "Navodila in pravila igre – Otok Naseljencev",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RulesSection(
                    title = "1. Cilj igre (10 točk zmage)",
                    bullets = listOf(
                        "Zmaga igralec, ki na svojem krogu prvi doseže 10 ali več točk zmage (TZ).",
                        "Naselje = 1 TZ  |  Mesto = 2 TZ.",
                        "Najdaljša neprekinjena cesta (vsaj 5 cest) = +2 TZ. Če nasprotnik vmes postavi naselje, se cesta prekine.",
                        "Največja vojska (vsaj 3 odigrani Vitezi) = +2 TZ.",
                        "Razvojne karte »Točka zmage« prinašajo po +1 skrito TZ (na telefonu se štejejo samodejno)."
                    )
                )

                RulesSection(
                    title = "2. Povezovanje telefonov in upravljanje mize",
                    bullets = listOf(
                        "Tablica je skupna igralna plošča. Telefoni (Android ali iPhone) se povežejo s skeniranjem QR kode ali vnosom spletnega naslova v brskalniku – brez nameščanja aplikacije.",
                        "V avli vsakemu igralcu določi stran sedenja (Spodaj, Zgoraj, Levo, Desno), da se njegova kartica obrne proti njemu.",
                        "Če se komu izprazni telefon, lahko aktivni igralec potezo odigra neposredno prek gumba »Igraj na tablici«.",
                        "Gumb »Razveljavi« razveljavi zadnjo potezo; igra se samodejno shranjuje."
                    )
                )

                RulesSection(
                    title = "3. Začetna postavitev",
                    bullets = listOf(
                        "Vsak igralec postavi 2 naselji in ob vsakem po 1 sosednjo cesto (1. krog naprej, 2. krog v obratnem vrstnem redu).",
                        "Ob postavitvi 2. naselja vsak igralec takoj prejme po 1 začetno surovino z vseh sosednjih polj.",
                        "Pravilo razmika: novo naselje mora biti vedno vsaj 2 roba oddaljeno od katerega koli obstoječega naselja ali mesta."
                    )
                )

                RulesSection(
                    title = "4. Potek kroga",
                    bullets = listOf(
                        "1) Met kock: aktivni igralec vrže 2 kocki. Če je vsota ≠ 7, vsa polja s to številko (kjer ni roparja) razdelijo surovine: 1 za naselje, 2 za mesto.",
                        "2) Če pade 7: vsak igralec z več kot 7 kartami mora na telefonu izbrati in odložiti polovico kart (navzdol zaokroženo).",
                        "3) Premik roparja: aktivni igralec na tablici tapne drugo polje za roparja in naključno ukrade 1 karto izbranemu igralcu ob tem polju.",
                        "4) Glavna faza: igralec lahko gradi, kupuje razvojne karte ter trguje z banko ali soigralci v poljubnem vrstnem redu, nato pritisne »Končaj krog«."
                    )
                )

                RulesSection(
                    title = "5. Stroški gradnje in omejitve figuric",
                    bullets = listOf(
                        "Cesta (največ 15): 1x Les + 1x Glina. Dotikati se mora tvojega naselja, mesta ali neprekinjene ceste.",
                        "Naselje (največ 5): 1x Les + 1x Glina + 1x Volna + 1x Žito. Mora biti na prostem križišču ob tvoji cesti (pravilo razmika 1 roba). Če imaš že 5 naselij, najprej nadgradi eno v mesto.",
                        "Mesto (največ 4): 2x Žito + 3x Ruda. Nadgradi tvoje obstoječe naselje (prinaša dvojni pridelek in sprosti figurico naselja).",
                        "Razvojna karta: 1x Volna + 1x Žito + 1x Ruda."
                    )
                )

                RulesSection(
                    title = "6. Trgovanje in pristanišča",
                    bullets = listOf(
                        "Banka: privzeto razmerje 4:1. Če imaš naselje/mesto ob splošnem pristanišču, menjaš 3:1; ob specializiranem pristanišču za določeno surovino pa 2:1.",
                        "Soigralci: aktivni igralec pošlje ponudbo na vse telefone; drugi igralci jo lahko sprejmejo (če imajo zahtevane surovine) ali zavrnejo."
                    )
                )

                RulesSection(
                    title = "7. Razvojne karte",
                    bullets = listOf(
                        "V enem krogu lahko odigraš največ 1 akcijsko razvojno karto; karte, kupljene v tekočem krogu, lahko odigraš od naslednjega kroga dalje (pred metom kock ali v glavni fazi).",
                        "Vitez: prestavi roparja na drugo polje, ukradi 1 karto in povečaj svojo vojsko.",
                        "Gradnja cest: takoj brezplačno postavi do 2 cesti na ploščo.",
                        "Leto obilja: izberi in prejmi 2 poljubni surovini iz zaloge.",
                        "Monopol: izberi vrsto surovine; vsi soigralci ti morajo predati vse svoje karte te surovine.",
                        "Točka zmage: +1 TZ takoj ob nakupu (karta ostane skrita soigralcem)."
                    )
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Zapri")
            }
        }
    )
}

@Composable
private fun RulesSection(
    title: String,
    bullets: List<String>
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(2.dp))
            bullets.forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("•", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
