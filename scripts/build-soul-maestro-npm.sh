#!/usr/bin/env bash
#
# Build the @soulrn/soul-maestro npm package: a self-contained Maestro CLI
# (with HarmonyOS support) bundled with a jlink-trimmed JRE, so the host
# machine needs NO Java installed. Target: macOS arm64.
#
# Output: maestro-cli/build/npm/   (ready for `npm publish`)
#
# Env:
#   SKIP_BUILD=1   skip the gradle shadowJar step (reuse existing fat jar)
#   NPM_VERSION=x  override the package version (default: <cli-version>-harmony.0)
#
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT="$(pwd)"
SRC="npm-dist"
OUT="maestro-cli/build/npm"

# --- 1. Locate a JDK 17 WITH jmods (jlink needs them; a JRE won't do) ---
J17="$(/usr/libexec/java_home -v 17 2>/dev/null || true)"
[ -z "$J17" ] && J17="${JAVA_HOME:-}"
if [ ! -d "$J17/jmods" ]; then
  echo "ERROR: need a JDK 17 with jmods for jlink. Found: '${J17:-<none>}'." >&2
  echo "       Install e.g. Amazon Corretto 17 and/or set JAVA_HOME." >&2
  exit 1
fi
echo "==> JDK 17: $J17"

# --- 2. Build the shadow fat jar ---
if [ "${SKIP_BUILD:-0}" != "1" ]; then
  echo "==> ./gradlew :maestro-cli:shadowJar"
  ./gradlew -q :maestro-cli:shadowJar
fi
JAR="$(ls -t maestro-cli/build/libs/maestro-cli-*-all.jar 2>/dev/null | head -1)"
if [ ! -f "$JAR" ]; then echo "ERROR: fat jar not found (run without SKIP_BUILD)." >&2; exit 1; fi
CLI_VER="$(basename "$JAR" | sed -E 's/^maestro-cli-(.+)-all\.jar$/\1/')"
NPM_VERSION="${NPM_VERSION:-${CLI_VER}-harmony.0}"
echo "==> fat jar: $JAR"
echo "    cli version: $CLI_VER   npm version: $NPM_VERSION"

# --- 3. jlink a trimmed JRE ---
echo "==> jdeps + jlink"
MODS="$("$J17/bin/jdeps" --multi-release 17 --ignore-missing-deps --print-module-deps "$JAR" 2>/dev/null || true)"
# Add modules commonly loaded by reflection/services that jdeps' static scan misses.
MODS="${MODS:+$MODS,}java.base,java.desktop,java.sql,java.naming,java.management,java.instrument,java.logging,java.net.http,java.scripting,java.xml,java.security.jgss,java.rmi,jdk.unsupported,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.zipfs,jdk.httpserver,jdk.management"
rm -rf "$OUT"
mkdir -p "$OUT/lib" "$OUT/bin"
"$J17/bin/jlink" \
  --add-modules "$MODS" \
  --output "$OUT/runtime" \
  --strip-debug --no-header-files --no-man-pages --compress=2
echo "    JRE size: $(du -sh "$OUT/runtime" | cut -f1)"

# --- 4. Assemble the package ---
echo "==> assemble $OUT"
cp "$JAR" "$OUT/lib/maestro.jar"
cp "$SRC/bin/soul-maestro.js" "$OUT/bin/soul-maestro.js"
chmod +x "$OUT/bin/soul-maestro.js"
sed "s/__VERSION__/$NPM_VERSION/" "$SRC/package.json.tmpl" > "$OUT/package.json"
[ -f "$SRC/README.md" ] && cp "$SRC/README.md" "$OUT/README.md"

# --- 5. Smoke tests ---
echo "==> smoke 1: bundled JRE runs the jar with NO host java on PATH"
V1="$(env -i PATH=/usr/bin HOME="$HOME" "$OUT/runtime/bin/java" -jar "$OUT/lib/maestro.jar" --version 2>&1 | tail -1)"
echo "    bundled-JRE --version → $V1"
echo "==> smoke 2: node wrapper end-to-end (wrapper → bundled java)"
V2="$(node "$OUT/bin/soul-maestro.js" --version 2>&1 | tail -1)"
echo "    soul-maestro --version → $V2"
if [ "$V1" != "$CLI_VER" ] || [ "$V2" != "$CLI_VER" ]; then
  echo "ERROR: smoke version mismatch (expected $CLI_VER, got jre='$V1' wrapper='$V2')." >&2
  exit 1
fi

echo ""
echo "✅ Built @soulrn/soul-maestro@$NPM_VERSION"
echo "   path:  $OUT"
echo "   size:  $(du -sh "$OUT" | cut -f1)"
echo "   bin:   soul-maestro   (os=darwin cpu=arm64, self-contained JRE)"
echo "   next:  scripts/publish-soul-maestro.sh"
