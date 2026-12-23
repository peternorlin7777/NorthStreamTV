# Skärmbilder – NorthStream TV 2.3.0 med MYTVOnline+-skalet

Tagna på Android-emulatorn `phone` (Android 12 / API 31, 1080×2340, 440 dpi, sv-SE) med
2.3.0-debug-APK:n. Den ligger som release-tillgången `NorthStreamTV-2.3.0-mytv-debug.apk` på
releasen `latest`:
https://github.com/peternorlin7777/NorthStreamTV/releases/download/latest/NorthStreamTV-2.3.0-mytv-debug.apk
Innehållet kommer från en lokal mock-server (`mock_xtream.py`) med påhittade titlar, kanaler och
genererad konst; inga riktiga leverantörsuppgifter eller riktiga inloggningsuppgifter används.
Favoriter, "Fortsätt titta" och sökhistorik är ifyllda via appens egna SharedPreferences-filer i
`device/` för att kunna visa de vyerna.

| Fil | Skärm |
|---|---|
| `01-hem.png` | Hem: logotyp, sök, inställningar, Populära filmer/serier med rank och TMDB-reglage |
| `01b-hem-ned.png` | Hem, nedscrollat: Fortsätt titta (film och serieavsnitt med progress) |
| `01c-hem-botten.png` | Hem, botten: Senast tillagda och Kategorier (favoritstjärna vid grupp) |
| `02-live-kanaler.png` | Live-TV › Kanaler |
| `03-live-guide.png` | Live-TV › TV-guide med 30-minutersrutnät och "nu"-markering |
| `04-vod-kategorier.png` | Filmer & serier › VOD, kategorilista med favoritstjärnor |
| `05-vod-rutnat.png` | VOD-rutnät: grupprad med antal och sorteringsknapp |
| `06-filmdetalj.png` | Filmdetalj med betyg, "Titta på", "Fortsätt från 32:00", flikar |
| `07-serier-kategorier.png` | Filmer & serier › TV Serier, kategorilista |
| `08-serier-rutnat.png` | Serierutnät för gruppen Kriminal |
| `09-seriedetalj.png` | Seriedetalj med säsongsväljare och avsnittslista ("SENAST SEDD") |
| `09b-seriedetalj-avsnitt.png` | Seriedetalj nedscrollad, fler avsnitt |
| `10-fortsatt-titta.png` | Fortsätt titta-fliken |
| `11-favoriter.png` | Favorit › Live-TV |
| `11b-favoriter-vod.png` | Favorit › VOD (favoritgrupper och favoritfilmer) |
| `11c-favoriter-serier.png` | Favorit › TV Serier |
| `12-sok-tom.png` | Sök utan historik ("Ingen historia") |
| `13-sok-traffar.png` | Sök med träffar |
| `14-installningar.png` | Inställningar |
| `14-installningar-ned.png` | Inställningar nedscrollad (Logga ut) |
| `14c-grupper.png` | Hantera grupper |
| `14d-epg.png` | EPG-information |
| `14e-ljud.png` | Ljud & undertext |
| `14f-spelare.png` | Spelaralternativ |
| `14g-foralder.png` | Föräldraalternativ |
| `14h-preferenser.png` | Användarpreferenser |
| `14i-hjalp.png` | Hjälp och info |
| `15-innehallskallor.png` | Innehållskällor (öppnad från Inställningar) |
| `16-kalla-meny.png` | Källmeny (Öppna, Uppdatera, EPG, Inaktivera, Redigera, Ta bort, Info) |
| `17-redigera-portal.png` | Redigera portal |
| `18-backup.png` | Backup & Återställning |
| `18b-backup-klar.png` | Backup skapad (lokal JSON-fil) |
| `19-startskarm.png` | Startskärm efter Logga ut (samma källvy, utan Tillbaka) |
| `20-spelare.png` | Spelaren i landskap: titel "HD - Sportkanalen HD", fem ikoner uppe till höger, mittrad och LIVE-rad. Bilden är svart eftersom mocken saknar videoström |
| `20c-spelare-fel.png` | Spelarens felpanel (mocken svarar 404) |
| `21-dpad-live.png` | D-pad-fokus (cyan ring) på kanalraden i Live-TV |

Hjälpfilerna `mock_xtream.py`, `ui.sh` och `device/*.xml` ingår för att kunna göra om bilderna.
