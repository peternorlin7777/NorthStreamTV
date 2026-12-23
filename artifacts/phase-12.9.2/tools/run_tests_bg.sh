#!/bin/bash
# Runs the full debug unit test suite detached, so a synchronous command can poll the log.
HOME=/workspace/homes/4a15090805ccd3ef8c08d65d
export HOME
export JAVA_HOME=$HOME/jdk17
export ANDROID_HOME=$HOME/android-sdk
cd /workspace/chats/4a15090805ccd3ef8c08d65d || exit 1
nohup setsid env JAVA_HOME="$JAVA_HOME" ANDROID_HOME="$ANDROID_HOME" \
  PATH="$JAVA_HOME/bin:$PATH" ./gradlew :app:testDebugUnitTest \
  > "$HOME/full-tests-12.9.2d.log" 2>&1 < /dev/null &
echo "gradle pid $!"
