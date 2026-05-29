#!/usr/bin/env bash
#
# Publish the @soulrn/soul-maestro npm package (built by build-soul-maestro-npm.sh)
# to the Soul private npm registry.
#
# Prerequisite — point the @soulrn scope at the Soul private registry, e.g. in ~/.npmrc:
#   @soulrn:registry=https://<soul-private-registry>/
#   //<soul-private-registry>/:_authToken=<token>
#
# Env:
#   YES=1            skip the interactive confirmation
#   NPM_REGISTRY=url publish to this registry explicitly (overrides .npmrc scope)
#
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="maestro-cli/build/npm"

if [ ! -f "$OUT/package.json" ]; then
  echo "ERROR: $OUT not found. Run scripts/build-soul-maestro-npm.sh first." >&2
  exit 1
fi

NAME="$(node -p "require('./$OUT/package.json').name")"
VERSION="$(node -p "require('./$OUT/package.json').version")"
SCOPE_REG="$(npm config get @soulrn:registry 2>/dev/null || echo undefined)"

echo "Package : $NAME@$VERSION"
echo "Size    : $(du -sh "$OUT" | cut -f1)"
echo "@soulrn registry: $SCOPE_REG"

if [ "$SCOPE_REG" = "undefined" ] && [ -z "${NPM_REGISTRY:-}" ]; then
  echo ""
  echo "ERROR: no registry configured for the @soulrn scope." >&2
  echo "Set it first, e.g.:  npm config set @soulrn:registry https://<soul-private-registry>/" >&2
  echo "and authenticate (npm login --registry=... or an _authToken in ~/.npmrc)." >&2
  exit 1
fi

if [ "${YES:-0}" != "1" ]; then
  read -r -p "Publish $NAME@$VERSION to ${NPM_REGISTRY:-$SCOPE_REG}? [y/N] " ans
  [ "$ans" = "y" ] || { echo "aborted."; exit 0; }
fi

cd "$OUT"
if [ -n "${NPM_REGISTRY:-}" ]; then
  npm publish --registry "$NPM_REGISTRY"
else
  npm publish
fi
echo "✅ published $NAME@$VERSION"
