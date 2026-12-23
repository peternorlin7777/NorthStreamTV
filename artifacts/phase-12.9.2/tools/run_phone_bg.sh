#!/bin/bash
# Starts the API 34 phone AVD detached and returns at once.
HOME=/workspace/homes/4a15090805ccd3ef8c08d65d
LOG=$HOME/api34-12.9.2f.log
nohup setsid bash /workspace/chats/4a15090805ccd3ef8c08d65d/artifacts/phase-12.9.2/tools/start_phone.sh \
  > "$LOG" 2>&1 < /dev/null &
echo "phone emulator pid $!"
