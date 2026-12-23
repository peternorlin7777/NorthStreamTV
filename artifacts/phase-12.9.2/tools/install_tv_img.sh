#!/bin/bash
# Reinstalls the Android TV API 31 x86 image, detached, logging to $HOME/sdk-tv2.log.
HOME=/workspace/homes/4a15090805ccd3ef8c08d65d
export HOME
export ANDROID_HOME=$HOME/android-sdk
LOG=$HOME/sdk-tv2.log
nohup setsid env JAVA_HOME=$HOME/jdk17 $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager \
  --sdk_root=$ANDROID_HOME "system-images;android-31;android-tv;x86" \
  > "$LOG" 2>&1 < /dev/null &
echo "sdkmanager pid $!"
