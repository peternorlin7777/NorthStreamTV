#!/usr/bin/env python3
"""Small local Xtream-shaped mock used only to render the MYTVOnline+ screens on the emulator.

No real provider is contacted and no real credentials exist. Artwork is generated on the fly.
"""
import json
import struct
import sys
import time
import zlib
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

HOST = "10.0.2.2"
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8099
BASE = f"http://{HOST}:{PORT}"

# --------------------------------------------------------------------------- artwork (PNG)

def make_png(width, height, top, bottom, stripe=None):
    rows = []
    for y in range(height):
        t = y / max(1, height - 1)
        r = int(top[0] + (bottom[0] - top[0]) * t)
        g = int(top[1] + (bottom[1] - top[1]) * t)
        b = int(top[2] + (bottom[2] - top[2]) * t)
        row = bytearray([0])
        for x in range(width):
            rr, gg, bb = r, g, b
            if stripe and (x + y) % 46 < 4:
                rr, gg, bb = stripe
            row += bytes((rr, gg, bb))
        rows.append(bytes(row))
    raw = b"".join(rows)

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(raw, 6))
        + chunk(b"IEND", b"")
    )

PALETTE = [
    ((14, 26, 48), (8, 12, 22), (0, 224, 255)),
    ((48, 18, 30), (18, 8, 14), (255, 59, 48)),
    ((16, 42, 32), (8, 16, 14), (29, 185, 84)),
    ((36, 26, 54), (14, 10, 22), (150, 110, 255)),
    ((48, 38, 14), (20, 16, 8), (255, 190, 60)),
    ((14, 40, 48), (6, 16, 20), (70, 200, 255)),
]

def art(kind, ident):
    n = int("".join(c for c in str(ident) if c.isdigit()) or "1")
    top, bottom, stripe = PALETTE[n % len(PALETTE)]
    if kind == "poster":
        return make_png(300, 450, top, bottom, stripe)
    if kind == "logo":
        return make_png(160, 100, (20, 20, 24), (10, 10, 12), stripe)
    return make_png(640, 360, top, bottom, stripe)

# --------------------------------------------------------------------------- catalog data

LIVE_CATEGORIES = [
    {"category_id": "1", "category_name": "Sport", "parent_id": 0},
    {"category_id": "2", "category_name": "Nyheter", "parent_id": 0},
    {"category_id": "3", "category_name": "Underhållning", "parent_id": 0},
    {"category_id": "4", "category_name": "Film & Serier", "parent_id": 0},
]

CHANNELS = [
    (101, "Sportkanalen HD", "1"), (102, "Fotboll Live 1", "1"),
    (103, "Ishockey Plus", "1"), (104, "Motor TV", "1"),
    (105, "Nyhetskanalen 24", "2"), (106, "Världen Nu", "2"),
    (107, "Ekonomi Live", "2"), (108, "Väderkanalen", "2"),
    (109, "Nöjeskanalen", "3"), (110, "Komedi TV", "3"),
    (111, "Musik Live", "3"), (112, "Livsstil HD", "3"),
    (113, "Filmklubben", "4"), (114, "Seriekanalen", "4"),
    (115, "Klassiker TV", "4"), (116, "Dokumentär HD", "4"),
]

VOD_CATEGORIES = [
    (10, "Action"), (11, "Komedi"), (12, "Drama"),
    (13, "Skräck"), (14, "Äventyr"), (15, "Barn & Familj"),
]

MOVIES = [
    (501, "Norrskenets hämnare", 10, 8.2, "2024", "Action / Thriller", "1h 52m"),
    (502, "Stålstormen", 10, 7.4, "2023", "Action", "1h 41m"),
    (503, "Kustens väktare", 10, 7.9, "2025", "Action / Äventyr", "2h 04m"),
    (504, "Sista kuriren", 10, 6.8, "2022", "Action / Thriller", "1h 36m"),
    (505, "Grannfejden på Söder", 11, 7.1, "2024", "Komedi", "1h 34m"),
    (506, "Semesterkaos", 11, 6.5, "2023", "Komedi", "1h 39m"),
    (507, "Pappaledig", 11, 7.7, "2025", "Komedi / Familj", "1h 43m"),
    (508, "Kaffe & kaos", 11, 6.9, "2022", "Komedi", "1h 28m"),
    (509, "Tystnaden i skärgården", 12, 8.0, "2024", "Drama / Mysterium", "2h 01m"),
    (510, "Arvet efter mormor", 12, 7.6, "2023", "Drama", "1h 48m"),
    (511, "Vinterhamn", 12, 8.3, "2025", "Drama", "1h 57m"),
    (512, "Det andra livet", 12, 7.3, "2022", "Drama", "1h 51m"),
    (513, "Dimman över sjön", 13, 6.4, "2024", "Skräck / Mysterium", "1h 37m"),
    (514, "Vinden i källaren", 13, 5.9, "2023", "Skräck", "1h 29m"),
    (515, "Nattvakten", 13, 7.0, "2025", "Skräck / Thriller", "1h 44m"),
    (516, "Det gamla huset", 13, 6.1, "2022", "Skräck", "1h 33m"),
    (517, "Expedition Ishavet", 14, 7.8, "2024", "Äventyr / Dokumentär", "1h 59m"),
    (518, "Djungelns hjärta", 14, 7.2, "2023", "Äventyr", "2h 06m"),
    (519, "Bergens hemlighet", 14, 7.5, "2025", "Äventyr / Familj", "1h 49m"),
    (520, "Resan till ingenstans", 14, 6.7, "2022", "Äventyr / Komedi", "1h 42m"),
    (521, "Lilla draken", 15, 7.4, "2024", "Barn / Familj", "1h 22m"),
    (522, "Mormors magiska skrin", 15, 7.9, "2023", "Barn / Äventyr", "1h 27m"),
    (523, "Rymdvalpen", 15, 7.0, "2025", "Barn / Familj", "1h 18m"),
    (524, "Skogens vänner", 15, 7.1, "2022", "Barn / Familj", "1h 24m"),
]

SERIES_CATEGORIES = [
    {"category_id": "20", "category_name": "Kriminal"},
    {"category_id": "21", "category_name": "Drama"},
    {"category_id": "22", "category_name": "Komedi"},
]

SERIES = [
    (701, "Brottsplats Göteborg", "20", "8.6", "2023", "Kriminal / Drama", "45 min"),
    (702, "Spanarna", "20", "8.1", "2024", "Kriminal / Thriller", "42 min"),
    (703, "Kalla spår", "20", "7.9", "2022", "Kriminal", "48 min"),
    (704, "Älvdalen", "21", "8.2", "2023", "Drama", "44 min"),
    (705, "Huset vid bron", "21", "7.8", "2024", "Drama / Romantik", "50 min"),
    (706, "Sommarkärlek", "21", "7.4", "2025", "Drama", "41 min"),
    (707, "Kontoret i Kista", "22", "8.0", "2022", "Komedi", "28 min"),
    (708, "Tant Agda", "22", "7.3", "2024", "Komedi / Familj", "32 min"),
    (709, "Kebab & kärlek", "22", "7.6", "2025", "Komedi / Romantik", "35 min"),
]

PLOT_MOVIE = (
    "När ett oväntat fynd dyker upp i den lilla kuststaden vänds vardagen upp och ner för "
    "invånarna. Gamla hemligheter kommer fram i ljuset och vänskaper sätts på prov. Det blir "
    "en resa där mod, humor och gemenskap avgör hur allt till slut ska sluta."
)
PLOT_SERIES = (
    "En gripande berättelse om människorna i en stad där inget är riktigt som det verkar. "
    "Varje avsnitt följer nya ledtrådar och nya konflikter, samtidigt som de personliga "
    "relationerna växer sig starkare."
)

def epoch(dt):
    return int(dt.timestamp())

ADDED_BASE = epoch(datetime(2026, 11, 1, 12, 0, tzinfo=timezone.utc))

# --------------------------------------------------------------------------- API answers

def api(action, query):
    if action is None:
        return {
            "user_info": {
                "username": "demo", "password": "demo", "message": "", "auth": 1,
                "status": "Active", "exp_date": "1893456000", "is_trial": "0",
                "active_cons": "0", "created_at": "1700000000", "max_connections": "2",
                "allowed_output_formats": ["m3u8", "ts"],
            },
            "server_info": {
                "url": HOST, "port": str(PORT), "https_port": str(PORT),
                "server_protocol": "http", "rtmp_port": str(PORT),
                "timezone": "Europe/Stockholm", "timestamp_now": int(time.time()),
                "time_now": "2026-12-22 22:00:00", "process": "1",
            },
        }
    if action == "get_live_categories":
        return LIVE_CATEGORIES
    if action == "get_live_streams":
        return [
            {
                "num": i + 1, "name": name, "stream_type": "live", "stream_id": cid,
                "stream_icon": f"{BASE}/logo/{cid}.png", "epg_channel_id": f"ch{cid}",
                "added": str(ADDED_BASE), "category_id": cat, "custom_sid": "",
                "tv_archive": 0, "direct_source": "", "tv_archive_duration": 0,
            }
            for i, (cid, name, cat) in enumerate(CHANNELS)
        ]
    if action == "get_vod_categories":
        return [{"category_id": str(cid), "category_name": name, "parent_id": 0}
                for cid, name in VOD_CATEGORIES]
    if action == "get_vod_streams":
        return [
            {
                "num": i + 1, "name": name, "stream_type": "movie", "stream_id": mid,
                "stream_icon": f"{BASE}/poster/{mid}.png", "rating": str(rating),
                "rating_5based": 0, "added": str(ADDED_BASE + i * 86400),
                "category_id": str(cat), "container_extension": "mp4",
                "custom_sid": "", "direct_source": "", "year": year,
                "genre": genre, "duration": dur,
            }
            for i, (mid, name, cat, rating, year, genre, dur) in enumerate(MOVIES)
        ]
    if action == "get_vod_info":
        sid = query.get("vod_id", [""])[0]
        row = next((m for m in MOVIES if str(m[0]) == sid), MOVIES[0])
        mid, name, cat, rating, year, genre, dur = row
        return {
            "info": {
                "plot": f"{name}. {PLOT_MOVIE}",
                "duration": dur, "genre": genre, "releasedate": f"{year}-05-12",
                "rating": str(rating), "year": year,
            },
            "movie_data": {"stream_id": mid, "name": name, "added": str(ADDED_BASE)},
        }
    if action == "get_series_categories":
        return SERIES_CATEGORIES
    if action == "get_series":
        return [
            {
                "num": i + 1, "name": name, "series_id": sid,
                "cover": f"{BASE}/poster/{sid}.png", "plot": PLOT_SERIES,
                "cast": "", "director": "", "genre": genre,
                "releaseDate": f"{year}-09-01", "rating": rating, "rating_5based": 0,
                "backdrop_path": [f"{BASE}/backdrop/{sid}.png"], "youtube_trailer": "",
                "episode_run_time": dur, "category_id": cat, "last_modified": str(ADDED_BASE + i * 86400),
            }
            for i, (sid, name, cat, rating, year, genre, dur) in enumerate(SERIES)
        ]
    if action == "get_series_info":
        sid = query.get("series_id", [""])[0]
        row = next((s for s in SERIES if str(s[0]) == sid), SERIES[0])
        _, name, cat, rating, year, genre, dur = row
        episodes = {}
        for season in (1, 2):
            eps = []
            for ep in range(1, 5):
                eps.append({
                    "id": f"{sid}{season}{ep}", "episode_num": ep,
                    "title": f"Avsnitt {ep}",
                    "container_extension": "mp4",
                    "info": {
                        "plot": f"Säsong {season}, avsnitt {ep}. {PLOT_SERIES}",
                        "duration": dur, "rating": 7.5,
                    },
                })
            episodes[str(season)] = eps
        return {
            "seasons": [
                {"season": 1, "name": "Säsong 1", "cover": f"{BASE}/backdrop/{sid}.png"},
                {"season": 2, "name": "Säsong 2", "cover": f"{BASE}/backdrop/{sid}.png"},
            ],
            "info": {
                "name": name, "cover": f"{BASE}/backdrop/{sid}.png", "plot": PLOT_SERIES,
                "rating": rating, "releaseDate": f"{year}-09-01", "genre": genre,
            },
            "episodes": episodes,
        }
    if action in ("get_short_epg", "get_simple_data_table"):
        sid = query.get("stream_id", ["101"])[0]
        return {"epg_listings": epg_listings(int(sid) if sid.isdigit() else 101)}
    return {}


def epg_listings(channel_id):
    now = datetime.now(timezone.utc)
    start = now.replace(minute=0, second=0, microsecond=0)
    titles = [
        "Morgonnyheter", "Sporten direkt", "Debatt", "Filmklubben: Klassiker",
        "Kvällens match", "Dokumentär", "Nöjesmagasin", "Nyhetssändning",
    ]
    out = []
    for i in range(6):
        s = start + timedelta(hours=i)
        e = s + timedelta(hours=1)
        out.append({
            "id": f"{channel_id}_{i}", "epg_id": str(channel_id),
            "title": titles[(channel_id + i) % len(titles)],
            "description": "Program från leverantörens tablå.",
            "channel_id": f"ch{channel_id}",
            "start": s.strftime("%Y-%m-%d %H:%M:%S"),
            "end": e.strftime("%Y-%m-%d %H:%M:%S"),
            "start_timestamp": str(int(s.timestamp())),
            "stop_timestamp": str(int(e.timestamp())),
            "now_playing": 1 if i == 1 else 0,
            "has_archive": 0,
        })
    return out


def xmltv():
    now = datetime.now(timezone.utc)
    start = now.replace(minute=0, second=0, microsecond=0)
    titles = [
        "Morgonnyheter", "Sporten direkt", "Debatt", "Filmklubben: Klassiker",
        "Kvällens match", "Dokumentär", "Nöjesmagasin", "Nyhetssändning",
    ]
    lines = ['<?xml version="1.0" encoding="UTF-8"?><tv>']
    for cid, name, _ in CHANNELS:
        lines.append(f'<channel id="ch{cid}"><display-name>{name}</display-name></channel>')
    for cid, name, _ in CHANNELS:
        for i in range(24):
            s = start + timedelta(minutes=30 * i)
            e = s + timedelta(minutes=30)
            t = titles[(cid + i) % len(titles)]
            lines.append(
                f'<programme start="{s.strftime("%Y%m%d%H%M%S")} +0000" '
                f'stop="{e.strftime("%Y%m%d%H%M%S")} +0000" channel="ch{cid}">'
                f'<title>{t}</title><desc>Program från leverantörens tablå.</desc></programme>'
            )
    lines.append("</tv>")
    return "\n".join(lines)


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass

    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path.endswith("/player_api.php"):
            query = parse_qs(parsed.query)
            action = query.get("action", [None])[0]
            body = json.dumps(api(action, query)).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        if parsed.path.endswith("/xmltv.php"):
            body = xmltv().encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/xml; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        if parsed.path.startswith("/poster/") or parsed.path.startswith("/backdrop/") or parsed.path.startswith("/logo/"):
            kind = parsed.path.split("/")[1]
            body = art(kind, parsed.path.rsplit("/", 1)[-1].split(".")[0])
            self.send_response(200)
            self.send_header("Content-Type", "image/png")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        self.send_response(404)
        self.end_headers()


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
