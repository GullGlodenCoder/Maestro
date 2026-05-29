# HarmonyOS e2e workspace

## Why a system app?

The Maestro demo app (Flutter) has no HarmonyOS build. HarmonyOS uses a proprietary
HAP/HAR packaging format and ArkUI framework that is incompatible with Flutter. As a
result, these flows target the **pre-installed Settings app** (`com.huawei.hmos.settings`)
which is guaranteed to be present on every HarmonyOS device.

## Prerequisites

- `hdc` on PATH (`hdc version` must succeed)
- Device in developer mode: Settings → About → tap Build Number 7× → enable USB debugging
- `hdc list targets` shows your device serial

## Running

```sh
# From the repo root – install the CLI first:
./gradlew :maestro-cli:installDist

# From the e2e directory:
cd e2e
../maestro-cli/build/install/maestro/bin/maestro --platform HarmonyOS test workspaces/harmony/settings-smoke.yaml
```

Or via the run_tests helper (harmony branch):

```sh
cd e2e
./run_tests harmony
```

## Flows

| File | App | Description |
|------|-----|-------------|
| `settings-smoke.yaml` | `com.huawei.hmos.settings` | Launch, assert visible label, tap search field, input text, assert result |
