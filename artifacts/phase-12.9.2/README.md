# Fas 12.9.2 – underlag

Mätunderlaget för fas 12.9.2 (systeminsets i spelaren och IME-hantering i Xtream-dialogen).
Fasrapporten ligger i [`../../docs/phase-12.9.2-report.md`](../../docs/phase-12.9.2-report.md).

**Läs först:** skärmbilderna nedan är tagna på det **föregående** debug-bygget (det som
slutgranskningen underkände). De visar vad som mättes då och räknas **inte** som verifiering av
kompletteringens kod. Kompletteringen (per-kant-beräkning, gestinsets, en-nods-semantik,
säkra överlägg, `union` i dialogen) är verifierad med enhetstester, inte på enhet – emulatorn går
inte att starta i den här runnern (se rapportens avsnitt 7).

## Skärmbilder (`screenshots/`, föregående bygge)

| Fil | Vad den visar |
| --- | --- |
| `mobil-x-normal.png` | Mobil i landskap, normalt spelarläge med overleyn uppe. X satt i det säkra området, till vänster om navigationsfältets band. |
| `mobil-x-fellage.png` | Mobil i landskap, felläget (”Playback failed” / ”Trasig demo”). X hade samma bounds som i normalläget. |
| `xtream-1_5-ime.png` | Xtream-dialogen i stående mobil vid 1,5× textstorlek med tangentbordet öppet: rubrik, fältområde och Cancel/Save/Connect ovanför tangentbordet. |
| `xtream-1_5-back.png` | Samma dialog efter BACK: tangentbordet dolt, dialogen kvar med alla värden. |
| `xtream-1_5-falt.png` | Dialogen vid 1,5× i landskap med tangentbordet öppet (trångt fall, se rapporten). |
| `xtream-2_0-ime.png` | Dialogen vid 2× textstorlek med tangentbordet öppet. Cancel/Save på en rad, Connect hel på nästa. |
| `xtream-2_0-back.png` | Dialogen vid 2× efter BACK: tangentbordet dolt, dialogen kvar. |
| `xtream-connect.png` | Efter lyckad Connect: statusbanner ”Connected: Active account…”, tangentbordet dolt, profilnamnet kvar i fältet. |

## Verktyg (`tools/`)

- `nav.py` – navigerar appen via `uiautomator dump` (hittar noder på text/beskrivning, trycker på
  deras mitt och väntar på nästa skärm). Användes för att öppna spelaren och fånga overleyn medan
  den var synlig.
- `pngbox.py` – läser PNG utan externa beroenden (användes för att mäta ljusa ytor i skärmbilder).

## Mätvärden (mobil 1080×2340 @440, landskap under uppspelning, föregående bygge)

Före åtgärd:

- `app=2072x1080`, navigationsfält `[2208,0][2340,1080]`, display cutout 136 px till vänster.
- X-noden: `[0,0][0,0]`, `clickable=false`, beskrivningen låg på en annan nod.
- Compose-insets (`safeDrawing`) = 0 i fullskärmsfönstret, så overleyn ritades i
  navigationsfältets band.

Efter första varvets åtgärd:

- X-noden: `[1874,121][2017,264]` (143×143 px).
- Felläget: samma bounds `[1874,121][2017,264]`.
- Tryck på X stänger spelaren (tillbaka till kanallistan).
- `getInsetsIgnoringVisibility(systemBars|displayCutout)` = vänster 0, topp 77, höger 132,
  botten 0; fönstret börjar på x=136, så första varvets högerpadd var 132+136 = 268 px.
- Tillgänglighetsramen på den emulatorn slutade vid x = 2072, alltså 268 px från skärmkanten,
  trots att både insets och `getWindowVisibleDisplayFrame` säger 132. Det är den avvikelse som
  kompletteringen inte kan uttrycka geometriskt och som måste mätas om (rapportens avsnitt 2.3
  och 10).

## Sista korrigeringen (efter slutgranskningen)

Två geometriskydd, testade men inte enhetsverifierade:

- **Nollstor vy:** `update()` returnerar innan något beräknas när `view.width`/`view.height` är 0, och
  `safeAreaPaddingPx` returnerar `null`. Inget publiceras, nästa layoutpass räknar om.
- **Ram utanför vyn:** den synliga ramen skärs mot vyn (`max`/`min` per kant) innan avstånden mäts;
  tom eller icke-överlappande ram → enbart insets. Inga pixeltak.

`PlayerSafeAreaTest` har 23 tester (14 + 9 nya: noll bredd, noll höjd, första uppdateringen före
layout följd av mätt layout, ram utanför vänster/höger/alla kanter, delvis överlapp, tom och
icke-överlappande ram, oförändrat 3-knappars- och gestfall). Hela sviten: 950 tester, 0 failures,
0 errors, 0 skipped.

## Vad kompletteringen ändrar i mätbilden

Med den nya beräkningen (per kant, `max` av insets och avståndet till
`getWindowVisibleDisplayFrame`) blir paddingen på samma enhet vänster 0, topp 77, **höger 132**,
botten 0. X hamnar då omkring `[2010,121][2153,264]`. Det värdet är **räknat, inte mätt**.
