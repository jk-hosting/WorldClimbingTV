#!/bin/bash
# One-time local toolchain (same versions as Beam and the GitHub Actions build):
# JDK 17, Android SDK 34, Gradle 8.2.1, all under /tmp. Also fetches the SmartTube engine.
set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"

echo "Fetching SmartTube engine submodules..."
git -C "$ROOT" submodule update --init --depth 1 SmartTube
git -C "$ROOT/SmartTube" submodule update --init --depth 1 MediaServiceCore SharedModules

cd /tmp

echo "Downloading JDK 17..."
wget -qO jdk.tar.gz https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.10%2B7/OpenJDK17U-jdk_x64_linux_hotspot_17.0.10_7.tar.gz
tar -xzf jdk.tar.gz
rm jdk.tar.gz

echo "Downloading Android SDK..."
mkdir -p android-sdk/cmdline-tools
wget -qO cmdline-tools.zip https://dl.google.com/android/repository/commandlinetools-linux-10406996_latest.zip
unzip -q cmdline-tools.zip -d android-sdk/cmdline-tools
mv android-sdk/cmdline-tools/cmdline-tools android-sdk/cmdline-tools/latest
rm cmdline-tools.zip

export JAVA_HOME=/tmp/jdk-17.0.10+7
export PATH=$JAVA_HOME/bin:$PATH
export ANDROID_HOME=/tmp/android-sdk
export PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin

echo "Accepting Android SDK licenses..."
yes | sdkmanager --licenses > /dev/null
sdkmanager "platform-tools" "platforms;android-34" "build-tools;34.0.0"

echo "Downloading Gradle 8.2.1..."
wget -qO gradle.zip https://services.gradle.org/distributions/gradle-8.2.1-bin.zip
unzip -q gradle.zip
rm gradle.zip

echo "Environment successfully restored!"
