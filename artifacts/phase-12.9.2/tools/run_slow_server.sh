#!/bin/bash
# Starts the delayed-failure fixture server detached on port 8090.
HOME=/workspace/homes/4a15090805ccd3ef8c08d65d
nohup setsid python3 /workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools/slow_failure_server.py \
  > "$HOME/slow-server.log" 2>&1 < /dev/null &
echo "server pid $!"
sleep 1
curl -s -m 3 http://127.0.0.1:8090/fail.m3u
