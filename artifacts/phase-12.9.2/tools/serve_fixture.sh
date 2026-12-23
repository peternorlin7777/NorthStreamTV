#!/bin/bash
# Serves artifacts/phase-12.9.2/fixtures on port 8090 for the emulator (10.0.2.2).
HOME=/workspace/homes/4a15090805ccd3ef8c08d65d
nohup setsid python3 -m http.server 8090 --bind 0.0.0.0 \
  --directory /workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/fixtures \
  > "$HOME/fixture-server.log" 2>&1 < /dev/null &
echo "server pid $!"
sleep 1
curl -s -o /dev/null -w "HTTP %{http_code}\n" http://127.0.0.1:8090/fail.m3u
