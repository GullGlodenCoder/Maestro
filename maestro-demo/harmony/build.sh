#!/usr/bin/env bash
# Build the signed debug HAP for the Maestro HarmonyOS capability demo.
#
# Why not ./hvigorw?  DevEco's bundled project wrapper mis-resolves the hvigor
# package symlink when the project is nested inside another git repo (it points
# the per-project workspace's @ohos/hvigor at <parent>/hvigor instead of the
# bundled SDK copy), so `./hvigorw` always fails with `ENOENT ... hvigor.js`.
# Instead we invoke the bundled hvigor.js directly against a local node_modules
# that symlinks the bundled hvigor + hvigor-ohos-plugin.  Signing is taken from
# build-profile.json5 (DevEco automatic signing: debug profile for
# bundleName dev.maestro.demo, this device's UDID).
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEVECO="/Applications/DevEco-Studio.app/Contents"
H="$DEVECO/tools/hvigor"
export NODE_HOME="$DEVECO/tools/node"
export DEVECO_SDK_HOME="$DEVECO/sdk"
export PATH="$NODE_HOME/bin:$PATH"

# Seed a local node_modules with the bundled hvigor toolchain (gitignored).
mkdir -p "$ROOT/node_modules/@ohos"
ln -sfn "$H/hvigor" "$ROOT/node_modules/@ohos/hvigor"
ln -sfn "$H/hvigor-ohos-plugin" "$ROOT/node_modules/@ohos/hvigor-ohos-plugin"

cd "$ROOT"
node "$H/hvigor/bin/hvigor.js" \
  --mode module -p product=default -p buildMode=debug \
  assembleHap --no-daemon "$@"

HAP="$ROOT/entry/build/default/outputs/default/entry-default-signed.hap"
echo
if [ -f "$HAP" ]; then
  echo "✅ Signed HAP: $HAP"
else
  echo "❌ No signed HAP produced (check signingConfigs in build-profile.json5)"; exit 1
fi
