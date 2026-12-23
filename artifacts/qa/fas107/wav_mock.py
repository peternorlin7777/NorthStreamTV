#!/usr/bin/env python3
"""Playable local M3U for the phase 10.7 track-panel check.

The Xtream mock on 8089 proxies real HLS from the internet, which this VM cannot reach, so its
streams fail before the audio/subtitle panel can be opened. This server needs no network at all:
it generates a silent WAV on the fly, which ExoPlayer plays, so the player stays in a normal state
and the panel can be opened on both emulators.

  /qa-wav.m3u        three channels, each a 60 s silent WAV
  /stream/<id>.wav   8 kHz, 16 bit mono silence
  /qa-logos.m3u      four channels for the phase 10.9 logo check: a served PNG, a 404, a bad
                     image body and a channel with no tvg-logo at all
  /media/ok.png      a real 1x1 PNG
  /media/broken.png  200 with bytes that are not an image
"""

import base64
import struct
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = 8091
SECONDS = 600
RATE = 8000


def wav_bytes() -> bytes:
    frames = b"\x00\x00" * (RATE * SECONDS)
    header = b"RIFF" + struct.pack("<I", 36 + len(frames)) + b"WAVEfmt "
    header += struct.pack("<IHHIIHH", 16, 1, 1, RATE, RATE * 2, 2, 16)
    return header + b"data" + struct.pack("<I", len(frames)) + frames


WAV = wav_bytes()
PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
)

M3U = """#EXTM3U
#EXTINF:-1 tvg-id="w1.se" group-title="Lokalt",Lokal Ett
http://10.0.2.2:{port}/stream/1.wav
#EXTINF:-1 tvg-id="w2.se" group-title="Lokalt",Lokal Två
http://10.0.2.2:{port}/stream/2.wav
#EXTINF:-1 tvg-id="w3.se" group-title="Lokalt",Lokal Tre
http://10.0.2.2:{port}/stream/3.wav
""".format(port=PORT)


LOGOS = """#EXTM3U
#EXTINF:-1 tvg-id="logo1.se" tvg-logo="http://10.0.2.2:{port}/media/ok.png" group-title="Loggor",Logga Fungerar
http://10.0.2.2:{port}/stream/1.wav
#EXTINF:-1 tvg-id="logo2.se" tvg-logo="http://10.0.2.2:{port}/media/missing.png" group-title="Loggor",Logga Saknas
http://10.0.2.2:{port}/stream/2.wav
#EXTINF:-1 tvg-id="logo3.se" tvg-logo="http://10.0.2.2:{port}/media/broken.png" group-title="Loggor",Logga Trasig
http://10.0.2.2:{port}/stream/3.wav
#EXTINF:-1 tvg-id="logo4.se" group-title="Loggor",Logga Utan
http://10.0.2.2:{port}/stream/1.wav
""".format(port=PORT)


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

    def do_GET(self):
        path = urllib.parse.urlparse(self.path).path
        if path == "/qa-wav.m3u":
            return self._send(M3U.encode(), "audio/x-mpegurl")
        if path.endswith(".wav"):
            return self._send(WAV, "audio/wav")
        if path == "/qa-logos.m3u":
            return self._send(LOGOS.encode(), "audio/x-mpegurl")
        if path == "/media/ok.png":
            return self._send(PNG, "image/png")
        if path == "/media/broken.png":
            return self._send(b"not an image at all", "image/png")
        self.send_response(404)
        self.send_header("Content-Length", "0")
        self.end_headers()


if __name__ == "__main__":
    with ThreadingHTTPServer(("0.0.0.0", PORT), Handler) as httpd:
        print(f"wav mock listening on {PORT}", flush=True)
        httpd.serve_forever()
