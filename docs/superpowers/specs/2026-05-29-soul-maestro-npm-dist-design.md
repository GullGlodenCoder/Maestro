# Soul-Maestro npm Distribution (self-contained runtime, macOS arm64) — Design

**Status:** approved 2026-05-29. Implements npm-based distribution of the Maestro CLI (with HarmonyOS support) that runs WITHOUT a host JVM.

## Decisions (user-approved)

| Aspect | Decision |
|---|---|
| Audience / registry | Soul internal RN developers; Soul **private** npm registry |
| Platforms | **macOS Apple Silicon (arm64)** only |
| Runtime strategy | **Bundle a jlink-trimmed JRE** inside the npm package (zero changes to maestro business code) |
| Package name | `@soulrn/soul-maestro` |
| Command (bin) name | `soul-maestro` (distinct from official `maestro`, can coexist) |
| Version | follow CLI version + harmony tag (e.g. `2.6.0-harmony.0`) |

## Architecture

A gradle-assembled npm package:
```
@soulrn/soul-maestro/
├── package.json      # name @soulrn/soul-maestro, bin {soul-maestro}, os:["darwin"], cpu:["arm64"]
├── bin/soul-maestro.js   # node wrapper → spawn bundled runtime/bin/java -jar lib/maestro.jar, pass args, propagate exit code/signals
├── runtime/          # jlink-trimmed macOS arm64 JRE (~40 MB)
└── lib/maestro.jar   # maestro-cli shadow fat jar
```
Run chain: `soul-maestro <args>` → `bin/soul-maestro.js` → `runtime/bin/java -jar lib/maestro.jar <args>`. The host's Java is never touched. No maestro business code changes.

## Build & publish (gradle-orchestrated + scripted)

1. `:maestro-cli:shadowJar` → fat jar (existing)
2. New gradle task `:maestro-cli:jlinkRuntime` — `jdeps`-derived module set → `jlink` produces the trimmed macOS arm64 JRE. Requires a JDK 17 **with jmods** for darwin/arm64.
3. New gradle task `:maestro-cli:assembleNpmDist` — assembles `build/npm/` (package.json from a template with version injected + bin/soul-maestro.js + runtime/ + lib/maestro.jar).
4. Publish script `scripts/publish-soul-maestro.sh` — `npm publish` to the Soul private registry (scope `@soulrn` → registry URL via `.npmrc`).

## bin wrapper (bin/soul-maestro.js)

Node shebang script. Resolves its own dir, builds the path to `runtime/bin/java` and `lib/maestro.jar`, `spawnSync` with `stdio: 'inherit'`, forwards `process.argv.slice(2)`, exits with the child's exit code. Handles SIGINT/SIGTERM forwarding so Ctrl-C works.

## Testing / acceptance

- **Self-contained smoke (key):** run `soul-maestro --version` in a shell where `java` is removed from PATH (and `JAVA_HOME` unset) — must succeed using the bundled JRE.
- **jlink completeness:** run a flow exercising main commands; confirm no `ClassNotFoundException` / missing-module errors. The fat jar runs on the classpath (non-modular), so the jlink JRE must include all JDK modules maestro actually uses.
- **Real device:** the npm-installed `soul-maestro` runs a HarmonyOS flow (launchApp → assertVisible) on the connected device.
- **npm pack inspection:** `npm pack` then verify tarball contains runtime/ + lib/maestro.jar + bin, and `package.json` os/cpu fields.

## Primary risk

`jdeps` on a classpath fat jar may under-report needed JDK modules. Mitigation: start jlink with a generous module set (`--add-modules ALL-MODULE-PATH` or an explicit broad set: java.base, java.desktop, java.sql, java.naming, java.management, java.instrument, java.logging, jdk.unsupported, jdk.crypto.ec, jdk.zipfs, etc.), validate via the smoke + flow run, then optionally trim. Correctness first, size second.

## Out of scope

- Other platforms (win/linux/intel-mac) — single-platform macOS arm64 only.
- GraalVM native image (rejected: maestro's reflection/dynamic usage makes it infeasible).
- Replacing the existing jReleaser/brew distribution — this npm channel is additive.
