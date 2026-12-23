# NorthStream TV 2.3.0 – Manuellt testprotokoll för Android TV

Det här protokollet gäller **ditt eget test** på en fysisk TV-box med din IPTV-tjänst.
Automatiska tester redovisas i en separat rapport och blandas inte med dina resultat.

## Före start

Fyll i en gång:

| Fält | Värde |
| --- | --- |
| Datum | |
| Namn | |
| TV-box (märke/modell) | |
| Android-version | |
| Appversion (Inställningar → Om) | |
| Leverantörstyp (Xtream / M3U) | |

Regler:

- Ändra eller radera **inte** IPTV-profilen. Lägg inte till ett nytt konto för testet.
- Skriv aldrig användarnamn, lösenord eller hela M3U-länken i protokollet eller i foton.
- Om appen ber om lösenord: skriv "appen frågade efter lösenord" under Anmärkning och fortsätt.
- Rör inte andra appar eller boxens systeminställningar.

## Så fyller du i

- Skriv **G** (godkänd) eller **U** (underkänd) i kolumnen G/U.
- **G** = resultatet stämmer med "Förväntat".
- **U** = resultatet stämmer inte. Skriv kort vad du såg under Anmärkning och fyll i en problemrapport (avsnitt 7).
- Ett moment är klart först när du har fyllt i G/U.

---

## 1. Live-TV

| Nr | Moment | Så gör du | Förväntat | G/U | Anmärkning |
| --- | --- | --- | --- | --- | --- |
| 1.1 | Starta kanal | Öppna Live TV. Välj första kanalen. Tryck OK. | Bild och ljud startar inom 10 s. | | |
| 1.2 | Flera kanaler | Starta 5 kanaler i rad från listan. | Varje kanal startar inom 5 s. Ingen gammal bild blir kvar. | | |
| 1.3 | Snabbväxling | Byt kanal 10 gånger snabbt med OK. | Appen hänger inte. Rätt kanal spelas till slut. Ljud och bild följs åt. | | |
| 1.4 | Kanal upp/ner | Under uppspelning: tryck kanal upp och kanal ner på fjärrkontrollen. | Kanalen byts direkt i spelaren. Du kommer inte tillbaka till listan. | | |
| 1.5 | Byt grupp | Tryck vänster till gruppkolumnen. Välj en annan grupp. | Kanallistan byts. Fokus stannar i gruppkolumnen. | | |
| 1.6 | Favoriter | Markera en kanal och en grupp som favorit. Öppna Favoriter. | Valen syns direkt i Favoriter. | | |
| 1.7 | EPG | Läs programinfo i kanallistan. | Programnamn och tider stämmer med leverantörens tablå. Nästa program visas. | | |
| 1.8 | Ljud och bild | Byt till en kanal med annan upplösning (t.ex. HD → SD). | Ingen fördröjning mellan ljud och bild. Bilden har rätt proportioner. | | |

## 2. Filmer

| Nr | Moment | Så gör du | Förväntat | G/U | Anmärkning |
| --- | --- | --- | --- | --- | --- |
| 2.1 | Starta film | Välj en film. Tryck OK. Välj "Spela film". | Filmen startar inom 10 s. | | |
| 2.2 | Paus och fortsätt | Tryck OK (paus). Tryck OK igen. | Bilden stannar. Filmen fortsätter från samma punkt. | | |
| 2.3 | Spola fram | Tryck +10 s tre gånger. Dra sedan i tidsraden åt höger. | Bilden hoppar fram. Tiden på skärmen ökar. | | |
| 2.4 | Spola bak | Tryck −10 s två gånger. Dra tidsraden åt vänster. | Bilden hoppar bak. Tiden minskar. | | |
| 2.5 | Avsluta och öppna igen | Tryck tillbaka till filmens sida. Kontrollera texten "Fortsätt från …". Tryck OK. | Filmen fortsätter från sparad position, inte från början. | | |

## 3. Serier

Viktigt: appen byter **inte** automatiskt till nästa avsnitt. Du väljer nästa avsnitt själv. Det är förväntat.

| Nr | Moment | Så gör du | Förväntat | G/U | Anmärkning |
| --- | --- | --- | --- | --- | --- |
| 3.1 | Starta avsnitt | Välj serie → säsong → avsnitt. Tryck OK. | Avsnittet startar. Säsong och avsnitt visas i titeln. | | |
| 3.2 | Paus och spola | Pausa, fortsätt, spola fram och bak som i 2.2–2.4. | Alla tre fungerar. | | |
| 3.3 | Avsluta avsnittet | Tryck tillbaka till seriens sida. | Avsnittet är markerat som senast sett eller påbörjat. Knappen "Fortsätt" finns. | | |
| 3.4 | Nästa avsnitt | Välj nästa avsnitt i listan. Tryck OK. | Nästa avsnitt startar. Föregående avsnitt är markerat som senast sett. | | |
| 3.5 | Fortsätt titta för serie | Gå till Hem → Fortsätt titta → serien. | Serien öppnas vid rätt avsnitt och rätt position. | | |

## 4. Fortsätt titta

| Nr | Moment | Så gör du | Förväntat | G/U | Anmärkning |
| --- | --- | --- | --- | --- | --- |
| 4.1 | Spela in position | Starta en film. Spela minst 3 minuter. Skriv tiden: ____ | Filmen spelar utan avbrott. | | |
| 4.2 | Stäng appen | Tryck Hem. Öppna appen igen. | Appen startar utan fel. | | |
| 4.3 | Kontrollera position | Gå till Hem → Fortsätt titta. | Rätt film visas med ungefär rätt tid (±10 s). | | |
| 4.4 | Återuppta | Tryck OK på kortet. | Filmen spelar från positionen, inte från början. | | |
| 4.5 | Starta om boxen | Stäng av boxen med fjärrkontrollen. Sätt på den. Öppna appen. | Positionen finns kvar och filmen kan återupptas. | | |

## 5. Stabilitet (30 minuter)

Skriv starttid: ______ Sluttid: ______

| Nr | Moment | Så gör du | Förväntat | G/U | Anmärkning |
| --- | --- | --- | --- | --- | --- |
| 5.1 | Live i 10 min | Titta på Live TV i 10 min. Byt kanal var 30:e sekund. | Ingen frysning. Ingen krasch. | | |
| 5.2 | Film och serie i 10 min | Spela film och serie i 10 min. Pausa och spola då och då. | Ingen frysning. Ingen krasch. | | |
| 5.3 | Växla i 10 min | Växla mellan Live, filmer och serier varje minut. | Varje skärmbyte tar under 2 s. Appen svarar på fjärrkontrollen. | | |
| 5.4 | Efter 30 min | Kontrollera Favoriter och Fortsätt titta. | Båda finns kvar. Appen svarar fortfarande. | | |

Om appen kraschar: skriv tiden och momentet i problemrapporten. Starta appen igen och fortsätt protokollet.

## 6. Fjärrkontroll

| Nr | Moment | Så gör du | Förväntat | G/U | Anmärkning |
| --- | --- | --- | --- | --- | --- |
| 6.1 | Navigering | Gå upp, ner, vänster och höger i Hem, Live, filmer och serier. | Fokus syns tydligt och hoppar inte mellan rader. | | |
| 6.2 | OK | Välj ett objekt och tryck OK. | Objektet öppnas. | | |
| 6.3 | Tillbaka | Gå från spelare → filmsida → lista → Hem. | Ett steg per tryck. Inget fastnar. | | |
| 6.4 | Pausknapp | Under film: tryck paus på fjärrkontrollen. Tryck igen. | Filmen pausar och fortsätter. | | |
| 6.5 | Kanalbyte | Kanal upp/ner i Live och i spelaren. | Kanalen byts i båda lägena. | | |
| 6.6 | Fokus | Tryck 10 riktningsknappar snabbt i rad. | Fokus finns kvar på skärmen. Inget försvinner. | | |
| 6.7 | Sök | Öppna Sök. Skriv 3 tecken. Tryck tillbaka. | Tangentbordet svarar. Tillbaka stänger sökfältet. | | |

## 7. Problemrapport

Fyll i en rad per problem.

| Fält | Svar |
| --- | --- |
| Moment (t.ex. 1.3) | |
| Tid | |
| Kanal, film eller avsnitt | |
| Knapp du tryckte på | |
| Vad du gjorde (3 steg) | |
| Vad du såg | |
| Vad du väntade | |
| Upprepas felet? (alltid / ibland / en gång) | |
| Foto på skärmen | Ja / Nej |

Skicka protokollet och fotona till den som ansvarar för testet.
Skicka aldrig IPTV-lösenord, användarnamn eller hela M3U-länken.

## 8. Sammanställning

| Område | Antal G | Antal U |
| --- | --- | --- |
| 1. Live-TV (8) | | |
| 2. Filmer (5) | | |
| 3. Serier (5) | | |
| 4. Fortsätt titta (5) | | |
| 5. Stabilitet (4) | | |
| 6. Fjärrkontroll (7) | | |
| **Totalt (34)** | | |

Bedömning:

- **GODKÄND**: alla moment är G.
- **GODKÄND MED ANMÄRKNINGAR**: något U finns, men appen kan användas.
- **UNDERKÄND**: appen kan inte spela upp, kraschar vid start eller tappar sparade data.

Underskrift: ______________________ Datum: ____________
