#!/usr/bin/env bash
# Baut den Familyplaner-Server aus dem Quellcode und installiert ihn nach /opt/familyplaner/server.
# Wird von install.sh und update.sh aufgerufen. Braucht Java 17 (JDK).
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
SRC="$(cd "$HERE/../.." && pwd)"
APP_DIR=/opt/familyplaner
[ "$(id -u)" -eq 0 ] || { echo "Bitte mit sudo starten." >&2; exit 1; }
case "$SRC" in /opt/familyplaner|/opt/familyplaner/*)
  echo "Fehler: Der Projektordner darf nicht unter /opt/familyplaner liegen (dort wird der Server installiert)." >&2
  echo "Bitte z. B. nach /opt/familyplaner-src kopieren und von dort starten." >&2; exit 1 ;;
esac

JAVA17=$(ls -d /usr/lib/jvm/*17* 2>/dev/null | head -1)
[ -n "$JAVA17" ] || { echo "Java 17 fehlt (zuerst install.sh ausführen)." >&2; exit 1; }
export JAVA_HOME="$JAVA17"
export FP_SERVER_ONLY=1   # nur Server und gemeinsamer Code, ohne Android-Teil

cd "$SRC"
chmod +x gradlew
# Wenig Speicher: Kotlin im selben Prozess übersetzen, Gradle auf 1,5 GB begrenzen (passt zu 2 GB RAM + Swap)
./gradlew :server:installDist --no-daemon -q \
  -Dorg.gradle.jvmargs="-Xmx1536m -Dfile.encoding=UTF-8" \
  -Pkotlin.compiler.execution.strategy=in-process

NEW="$SRC/server/build/install/server"
[ -x "$NEW/bin/server" ] || { echo "Bauen fehlgeschlagen." >&2; exit 1; }

install -d -m 755 "$APP_DIR"
rm -rf "$APP_DIR/server.new"
cp -a "$NEW" "$APP_DIR/server.new"
chown -R root:root "$APP_DIR/server.new"
# Austausch erst nach erfolgreichem Kopieren; die alte Version bleibt als server.old erhalten
if [ -d "$APP_DIR/server" ]; then rm -rf "$APP_DIR/server.old"; mv "$APP_DIR/server" "$APP_DIR/server.old"; fi
mv "$APP_DIR/server.new" "$APP_DIR/server"
echo "Server installiert: $APP_DIR/server"
