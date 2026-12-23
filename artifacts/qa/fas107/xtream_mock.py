#!/usr/bin/env python3
"""Tiny Xtream + M3U mock for the phase 10.7 emulator checks.

Serves on 0.0.0.0:8089, which the emulators reach as http://10.0.2.2:8089.

  /qa.m3u                     three channels, each pointing at a stream that never ends
  /player_api.php?action=…    account info, live categories and live streams
  /xmltv.php                  an (almost) empty XMLTV document
  /live/<user>/<pass>/<id>.ts an endless run of MPEG-TS null packets, so the player keeps
                              buffering (status LOADING, no failure) instead of erroring out

Endless buffering is what the track-panel check needs: the audio/subtitle panel only exists while
the player has no failure.
"""

import json
import socketserver
import threading
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, HTTPServer

PORT = 8089
USER = "qa"
PASSWORD = "qa"

LIVE = [
    {"num": 1, "name": "Kanal Ett", "stream_id": 101, "category_id": "1",
     "epg_channel_id": "k1.se", "stream_icon": "", "tv_archive": 0},
    {"num": 2, "name": "Kanal Två", "stream_id": 102, "category_id": "1",
     "epg_channel_id": "k2.se", "stream_icon": "", "tv_archive": 0},
    {"num": 3, "name": "Kanal Tre", "stream_id": 103, "category_id": "2",
     "epg_channel_id": "k3.se", "stream_icon": "", "tv_archive": 0},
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

CATEGORIES = [
    {"category_id": "1", "category_name": "Live", "parent_id": 0},
    {"category_id": "2", "category_name": "Sport", "parent_id": 0},
]

M3U = """#EXTM3U
#EXTINF:-1 tvg-id="k1.se" tvg-name="Kanal Ett" tvg-logo="" group-title="Live",Kanal Ett
http://10.0.2.2:{port}/live/qa/qa/101.ts
#EXTINF:-1 tvg-id="k2.se" tvg-name="Kanal Två" tvg-logo="" group-title="Live",Kanal Två
http://10.0.2.2:{port}/live/qa/qa/102.ts
#EXTINF:-1 tvg-id="k3.se" tvg-name="Kanal Tre" tvg-logo="" group-title="Sport",Kanal Tre
http://10.0.2.2:{port}/live/qa/qa/103.ts
""".format(port=PORT)

XMLTV = """<?xml version="1.0" encoding="UTF-8"?>
<tv generator-info-name="qa-mock"></tv>
"""

NULL_PACKET = b"\x47" + b"\xff" * 187


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):  # keep the log quiet
        pass

    def _json(self, payload):
        body = json.dumps(payload).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _text(self, body, content_type="text/plain; charset=utf-8"):
        data = body.encode()
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        query = urllib.parse.parse_qs(parsed.query)

        if path == "/qa.m3u":
            return self._text(M3U, "audio/x-mpegurl")
        if path == "/xmltv.php":
            return self._text(XMLTV, "application/xml")
        if path == "/player_api.php":
            action = (query.get("action") or [""])[0]
            if action == "":
                return self._json(ACCOUNT)
            if action == "get_live_categories":
                return self._json(CATEGORIES)
            if action == "get_live_streams":
                return self._json(LIVE)
            if action in ("get_vod_categories", "get_series_categories",
                          "get_vod_streams", "get_series"):
                return self._json([])
            if action == "get_short_epg":
                return self._json({"epg_listings": []})
            return self._json({})
        if path.endswith(".m3u8"):
            # A one-entry live playlist; the segment itself is the endless null-packet stream.
            seg = path.rsplit("/", 1)[0] + "/seg1.ts"
            manifest = ("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:10\n"
                        "#EXT-X-MEDIA-SEQUENCE:1\n#EXTINF:10,\n"
                        "#EXT-X-STREAM-INF:PROGRAM-ID=1\n" + seg + "\n")
            return self._text(manifest, "application/vnd.apple.mpegurl")
        if path.endswith(".ts"):
            return self._stream_forever()
        self.send_response(404)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def _stream_forever(self):
        """Null TS packets, slowly, chunked and never finished: the player stays buffering."""
        self.send_response(200)
        self.send_header("Content-Type", "video/mp2t")
        self.send_header("Transfer-Encoding", "chunked")
        self.end_headers()
        try:
            while True:
                chunk = NULL_PACKET * 5
                self.wfile.write(b"%x\r\n" % len(chunk) + chunk + b"\r\n")
                self.wfile.flush()
                time.sleep(0.2)
        except (BrokenPipeError, ConnectionResetError):
            pass


class Server(socketserver.ThreadingMixIn, HTTPServer):
    daemon_threads = True
    allow_reuse_address = True


if __name__ == "__main__":
    with Server(("0.0.0.0", PORT), Handler) as httpd:
        print(f"qa mock listening on {PORT}", flush=True)
        httpd.serve_forever()
