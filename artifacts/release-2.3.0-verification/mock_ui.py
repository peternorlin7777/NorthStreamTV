#!/usr/bin/env python3
"""Local Xtream panel for the 2.3.0 emulator check (port 8091).

Account: any username/password (the existing "BigPanel" profile uses tvtest).
14 channels in 3 groups, 12 movies, 6 series, a 24-hour XMLTV guide and silent WAV streams,
so playback works without internet (the VM has no route to public HLS).

Nothing here is product code.
"""

import datetime
import json
import os
import struct
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(os.environ.get("PORT", "8091"))
SECONDS = 400
RATE = 8000

GROUPS = [
    ("1", "Nyheter"), ("2", "Sport"), ("3", "Film"),
]
CHANNELS = [
    ("Nyhetskanalen", "1"), ("Världen Direkt", "1"), ("Lokalnytt", "1"),
    ("Sportkanalen", "2"), ("Sport Extra", "2"), ("Fotboll 24", "2"),
    ("Hockey Live", "2"), ("Motorsport", "2"),
    ("Filmklassiker", "3"), ("Action Nu", "3"), ("Dramakanalen", "3"),
    ("Komedi Plus", "3"), ("Nordic Noir", "3"), ("Sci-Fi TV", "3"),
]
LIVE_CATEGORIES = [
    {"category_id": cid, "category_name": name, "parent_id": 0} for cid, name in GROUPS
]
LIVE = [
    {
        "num": i, "name": name, "stream_id": 100 + i, "category_id": category,
        "epg_channel_id": "k%d.se" % i, "stream_icon": "/img/live%d.png" % i,
        "tv_archive": 0,
    }
    for i, (name, category) in enumerate(CHANNELS, start=1)
]

MOVIE_TITLES = [
    ("Norrsken över fjällen", "10"), ("Hamnstad", "10"), ("Sista tåget", "11"),
    ("Vinterljus", "11"), ("Den långa vägen hem", "11"), ("Kallfront", "10"),
    ("Tystnad i skogen", "11"), ("Räls och rök", "12"), ("Östersjön", "12"),
    ("Stadens hjärta", "11"), ("Skärgårdsnätter", "11"), ("Det sista fyret", "10"),
]
MOVIE_CATEGORIES = [
    {"category_id": cid, "category_name": name, "parent_id": 0}
    for cid, name in (("10", "Action"), ("11", "Drama"), ("12", "Dokumentär"))
]
MOVIES = [
    {
        "num": i, "name": title, "stream_id": 500 + i, "stream_type": "movie",
        "stream_icon": "/img/vod%d.png" % i, "rating": "%.1f" % (6.0 + i % 4),
        "added": str(1700000000 + i * 3600), "category_id": category,
        "container_extension": "wav", "year": str(1990 + i),
        "plot": "En film för emulatorkontrollen. Handlingen är två meningar så att "
                "beskrivningsrutan har något att visa.",
        "genre": "Drama", "duration": "1h 52min",
    }
    for i, (title, category) in enumerate(MOVIE_TITLES, start=1)
]

SERIES_CATEGORIES = [
    {"category_id": "20", "category_name": "Drama", "parent_id": 0},
    {"category_id": "21", "category_name": "Komedi", "parent_id": 0},
]
SERIES = [
    {
        "num": i, "name": name, "series_id": 900 + i, "cover": "/img/series%d.png" % i,
        "plot": "En serie för emulatorkontrollen.", "cast": "", "director": "",
        "genre": "Drama", "releaseDate": "200%d-01-01" % i,
        "last_modified": str(1700000000 + i * 7200), "rating": "7.%d" % i,
        "backdrop_path": [], "youtube_trailer": "", "episode_run_time": "45",
        "category_id": category,
    }
    for i, (name, category) in enumerate(
        (("Vita vidder", "20"), ("Kustvakt", "20"), ("Stadsliv", "21"),
         ("Grannsämja", "21"), ("Norrut", "20"), ("Hamnkontoret", "21")), start=1)
]
SERIES_INFO = {
    "seasons": [{"season": 1, "name": "Säsong 1"}],
    "info": {"name": "Serien", "plot": "En serie för emulatorkontrollen."},
    "episodes": {
        "1": [
            {
                "id": "9001", "episode_num": 1, "title": "Första avsnittet",
                "container_extension": "wav",
                "info": {"plot": "Ett avsnitt för emulatorkontrollen.", "duration": "45 min"},
            }
        ]
    },
}


def xmltv() -> str:
    now = datetime.datetime.now().astimezone().replace(minute=0, second=0, microsecond=0)
    parts = ['<?xml version="1.0" encoding="UTF-8"?>', '<tv generator-info-name="qa-mock">']
    for i, _ in enumerate(CHANNELS, start=1):
        parts.append('<channel id="k%d.se"><display-name>Kanal %d</display-name></channel>' % (i, i))
    for i, (name, _) in enumerate(CHANNELS, start=1):
        for hour in range(-6, 18):
            start = now + datetime.timedelta(hours=hour)
            stop = start + datetime.timedelta(hours=1)
            parts.append(
                '<programme start="%s +0100" stop="%s +0100" channel="k%d.se">'
                '<title lang="sv">%s %02d</title>'
                '<desc lang="sv">Program för emulatorkontrollen.</desc></programme>'
                % (start.strftime("%Y%m%d%H%M%S"), stop.strftime("%Y%m%d%H%M%S"),
                   i, name, (hour + 6) % 24)
            )
    parts.append("</tv>")
    return "\n".join(parts)


def wav_bytes() -> bytes:
    frames = b"\x00\x00" * (RATE * SECONDS)
    header = b"RIFF" + struct.pack("<I", 36 + len(frames)) + b"WAVEfmt "
    header += struct.pack("<IHHIIHH", 16, 1, 1, RATE, RATE * 2, 2, 16)
    return header + b"data" + struct.pack("<I", len(frames)) + frames


WAV = wav_bytes()
MP4_PATH = os.environ.get("MP4", "/tmp/player-test.mp4")
try:
    MP4 = open(MP4_PATH, "rb").read()
except OSError:
    MP4 = b""


def png(width, height, colour):
    import zlib
    raw = b"".join(b"\x00" + bytes(colour) * width for _ in range(height))

    def chunk(kind, payload):
        body = kind + payload
        return struct.pack(">I", len(payload)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
            + chunk(b"IDAT", zlib.compress(raw, 6)) + chunk(b"IEND", b""))


ACCOUNT = {
    "user_info": {
        "username": "tvtest", "password": "tvtest", "message": "", "auth": 1,
        "status": "Active", "exp_date": "1999999999", "is_trial": "0",
        "active_cons": "0", "created_at": "1700000000", "max_connections": "1",
        "allowed_output_formats": ["wav"],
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

    def _send(self, body: bytes, content_type: str):
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _send_media(self, body: bytes):
        """A real MP4 with a video and an audio track, with byte ranges for ExoPlayer."""
        header = self.headers.get("Range") or ""
        if header.startswith("bytes=") and body:
            first, _, last = header[6:].partition("-")
            start = int(first) if first else 0
            end = int(last) if last else len(body) - 1
            end = min(end, len(body) - 1)
            if start > end:
                self.send_response(416)
                self.send_header("Content-Range", "bytes */%d" % len(body))
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            self.send_response(206)
            self.send_header("Content-Type", "video/mp4")
            self.send_header("Accept-Ranges", "bytes")
            self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, len(body)))
            self.send_header("Content-Length", str(end - start + 1))
            self.end_headers()
            self.wfile.write(body[start:end + 1])
            return
        self.send_response(200)
        self.send_header("Content-Type", "video/mp4")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        query = urllib.parse.parse_qs(parsed.query)

        if path.startswith("/img/"):
            seed = sum(ord(c) for c in path)
            return self._send(png(300, 450, (40 + seed % 120, 60 + seed % 110, 90 + seed % 120)), "image/png")

        if ".wav" in path or "/stream/" in path:
            return self._send(WAV, "audio/wav")
        if (path.startswith("/live/") or path.startswith("/movie/")
                or path.startswith("/series/")):
            return self._send_media(MP4)

        if path == "/player_api.php":
            action = (query.get("action") or [""])[0]
            answers = {
                "": ACCOUNT,
                "get_live_categories": LIVE_CATEGORIES,
                "get_live_streams": LIVE,
                "get_vod_categories": MOVIE_CATEGORIES,
                "get_vod_streams": MOVIES,
                "get_series_categories": SERIES_CATEGORIES,
                "get_series": SERIES,
                "get_series_info": SERIES_INFO,
                "get_vod_info": {"info": {"plot": "Handling från get_vod_info."}, "movie_data": {}},
            }
            return self._send(json.dumps(answers.get(action, {})).encode(),
                              "application/json; charset=utf-8")

        if path == "/xmltv.php":
            return self._send(xmltv().encode(), "application/xml")

        self.send_response(404)
        self.send_header("Content-Length", "0")
        self.end_headers()


if __name__ == "__main__":
    with ThreadingHTTPServer(("0.0.0.0", PORT), Handler) as httpd:
        print("verify mock on %d" % PORT, flush=True)
        httpd.serve_forever()
