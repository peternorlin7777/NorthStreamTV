#!/usr/bin/env python3
"""Build the static phase 12.9 review gallery from the original screenshots.

Corrected 2026-12-08: 29 screenshots (verified against the ZIP), correct dp
values, no physical device, and a separate section with the new X-button
verification images.
"""
import html
import os
import shutil
import struct

ROOT = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.abspath(os.path.join(ROOT, "..", "phase-12.9"))
DELIVERY = os.path.abspath(os.path.join(ROOT, "..", "phase-12.9-delivery"))
CORRECTIONS = os.path.abspath(os.path.join(ROOT, "..", "phase-12.9-corrections"))
PUB = os.path.join(ROOT, "public")
IMGS = os.path.join(PUB, "images")
THUMBS = os.path.join(PUB, "thumbs")

try:
    from PIL import Image  # type: ignore
    HAVE_PIL = True
except Exception:
    HAVE_PIL = False


def png_size(path):
    with open(path, "rb") as fh:
        head = fh.read(33)
    if head[:8] != b"\x89PNG\r\n\x1a\n":
        return None
    w, h = struct.unpack(">II", head[16:24])
    return w, h


SECTIONS = [
    ("tv-1080-", "Android TV · 1920×1080",
     "TV-emulatorn i standardläge: 1920×1080 px vid densitet 320 = 960×540 dp, textskala 1,0."),
    ("tv-720-", "Android TV · 1280×720",
     "Simulerad 720p-panel med densitet 213 (961×541 dp)."),
    ("tv-640dp-", "Android TV · 1280×720 @ 320 dpi (stress)",
     "Samma panel med densitet 320 – 640×360 dp, extremt litet utrymme."),
    ("phone-", "Mobil och surfplatta",
     "Telefon 1080×2340 px @440 dpi (393×851 dp, porträtt/landskap) och simulerad surfplatta 1600×2560 px @240 dpi (1067×1707 dp)."),
]

COMPLEMENTARY = [
    ("x-01-landscape-1x-player-error.png",
     "Spelaröverlägget i landskap, 1× text – X syns helt, 18 dp till skärmkanten"),
    ("x-02-landscape-1x-settled.png",
     "Fel-dialogen öppen, 1× text – X ligger kvar på samma plats bakom dimningen"),
    ("x-2x-player-overlay.png",
     "Spelaröverlägget vid 2× text – exakt samma position som vid 1×"),
    ("x-12-2x-player-error-settled.png",
     "Fel-dialogen vid 2× text"),
    ("zoom-phone05-corner.png",
     "2× förstoring av originalets hörn: ringen är sluten och glyfen komplett"),
]


def human(name):
    base = name[:-4]
    label = base
    for prefix, _, _ in SECTIONS:
        if base.startswith(prefix):
            label = base[len(prefix):]
            break
    return label.replace("-", " ")


def kb(n):
    return f"{n/1000:.1f} kB" if n < 1_000_000 else f"{n/1_048_576:.2f} MiB"


def copy_image(src, name):
    shutil.copy2(src, os.path.join(IMGS, name))
    if HAVE_PIL:
        im = Image.open(src)
        im.thumbnail((640, 640))
        im.save(os.path.join(THUMBS, name), optimize=True)
    else:
        shutil.copy2(src, os.path.join(THUMBS, name))


def card(name, label, dims, size, extra=""):
    return (
        '<figure class="card">'
        f'<a href="images/{name}" target="_blank" rel="noopener">'
        f'<img src="thumbs/{name}" alt="{html.escape(label)}" loading="lazy"></a>'
        f'<figcaption><b>{html.escape(label)}</b>'
        f'<span class="meta">{html.escape(name)}</span>'
        f'<span class="meta">{dims} · {kb(size)}</span>'
        + (f'<span class="meta">{html.escape(extra)}</span>' if extra else "")
        + f'<a class="full" href="images/{name}" target="_blank" rel="noopener">Full upplösning</a>'
        "</figcaption></figure>"
    )


def main():
    for d in (PUB, IMGS, THUMBS):
        os.makedirs(d, exist_ok=True)

    files = sorted(f for f in os.listdir(SRC) if f.endswith(".png"))
    cards = {key: [] for key, _, _ in SECTIONS}

    for name in files:
        src = os.path.join(SRC, name)
        copy_image(src, name)
        w, h = png_size(src)
        key = SECTIONS[-1][0]
        for prefix, _, _ in SECTIONS:
            if name.startswith(prefix):
                key = prefix
                break
        cards[key].append((name, w, h, os.path.getsize(src)))

    body = []
    for key, title, blurb in SECTIONS:
        items = cards[key]
        if not items:
            continue
        body.append(
            f'<section><h2>{html.escape(title)} <span class="count">{len(items)} bilder</span></h2>'
            f'<p class="blurb">{html.escape(blurb)}</p><div class="grid">'
        )
        for name, w, h, size in items:
            dims = f"{w}×{h}" if w else "okänd storlek"
            body.append(card(name, human(name), dims, size))
        body.append("</div></section>")

    comp_items = []
    for name, caption in COMPLEMENTARY:
        src = os.path.join(CORRECTIONS, name)
        if not os.path.exists(src):
            continue
        copy_image(src, name)
        w, h = png_size(src)
        comp_items.append(card(name, caption, f"{w}×{h}", os.path.getsize(src),
                               "kompletterande verifiering 2026-12-08"))
    body.append(
        '<section id="kompletterande"><h2>Kompletterande verifiering: spelarens X-knapp '
        '<span class="count">5 bilder</span></h2>'
        '<p class="blurb">Nya, skrivskyddade mätningar 2026-12-08 på samma emulator och konfiguration '
        '(emulator-5554, 2.2.3, 1080×2340 @440 dpi, liggande). Den tidigare slutsatsen att X skulle vara '
        'avklippt vid högerkanten stämde inte: knappen syns i sin helhet och tar emot pektryck, men '
        'noden rapporterar 0×0 bounds i semantikträdet, vilket är en potentiell allvarlig '
        'tillgänglighetsbrist; faktisk TalkBack-navigering har inte testats (TalkBack är inte '
        'installerad i emulatorn). De 29 ursprungliga bilderna är orörda; dessa fem '
        'ligger separat i <code>artifacts/phase-12.9-corrections/</code>. Fullständig mätning: '
        'rapportens avsnitt 15.</p><div class="grid">'
        + "".join(comp_items)
        + "</div></section>"
    )

    # Den korrigerade rapporten publiceras direkt från docs/ (leveranskopian i
    # artifacts/phase-12.9-delivery/ är ögonblicksbilden av den tidigare leveransen).
    shutil.copy2(os.path.abspath(os.path.join(ROOT, "..", "..", "docs", "phase-12.9-inventory.md")),
                 os.path.join(PUB, "phase-12.9-inventory.md"))
    shutil.copy2(os.path.join(CORRECTIONS, "README.md"),
                 os.path.join(PUB, "phase-12.9-corrections.md"))

    page = f"""<!doctype html>
<html lang="sv">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>NorthStream TV – Fas 12.9 granskningsmaterial</title>
<meta name="description" content="Granskningsmaterial för NorthStream TV fas 12.9: 29 skärmbilder, inventeringsrapport och kompletterande verifiering.">
<style>
  :root {{ color-scheme: dark; }}
  * {{ box-sizing: border-box; }}
  body {{ margin: 0; background: #101317; color: #e7ecf3;
         font: 16px/1.55 -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif; }}
  header {{ padding: 40px 24px 24px; max-width: 1200px; margin: 0 auto; }}
  h1 {{ font-size: 28px; margin: 0 0 8px; letter-spacing: -.02em; }}
  .tag {{ display: inline-block; font-size: 12px; letter-spacing: .08em; text-transform: uppercase;
          color: #8fb4ff; border: 1px solid #2b3b55; border-radius: 999px; padding: 3px 10px; margin-bottom: 14px; }}
  p.lead {{ color: #a9b6c7; margin: 0 0 10px; max-width: 78ch; }}
  header a, main a {{ color: #8fb4ff; }}
  .facts {{ display: flex; flex-wrap: wrap; gap: 10px; margin: 18px 0 0; padding: 0; list-style: none; }}
  .facts li {{ background: #171c23; border: 1px solid #232c38; border-radius: 8px; padding: 8px 12px; font-size: 14px; color: #c3cfdd; }}
  main {{ max-width: 1200px; margin: 0 auto; padding: 0 24px 64px; }}
  section {{ margin-top: 40px; }}
  h2 {{ font-size: 19px; margin: 0 0 4px; padding-bottom: 8px; border-bottom: 1px solid #232c38; }}
  h2 .count {{ font-size: 13px; font-weight: 400; color: #7e8da1; margin-left: 8px; }}
  p.blurb {{ color: #93a1b3; font-size: 14px; margin: 8px 0 18px; }}
  .grid {{ display: grid; gap: 16px; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); }}
  .card {{ margin: 0; background: #171c23; border: 1px solid #232c38; border-radius: 10px; overflow: hidden;
           display: flex; flex-direction: column; }}
  .card img {{ display: block; width: 100%; height: auto; background: #000; }}
  figcaption {{ padding: 10px 12px 12px; display: flex; flex-direction: column; gap: 2px; font-size: 14px; }}
  figcaption b {{ font-size: 14px; }}
  .meta {{ color: #7e8da1; font-size: 12px; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }}
  a.full {{ margin-top: 6px; font-size: 13px; color: #8fb4ff; text-decoration: none; }}
  a.full:hover, header a:hover, main a:hover {{ text-decoration: underline; }}
  footer {{ max-width: 1200px; margin: 0 auto; padding: 0 24px 48px; color: #6f7d8f; font-size: 13px; }}
</style>
</head>
<body>
<header>
  <span class="tag">Fas 12.9 · granskning</span>
  <h1>NorthStream TV – kompatibilitet och tillgänglighet</h1>
  <p class="lead">Alla skärmbilder från fas 12.9 i full upplösning, tillsammans med inventeringsrapporten.
     Materialet är oförändrat: filnamnen är originalens och ingen bild är beskuren eller komprimerad om.</p>
  <p class="lead">Rapporten finns som ren text på <a href="phase-12.9-inventory.md">phase-12.9-inventory.md</a>
     och den kompletterande mätningen på <a href="phase-12.9-corrections.md">phase-12.9-corrections.md</a>.
     Samma två filer ligger även i Git-branchen <code>review/phase-12.9</code> i repot.</p>
  <p class="lead"><b>Korrigerat 2026-12-08:</b> bildantalet är verifierat till <b>29</b> (tidigare angavs
     felaktigt 30), standard-TV:n är 1920×1080 px @320 dpi = <b>960×540 dp</b>, och spelarens X-knapp är
     omätt – den är inte avklippt utan rapporterar 0×0 bounds i semantikträdet (se
     <a href="#kompletterande">kompletterande verifiering</a>).</p>
  <ul class="facts">
    <li>{len(files)} skärmbilder (original)</li>
    <li>5 kompletterande verifieringsbilder</li>
    <li>TV 1920×1080 @320 · 1280×720 @213 och @320</li>
    <li>Mobil 1080×2340 @440 · liggande · surfplatta 1600×2560 @240</li>
    <li>Ingen fysisk enhet användes</li>
    <li>Ingen appkod, version eller release ändrad</li>
  </ul>
</header>
<main>
{os.linesep.join(body)}
</main>
<footer>NorthStream TV · fas 12.9 granskningsmaterial · samtliga bilder (29 original och 5
kompletterande) är fullskärmsdumpar från emulatorn; 720p, 640 dp, surfplatta och textskalor är simulerade konfigurationer
(<code>wm size</code>, <code>wm density</code>, <code>font_scale</code>). Ingen fysisk TV, mobil eller
surfplatta användes. Den kompletterande X-verifieringen gjordes 2026-12-08 på samma emulator.</footer>
</body>
</html>
"""
    with open(os.path.join(PUB, "index.html"), "w", encoding="utf-8") as fh:
        fh.write(page)

    with open(os.path.join(ROOT, "worker.js"), "w", encoding="utf-8") as fh:
        fh.write(
            "export default {\n"
            "  async fetch(request, env) {\n"
            "    return env.ASSETS.fetch(request);\n"
            "  },\n"
            "};\n"
        )

    print("PIL:", HAVE_PIL, "| original:", len(files), "| kompletterande:", len(comp_items))
    print("public/index.html:", os.path.getsize(os.path.join(PUB, "index.html")), "byte")
    print("public totalt:", sum(
        os.path.getsize(os.path.join(dp, f))
        for dp, _, fs in os.walk(PUB) for f in fs
    ), "byte")


if __name__ == "__main__":
    main()
