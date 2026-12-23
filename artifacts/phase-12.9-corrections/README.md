# Fas 12.9 – kompletterande verifiering: spelarens X-knapp (liggande mobil)

**Datum:** 2026-12-08. **Typ:** skrivskyddad verifiering + dokumentationskorrigering.
**Ingen produktionskod, inga tester, versionCode/versionName, APK, commit, push eller release har
ändrats.** De 29 ursprungliga skärmbilderna i `artifacts/phase-12.9/` är orörda (byte-identiska).

## Miljö

| Post | Värde |
| --- | --- |
| Enhet | `emulator-5554`, AVD `phone`, sdk_gphone64_x86_64, API 31 |
| Skärm / densitet | 1080×2340 px, 440 dpi → 393×851 dp; liggande 2340×1080 px (851×393 dp) |
| Liggande läge | `settings put system accelerometer_rotation 0` + `user_rotation 1` |
| App | 2.2.3 (versionCode 10), oförändrad |
| Textskala | 1,0 och 2,0 (`font_scale`) |
| Provider | attrapp-Xtream `http://10.0.2.2:8089` (nekar strömmen → spelarens fel-läge) |
| Utskärning / systemfält | vänsterkant 136 px (kamera), navigationsfält x 2208–2340, statusfält 77 px |
| Återställt efteråt | `font_scale 1.0`, `accelerometer_rotation 1`, `user_rotation 0`, app stoppad |

## Resultat (7 punkter)

1. **Visuell position.** X-knappens ring ligger på x 2137–2289, y 39–191 (153×153 px ≈ 56 dp inkl.
   1 dp ram); centrum (2213, 115) = **50 px (18 dp) från högerkanten**, 39 px (14 dp) från
   överkanten. Före fel-läget mäts 55 px (20 dp) respektive 44 px (16 dp), samma centrum.
2. **Ingen klippning.** Ringen är sluten, glyfen komplett och inga pixlar når skärmkanten
   (0 icke-bakgrundspixlar i sista kolumnen). Den tidigare beskrivningen av X som avklippt var fel.
3. **Layoutbounds i hierarkin.** `uiautomator` rapporterar den klickbara noden och
   `content-desc="Close playback"` som **`[0,0][0,0]`**; närmaste förälder med geometri är
   `ComposeView [136,0][2072,1080]` – som inte innehåller knappens ritade läge.
4. **0×0 är verkligt men inte klippning.** Samma resultat före och efter fel-dialogen, vid 1× och
   2×, och även för andra noder i överlägget (`Buffering…`) samt kanalradernas stjärnor. Det är hur
   komponenten exponeras i semantikträdet, inte var den är placerad.
5. **Träffyta fungerar (pekskärm).** Tryck på det synliga X:et (2213, 115) stänger spelaren.
   Tryck på den rapporterade layoutpositionen (1945, 115) eller på spelarytan (800, 600) gör det inte.

   | Tryckpunkt | Resultat |
   | --- | --- |
   | (2213, 115) synligt X | spelaren stängdes |
   | (1945, 115) layoutposition | spelaren kvar |
   | (800, 600) kontroll | spelaren kvar |

6. **Typ av fel.** Semantiskt (hög): 0×0 bounds i semantikträdet. Detta innebär att uiautomator-baserad
   träffsökning inte når noden och utgör en potentiell tillgänglighetsbrist för skärmläsare. Faktisk
   TalkBack-navigering har inte verifierats (TalkBack är inte installerad i emulatorn). Visuellt/insets (låg): X ritas 81 px
   in i navigationsfältets band (2208–2340) eftersom spelaren bara använder `displayCutout`. Interaktionen fungerar.
7. **Textskala.** Vid `font_scale 2.0` är beteendet identiskt: `[0,0][0,0]`, samma ritade position,
   träffen stänger spelaren. Felet är inte textskaleberoende.

## Publicerade bilder (kompletterande, ej ersättning för originalen)

| Fil | Byte | SHA-256 |
| --- | --- | --- |
| `x-01-landscape-1x-player-error.png` | 66349 | `c6de114fe240d0398f91858eed435d51beb0617e71f232aecab9afd6d763dde7` |
| `x-02-landscape-1x-settled.png` | 113206 | `b7dd22b53a497f51b71233c83295ac4348f6eec2f684c7c85229abab0fdc8e00` |
| `x-12-2x-player-error-settled.png` | 888501 | `b4778ce23b406213124af342ff76b7bb2e78aace2236a9849ee3e4a940f102ec` |
| `x-2x-player-overlay.png` | 65453 | `af308e5b2c57a63b081dedc0e8605901aa1a921faa68065ef4a188d8a14dcabc` |
| `zoom-phone05-corner.png` | 9241 | `76783c0a4c5d619c795cd490fecd57336250ec0a69108817e0d7546df521f341` |

## Råfiler

| Fil | Byte | SHA-256 |
| --- | --- | --- |
| `fix_inventory.py` | 12946 | `f26db3773d98cd2746d7bf993c097e5e9d22f43931ba58b0a40247cef9ea34a0`
| `hit-A-after.png` | 862155 | `62945c2d82c9a316847f9ee7c7ef6ac484230dfbd6ce591bcb327121a4141df9`
| `hit-A-before.png` | 861868 | `52079bbdc89c6eb8b4ae54b6885898173e863f91f8849b139acbef376767f448`
| `hit-test/1x-layout-x-after.png` | 66349 | `c6de114fe240d0398f91858eed435d51beb0617e71f232aecab9afd6d763dde7`
| `hit-test/1x-layout-x-before.png` | 52516 | `940ea6e154370350e8c519f615eb8007d2ccb7694bdc6b9036c3fdabc0a12b4d`
| `hit-test/1x-vanster-om-x-after.png` | 66349 | `c6de114fe240d0398f91858eed435d51beb0617e71f232aecab9afd6d763dde7`
| `hit-test/1x-vanster-om-x-before.png` | 52516 | `940ea6e154370350e8c519f615eb8007d2ccb7694bdc6b9036c3fdabc0a12b4d`
| `hit-test/1x-visuell-live-reference.png` | 506562 | `6a5827bde63cf70581d0d8d437687737e9bf27ed4d23d1fd721c992926e067d0`
| `hit-test/1x-visuell-x-after.png` | 66349 | `c6de114fe240d0398f91858eed435d51beb0617e71f232aecab9afd6d763dde7`
| `hit-test/1x-visuell-x-before.png` | 52516 | `940ea6e154370350e8c519f615eb8007d2ccb7694bdc6b9036c3fdabc0a12b4d`
| `hit-test/A-visible-x-after.png` | 861472 | `6b42e2e537586ec6f083a7de4b1359cbebb8513854b64b47ae0b9fafd1994031`
| `hit-test/A-visible-x-before.png` | 861349 | `6202973b57500bca08c17158a7e06dab3c3b21c7be60622fad5a13b514e2219d`
| `hit-test/A-visible-x-ref-live.png` | 861349 | `6202973b57500bca08c17158a7e06dab3c3b21c7be60622fad5a13b514e2219d`
| `hit-test/B-layout-x-after.png` | 861472 | `6b42e2e537586ec6f083a7de4b1359cbebb8513854b64b47ae0b9fafd1994031`
| `hit-test/B-layout-x-before.png` | 861472 | `6b42e2e537586ec6f083a7de4b1359cbebb8513854b64b47ae0b9fafd1994031`
| `hit-test/B-layout-x-ref-live.png` | 863921 | `30a6a6b949be478ba782f450d77dd0aa2e3bdad1b74b0936afcc8a87685d48d3`
| `hit-test/C-control-after.png` | 55846 | `17a8b12b0bfd6cd511727bd7118138f85667b422296461a76f26fd7fd29b1c59`
| `hit-test/C-control-before.png` | 861272 | `f58d0af8c02a1c69f12537b927bfd243c21757de6e90078dbc771ae46cbd68fa`
| `hit-test/C-control-ref-live.png` | 863921 | `30a6a6b949be478ba782f450d77dd0aa2e3bdad1b74b0936afcc8a87685d48d3`
| `hit-test/probe-1945-115-after.png` | 35251 | `ac4810a8b87d351abe3d4c75123b1418390678be8aca529e5396b7bfcd2dbe03`
| `hit-test/probe-1945-115-before.png` | 52516 | `940ea6e154370350e8c519f615eb8007d2ccb7694bdc6b9036c3fdabc0a12b4d`
| `hit-test/probe-2213-115-after.png` | 861794 | `9e104200350e5ddf5c5c9a9e8d85302ce3ee82f0fe9d37bce2448dcc76f13eb6`
| `hit-test/probe-2213-115-before.png` | 52516 | `940ea6e154370350e8c519f615eb8007d2ccb7694bdc6b9036c3fdabc0a12b4d`
| `hit-test/probe-800-600-after.png` | 35251 | `ac4810a8b87d351abe3d4c75123b1418390678be8aca529e5396b7bfcd2dbe03`
| `hit-test/probe-800-600-before.png` | 52516 | `940ea6e154370350e8c519f615eb8007d2ccb7694bdc6b9036c3fdabc0a12b4d`
| `probe_x.py` | 3837 | `61fbcb1a3e96b71085103c51deedfee51e0fe42eba07bfbb7939fa9eeb0fbce8`
| `recon-01-launch-landscape.png` | 60593 | `db7849d1dc2e00d01bb012a07d4a52dc8e05ba86098fa9cdab74b65b7d54d17e`
| `state-now.png` | 1042775 | `bd180bebdcee769f37602f6b5358defa518bd4a36369eb817eac347cd9d8430c`
| `x-01-landscape-1x-player-error.png` | 66349 | `c6de114fe240d0398f91858eed435d51beb0617e71f232aecab9afd6d763dde7`
| `x-02-landscape-1x-settled.png` | 113206 | `b7dd22b53a497f51b71233c83295ac4348f6eec2f684c7c85229abab0fdc8e00`
| `x-03-tap-x-while-dialog.png` | 861278 | `84d07b3c661366abe3d3108fdd4ca93eac645502ebebb43cb11bbe2a7742bdf4`
| `x-04-player-before-tap.png` | 52516 | `940ea6e154370350e8c519f615eb8007d2ccb7694bdc6b9036c3fdabc0a12b4d`
| `x-05-after-tap-x.png` | 113206 | `b7dd22b53a497f51b71233c83295ac4348f6eec2f684c7c85229abab0fdc8e00`
| `x-06-overlay-no-dialog.png` | 52516 | `940ea6e154370350e8c519f615eb8007d2ccb7694bdc6b9036c3fdabc0a12b4d`
| `x-07-overlay-with-dialog.png` | 113206 | `b7dd22b53a497f51b71233c83295ac4348f6eec2f684c7c85229abab0fdc8e00`
| `x-08-before-hit-test.png` | 52516 | `940ea6e154370350e8c519f615eb8007d2ccb7694bdc6b9036c3fdabc0a12b4d`
| `x-09-after-hit-test.png` | 113206 | `b7dd22b53a497f51b71233c83295ac4348f6eec2f684c7c85229abab0fdc8e00`
| `x-10-tap-outside.png` | 100099 | `096f5aee27ca4d5367bf07d1434138a86d80450206313f06e38b3dcb51907b7a`
| `x-11-activity-test.png` | 1041407 | `a52005001b161b9f17de55c36fda2bcf8a60ae5c130990665e15f8d1476b91d1`
| `x-12-2x-player-error-settled.png` | 888501 | `b4778ce23b406213124af342ff76b7bb2e78aace2236a9849ee3e4a940f102ec`
| `x-2x-after-hit.png` | 888511 | `7e6c6701ba3672eeb724f3f1ee9918588b2f941cbbcb23748a4a427302bb8e47`
| `x-2x-player-overlay.png` | 65453 | `af308e5b2c57a63b081dedc0e8605901aa1a921faa68065ef4a188d8a14dcabc`
| `xhittest.py` | 3710 | `f157ba050c7d96b13aa0504bba31f87c43cbdf821df58bc85e19eab2d770cb34`
| `zoom-phone05-corner.png` | 9241 | `76783c0a4c5d619c795cd490fecd57336250ec0a69108817e0d7546df521f341`
| `zoom-x-01-corner.png` | 12663 | `6da984c4f7d3a8a89da3c67fa66bae8ad7e15ad3785c2ff5fc0da551e553c24a`
| `zoom-x-02-corner.png` | 8297 | `f8bb819c7e19408bbda7f817cc1b8cdb2928e7a3ec75baa2fc8a81d55dcb3674`

`hit-test/` innehåller före/efter-bilder för varje tryckpunkt. `probe_x.py`, `xhittest.py` och
`fix_inventory.py` är verktygen som användes (endast `adb`-anrop och textredigering).

## Vad som ändrades i dokumentationen

`docs/phase-12.9-inventory.md`: bildantal 30 → **29** (verifierat mot ZIP:ens 29 poster), bilagan
omgjord till **exakt en rad per fil** (29 rader, inga dubbletter, inga saknade), P3/A6 och
sammanfattningen korrigerade från en felaktig avklippningsbeskrivning till det verifierade läget (0×0 bounds, synlig och
klickbar), §4/§8/§10/§11/§12 följdändrade, §13 kompletterad och **§15** tillagd med denna
undersökning. Inga dp-värden i rapporten var felaktiga (1920×1080@320 = 960×540 dp); felet satt i
gallerisidans text och är rättat där.
