#!/usr/bin/env python3
"""Minimal Xtream Codes panel for the login check: /player_api.php returns an active account."""
import http.server
import json
import socketserver
import urllib.parse

PORT = 8089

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
        "allowed_output_formats": ["m3u8", "ts"],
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


class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        print("%s %s" % (self.address_string(), fmt % args), flush=True)

    def do_GET(self):
        path = urllib.parse.urlparse(self.path).path
        if path.endswith("/player_api.php") or path == "/" or path.endswith("/get.php"):
            body = json.dumps(ACCOUNT).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        else:
            self.send_error(404)


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


if __name__ == "__main__":
    with Server(("0.0.0.0", PORT), Handler) as httpd:
        print("mock xtream on %d" % PORT, flush=True)
        httpd.serve_forever()
