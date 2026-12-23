#!/bin/bash
# Starts the Android TV API 31 AVD headless for the phase 12.9.2 device check.
export HOME=/workspace/homes/4a15090805ccd3ef8c08d65d
export ANDROID_HOME=$HOME/android-sdk
export LD_LIBRARY_PATH=$HOME/emu-libs/usr/lib/x86_64-linux-gnu
exec $ANDROID_HOME/emulator/emulator -avd tv -port 5556 -no-window -no-audio \
  -no-snapshot -no-boot-anim -gpu swiftshader_indirect
