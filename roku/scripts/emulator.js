#!/usr/bin/env node
// Runs the Rooibos package in the brs-engine simulator (Node, no device). This exercises the
// BrightScript client logic only (no SceneGraph rendering, focus, or real network), so it is
// reported as its own check and NEVER substitutes for the physical-device run.
const { spawnSync } = require('child_process');
const fs = require('fs');
const path = require('path');
const { report } = require('./report');

const rokuDir = path.resolve(__dirname, '..');
const cli = path.join(rokuDir, 'node_modules/.bin/brs-cli');
const zip = path.join(rokuDir, process.argv[2] || 'build/test.zip');
if (!fs.existsSync(cli)) {
  report('test', 'rooibos-emulator', 'blocked', 'brs-cli not installed (run make bootstrap)');
  process.exit(0);
}
const r = spawnSync(cli, [zip], { cwd: rokuDir, encoding: 'utf8', timeout: 120000 });
const out = (r.stdout || '') + (r.stderr || '');
const result = out.match(/\[Rooibos Result\]:\s*(PASS|FAIL)/);
const count = (label) => (out.match(new RegExp(`${label}:\\s*(\\d+)`)) || [, '?'])[1];
if (!result) {
  report('test', 'rooibos-emulator', 'failed', 'no Rooibos result from brs-cli (timeout or crash)');
} else {
  const detail = `brs-engine simulator, not a device: total ${count('Total')}, failed ${count('Failed')}, crashed ${count('Crashed')}`;
  if (result[1] !== 'PASS') process.stderr.write(out);
  report('test', 'rooibos-emulator', result[1] === 'PASS' ? 'passed' : 'failed', detail);
}
