#!/usr/bin/env python3
"""Audit mock for phase 12.9.3C: 14 live groups, so the group rail has to scroll.

Serves on 0.0.0.0:8090, which the emulator reaches as http://10.0.2.2:8090.
Any username and password are accepted. Nothing here is product code.
"""

import json
import os
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, HTTPServer

PORT = 8090
# Del C: a slow catalogue answer makes the "Updating…" window long enough to read the focus
# while a download runs. MOCK_DELAY=3 slows every player_api.php answer by three seconds.
DELAY = float(os.environ.get("MOCK_DELAY", "0"))

GROUPS = ["Kategori {:02d}".format(i) for i in range(1, 15)]

LIVE_CATEGORIES = [
    {"category_id": str(index), "category_name": name, "parent_id": 0}
    for index, name in enumerate(GROUPS, start=1)
]

LIVE = [
    {
        "num": number,
        "name": "Kanal {} {}".format(group.split()[-1], suffix),
        "stream_id": 1000 + number,
        "category_id": str(index),
        "epg_channel_id": "k{}.se".format(number),
        "stream_icon": "",
        "tv_archive": 0,
    }
    for index, group in enumerate(GROUPS, start=1)
    for suffix, number in (("A", index * 2 - 1), ("B", index * 2))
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

VOD = [
    {
        "num": index,
        "name": title,
        "stream_id": 500 + index,
        "stream_type": "movie",
        "stream_icon": "",
        "rating": "{:.1f}".format(6.0 + index % 4),
        "added": str(1700000000 + index * 3600),
        "category_id": category,
        "container_extension": "mp4",
        "year": str(1990 + index),
        "plot": "Audit movie.",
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
        "cover": "",
        "plot": "Audit series.",
        "cast": "",
        "director": "",
        "genre": "Drama",
        "releaseDate": "{}-01-01".format(2000 + index),
        "last_modified": str(1700000000 + index * 7200),
        "rating": "7.{}".format(index),
        "backdrop_path": [],
        "youtube_trailer": "",
        "episode_run_time": "45",
        "category_id": category,
    }
    for index, (title, category) in enumerate(SERIES_TITLES, start=1)
]

ACCOUNT = {
    "user_info": {
        "username": "qa", "password": "qa", "message": "", "auth": 1,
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

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        query = urllib.parse.parse_qs(parsed.query)

        if path == "/player_api.php":
            if DELAY:
                time.sleep(DELAY)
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
                return self._json(VOD)
            if action == "get_series_categories":
                return self._json(SERIES_CATEGORIES)
            if action == "get_series":
                return self._json(SERIES)
            if action == "get_short_epg":
                return self._json({"epg_listings": []})
            return self._json({})

        if path == "/xmltv.php":
            body = '<?xml version="1.0" encoding="UTF-8"?>\n<tv generator-info-name="audit"></tv>'
            self.send_response(200)
            self.send_header("Content-Type", "application/xml")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body.encode())
            return

        self.send_response(404)
        self.send_header("Content-Length", "0")
        self.end_headers()


if __name__ == "__main__":
    HTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
