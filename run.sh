#!/bin/sh
# Starts Heavy MACH: Defense on macOS or Linux.
# Needs Java 11 or newer: https://adoptium.net
#
# Usage: sh run.sh

cd "$(dirname "$0")" || exit 1

if ! command -v java >/dev/null 2>&1; then
    echo "Java was not found. Install Java 11 or newer from https://adoptium.net and try again."
    exit 1
fi

# Use the JAR next to this script (downloaded build) or the one built locally.
JAR=""
if [ -f "hm-defense.jar" ]; then
    JAR="hm-defense.jar"
else
    for candidate in desktop/build/libs/desktop-*.jar; do
        if [ -f "$candidate" ]; then
            JAR="$candidate"
        fi
    done
fi

if [ -z "$JAR" ]; then
    echo "Could not find the game. Put hm-defense.jar next to this script,"
    echo "or build it first with: ./gradlew :desktop:dist"
    exit 1
fi

# On macOS the game window has to run on the first thread.
JAVA_OPTS=""
if [ "$(uname)" = "Darwin" ]; then
    JAVA_OPTS="-XstartOnFirstThread"
fi

exec java $JAVA_OPTS -jar "$JAR"
