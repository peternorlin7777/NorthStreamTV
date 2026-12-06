# Visuell kvalitetskontroll av fas 6

**Datum:** 2026-12-05
**Metod:** riktig Android-emulator (KVM), appens debug-APK, lokal Xtream-testsrever med syntetisk testdata
**Ändrade filer:** inga. `HEAD` är fortfarande `2914281`, inga commits, ingen push, signeringskonfigurationen orörd.
**Nya filer:** endast `docs/screenshots/*.png` (10 st) och denna rapport.

---

## 1. Gick det att köra appen virtuellt? Ja

Maskinen visade sig ha `/dev/kvm` (AMD Ryzen 7 3800X, 4 vCPU, 7,8 GB RAM, 29 GB disk), så en riktig
emulator var genomförbar:

| Steg | Resultat |
|---|---|
| `sdkmanager` emulator + `system-images;android-34;google_apis;x86_64` | installerat (~3 GB) |
| `system-images;android-34;android-tv;x86` (leanback) | installerat (~1,5 GB) |
| Emulatorstart | först stopp: `libX11.so.6` saknades |
| Lösning | `libx11-6`, `libx11-xcb1`, `libxcb1`, `libxau6`, `libxdmcp6`, `libbsd0`, `libmd0` hämtade som `.deb` och extraherade i `/tmp/libs` (ingen sudo, inget systempaket installerat) → `LD_LIBRARY_PATH` |
| `emulator -accel-check` | "KVM (version 12) is installed and usable" |
| TV-AVD (`tv_1080p`, 1920×1080) och telefon-AVD (`pixel_6`, 1080×2400) | båda bootade, appen installerad och körd headless (`-no-window -gpu swiftshader_indirect`) |
| Skärmdumpar | `adb exec-out screencap -p` |

Appens svenska strängar slogs på per app (`cmd locale set-app-locales com.northstream.tv --locales sv-SE`)
så att skärmdumparna visar svenskt gränssnitt.

## 2. Testdata – allt syntetiskt, tydligt åtskilt

Ingen riktig leverantör, inget riktigt konto och inga riktiga filmer förekommer. Det som syns i
skärmdumparna är:

* **En lokal Xtream-testsrever** (`/tmp/qa/server.py`, port 8089, når emulatorn som `10.0.2.2:8089`)
  som svarar på `player_api.php`, `xmltv.php` och medie-URL:er. Kontot heter `qa`/`qa` och serverns
  kontosvar innehåller texten "QA-testkonto, inte en riktig panel".
* **Påhittade kanaler** ("NORDSK 1", "Aurora Sport", "Fjord Film", "Nordisk Krim" …), **påhittade
  filmer** ("Stjärnfallen", "Skuggor over Norrmalm" …) och **påhittade serier** ("Norrsken",
  "Hamnstaden" …). Texterna innehåller medvetet inga å/ö/ä i testserverns strängar för att undvika
  kodningsfel i testdatan (appens egna strängar är korrekt svenska).
* **Genererad affischkonst** (AI-genererade bilder, 2:3 och 16:9) och **ritade kanallogotyper**
  (Pillow), serverade från testsrevern.
* **EPG** genereras dynamiskt kring "nu" med samma programschema för alla kanaler (därför står det
  "Sport Live" på alla rader i guiden) – det är testdatans förenkling, inte appens.
* **Själva videon** är en publik testström (Big Buck Bunny HLS) respektive en publik testfil (Sintel),
  proxyade genom testsrevern. Det är alltså ingen riktig kanal som spelas upp.

Det som **inte** är testdata: appens gränssnitt, typografi, färger, fokusmarkeringar, layout och
navigering – det är den riktiga appen som granskas.

## 3. Skärmdumpar

| Fil | Vad den visar |
|---|---|
| [02-tv-home.png](screenshots/02-tv-home.png) | TV: hemskärm, hero, fokusring, posterrader |
| [03-tv-live.png](screenshots/03-tv-live.png) | TV: Live-TV med kanallista och programinfo |
| [04-tv-guide.png](screenshots/04-tv-guide.png) | TV: TV-guiden (tablå) |
| [05-tv-movies.png](screenshots/05-tv-movies.png) | TV: filmbiblioteket |
| [06-tv-movie-detail.png](screenshots/06-tv-movie-detail.png) | TV: filmdetaljer |
| [08-tv-settings.png](screenshots/08-tv-settings.png) | TV: inställningar |
| [09-tv-player.png](screenshots/09-tv-player.png) | TV: spelaren med kontrollerna öppna |
| [11-tv-player-error.png](screenshots/11-tv-player-error.png) | TV: spelarens felpanel |
| [01-mobile-home.png](screenshots/01-mobile-home.png) | Telefon: startsidan |
| [12-mobile-live.png](screenshots/12-mobile-live.png) | Telefon: Live-TV |

**Inte fångade:** seriedetaljer och spelarens spårpanel (se avsnitt 7).

## 4. Vad som ser bra ut

* **Typografin håller ihop.** `display`/`title`/`headline`/`section`/`cardTitle`/`caption` läses
  tydligt på 1080p-TV; filmdetaljens titel, chipsraden och informationskolumnen har en tydlig
  hierarki och bra radavstånd. På 6" telefon är kanalnamn (20 px) och grupp (16 px) lagom.
* **Kontrasten är genomgående god** på mörk botten: vit text mot `#0A111A`/`#101A24`, cyan accent för
  primärhandlingar, guld endast för betyg. Fokusringen (vit 2 dp + lyft) syns tydligt mot både mörk yta
  och affischbild.
* **Bildbeskärning fungerar.** 2:3-affischer (`ContentScale.Crop`) beskärs korrekt i korten,
  filmdetaljens poster (232 dp) behåller proportionerna, och 16:9-ytorna (hero, guide-panelen) beskärs
  utan att motivet tappas.
* **Primär/sekundär/tertiär fungerar som avsett.** "Spela film", "Live-TV", "Nu" och "Spela" är cyan
  gradient; "Favorit", "TV-guide", "Hämta nu" är glasade; "Tillbaka"/"Stäng" är tertiära. Det går att
  se på fem meters håll vilken knapp som är huvudhandlingen.
* **Mobilens bottennavigation** (Hem/Live-TV/Filmer/Serier/Sök) har tydlig aktiv markering med både
  färg och indikatorstreck, och träffytorna är stora nog för tummen.
* **Dialogerna är snygga**: programdialogen i guiden och felfönstret i spelaren har glaspanel, tydlig
  rubrik, metadata i accent och en primärknapp med fokusring.

## 5. Fynd som bör åtgärdas

Allvarlighetsgrad: **A** = synligt fel som ska rättas, **B** = bör rättas, **C** = smakfråga.

### A1 – EPG-tidslinjen i Live-TV ritas som en vertikal remsa (TV)
I [03-tv-live.png](screenshots/03-tv-live.png) tar kanallistan (770–1290 px) och informationspanelen
(1100–1890 px) all plats, så tidslinjen kläms ihop till en smal kolumn (~1400–1870 px) där programmen
renderas som en **lodrät pricklinje med "Sport Live"-rutor** i stället för en horisontell tablå.
Tiderna (07:30/08:00) hamnar i rubrikraden ovanför listan, inte under kanalerna. Vid 1920×1080 är
Live-vyn därför svårläst: man ser vilka kanaler som finns, men inte vad som går och när.

### A2 – Kanalnamnet klipps vid högerkanten (TV)
I samma vy ligger kanalnamnet ("NORDSK 1" / "Aurora Nyheter") högerställt ända ut i kanten och
**klipps** ("Kanal 1" under). Det finns ingen marginal kvar till skärmkanten.

### A3 – Fokusringen klipps på första kortet i raden (TV)
I [02-tv-home.png](screenshots/02-tv-home.png) saknar fokusringen runt "Stjärnfallen" sin vänstra och
nedre kant – ringen ritas utanför radens klippta yta. Fokus syns, men ser trasig ut på det mest
fokuserade elementet på skärmen.

### A4 – "Logga ut" klipps av skärmkanten i railen (TV)
Railen (Hem … Inställningar … Logga ut) får inte plats i 1080 px höjd: sista posten "Logga ut" klipps
till hälften (syns i [02-tv-home.png](screenshots/02-tv-home.png) och
[08-tv-settings.png](screenshots/08-tv-settings.png)). Railen behöver antingen mindre radhöjd, mindre
mellanrum eller scroll.

### A5 – Buffringsindikatorn krockar med tiden (TV-spelaren)
I [09-tv-player.png](screenshots/09-tv-player.png) ligger pillen "Buffrar…" **ovanpå** tidsangivelsen
"00:00 / 10:34" och progresslinjen. Två element på samma plats.

### B1 – Kanal- och programlogotyper renderas inte
Både i TV-listans 44×28-ruta, i informationspanelens stora logoyta och i mobilens kanalrader visas en
liten tom ruta med "…" i stället för logotypen, trots att `stream_icon` är satt. Samma server och samma
värd levererar affischer som renderas korrekt, och jag provade både PNG och JPEG – felet kvarstår.
Det pekar mot appens logotypväg (`ChannelLogo`) snarare än mot testdatan, men det bör verifieras mot
en riktig leverantör innan det åtgärdas.

### B2 – Rubrikrader klipps med ellips
"14 av 14 kanaler · hämtad 5 de…" och "hämtad 5 dec. 07:26" klipps trots att det finns gott om plats
till höger. Texten har en för snäv breddbegränsning.

### B3 – Guiden visar fel tidsfönster i rubriken
Rubriken säger "lör 5 dec. · 01:30–01:30" (start = slut) och "Visar 01:30–07:30", medan tidlinjen
visar 07:00–09:00 och klockan i Live-vyn visar 07:43. Delvis kan detta bero på att testdatan är
genererad i UTC och märkt +0100, men **start = slut** är fel oavsett data och bör ses över.

### B4 – Programtitlar saknas i "pågår"-blocket
I guiden har det breda, accentramade blocket (det som pågår) bara en progresslinje – ingen titel och
ingen tid, medan nästa block visar "Sport Live 08:00–10:00". Kan hänga ihop med B3, men ett block utan
text ser trasigt ut.

### B5 – Dubblerad metadata på detaljsidorna
Filmdetaljen visar år/genre/speltid/betyg **två gånger**: först som chips under titeln, sedan som
etikettrader ("År / Genre / Speltid / Betyg / Kategori"). Samma sak på seriedetaljen. Antingen chips
eller informationsrader räcker; nu känns panelen dessutom tom i nedre halvan.

### C1 – Två konkurrerande "aktiv"-markeringar i railen
Den vita pillen markerar **fokus**, accentbjälken markerar **aktuell sektion**. När de pekar på olika
poster (t.ex. fokus på "TV-guide" medan "Filmer" visas) ser det ut som två aktiva val samtidigt.

### C2 – Varumärket upprepas på mobilen
Överst står "Xtream · qa" + "NORTHSTREAM TV", och hemskärmens hero upprepar samma två rader direkt
under. På Live-skärmen blir det samma dubblering.

### C3 – Posterna saknar betyg på TV
TV-korten visar titel och kategori men inget betyg, medan mobilkorten visar "8,1" i guld. Kan vara
medvetet (lugnare TV-yta), men det är en skillnad mellan plattformarna.

## 6. D-pad och navigering

Navigeringen fungerar: fokus flyttar mellan rail, knappar, grupplista och rutnät, fokusringen animeras
och syns, och `BACK` går tillbaka till föregående sektion. Tre saker att notera:

1. **Textfält i inloggningsdialogen fångar D-pad.** `DPAD_DOWN` i serverfältet flyttar markören i
   stället för att gå vidare till nästa fält, så man kan inte fylla i formuläret med bara
   fjärrkontrollen – jag fick använda `TAB` för att hoppa mellan fälten. På en TV utan pekskärm är det
   ett verkligt problem (`realm`-testet bör kompletteras med ett fokusvandringstest för dialogfälten).
2. **Fokus kan hamna "utanför" railen.** Från guideinnehållet krävdes flera `LEFT` innan railen tog
   fokus igen, och `DOWN` i knappkolumnen på profilsidan flyttade inte till profilkortet utan krävde
   `RIGHT`. Fokus når alltid fram, men vägen är inte alltid den man förväntar sig.
3. **Fokusringen klipps** på första kortet (A3) – enda stället där fokusmarkeringen inte är tydlig.

## 7. Vad som inte kunde fångas

* **Seriedetaljer:** navigeringen landade upprepade gånger i filmdetaljen, och TV-emulatorn kraschade
  två gånger (GPU/swiftshader: "Failed to bind to texture: invalid color buffer") innan jag fick en
  ren seriebild. Seriedetaljen använder samma komponenter som filmdetaljen (verifierat i koden:
  `SeriesDetailScreen` delar `InfoPanel`, `MetaChip`, `TvButton`), men **jag har inte sett den**.
* **Spelarens spårpanel (ljud/text/bildformat):** jag kom aldrig åt "Spår"-knappen med D-pad i den
  inspelade sessionen – spelarens kontrollrad tappade fokus när overlaying tog slut, och efter ett
  omförsök hamnade jag tillbaka i Live-vyn. Panelen är därför **inte visuellt granskad**.
* **Uppspelning i rörelse:** videon stannade i "Buffrar…" eftersom HLS-proxy + mjukvaruavkodning i
  emulatorn är mycket långsam. Spelarens layout och kontroller kunde granskas, men inte bildkvalitet,
  bildformat (FIT/FILL/ZOOM i praktiken), undertextrendering eller kanalbytestid.

För att slutföra de tre punkterna räcker samma uppsättning som jag använde: emulatorn (`/tmp/emu-tv.sh`,
`/tmp/emu-phone.sh`), testsrevern (`/tmp/qa/server.py`) och `adb shell input keyevent 19/20/21/22/23/23`
för D-pad. Allt detta ligger i `/tmp` och är borta nästa gång maskinen startas om – säg till om du vill
att jag lägger en reproducerbar version i repot (t.ex. `tools/qa/`).

## 8. Sammanfattning

Designen håller: typografi, kontrast, bildbeskärning, knapphierarki och dialoger ser genomarbetade ut
på både 1920×1080 och 1080×2400. Det som drar ner helhetsintrycket är **fem konkreta layoutfel** –
framför allt att Live-TV:s tidslinje kollapsar till en lodrät remsa (A1), att kanalnamnet klipps vid
högerkanten (A2), att fokusringen klipps på hemskärmens första kort (A3), att "Logga ut" klipps i
railen (A4) och att buffringspillen krockar med tiden (A5) – plus att kanallogotyper inte renderas
(B1) och att D-pad inte tar sig igenom inloggningsformuläret.

Inga ändringar är gjorda. Säg till om du vill att jag åtgärdar A1–A5 och B1–B5 i en separat fas, eller
först slutför de tre ej fångade skärmarna.
