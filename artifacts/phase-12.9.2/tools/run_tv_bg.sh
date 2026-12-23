#!/bin/bash
# Starts the TV AVD detached and returns at once, so a synchronous command can launch it.
HOME=/workspace/homes/4a15090805ccd3ef8c08d65d
LOG=$HOME/tv-12.9.2e.log
nohup setsid bash /workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools/start_tv.sh \
  > "$LOG" 2>&1 < /dev/null &
echo "tv emulator pid $!"
sleep 3
pgrep -af "avd tv" | head -3
