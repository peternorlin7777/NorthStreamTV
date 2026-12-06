# Fas 10.1 – korrigering: inaktuell profilanslutning

Implementerad enligt rekommendationen i `docs/phase-10.0-inventory.md`. Ingen commit, ingen push;
HEAD är fortfarande `2914281`.

## 1. Ändringen

Arbetsytan identifieras nu av profilen **och** den anslutning den öppnades med, i stället för av
profilens id enbart.

**Ny fil:** `app/src/main/java/com/northstream/tv/ui/library/ProfileIdentity.kt`

```kotlin
internal fun PlaylistSource.workspaceKey(): String {
    val connection = "${url.trim()}|${username.orEmpty().trim()}|${password.orEmpty()}"
    return "$id@${sha256(connection)}"
}
```

- Deterministisk: samma `id`, `url`, `username` och `password` ger alltid samma sträng.
- Lösenordet förekommer aldrig i klartext — bara i SHA-256-indata. Inget loggas eller visas.
- `name` och `outputFormats` ingår inte: ett namnbyte ska inte bygga en ny arbetsyta.

**Används på fyra ställen, samma sträng i båda skalen:**

| Fil | Ändring |
| --- | --- |
| `ui/library/LibraryScreen.kt` | `key = "library_$workspace"`, `remember(workspace, repository)` för fabriken så att den nya källan verkligen används |
| `ui/mobile/MobileLibraryScreen.kt` | identiskt |
| `ui/NorthStreamApp.kt` | `ProfileViewModelHost(current.source.workspaceKey())` |
| `ui/mobile/NorthStreamMobileApp.kt` | identiskt |

**Varför det räcker:** `ProfileViewModelStores.ownerFor` (`ProfileViewModelHost.kt:122-130`) rensar
föregående store när identiteten skiljer. `ViewModelStore.clear()` anropar `onCleared`, som avbryter
`viewModelScope`. Därmed:

1. den gamla ViewModel:n med den gamla `source` släpps,
2. dess pågående coroutiner och nätverksladdningar avbryts och kan inte skriva någonstans,
3. en ny ViewModel skapas ur den sparade profilen och läser katalogen på nytt (cachen avvisar den
   gamla kopian via sitt `url|username`-fingerprint, eller laddar ner).

**Oförändrat:** `SourceStore`, `CatalogCache` (format och fingerprint), datamodellen, favoriter och
tittarhistorik (fortsatt nycklade på `source.id`), alla `remember(source.id)`-tillstånd (sektion,
filter, redigeringsflagga) samt M3U — som fortfarande inte har någon redigeringsväg.

**M3U:** ingen ny redigeringsfunktion. Identiteten är generisk, så när redigering byggs (fas 9.8 A2)
fungerar den utan ytterligare ändring.

## 2. Tester

**Ny svit:** `app/src/test/java/com/northstream/tv/ui/ProfileEditWorkspaceTest.kt` — renderar den
riktiga kopplingen (`ProfileViewModelHost` + `LibraryScreen`/`MobileLibraryScreen`) mot ett
repository som spelar in vilken källa varje anrop fick. Sju tester:

1. `an edited profile reloads its workspace with the new connection` — efter sparning anropas
   `live` och `account` med ny URL, nytt användarnamn och nytt lösenord, och Live-sektionen visar den
   nya serverns kanal i stället för den gamlas.
2. `a load that finishes after the edit cannot reach the new workspace` — första laddningen hålls
   öppen, profilen redigeras, den nya arbetsytan laddar; när den gamla laddningen sedan släpps
   konstateras att den avbröts (`firstLiveCancelled`) och att den nya datan står kvar.
3. `unchanged connection details do not build a second workspace` — bara namnet ändras: inga nya
   anrop, ingen ny arbetsyta.
4. `editing one profile leaves the other profile alone` — profil A redigeras, profil B öppnas med
   sina egna uppgifter och sina egna favoriter; A:s favoriter är orörda.
5. `favourites and watch history survive the edit` — favorit och fortsätt-titta finns kvar efter
   redigeringen.
6. `the phone workspace also reopens with the new connection` — samma beteende via
   `MobileLibraryScreen`.
7. `the workspace identity follows the connection and never carries the password` — stödjande:
   namnbyte ger samma identitet, url/användare/lösenord ger ny, och lösenordet finns inte i strängen.

**Två befintliga sviter uppdaterade** (endast uppslag/förväntan på den interna identiteten, inga
försvagade assertioner):

- `LibraryFlowLifecycleTest` slog upp `"library_${profile.id}"` i store:n → nu
  `"library_${profile.workspaceKey()}"`.
- `AppProfileRecreationTest` jämförde `openId()` med `profile.id` → nu med `profile.workspaceKey()`
  (tre ställen). Samma påståenden som förut: rätt profil är aktiv, store:n överlever återskapandet
  och släpps när profillistan visas.

**Motprov (att testerna inte är tomma):** med `workspaceKey()` tillfälligt ändrad att returnera bara
`id` föll **6 av 7** tester i den nya sviten (endast "unchanged connection details" passerade, vilket
är korrekt). Ändringen återställdes omedelbart.

## 3. Verifiering

| Steg | Kommando | Resultat |
| --- | --- | --- |
| Kompilering | `gradle-lowmem.sh compileDebugKotlin` | BUILD SUCCESSFUL |
| Riktad svit | `testDebugUnitTest --tests …ProfileEditWorkspaceTest` | 7/7 gröna |
| Hela sviten | resultat raderade + `--no-build-cache` | **621 tester, 86 klasser, 0 fel** (2m45s), `BUILD SUCCESSFUL` |
| APK | `assembleDebug` | BUILD SUCCESSFUL |

**APK** (`app/build/outputs/apk/debug/app-debug.apk`):

| Egenskap | Värde |
| --- | --- |
| SHA-256 | `40c4643ce9f0f0c628d35ad80ae662e43b924831f7d97c974469165cc5e4dbd1` |
| Storlek | 18 145 303 B (oförändrad) |
| versionCode / versionName | 5 / `2.0.0` (oförändrade) |
| Signeringscertifikat SHA-256 | `457ea253ee80f3c843ccc18814a858482ba28b4e3c5d2372257c75fd9e03d944` (oförändrat) |
| Installerad | `emulator-5554` och `emulator-5558` |

Hash ändras förstås av kodändringen; certifikat, versionCode, versionName och storlek är identiska
med den godkända 9.9-APK:n.

## 4. Emulatorbevis (telefonskalet, `emulator-5554`)

Kontrollerat Xtream-testharness: mocken på `http://10.0.2.2:8089` (konto `qa`), profil skapad via
dialog: server `http://10.0.2.2:8089`, användare `qa`, lösenord `qa`.

1. **Före redigering:** arbetsytan visar `14 kanaler · 12 filmer · 6 serier`; inställningarna visar
   Server `http://10.0.2.2:8089`, Användare `qa`, Konto `Aktivt konto · anslutningar 1/2 · giltigt
   till 2030-01-01`, Status `Active`, Format `m3u8, ts, mp4`.
2. **Redigering:** Inställningar → Redigera profil → server ändrad till `http://10.0.2.2:8081` (död
   port) → Spara.
3. **Efter sparning:** panelen visar den nya adressen `http://10.0.2.2:8081` och Konto-blocket visar
   **`Kunde inte hämta kontoinformation: nätverksfel`** med `Försök igen` — det gamla kontot är
   borta. Hem visar `Inget att visa ännu` / `Katalogen laddas när profilen är ansluten…`, dvs. de 14
   gamla kanalerna är borta. Det är exakt det beteende som saknades före fasen.
4. **Redigering tillbaka** till `http://10.0.2.2:8089` → Spara → Hem visar åter
   `14 kanaler · 12 filmer · 6 serier` och Live-TV `14 av 14 kanaler`.

Detta är emulatorbevis för den faktiska buggfixen (telefonskalet). TV-skalet är verifierat av
enhetstesterna (`LibraryScreen`-vägen i den nya sviten), inte på emulator — se begränsningar.

## 5. Begränsningar

- **TV-skalet på emulator:** flödet på `emulator-5558` (landskap, TV-skalet) kunde inte slutföras.
  Xtream-dialogens lösenordsfält tog inte fokus från uiautomator-tryck på den enheten (texten hamnade
  i användarnamnsfältet, `qaqa`, och valideringen krävde lösenord). Ingen profil skapades där, inget
  sparades. TV-vägen vilar därför på enhetstesterna.
- **Före/efter-jämförelse med gammal APK:** ingen kopia av 9.9-APK:n finns kvar i arbetsträdet, så
  det gamla beteendet fångades inte på enhet. Det fastställdes i fas 10.0 genom kodanalys
  (ViewModel-nyckeln och den fångade `source`).
- **Instabil test:** `MobileFocusRestoreTest > search hit takes focus back when the movie detail
  closes` föll en gång i fas 10.0 under last men passerade i denna faskörning (621/621 grönt). Kvar
  som känd testhygienfråga (R9 i 10.0), inte åtgärdad här.

## 6. Ändrade filer

Ny kod: `ui/library/ProfileIdentity.kt`.
Ändrad kod: `ui/library/LibraryScreen.kt`, `ui/mobile/MobileLibraryScreen.kt`, `ui/NorthStreamApp.kt`,
`ui/mobile/NorthStreamMobileApp.kt`.
Ny test: `ui/ProfileEditWorkspaceTest.kt`.
Uppdaterade tester: `ui/LibraryFlowLifecycleTest.kt`, `ui/AppProfileRecreationTest.kt`.
Verktyg/bevis: `artifacts/qa/fas101/uf.py` (uiautomator-hjälp), loggar i `artifacts/qa/fas101/`.

Ingen commit, ingen push, inga ändringar i tidigare godkänd funktionalitet utanför ovanstående.
