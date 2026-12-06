# Fas 9.9b – slutverifiering av profilborttagning på TV

Ren verifieringsfas. Ingen kod, inga tester, ingen APK och ingen Git-historik har ändrats; inga
commits eller pushar. Nya filer: denna rapport och `artifacts/qa/fas99b/` (dumpar + de två
harneskopiorna som skapade testprofilerna).

## APK

| | |
| --- | --- |
| Förväntad SHA-256 | `e67fb0590b3224a435cf1d372dd122efb04b89f8c2a82d75183d615d6d0e67e5` |
| `emulator-5554` (utdragen via `pm path` + `adb pull`) | `e67fb0590b3224a435cf1d372dd122efb04b89f8c2a82d75183d615d6d0e67e5` (18 145 303 B) |
| `emulator-5558` (samma metod) | `e67fb0590b3224a435cf1d372dd122efb04b89f8c2a82d75183d615d6d0e67e5` (18 145 303 B) |
| Lokal `app/build/outputs/apk/debug/app-debug.apk` | `e67fb0590b3224a435cf1d372dd122efb04b89f8c2a82d75183d615d6d0e67e5` |

Alla tre hasharna är identiska med den begärda.

## 1. TV 960×540 dp (`emulator-5558`, 1920×1080 px @ 320 dpi, tvåkolumnslayout)

**Testprofiler:** TV:n hade en profil (`M3U-spellista`, `…/qa.m3u`). En andra skapades genom appens
M3U-formulär med harneskopian `/tmp/verify_tv2.py` (annan URL). `adb shell input text` skrev den andra
adressen i omvänd ordning, så den sparades som `http://10.0.2.2:8089/a2.m3uq` – ovidkommande för
testet, men det gjorde de två korten åtskiljbara i dumpen.

| | Före | Efter |
| --- | --- | --- |
| Profilantal | **2** ("Sparade profiler: 2.") | **1** ("Sparade profiler: 1.") |
| Kort 1 (rad 1, y 209–384) | `M3U-spellista` / `http://10.0.2.2:8089/qa.m3u` | kvar, oförändrat |
| Kort 2 (rad 2, y 394–569) | `M3U-spellista` / `http://10.0.2.2:8089/a2.m3uq` | **raderat** |

**Raderad profil:** kort 2 (`…/a2.m3uq`) – det som dialogen öppnades för. **Kvar:** kort 1
(`…/qa.m3u`), vilket syns i den efterföljande dumpen.

**Steg för steg (D-pad, 20 ner / 22 höger / 23 OK):**

| Tryck | Fokus efter |
| --- | --- |
| start | `Lägg till M3U/M3U8` 488,312–850,412 |
| 20 | `Öppna demokanaler` 87,420–451,520 |
| 20 | kort 1 1046,209–1638,384 |
| 20 | kort 2 1046,394–1638,569 |
| 22 | `Ta bort` för kort 2, 1640,432–1829,532 |
| 23 | **dialog**: `Ta bort profilen?` + `”M3U-spellista” tas bort från enheten tillsammans med favoriter, tittarhistorik och cachade kataloger för profilen.`; **initialfokus på `Avbryt`** 1396,572–1576,672 |
| 22 | dialogens `Ta bort` 1592,572–1781,672 |
| 23 | borttagning klar; fokus på **`Lägg till Xtream Codes`** 87,312–482,412 (levande, synlig kontroll) |
| 23 (extra OK) | Xtream-formuläret öppnades (`SERVERADRESS (HTTP://SERVER:PORT)`) – **ingen andra borttagning**, antalet står kvar på 1 |

Dialogen stängdes därefter med BACK så att enheten lämnades i utgångsläget.

## 2. Telefon 274×400 dp (`emulator-5554`, 720×1050 px @ 420 dpi, enkolumnslayout)

Utgångsläge: en profil (`M3U-spellista`, `…/qa.m3u`); en andra testprofil skapades på samma sätt
(`…/a2.m3uq`). Profilantal före samtliga tre prov: **2**.

| Prov | Steg | Resultat |
| --- | --- | --- |
| **Avbryt** | 20,20,20 (demo, kort 1, kort 2) → 22 (`Ta bort` 439,809) → 23 (dialog, fokus `Avbryt` 126,651–361,784) → 23 (OK på Avbryt) | dialog stängd, fokus tillbaka på radens `Ta bort` 439,811–684,944; "Sparade profiler: **2**" → inget raderat |
| **BACK** | samma väg → 4 | dialog stängd, fokus på `Ta bort` 439,809–684,942; "Sparade profiler: **2**" → inget raderat |
| **Bekräfta** | samma väg → 22 (dialogens `Ta bort` 381,651–626,784) → 23 | "Sparade profiler: **1**"; kvarvarande kort är `…/qa.m3u`, alltså testprofilen `…/a2.m3uq` raderades; fokus på **`Öppna demokanaler`** 31,274–496,407 |

Efter proven har båda enheterna åter en profil, samma som före fasen. Endast testprofilerna raderades.

## 3. Oförändrat arbetsträd

- Inga filer under `app/` ändrade (`find app -newermt "2026-12-06 13:10"` → tomt).
- Ingen ny APK byggd; den lokala APK:n har samma hash som den installerade på båda enheterna.
- Git: HEAD `2914281`, inget staging-innehåll, inga commits, inga pushar. 108 porcelain-poster –
  oförändrat det redan ocommitterade arbetet från tidigare faser plus otrackade `docs/`/`artifacts/`.
- Emulatorerna står kvar på fysisk storlek/densitet: 1080×2400 @ 420 dpi och 1920×1080 @ 320 dpi.
- Inga permanenta emulatorinställningar ändrade; endast appens egna testprofiler skapades och togs bort.

## Artefakter

`artifacts/qa/fas99b/`: `tv99-start` (startskärmen med två profiler), `tv99-delete`,
`ph99-cancel`, `ph99-back`, `ph99-confirm` (uiautomator-dumpar per tangenttryck) samt
`verify_tv2.py`/`verify_ph2.py`, kopiorna av harneset som skapade testprofilerna.

## Anmärkning

Den andra testprofilens URL skrevs av `adb shell input text` i omvänd teckenordning
(`…/a2.m3uq` i stället för `…/qa2.m3u`). Det påverkar inte verifieringen – snarare tvärtom, eftersom
den gav de två korten olika undertext och därmed gjorde det entydigt vilket kort som raderades.
