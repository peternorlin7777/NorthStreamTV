# NorthStream TV 2.2.3 – slutlig release-QA: DPAD-fokus vid gruppfavoriter

**Typ:** kompletterande, skrivskyddad verifiering på den redan installerade signerade
release-versionen. **Ingen kodändring, ingen versionsändring, ingen ny APK, ingen commit/push/release,
ingen användardata raderad.** All testdata som ändrades under provet är återställd till
utgångsläget (kontrollerat: "16 saved" med samma 5 live-, 6 film- och 5 serie-grupper).

**Resultat: fokusbeteendet är verifierat.** Samtliga fem punkter fungerar i Live, Movies och Series
på den installerade 2.2.3-APK:n (versionCode 10), och inga avvikelser från fas 12.8.1 hittades.

---

## 1. Miljö och metod

| | |
| --- | --- |
| Enhet | `emulator-5556`, AVD `tv` (Android TV x86, API 31, 1920×1080, produktionsbuild utan root) |
| App | `com.northstream.tv` **2.2.3 / versionCode 10** – den APK som verifierades i `docs/release-2.2.3-verification.md` (12 074 217 byte, SHA-256 `7852dab4…34fd62`) |
| Profil | `Xtream · qa` → `http://10.0.2.2:8089` (attrapp-Xtream `/tmp/fake-xtream.py`, 1 kanal/film/serie per grupp) |
| Testdata | 6 live-grupper (Svensk TV 1–6), 6 filmgrupper (Zulu KOMEDI, Alfa ACTION, Mike DRAMA, Bra THRILLER, Yankee KLASSIKER, Charlie BARN), 6 seriegrupper (Zulu DOKUMENTAR, Alfa DRAMA, Mike KOMEDI, Bra KRIM, Yankee NATUR, Charlie SPORT) |
| Utgångsläge | Live: TV1–TV5 ★, TV6 ☆ · Movies: alla 6 ★ · Series: alla utom Charlie SPORT ★ · Favorites: **16 saved** |

**Metod**

* Endast **riktiga DPAD-händelser** via `adb shell input keyevent` (19 = upp, 20 = ner, 21 = vänster,
  22 = höger, 23 = OK). Ingen tryckning på skärmen, ingen TAB-sekvens.
* Fokus avläst med `uiautomator dump --compressed` ur noden med `focused="true"`, och **klassat**
  innan varje OK:
  * **stjärnknapp** = nodens bredd ≤ 135 px i stjärnkolumnen (x≈528–624 i Live, 632–728 i
    Movies/Series) med glyfen ★/☆ och `content-desc` "Add group to favorites" /
    "Remove group from favorites",
  * **grupprad** = nodens bredd 200–380 px (radetiketten "Svensk TV n" m.fl.) utan glyf.
  Varje steg loggades som `fokus=stjärna/rad`, gruppnamn och glyf; OK trycktes bara när noden
  **verifierats vara stjärnan för rätt grupp**. Ingen gissning, ingen blind sekvens.
* Navigering in i grupplistan: D-pad från Favorites → gruppkort (**OK** på ett kort) öppnar
  sektionen med den gruppen vald och fokus på dess **grupprad**, därefter **höger** till radens
  **stjärna**. Det valda kortet lades utanför den grupp som skulle traverseras, eftersom
  "Save group"-pillen hamnar under den valda raden (se §5).

## 2. Live (Channels)

Förberedelse: TV3, TV4 och TV6 avmarkerades så att **TV3 ☆, TV4 ☆, TV5 ★, TV6 ☆** (TV1, TV2 ★),
dvs. två lediga grupper, en upptagen mellan dem och en ledig sist.

| # | Åtgärd (verifierat fokus före OK) | Observatör | Förväntan | Utfall |
| --- | --- | --- | --- | --- |
| 1 | OK på stjärnan för **TV6** (★) | fokus står kvar på **TV6** (☆) | avmarkering behåller fokus | **PASS** |
| 2 | Navigera till stjärnan för **TV3** (☆), OK | fokus flyttas till **TV4** (☆) | nästa icke-favoritgrupp i ursprunglig ordning | **PASS** |
| 3 | OK igen (TV4 markeras) | fokus flyttas till **TV6** (☆) | redan favoritmarkerad **TV5** (★) hoppas över | **PASS** |
| 4 | OK igen (TV6 markeras) | fokus står kvar på **TV6** (★) | sista gruppen behåller fokus när inga fler icke-favoriter finns | **PASS** |
| 5 | OK igen (TV6 avmarkeras) | fokus står kvar på **TV6** (☆) | avmarkering behåller fokus | **PASS** |

Sluttillstånd Live: **TV1–TV5 ★, TV6 ☆** – identiskt med utgångsläget.

## 3. Movies

Förberedelse: **Mike DRAMA** och **Bra THRILLER** avmarkerades (fokus stannade kvar på respektive
stjärna även då – samma sak som test 5).

| # | Åtgärd (verifierat fokus före OK) | Observatör | Förväntan | Utfall |
| --- | --- | --- | --- | --- |
| 1 | Navigera till stjärnan för **Mike DRAMA** (☆), OK | fokus flyttas till **Bra THRILLER** (☆) | nästa icke-favoritgrupp | **PASS** |
| 2 | OK igen | fokus står kvar på **Bra THRILLER** (★) | sista icke-favoriten, inga fler att flytta till | **PASS** |

Sluttillstånd Movies: **alla 6 ★** – identiskt med utgångsläget.

## 4. Series

| # | Åtgärd (verifierat fokus före OK) | Observatör | Förväntan | Utfall |
| --- | --- | --- | --- | --- |
| 1 | OK på stjärnan för **Alfa DRAMA** (★) | fokus står kvar på **Alfa DRAMA** (☆) | avmarkering behåller fokus | **PASS** |
| 2 | OK igen (Alfa markeras) | fokus flyttas till **Charlie SPORT** (☆) | nästa icke-favorit, och **Mike KOMEDI, Bra KRIM, Yankee NATUR** (★) hoppas över | **PASS** |
| 3 | OK igen (Charlie markeras) | fokus står kvar på **Charlie SPORT** (★) | sista gruppen behåller fokus | **PASS** |
| 4 | OK igen (Charlie avmarkeras) | fokus står kvar på **Charlie SPORT** (☆) | avmarkering behåller fokus | **PASS** |

Sluttillstånd Series: **Zulu, Alfa, Mike, Bra, Yankee ★, Charlie ☆** – identiskt med utgångsläget.

## 5. Observationer (beteenden utanför 12.8.1, oförändrade)

1. **"Save group"-pillen ligger under den valda raden.** När en grupp är vald (kategori) och fokus
   står på **dess** stjärna, går **ner** till pillen i stället för till nästa rads stjärna; OK där
   sparar gruppen (pillens egen åtgärd). Det är samma konstruktion som före 12.8.1 – 12.8.1 ändrade
   uttryckligen bara stjärnan – men det är värt att känna till vid manuell testning: navigera inte
   nedåt från den valda radens stjärna.
2. **Fältet "Filter groups…" sväljer nedåttryck.** Står fokus i gruppfiltret (eller i sökfältet)
   händer inget vid ner, så grupplistan går inte att nå uppifrån med enbart D-pad; därför användes
   vägen via ett gruppkort i Favorites i det här provet. Även detta är oförändrat sedan tidigare.
3. **Fokus på rad respektive stjärna är tydligt åtskilda** i semantikträdet: raden är en bred nod med
   gruppnamnet, stjärnan en smal nod med ★/☆ och `content-desc` "Add/Remove group from favorites".
   Raden och stjärnan har olika x-områden, så en felträff kan inte förväxlas med en stjärna.

## 6. Ändrad testdata och återställning

* Under **förberedelsen** i Live träffade en tidig OK-tryckning pillen i stället för en stjärna och
  sparade då **Svensk TV 3** igen (gruppen hade precis avmarkerats). Ingen nettoändring: gruppen
  var favorit före provet och är det efter. Antalet favoriter var 16 hela tiden.
* Samtliga tillfälliga avmarkeringar (Live: TV3, TV4, TV6 · Movies: Mike DRAMA, Bra THRILLER ·
  Series: Alfa DRAMA, Charlie SPORT) markerades tillbaka av testets egen kedja; sluttillståndet är
  identiskt med utgångsläget.
* Slutkontroll: Favorites visar **"16 saved"**, chiparna **Channels (5)**, Movies, **Series (5)** –
  samma fördelning som före provet. Appen lämnades öppen i Favorites med profilen `Xtream · qa`
  vald. Inga filer raderades och inga inställningar ändrades.

## 7. Begränsningar

* Fokus avlästes via uiautomator/semantikträdet (Compose), inte via skärmdumpspixlar; fokusringen
  kontrollerades alltså inte bildmässigt i det här provet.
* Varje sektion innehöll 6 grupper och 1 kanal/film/serie per grupp; beteendet vid scrollning i
  längre listor, vid sökning/filtrering eller med flera profiler ingick inte.
* Provet gjordes på den installerade release-APK:n i TV-emulatorn; ingen fysisk TV-enhet.
* Webbläsar-/skärminspelning användes inte.

## 8. Slutsats

**Releasebyggets fokusbeteende är verifierat.** På den installerade signerade 2.2.3-APK:n flyttas
fokus efter en favoritmarkering till nästa icke-favoritgrupp i ursprunglig ordning, i Live, Movies och
Series; redan favoritmarkerade grupper hoppas över; den sista gruppens stjärna behåller fokus när inga
fler icke-favoriter finns; och avmarkering behåller fokus på samma grupp. Samtliga 16 kontrollsteg
gav förväntat resultat utan avvikelse, och testmiljön är återställd till utgångsläget. Inget är
committat, pushat eller publicerat.
