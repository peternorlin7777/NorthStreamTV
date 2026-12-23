#!/bin/bash
# Serves the phase 12.9.3 group playlist on port 8090 as fail.m3u, the path the saved TV
# profile already points at.
HOME=/workspace/homes/4a15090805ccd3ef8c08d65d
SRC=/workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.3/fixtures
OUT=$HOME/groups-www
mkdir -p "$OUT"
cp "$SRC/groups.m3u" "$OUT/fail.m3u"
nohup setsid python3 -m http.server 8090 --bind 0.0.0.0 --directory "$OUT" \
  > "$HOME/groups-server.log" 2>&1 < /dev/null &
echo "server pid $!"
sleep 1
curl -s -m 3 http://127.0.0.1:8090/fail.m3u | head -3
