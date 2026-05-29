#!/usr/bin/env node
/*
 * soul-maestro launcher.
 *
 * Runs the bundled Maestro CLI fat jar using the bundled, self-contained JRE.
 * The host machine does NOT need Java installed — everything ships in this package.
 *
 * Layout (relative to this file):
 *   ../runtime/bin/java   bundled jlink-trimmed JRE (macOS arm64)
 *   ../lib/maestro.jar     maestro-cli shadow fat jar
 */
'use strict';

const { spawn } = require('child_process');
const path = require('path');
const fs = require('fs');

const root = path.resolve(__dirname, '..');
const javaBin = path.join(root, 'runtime', 'bin', 'java');
const jar = path.join(root, 'lib', 'maestro.jar');

for (const [label, p] of [['bundled JRE', javaBin], ['maestro.jar', jar]]) {
  if (!fs.existsSync(p)) {
    console.error(`soul-maestro: missing ${label} at ${p}. The package looks corrupted — reinstall @soulrn/soul-maestro.`);
    process.exit(1);
  }
}

const child = spawn(javaBin, ['-jar', jar, ...process.argv.slice(2)], {
  stdio: 'inherit',
});

// Forward termination signals so Ctrl-C / kill reach the JVM.
for (const sig of ['SIGINT', 'SIGTERM', 'SIGHUP']) {
  process.on(sig, () => { try { child.kill(sig); } catch (_) {} });
}

child.on('error', (err) => {
  console.error(`soul-maestro: failed to launch bundled JRE: ${err.message}`);
  process.exit(1);
});

child.on('exit', (code, signal) => {
  if (signal) { process.kill(process.pid, signal); return; }
  process.exit(code == null ? 1 : code);
});
