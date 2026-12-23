#!/usr/bin/env python3
"""Fixture server for the delayed-failure check.

/fail.m3u  -> one channel whose stream URL is /slow.ts
/slow.ts   -> accepts the connection, sends nothing for STALL_SECONDS, then closes it

The player therefore spends the whole auto-hide window trying to open the stream, and
the failure arrives only after the overlay has already hidden itself.
"""
import http.server
import socketserver
import time

PORT = 8090
STALL_SECONDS = 14

PLAYLIST = (
    "#EXTM3U\n"
    '#EXTINF:-1 tvg-id="check.slow" tvg-name="Slow Stream" group-title="Check",Slow Stream\n'
    "http://10.0.2.2:%d/slow.ts\n" % PORT
)


class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        print("%s %s" % (self.address_string(), fmt % args), flush=True)

    def do_GET(self):
        if self.path.startswith("/fail.m3u"):
            body = PLAYLIST.encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/vnd.apple.mpegurl")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        elif self.path.startswith("/slow.ts"):
            # Hold the connection open, then drop it without a byte of media.
            time.sleep(STALL_SECONDS)
            self.close_connection = True
        else:
            self.send_error(404)


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


if __name__ == "__main__":
    with Server(("0.0.0.0", PORT), Handler) as httpd:
        print("serving on %d" % PORT, flush=True)
        httpd.serve_forever()
