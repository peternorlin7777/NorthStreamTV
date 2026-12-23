#!/usr/bin/env python3
"""Xtream panel that publishes a very large movie catalog, for the emulator check.

Serves `get_vod_streams` with 217 000 records (the size the real panel has), streamed in
chunks so the server never holds the document in memory. Live-TV and Series are tiny, so the
start-up path stays fast and the movie list is what the check measures.

Run: python3 big_mock.py [count] [port]
"""
import http.server
import json
import socketserver
import sys
import urllib.parse

COUNT = int(sys.argv[1]) if len(sys.argv) > 1 else 217_000
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 8091

ACCOUNT = {
    "user_info": {
        "username": "tvtest",
        "password": "tvtest",
        "message": "",
        "auth": 1,
        "status": "Active",
        "exp_date": "1893456000",
        "is_trial": "0",
        "active_cons": "0",
        "created_at": "1700000000",
        "max_connections": "1",
        "allowed_output_formats": ["m3u8", "ts", "mp4"],
    },
    "server_info": {
        "url": "10.0.2.2",
        "port": str(PORT),
        "https_port": "",
        "server_protocol": "http",
        "rtmp_port": "",
        "timezone": "Europe/Stockholm",
        "timestamp_now": 1700000000,
        "time_now": "2023-11-14 00:00:00",
    },
}

VOD_CATEGORIES = [
    {"category_id": "17", "category_name": "Action", "parent_id": 0},
    {"category_id": "4", "category_name": "Komedi", "parent_id": 0},
]
LIVE_CATEGORIES = [{"category_id": "1", "category_name": "Sport", "parent_id": 0}]
SERIES_CATEGORIES = [{"category_id": "9", "category_name": "Drama", "parent_id": 0}]


def movie(index):
    category = "4" if index % 4 == 0 else "17"
    extension = "mkv" if index % 7 == 0 else "mp4"
    return {
        "num": index,
        "name": "Testfilm %d" % index,
        "stream_type": "movie",
        "stream_id": str(index) if index % 2 == 0 else index,
        "stream_icon": "http://10.0.2.2:%d/images/%d.jpg" % (PORT, index),
        "rating": str(7 + index % 3),
        "rating_5based": 3 + index % 2,
        "added": "17000000%02d" % (index % 100),
        "category_id": category,
        "container_extension": extension,
        "custom_sid": "",
        "direct_source": "",
        "is_adult": "0",
        "tmdb_id": str(index),
        "year": str(2000 + index % 20),
    }


def movie_row(index):
    return json.dumps(movie(index), separators=(",", ":"))


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        print("%s %s" % (self.address_string(), fmt % args), flush=True)

    def send_json(self, payload):
        body = json.dumps(payload).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def send_movies(self):
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Transfer-Encoding", "chunked")
        self.end_headers()

        def chunk(text):
            data = text.encode()
            self.wfile.write(b"%x\r\n" % len(data) + data + b"\r\n")
            self.wfile.flush()

        chunk("[")
        batch = []
        for index in range(1, COUNT + 1):
            batch.append(("," if index > 1 else "") + movie_row(index))
            if len(batch) >= 2000:
                chunk("".join(batch))
                batch.clear()
        if batch:
            chunk("".join(batch))
        chunk("]")
        self.wfile.write(b"0\r\n\r\n")
        self.wfile.flush()

    def do_GET(self):
        query = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
        action = (query.get("action") or [None])[0]
        if action is None:
            self.send_json(ACCOUNT)
        elif action == "get_vod_categories":
            self.send_json(VOD_CATEGORIES)
        elif action == "get_vod_streams":
            self.send_movies()
        elif action == "get_vod_info":
            vod_id = (query.get("vod_id") or ["1"])[0]
            self.send_json({
                "info": {"plot": "Handling för film %s, hämtad från get_vod_info." % vod_id},
                "movie_data": movie(int(vod_id) if vod_id.isdigit() else 1),
            })
        elif action == "get_live_categories":
            self.send_json(LIVE_CATEGORIES)
        elif action == "get_live_streams":
            self.send_json([{
                "num": 1,
                "name": "Testkanal",
                "stream_type": "live",
                "stream_id": 101,
                "stream_icon": "",
                "category_id": "1",
                "epg_channel_id": "test.se",
            }])
        elif action == "get_series_categories":
            self.send_json(SERIES_CATEGORIES)
        elif action == "get_series":
            self.send_json([{
                "num": 1,
                "name": "Testserie",
                "series_id": 900,
                "cover": "",
                "plot": "",
                "category_id": "9",
            }])
        else:
            self.send_json([])


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


if __name__ == "__main__":
    print("big mock on port %d with %d movies" % (PORT, COUNT), flush=True)
    with Server(("0.0.0.0", PORT), Handler) as httpd:
        httpd.serve_forever()
