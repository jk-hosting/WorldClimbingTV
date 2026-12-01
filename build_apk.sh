#!/bin/bash
# Local release build (run setup_build_env.sh once first). Same as the GitHub Actions build.
set -e
export JAVA_HOME=/tmp/jdk-17.0.10+7
export PATH=$JAVA_HOME/bin:$PATH
export ANDROID_HOME=/tmp/android-sdk
export PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT/WorldClimbingTV"
export GRADLE_USER_HOME=/tmp/.gradle
/tmp/gradle-8.2.1/bin/gradle clean assembleRelease -Dorg.gradle.daemon=false
# Signed when signing/keystore.properties (or the SIGNING_* variables) point at a key; otherwise
# Gradle names the outputs *-unsigned.apk.
OUT=/tmp/WorldClimbingTVBuild/app/outputs/apk/release
pick() { if [ -f "$OUT/$1.apk" ]; then echo "$OUT/$1.apk"; else echo "$OUT/$1-unsigned.apk"; fi; }
cp "$(pick app-arm64-v8a-release)" "$ROOT/WorldClimbingTV-Shield-arm64.apk"
cp "$(pick app-armeabi-v7a-release)" "$ROOT/WorldClimbingTV-arm32.apk"
echo "APKs copied successfully!"
