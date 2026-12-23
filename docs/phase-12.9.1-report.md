# NorthStream TV – Fas 12.9.1: Stor text och dialoger (rapport)

**Status:** komplettering efter slutkontroll genomförd och verifierad; rekommenderas för
slutgodkännande (§9).

**Utgångspunkt:** `HEAD 328a1a0`, `versionCode 10`, `versionName 2.2.3`, `applicationId com.northstream.tv`.
Ingen version är höjd, ingen APK är publicerad, inget är committat eller pushat, `main`/`latest` är orörda.
Ett lokalt `debug`-bygge togs fram **enbart** för emulatorverifieringen.

**Avgränsningar som hölls:** spelarens insets/X-knapp (12.9.2), rälens fullständiga DPAD-fokus/scroll
(12.9.3), TalkBack (12.9.4), touchmål/kontrast (12.9.5). IME-beteendet är orört.

---

## 1. Sammanfattning

Slutkontrollen lämnade två verifieringsluckor (Xtream-dialogen vid 1,5× och en guidebild från
slutbygget) samt krav på robusthet i `StateCard`, DPAD-fokus på "Try again" och en 1×-granskning av
`maxLines`. Allt är åtgärdat och verifierat i den här omgången:

* `StateCard` har två definierade lägen (bunden/obunden höjd), footern mäts före brödtexten och får
  eget tak, så texten aldrig kan ritas över åtgärdsraden eller kollapsa i en lista. 10 nya tester.
* DPAD kunde inte nå "Try again" i guidepanelen (fokus fastnade i huvudet). Fixat med fokuslänk och
  automatiskt fokus i felläget; verifierat på enhet inklusive aktivering.
* Sex `maxLines = 1` gjordes villkorade så att 1× behåller exakt sitt gamla utseende.
* Xtream-dialogen vid 1,5× och 2× samt profilraderingen vid 1,5×/2× är verifierade med DPAD, inklusive
  **Save** (profil skapad) och **Connect** (anslutning mot mocken lyckades, kontodata visad).
* Hela enhetstestsviten är körd på nytt: **920 tester, 0 fel, 0 errors, 0 skipped**.

## 2. Kodändringar

| Fil | Ändring |
| --- | --- |
| `ui/components/StateViews.kt` | `StateCard` omskriven: `Box(fillMaxSize)` + centrering endast när `constraints.hasBoundedHeight`; i obunden höjd omsluter kortet innehållet (ingen `fillMaxSize`/höjd, ingen intern scroll). Footern är syskon till den viktade kroppen, mäts först och har eget tak (`cap * 0.6f`) + egen `verticalScroll`. `ErrorPane`-footern är `FlowRow` i stället för `Row`. Testtaggarna `state_card`, `state_card_body`, `state_card_footer` tillagda. `EmptyPane`/`ErrorPane` skickar sin `modifier` vidare (fillMaxSize flyttat in i kortet). |
| `ui/components/LargeText.kt` | **Ny.** `isLargeText() = LocalDensity.current.fontScale > 1.05f`. |
| `ui/components/TvSurfaces.kt` | `MetaChip` radbryter bara vid stor text. |
| `ui/library/GuidePane.kt` | Kanalnamnets `maxLines` villkorat; `guideRetryFocus` + `requestFocusWhenReady()` när guiden fallerar; `headerDownToRetry` (`focusProperties { down = guideRetryFocus }` endast i felläget) på huvudets fem kontroller. |
| `ui/library/SeriesDetailScreen.kt`, `ui/library/SideNav.kt`, `ui/mobile/MobileSeriesDetailScreen.kt` | `maxLines` villkorat (1 rad vid 1×, 2 vid stor text). |
| `ui/mobile/MobileLibraryScreen.kt` | Bottennavens etikett 2 rader (ryms på en rad vid 1×). |
| `ui/components/TvButton.kt` | Etiketten 2 rader (ryms på en rad vid 1×). |
| `ui/library/LivePane.kt`, `ui/library/SettingsPane.kt`, `ui/sources/XtreamLoginDialog.kt` | Tidigare fasändringar i samma arbetskopia (höjder/avstånd för stor text); inga nya ändringar i den här omgången. |
| `test/.../LargeTextStatePaneTest.kt` | **Ny/omskriven:** 10 tester (§3). |

Ingen produktionskod ändrades under den sista verifieringsrundan (Xtream 1,5× och guidebilden) –
inget fel som krävde kod hittades.

## 3. Tester

`./gradlew :app:testDebugUnitTest --rerun-tasks` → **BUILD SUCCESSFUL in 7m 56s**,
**920 tester, 0 failures, 0 errors, 0 skipped** (110 resultatfiler). Före kompletteringen: 914.

| Test (`LargeTextStatePaneTest`) | Kontrollerar |
| --- | --- |
| `retryStaysVisibleAtNormalText` | 1×: knappen synlig, klickbar (räknare), inom panel **och** kort |
| `retryStaysVisibleAtOneAndAHalfText` | 1,5×: samma |
| `retryStaysVisibleAtDoubleTextWithAVeryLongMessage` | 2× + hint: synlig, klickbar, inom kortet |
| `endOfTheMessageCanBeScrolledIntoViewAtDoubleText` | `maxValue > 0`, hinten osynlig före scroll, scroll till änden, hinten synlig, knappen kvar och aktiverbar |
| `actionRowSitsBelowTheViewportAtNormalText`/`…OneAndAHalfText`/`…DoubleText` | kroppens nederkant ≤ footerns överkant; footern inom kortet |
| `wrappedActionRowStaysInsideTheCardAtDoubleText` | flerradig footer ryms i ett 180 dp-kort |
| `emptyPaneKeepsItsMessageAndHintAtDoubleText` | `EmptyPane` visar både meddelande och hint vid 2× |
| `paneInsideAnUnboundedListDoesNotCollapse` | obunden höjd (`LazyColumn`): höjd > 0, meddelandet synligt |

Not: Robolectrics textlayout radbryter inte stycken, så långa testmeddelanden byggs med explicita
radbrytningar (`wrappedMessage`); scrolltestet mäter därför verklig scrollning.

## 4. Verifiering per kravpunkt

| Punkt | Status | Bevis |
| --- | --- | --- |
| `StateCard`: ingen kollaps i obunden höjd | **Test + kod** | `paneInsideAnUnboundedListDoesNotCollapse` |
| `StateCard`: centrering vid bunden höjd, footer ryms, ingen överlappning | **Test + kod** | fyra bounds-tester, `wrappedActionRow…` |
| DPAD-fokus på "Try again" | **Emulator (TV, 2×)** | `tv-guide-fel-2.0x-dpad-fokus.png`; fokusdump `[879,880][1206,995]`; auto-fokus i felläget och DOWN från huvudet |
| Aktivering av "Try again" med Enter (inte touch) | **Emulator (TV, 2×)** | DPAD-enter laddade om hämtningen; med EPG påslagen i mocken renderades guide-griden (`tv-guide-grid-2.0x.png`) |
| Förklaringen går att scrolla till sista raden | **Emulator (TV, 2×)** | hint `y 788 → 570`, oförändrad efter ytterligare svep; sista raden synlig i `tv-guide-fel-2.0x-slutbygge-sista-raden-fokus.png` |
| Xtream-dialog 2× | **Emulator** | rubrik, tre fält fyllbara, Cancel/Save/Connect synliga utan IME, Save aktiverad med DPAD → profil skapad |
| **Xtream-dialog 1,5×** | **Emulator** | §5 nedan: alla fyra fält nåbara med DPAD och ifyllda, alla tre knappar fokuserbara med synlig ring, Save skapade profilen, Connect lyckades |
| Profilradering 1,5×/2× | **Emulator** | båda knapparna synliga, DPAD-fokus, Cancel (1,5×) stängde och behöll profilen, Delete (2×) raderade |
| P7 vid 2× med fungerande data | **Emulator** | guide-grid, kanalrader, räler och rälsetiketter med mockdata |
| Mobil 2×, båda orienteringarna | **Emulator** | bottennav utan överlapp, seriedetalj med riktiga avsnitt i stående och liggande |
| 1×-granskning av `maxLines` | **Kod + emulator (1×)** | sex platser villkorade, två behållna (ryms på en rad vid 1×) – ingen synlig 1×-skillnad |
| "Try again" i övriga `ErrorPane`-ytor | **Ej verifierat** | fokuslänken finns bara i guidepanelen (§7) |

## 5. Xtream-dialogen vid 1,5× (TV, slutbygget)

Textskala 1,5, profilväljaren → "Add Xtream Codes". Fokusdumpar togs mellan varje steg.

| Moment | Resultat |
| --- | --- |
| Rubrik | `Add Xtream Codes` synlig, fäst överst även när fälten scrollats |
| Fält och etiketter | fyra fält med etiketterna `PROFILE NAME (OPTIONAL)`, `SERVER ADDRESS (HTTP://SERVER:PORT)`, `USERNAME`, `PASSWORD` |
| DPAD till fälten | start på fält 2; DOWN → fält 3 `[134,494][1787,590]`; DOWN → fält 4 `[134,593][1787,689]`; UP → fält 3 → fält 2 → fält 1 `[134,278][1787,374]` – alla fyra nåbara |
| Ifyllning | `qa15`, `http://10.0.2.2:8089`, `save15`, `••••••` |
| Knappar utan tangentbord | Cancel `[1095,889][1322,989]`, Save `[1346,889][1533,989]`, Connect `[1557,889][1815,989]` |
| DPAD-fokus på knapparna | fält 4 → DOWN "Show password" `[1469,763][1823,864]` → DOWN Cancel `[1089,887][1328,992]` → RIGHT Save `[1341,887][1538,992]` → RIGHT Connect `[1551,887][1821,992]`; vit fokusring syns i alla tre bilderna |
| **Save med DPAD-enter** | dialogen stängdes, profilen `qa15` (`save15 · http://10.0.2.2:8089`) skapades – två profiler i listan |
| **Connect med DPAD-enter** | anslutningen **lyckades**. Statusrad: `Connected: Active account · connections 0/1 · valid until 2100-01-01 00:00 · format: m3u8, ts` – exakt mockens kontodata (`status Active`, `exp_date 4102444800`, `max_connections 1`, `m3u8, ts`). Inget felmeddelande |
| Kontrollfall | Connect med tom server/username: fälten markerar `Enter a server address…` / `Enter a username.` och profilnamnet behålls → validering före nätverksanrop |

Bild: `artifacts/phase-12.9.1-final/screenshots/tv-xtream-dialog-1.5x-connect-resultat.png`.

**Begränsning/observation:** efter lyckad Connect flyttade fokus till profilnamnsfältet, tangentbordet
öppnades och fältet visades tomt (server/användarnamn/lösenord behöll sina värden; valideringsfallet
behåller namnet). Ingen kodändring gjord – beteendet hör till IME/sessionshanteringen i 12.9.2 och
påverkar inte anslutningsresultatet.

**IME-förbehåll:** med TV-tangentbordet uppe äter IME DPAD, så fältnavigeringen gjordes efter att
tangentbordet dolts med BACK (bara när IME faktiskt visades). IME-beteendet är oförändrat.

## 6. Guidebilden från slutbygget

`artifacts/phase-12.9.1-final/screenshots/tv-guide-fel-2.0x-slutbygge-sista-raden-fokus.png`
(build B, efter fokusfixen, samma installation som resten av serien):

1. Guidepanelen öppnad, guiden fallerade (`xmltv.php` → HTTP 404 i mocken).
2. Förklaringen scrollad tills den slutade röra sig (första raden `y 351 → 259`, hinten `y 788 → 570`).
3. DPAD-fokus på "Try again" (rälsen → RIGHT → guidehuvudet → DOWN), fokusring synlig, knappen kvar på
   `[925,905][1160,970]`, sista raden `programs.` synlig.

Äldre bilder är behållna: de fyra filerna från bygget *före* fokusfixen ligger kvar med suffixet
`-fore-fokusfix` respektive oförändrade namn, och byggtillhörigheten är dokumenterad i
`artifacts/phase-12.9.1-final/README.md`.

## 7. Kvarstående risker och begränsningar

1. **IME i Xtream-dialogen** – med tangentbordet uppe döljs Cancel/Save och DPAD fastnar i fältet.
   Tillhör 12.9.2, orört. (Dokumenterat i `tv-xtream-dialog-2.0x.png` och `…-1.5x-med-ime.png`.)
2. **Fokus i övriga `ErrorPane`-ytor** – fokuslänken lades bara i guidepanelen. Katalog/sök kan ha samma
   oåtkomliga retry vid stor text; rekommenderas som egen uppföljning.
3. **Rälsen vid 2×** – aktiv rad klipps och listen måste scrollas; tillhör 12.9.3.
4. **Trunkeringar vid 2×** – guide-headerns underrubrik ("The TV guide …"), programblockstitlar och
   Live TVs sekundärtexter klipps. Programblockstitlar är guidekonvention; de andra ligger utanför P7.
5. **Obunden höjd scrollar inte internt** i `StateCard` (avsiktligt – listan scrollar).
6. **1,5×/2× på fysisk TV** är inte prövat; allt är emulator (1920×1080, 320 dpi).
7. **Profilnamnsfältet efter Connect** (§5) – observerat, ej utrett.

## 8. Miljö

| Enhet | Före | Under test | Efter (kontrollerat) |
| --- | --- | --- | --- |
| `emulator-5556` (tv, 1920×1080@320, API 31) | font 1.0, rot 0, accel 1 | font 1.0/1.5/2.0 | font 1.0, rot 0, accel 1, IME aktiverade, `show_ime_with_hard_keyboard=1` |
| `emulator-5554` (phone, 1080×2340@440, API 31) | font 1.0, rot 0, accel 1 | – | font 1.0, rot 0, accel 1 |

Appen är force-stoppad på båda. Mockprovidern (`/tmp/mock-xtream2.py`, port 8089, utanför repot) är
stoppad. Testprofilen `qa15` ligger kvar i TV-emulatorn bredvid `Xtream · tvtest`.

## 9. Bedömning

Alla kontroller i den här rundan passerar: 1,5×-dialogen är navigerbar och fyllbar med DPAD, Save och
Connect utför rätt åtgärd (profil skapad respektive anslutning verifierad mot mockens kontodata),
knapparna syns och får fokus, guidebilden från slutbygget visar sista raden med "Try again" kvar och
fokuserad, och hela testsviten är grön (920/0/0/0). De kvarstående punkterna i §7 är dokumenterade
avgränsningar eller tillhör senare faser.

**Rekommendation: fas 12.9.1 kan slutförgodkännas.**

## 10. Git-status

Ändrade (ej committade) filer i arbetskopian:

```
 M app/src/main/java/com/northstream/tv/ui/components/StateViews.kt
 M app/src/main/java/com/northstream/tv/ui/components/TvButton.kt
 M app/src/main/java/com/northstream/tv/ui/components/TvSurfaces.kt
 M app/src/main/java/com/northstream/tv/ui/library/GuidePane.kt
 M app/src/main/java/com/northstream/tv/ui/library/LivePane.kt
 M app/src/main/java/com/northstream/tv/ui/library/SeriesDetailScreen.kt
 M app/src/main/java/com/northstream/tv/ui/library/SettingsPane.kt
 M app/src/main/java/com/northstream/tv/ui/library/SideNav.kt
 M app/src/main/java/com/northstream/tv/ui/mobile/MobileLibraryScreen.kt
 M app/src/main/java/com/northstream/tv/ui/mobile/MobileSeriesDetailScreen.kt
 M app/src/main/java/com/northstream/tv/ui/sources/XtreamLoginDialog.kt
?? app/src/main/java/com/northstream/tv/ui/components/LargeText.kt
?? app/src/test/java/com/northstream/tv/ui/LargeTextStatePaneTest.kt
?? artifacts/            (testunderlag: bilder, README, hjälpskript)
?? docs/phase-12.9-inventory.md
?? docs/phase-12.9.1-report.md   (denna rapport)
?? docs/screenshots/
```

`versionCode 10`, `versionName 2.2.3`, `applicationId com.northstream.tv` och signeringskonfigurationen
(certifikat SHA-256 `457ea253…`) är oförändrade.
