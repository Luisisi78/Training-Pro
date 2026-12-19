#!/usr/bin/env sh
# Lightweight Gradle bootstrapper for environments where the wrapper JAR is not bundled.
set -eu
GRADLE_VERSION="8.11.1"
GRADLE_USER_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"
DIST_DIR="$GRADLE_USER_HOME/athletelab-gradle/gradle-$GRADLE_VERSION"
GRADLE_BIN="$DIST_DIR/bin/gradle"
if [ ! -x "$GRADLE_BIN" ]; then
  mkdir -p "$GRADLE_USER_HOME/athletelab-gradle"
  ZIP="$GRADLE_USER_HOME/athletelab-gradle/gradle-$GRADLE_VERSION-bin.zip"
  if [ ! -f "$ZIP" ]; then
    if command -v curl >/dev/null 2>&1; then curl -fL "https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip" -o "$ZIP"
    elif command -v wget >/dev/null 2>&1; then wget "https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip" -O "$ZIP"
    else echo "Se necesita curl o wget para descargar Gradle." >&2; exit 1; fi
  fi
  unzip -q -o "$ZIP" -d "$GRADLE_USER_HOME/athletelab-gradle"
fi
exec "$GRADLE_BIN" "$@"
