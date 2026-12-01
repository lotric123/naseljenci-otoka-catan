# Otok Naseljencev — iPadOS / iOS Port

Nativen Swift / SwiftUI port igre **Otok Naseljencev** za iPad in iPhone (iOS 16.0+), brez zunanjih knjižnic (le sistemski Apple ogrodji: `SwiftUI`, `Network`, `CryptoKit`, `CoreImage`, `AVFoundation`, `ImageIO`).

## Funkcionalnosti
- **100 % združljiva pravila igre**: 19 polj, 9 pristanišč, začetna kača, 2. naselje prinese surovine, 6/8 se nikoli ne stikata, ropar in odlaganje ob 7 (> 7 kart), razvojne karte, najdaljša cesta (prekinjena ob nasprotnikovem naselju), največja vojska, zmaga pri 10 točkah.
- **Vgrajen HTTP + WebSocket (RFC 6455) strežnik + Bonjour (`_catanboard._tcp`)**: streže nespremenjene spletne datoteke iz `Resources/web/` na vratih `8080`, zato se lahko obstoječi spletni vmesnik na telefonih poveže prek QR kode ali lokalnega IP naslova.
- **Računalniški igralci (Bot AI)**: 3 težavnosti (`Lahka`, `Srednja`, `Težka`).
- **Izometrična 3D plošča z animacijami**: pogled iz ptičje perspektive z vrtenjem proti aktivnemu igralcu, vrtenjem ilustracij znotraj šesterokotnikov, animiranimi WebP datotekami (`gfx/anime/*.webp`), povečanimi vasmi/mesti/cestami in 3D žetoni številk.
- **Zvok in glasba**: polifonični zvočni učinki (`SFX/sfx/*.wav`) ter naključno predvajanje glasbe v ozadju (`SFX/*.mp3`) z ločenim utišanjem.
- **Lokalno igranje na tablici ter shramba**: gumb `Igraj na tablici`, `Razveljavi` (do 50 korakov), samodejno shranjevanje in nadaljevanje igre.

## Odpiranje in prevajanje v Xcode (macOS)
1. Odpri `IOS/OtokNaseljencev.xcodeproj` v programu **Xcode 15+**.
2. V zavihku **Signing & Capabilities** izberi svoj *Team* (ali uporabi privzeto samodejno podpisovanje za simulator).
3. Izberi ciljno napravo (priporočen **iPad** ali simulator iPad Air/Pro) in pritisni **Cmd + R** za zagon ali **Cmd + U** za zagon unit testov (`OtokNaseljencevTests`).
4. Ko zaženeš igro na fizičnem iPadu ali iPhonu, ob prvem vprašanju iOS dovoli dostop do lokalnega omrežja (*Local Network*), da se lahko telefoni povežejo prek prikazane QR kode.
