#!/usr/bin/env python3
"""Xtream QA mock for the phase 12.2 emulator check.

Serves on 0.0.0.0:8089, which the emulators reach as http://10.0.2.2:8089.
Account: qa / qa.

Unlike the 10.7 mock this one has the full catalog: 14 channels, 12 movies and 6 series with
synthetic artwork, so Hem, Favoriter, Filmer and Serier all have something to draw. Artwork is a
flat colour PNG at a realistic size (posters 300x450, channel logos 320x180), which is enough to
see the crop and the card geometry.

Nothing here is product code: it lives in artifacts/qa and is only used by the emulator check.
"""

import json
import struct
import urllib.parse
import zlib
from http.server import BaseHTTPRequestHandler, HTTPServer

PORT = 8089
USER = "qa"
PASSWORD = "qa"

LEANBACK = "http://10.0.2.2:{port}/player_api.php".format(port=PORT)

LIVE_CATEGORIES = [
    {"category_id": "1", "category_name": "Nyheter", "parent_id": 0},
    {"category_id": "2", "category_name": "Sport", "parent_id": 0},
    {"category_id": "3", "category_name": "Film", "parent_id": 0},
]

LIVE = [
    {"num": i, "name": name, "stream_id": 100 + i, "category_id": category,
     "epg_channel_id": "k{}.se".format(i), "stream_icon": "/img/live{}.png".format(i), "tv_archive": 0}
    for i, (name, category) in enumerate([
        ("Nyhetskanalen", "1"), ("Världen Direkt", "1"), ("Lokalnytt", "1"),
        ("Sportkanalen", "2"), ("Sport Extra", "2"), ("Fotboll 24", "2"),
        ("Hockey Live", "2"), ("Motorsport", "2"),
        ("Filmklassiker", "3"), ("Action Nu", "3"), ("Dramakanalen", "3"),
        ("Komedi Plus", "3"), ("Nordic Noir", "3"), ("Sci-Fi TV", "3"),
    ], start=1)
]

VOD_CATEGORIES = [
    {"category_id": "10", "category_name": "Action", "parent_id": 0},
    {"category_id": "11", "category_name": "Drama", "parent_id": 0},
    {"category_id": "12", "category_name": "Dokumentär", "parent_id": 0},
]

MOVIE_TITLES = [
    ("Norrsken över fjällen", "10"), ("Hamnstad", "10"), ("Sista tåget", "11"),
    ("Vinterljus", "11"), ("Den långa vägen hem", "11"), ("Kallfront", "10"),
    ("Tystnad i skogen", "11"), ("Räls och rök", "12"), ("Östersjön", "12"),
    ("Stadens hjärta", "11"), ("Skärgårdsnätter", "11"), ("Det sista fyret", "10"),
]

MOVIES = [
    {
        "num": index,
        "name": title,
        "stream_id": 500 + index,
        "stream_type": "movie",
        "stream_icon": "/img/vod{}.png".format(index),
        "rating": "{:.1f}".format(6.0 + index % 4),
        "rating_5based": 3.0,
        "added": str(1700000000 + index * 3600),
        "category_id": category,
        "container_extension": "mp4",
        "custom_sid": "",
        "direct_source": "",
        "year": str(1990 + index),
        "plot": "En film för kortkontrollen: handlingen är avsiktligt två meningar lång så att "
                "herotexten har något att klippa.",
        "genre": "Drama",
        "duration": "1h 52min",
    }
    for index, (title, category) in enumerate(MOVIE_TITLES, start=1)
]

SERIES_CATEGORIES = [
    {"category_id": "20", "category_name": "Drama", "parent_id": 0},
    {"category_id": "21", "category_name": "Komedi", "parent_id": 0},
]

SERIES_TITLES = [
    ("Vita vidder", "20"), ("Kustvakt", "20"), ("Stadsliv", "21"),
    ("Grannsämja", "21"), ("Norrut", "20"), ("Hamnkontoret", "21"),
]

SERIES = [
    {
        "num": index,
        "name": title,
        "series_id": 900 + index,
        "cover": "/img/series{}.png".format(index),
        "plot": "En serie för kortkontrollen.",
        "cast": "",
        "director": "",
        "genre": "Drama",
        "releaseDate": "{}-01-01".format(2000 + index),
        "last_modified": str(1700000000 + index * 7200),
        "rating": "7.{}".format(index),
        "rating_5based": 3.5,
        "backdrop_path": [],
        "youtube_trailer": "",
        "episode_run_time": "45",
        "category_id": category,
    }
    for index, (title, category) in enumerate(SERIES_TITLES, start=1)
]

ACCOUNT = {
    "user_info": {
        "username": USER, "password": PASSWORD, "message": "", "auth": 1,
        "status": "Active", "exp_date": "1999999999", "is_trial": "0",
        "active_cons": "0", "created_at": "1700000000", "max_connections": "1",
        "allowed_output_formats": ["m3u8", "ts"],
    },
    "server_info": {
        "url": "10.0.2.2", "port": str(PORT), "https_port": "",
        "server_protocol": "http", "rtmp_port": "", "timezone": "Europe/Stockholm",
        "timestamp_now": 1700000000, "time_now": "2023-11-14 22:13:20",
    },
}


def _png(width, height, colour):
    """A solid RGB PNG, small enough to generate per request."""
    raw = b"".join(b"\x00" + bytes(colour) * width for _ in range(height))

    def chunk(kind, payload):
        body = kind + payload
        return struct.pack(">I", len(payload)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", header)
            + chunk(b"IDAT", zlib.compress(raw, 6))
            + chunk(b"IEND", b""))


def _artwork(name):
    seed = sum(ord(c) for c in name)
    colour = (40 + seed % 120, 60 + (seed * 7) % 110, 90 + (seed * 13) % 120)
    if name.startswith("live"):
        return _png(320, 180, colour)
    return _png(300, 450, colour)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        pass

    def _json(self, payload):
        body = json.dumps(payload).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _bytes(self, body, content_type):
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        query = urllib.parse.parse_qs(parsed.query)

        if path.startswith("/img/"):
            name = path.rsplit("/", 1)[-1].removesuffix(".png")
            return self._bytes(_artwork(name), "image/png")

        if path == "/player_api.php":
            action = (query.get("action") or [""])[0]
            if action == "":
                return self._json(ACCOUNT)
            if action == "get_live_categories":
                return self._json(LIVE_CATEGORIES)
            if action == "get_live_streams":
                return self._json(LIVE)
            if action == "get_vod_categories":
                return self._json(VOD_CATEGORIES)
            if action == "get_vod_streams":
                return self._json(MOVIES)
            if action == "get_series_categories":
                return self._json(SERIES_CATEGORIES)
            if action == "get_series":
                return self._json(SERIES)
            if action == "get_short_epg":
                return self._json({"epg_listings": []})
            return self._json({})

        if path == "/xmltv.php":
            body = '<?xml version="1.0" encoding="UTF-8"?>\n<tv generator-info-name="qa-mock"></tv>'
            return self._bytes(body.encode(), "application/xml")

        self.send_response(404)
        self.send_header("Content-Length", "0")
        self.end_headers()


if __name__ == "__main__":
    HTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
