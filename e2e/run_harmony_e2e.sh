#!/usr/bin/env sh
set -eu

# One-shot HarmonyOS e2e orchestrator. This is the single entry point any CI
# (GitLab manual job, GHA self-hosted runner) should call — see docs/harmonyos.md.
#
# Requires: a HarmonyOS real device connected via hdc (GitHub-hosted runners can't do this).
#
# Usage: ./run_harmony_e2e.sh [--device-tests] [--skip-build]
#
#   --device-tests          also run the on-device driver suite (:maestro-client:harmonyDeviceTest)
#   --skip-build            don't gradle-build the CLI; use `maestro` already on PATH
#   MAESTRO_BIN             path to a maestro launcher to use instead of building (implies --skip-build)
#   MAESTRO_HARMONY_SERIAL  target device serial; REQUIRED when more than one device is connected

device_tests=false
skip_build=false
for arg in "$@"; do
	case "$arg" in
		--device-tests) device_tests=true ;;
		--skip-build)   skip_build=true ;;
		*) echo "usage: $0 [--device-tests] [--skip-build]"; exit 1 ;;
	esac
done

script_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
repo_root=$(CDPATH= cd -- "$script_dir/.." && pwd)

echo "=> Checking hdc and device"
command -v hdc >/dev/null 2>&1 || { echo "hdc is required (install DevEco Studio / HarmonyOS SDK)"; exit 1; }
devices=$(hdc list targets | grep -v '\[Empty\]' | grep -c . || true)
[ "$devices" -ge 1 ] || { echo "no HarmonyOS device connected (hdc list targets is empty)"; exit 1; }
echo "   found $devices device(s)"

if [ "$devices" -gt 1 ] && [ -z "${MAESTRO_HARMONY_SERIAL:-}" ]; then
	echo "multiple devices connected — set MAESTRO_HARMONY_SERIAL=<serial> to pick one:"
	hdc list targets
	exit 1
fi

# Thread the chosen serial through to maestro (run_tests) and gradle (harmonyDeviceTest).
if [ -n "${MAESTRO_HARMONY_SERIAL:-}" ]; then
	MAESTRO_DEVICE="$MAESTRO_HARMONY_SERIAL"; export MAESTRO_DEVICE
	export MAESTRO_HARMONY_SERIAL
fi

if [ -n "${MAESTRO_BIN:-}" ]; then
	echo "=> Using MAESTRO_BIN: $MAESTRO_BIN"
	PATH="$(dirname "$MAESTRO_BIN"):$PATH"; export PATH
elif [ "$skip_build" = "true" ]; then
	echo "=> --skip-build: using maestro from PATH"
else
	echo "=> Building Maestro CLI"
	(cd "$repo_root" && ./gradlew :maestro-cli:installDist -x installMcpViewerDeps -x buildMcpViewer)
	PATH="$repo_root/maestro-cli/build/install/maestro/bin:$PATH"; export PATH
fi

command -v maestro >/dev/null 2>&1 || { echo "maestro not found on PATH"; exit 1; }
maestro --version

if [ "$device_tests" = "true" ]; then
	echo "=> Running on-device driver tests (:maestro-client:harmonyDeviceTest)"
	(cd "$repo_root" && ./gradlew :maestro-client:harmonyDeviceTest)
fi

echo "=> Running HarmonyOS e2e flows"
cd "$script_dir"
./run_tests harmony

echo "=> Done. Flow artifacts: ~/.maestro/tests/harmony/"
