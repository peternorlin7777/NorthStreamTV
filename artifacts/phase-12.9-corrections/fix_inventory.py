#!/usr/bin/env python3
"""Apply the phase 12.9 documentation corrections to docs/phase-12.9-inventory.md.

Every replacement is asserted: the script fails loudly if an anchor does not
match exactly once, so the document can never be left half-edited.
"""
import re
import sys

PATH = "docs/phase-12.9-inventory.md"

REPLACEMENTS = [
    # A. Bildantal i metodtabellen
    (r"30 PNG i `artifacts/phase-12\.9/`",
     "29 PNG i `artifacts/phase-12.9/` (antalet verifierat mot ZIP-arkivets 29 poster 2026-12-08)"),

    # A/B/C. Sammanfattningens punkt 2 om spelarens stängknapp
    (r"Stängknappen \(X\) ritas delvis utanför fönsterkanten och\s+"
     r"dess nod rapporterar 0×0 bounds, eftersom spelaren bara tar hänsyn till `displayCutout` och inte\s+"
     r"till systemfälten\.",
     "Stängknappen (X) syns i sin helhet och tar emot pektryck, men dess nod rapporterar 0×0 bounds\n"
     "   i semantikträdet (onåbar för skärmläsare) och knappen ritas delvis inne i navigationsfältets\n"
     "   band, eftersom spelaren bara tar hänsyn till `displayCutout` och inte till systemfälten. Mätt i §15."),

    # B. Tabellraden för phone-05 i §4
    (r"Dialogen ryms, men \*\*stängknappen X klipps vid högerkanten\*\* \(P3\)\.",
     "Dialogen ryms. **X-knappen syns i sin helhet** (50 px/18 dp till skärmkanten), men noden\n"
     " rapporterar **0×0 bounds** och knappen ritas delvis i navigationsfältets band (P3, §15)."),

    # C. §8 Spelaren-raden
    (r"\*\*Stängknapp klipps i landskap\*\* \(P3\); tidslinje/reglage",
     "**Stängknapp: 0×0 bounds i landskap** (P3, §15); tidslinje/reglage"),

    # C. §10 mobilens rotation
    (r"\*\*OK\*\*, med undantaget P3 \(X klipps\)\.",
     "**OK**, med undantaget P3 (X: 0×0 bounds i trädet; syns och tar emot tryck)."),

    # §11 fas 12.9.2
    (r"X innanför säkert område;",
     "X utanför navigationsfältets band och med korrekt semantikgeometri (bounds ≠ 0);"),

    # §12 testmatris
    (r"X nåbart och innanför säkert område; tidslinje ovanför gestområdet",
     "X utanför navigationsfältets band och med `bounds ≠ 0`; tidslinje ovanför gestområdet"),

    # §13 begränsningar
    (r"\* \*\*Ingen fysisk enhet\*\* och ingen webbläsarbaserad granskning\.",
     "* **Ingen fysisk enhet** och ingen webbläsarbaserad granskning. Den kompletterande\n"
     "  X-undersökningen (§15) gjordes 2026-12-08 på samma emulator (`emulator-5554`, 2.2.3) och med\n"
     "  samma simulerade konfiguration – även den utan fysisk enhet, fysisk TV eller fysisk mobil."),
]

P3_ROW = (
    "| **P3** | **Spelarens stängknapp (X) har 0×0 bounds i tillgänglighetsträdet i liggande läge.** "
    "X syns i sin helhet (ring 153×153 px, 50 px/18 dp till skärmkanten) och tar emot tryck på den "
    "ritade positionen, men noden rapporterar `[0,0][0,0]` och den omgivande `ComposeView` rapporterar "
    "`[136,0][2072,1080]` – en rektangel som inte ens innehåller knappens ritade läge. Skärmläsare och "
    "uiautomator-baserad träffsökning kan därför inte nå knappen. X ritas dessutom delvis inne i "
    "navigationsfältets band (2208–2340 px), eftersom spelaren bara använder `displayCutout`-insets. "
    "Verifierat i §15. | Nya foton `artifacts/phase-12.9-corrections/x-01…`, `x-12…` + träfftest + "
    "`uiautomator` (desc `Close playback`, bounds 0×0) | **Hög** (a11y), låg visuellt | "
    "`ui/player/PlayerScreen.kt` (överläggets topprad), `ui/player/PlayerFullscreen.kt` |"
)

A6_ROW = (
    "| A6 | **Spelarens stängknapp har 0×0 bounds i liggande läge** (samma rot som P3) – den går inte "
    "att nå med skärmläsare. Knappen är däremot synlig och tar emot pektryck (§15). | "
    "`uiautomator` (mobil, landskap) | Hög (a11y) |"
)

APPENDIX_ROWS = [
    ("tv-1080-01-profiles.png", "Profilval, TV 1080p, 1×"),
    ("tv-1080-02-favorites.png", "Favoriter med 16 sparade grupper, 1×"),
    ("tv-1080-02-live.png", "Live-panelen, 1× (ligger i paketet men refereras inte i texten – not 2)"),
    ("tv-1080-03-live.png", "Live-panelen (rail, gruppkolumn, kanalrad, EPG)"),
    ("tv-1080-04-guide.png", "Guide-dialogen vid fel (1×) – allt ryms"),
    ("tv-1080-05-settings.png", "Inställningspanelen"),
    ("tv-1080-06-search.png", "Sökpanelens tomma läge"),
    ("tv-1080-07-favorites-movies.png", "Favoriter med filmchip"),
    ("tv-1080-08-favorites-series.png", "Favoriter med seriechip"),
    ("tv-1080-08-series-pane.png", "Seriepanelen"),
    ("tv-1080-15x-favorites.png", "Favoriter vid 1,5× text"),
    ("tv-1080-15x-guide.png", "Spelarens överlägg vid 1,5× trots filnamnet – not 1"),
    ("tv-1080-15x-live.png", "Live vid 1,5× text"),
    ("tv-1080-15x-player-error.png", "Spelarens fel-läge vid 1,5× (X, rubrik, meddelande, Try again/Back)"),
    ("tv-1080-15x-profiles.png", "Profilval vid 1,5×"),
    ("tv-1080-20x-favorites.png", "Favoriter vid 2× text"),
    ("tv-1080-20x-live.png", "2× text – **guide-dialogen klipps** (P2), rail-etiketter trunkeras"),
    ("tv-1080-20x-profiles.png", "Profilval vid 2× text"),
    ("tv-640dp-01-favorites.png", "1280×720@320 (640×360 dp), favoriter"),
    ("tv-640dp-02-live.png", "1280×720@320 – klämd info (P5)"),
    ("tv-720-01-favorites.png", "1280×720@213 (961×541 dp), favoriter"),
    ("tv-720-02-live.png", "1280×720@213 – **\"Channel …\"** (P4)"),
    ("tv-720-20x-profiles.png", "720p vid 2× text"),
    ("phone-01-portrait-home.png", "Mobil stående, Home"),
    ("phone-02-portrait-home-scrolled.png", "Mobil stående, Home scrollad"),
    ("phone-05-landscape-player-error.png", "Spelarens fel-läge i landskap – X syns helt men 0×0 i trädet (P3, §15)"),
    ("phone-06-landscape-home.png", "Mobil liggande, Home"),
    ("phone-07-20x-portrait-home.png", "Mobil 2× text"),
    ("phone-08-tablet-home.png", "Surfplatta (simulerad) – rail i stället för bottennav"),
]

SECTION_15 = """## 15. Kompletterande verifiering: spelarens stängknapp i liggande mobilvy

Den tidigare slutsatsen i P3/A6 byggde på `phone-05-landscape-player-error.png`, som inte entydigt
visade någon klippning. Därför gjordes **2026-12-08** en ny, skrivskyddad mätning på samma emulator
och konfiguration som inventeringen: `emulator-5554` (AVD `phone`, sdk_gphone64_x86_64, API 31,
1080×2340 px, 440 dpi → 393×851 dp), app **2.2.3** (versionCode 10), `accelerometer_rotation 0` +
`user_rotation 1`, samma attrapp-provider (`http://10.0.2.2:8089`) som nekar strömmen. Inga
kodändringar, inga tester, ingen APK, ingen commit och ingen release.

**Fönstren i liggande läge (från `dumpsys window`):** telefonen har en kamerautskärning till
vänster (`mDisplayCutout insets=Rect(136, 0 - 0, 0)`) och navigationsfältet ligger i bandet
**x 2208–2340** (132 px). Statusfältet är 77 px högt.

| # | Fråga | Svar | Evidens |
| --- | --- | --- | --- |
| 1 | X-knappens faktiska visuella position | Ringens ytterkant ligger på **x 2137–2289, y 39–191** (153×153 px ≈ 56 dp inklusive 1 dp ram); centrum **(2213, 115)**, dvs **50 px (18 dp) från högerkanten** och **39 px (14 dp) från överkanten**. I inspelningar före fel-läget mäts 55 px (20 dp) respektive 44 px (16 dp) med samma centrum. | Pixelmätning (Pillow) på `x-01-landscape-1x-player-error.png`, `x-2x-player-overlay.png`, `phone-05-landscape-player-error.png` |
| 2 | Är hela knappen synlig? | **Ja.** Ringen är sluten, glyfen `✕` är komplett och **inga** pixlar når skärmkanten (0 icke-bakgrundspixlar i sista kolumnen). Ingen del klipps bort. Bilden visar alltså inte det som P3 tidigare påstod. | Samma mätning + `zoom-phone05-corner.png` (2× förstoring av originalets hörn) |
| 3 | X-knappens faktiska layoutbounds i hierarkin | `uiautomator` rapporterar den klickbara `View`-noden **och** dess `content-desc="Close playback"`-barn som **`[0,0][0,0]`**. Närmaste förälder med geometri är `ComposeView` `[136,0][2072,1080]` – en rektangel som **inte innehåller** knappens ritade läge (2137–2289). Rapporterad geometri beskriver alltså varken knappens storlek eller dess plats. | `uiautomator dump` + föräldrakedja (`probe_x.py`, `xhittest.py`) |
| 4 | Rapporterar uiautomator verkligen 0×0? | **Ja, och det är inte en klippningseffekt.** 0×0 gäller både före och efter att fel-dialogen öppnats, vid 1× och 2× text, och drabbar även andra noder i samma överlägg (`Buffering…`, sökbekräftelsen) samt kanalradernas favoritstjärnor på Live-skärmen. Det är hur komponenten **exponeras** i semantikträdet, inte hur den är placerad: den ritade knappen ligger kvar på samma ställe. | Fyra oberoende dumps i två lägen och två textskalor |
| 5 | Har knappen en fungerande klick-/träffyta? | **Ja, för pekskärm.** Träfftest: tryck på det **synliga** X:et (2213, 115) stänger spelaren (tillbaka till Live-listan); tryck på den rapporterade layoutpositionen (1945, 115) och på spelarytan (800, 600) gör det inte. Träffen följer alltså den ritade positionen, inte den rapporterade. | `hit-test/probe-2213-115-*.png`, `probe-1945-115-*.png`, `probe-800-600-*.png` |
| 6 | Visuellt, semantiskt, interaktionsmässigt eller kombination? | **Semantiskt (hög) + delvis visuellt/insets (låg).** Semantiskt: noden har 0×0 bounds och kan därför inte fokuseras av skärmläsare eller nås av uiautomator-baserad träffsökning. Visuellt/insets: X ritas delvis inne i navigationsfältets band (högerkanten 2289 ligger 81 px in i bandet 2208–2340) eftersom spelaren bara använder `displayCutout` och inte `systemBars`/`navigationBars`; det syns inte som klippning i denna konfiguration men är fel utgångspunkt. **Interaktionen fungerar** med pekskärm. | Ovanstående fyra mätningar + `dumpsys window` |
| 7 | Uppstår felet vid normal och förstorad text? | **Ja, identiskt.** Vid `font_scale 2.0` rapporterar noden fortfarande `[0,0][0,0]`, X ritas på exakt samma plats (samma bbox, centrum (2213, 115), 50 px till kanten) och träffen på det synliga X:et stänger spelaren. Felet är alltså **inte** textskaleberoende. | `x-2x-player-overlay.png`, `x-12-2x-player-error-settled.png`, `x-2x-after-hit.png` |

**Korrigering av P3/A6:** den tidigare formuleringen "X ritas delvis utanför fönsterkanten / klipps"
är **felaktig** och är ersatt i §1, §4, §8, §10, §11, §12 samt i P3 och A6. Kvar står det som är
belagt: 0×0-bounds i semantikträdet (allvarligast för skärmläsare), att knappen ritas in i
navigationsfältets band, och att pekinteraktion fungerar.

**Rådata och nya bilder** ligger i `artifacts/phase-12.9-corrections/` (originalets 29 bilder i
`artifacts/phase-12.9/` är orörda): `x-01-landscape-1x-player-error.png`,
`x-02-landscape-1x-settled.png`, `x-12-2x-player-error-settled.png`, `x-2x-player-overlay.png`,
`x-2x-after-hit.png`, `hit-test/`, `zoom-phone05-corner.png`, `probe_x.py`, `xhittest.py`.
SHA-256 för de nya bilderna finns i `artifacts/phase-12.9-corrections/README.md`.

---

"""


def main():
    text = open(PATH, encoding="utf-8").read()
    original = text

    for pattern, replacement in REPLACEMENTS:
        new, count = re.subn(pattern, replacement.replace("\\", "\\\\"), text)
        if count != 1:
            sys.exit(f"FEL: mönstret matchade {count} gånger: {pattern[:70]}")
        text = new

    # P3- och A6-raderna (hel rad var)
    for prefix, row in (("| **P3** |", P3_ROW), ("| A6 |", A6_ROW)):
        pattern = re.escape(prefix) + r"[^\n]*\n"
        text, count = re.subn(pattern, row + "\n", text)
        if count != 1:
            sys.exit(f"FEL: {prefix} matchade {count} gånger")

    # Bilagan: exakt en rad per fil
    start = text.index("| Fil | Visar |")
    end = text.index("\n\nKodgranskningarnas arbetsanteckningar")
    table = "| Fil | Visar |\n| --- | --- |\n" + "\n".join(
        f"| `{name}` | {desc} |" for name, desc in APPENDIX_ROWS
    )
    text = text[:start] + table + text[end:]

    # Nytt avsnitt 15 före bilagan
    anchor = "\n## Bilaga: skärmbilder"
    if text.count(anchor) != 1:
        sys.exit("FEL: bilageankaret är inte unikt")
    text = text.replace(anchor, "\n" + SECTION_15 + "## Bilaga: skärmbilder")

    if text == original:
        sys.exit("FEL: ingen ändring gjordes")
    open(PATH, "w", encoding="utf-8").write(text)

    # Kontroller
    rows = re.findall(r"^\| `([a-z0-9\-]+\.png)` \|", text, re.M)
    print("bilagerader:", len(rows), "| unika:", len(set(rows)))
    print("rader:", text.count("\n"), "| byte:", len(text.encode()))
    print("kvarvarande '30 PNG':", text.count("30 PNG"))
    import os
    actual = sorted(f for f in os.listdir("artifacts/phase-12.9") if f.endswith(".png"))
    print("filer på disk:", len(actual))
    print("saknas i bilagan:", sorted(set(actual) - set(rows)))
    print("i bilagan men ej på disk:", sorted(set(rows) - set(actual)))


if __name__ == "__main__":
    main()
