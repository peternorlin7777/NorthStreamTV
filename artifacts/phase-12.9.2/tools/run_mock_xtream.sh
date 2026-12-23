#!/bin/bash
# Starts the mock Xtream panel detached on port 8089.
HOME=/workspace/homes/4a15090805ccd3ef8c08d65d
nohup setsid python3 /workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools/mock_xtream_server.py \
  > "$HOME/mock-xtream.log" 2>&1 < /dev/null &
echo "server pid $!"
sleep 1
curl -s -m 3 "http://127.0.0.1:8089/player_api.php?username=tvtest&password=tvtest" | head -c 200
echo
