#!/usr/bin/env node
// Runs BrighterScript (compile + bslint) for a project and reports passed/failed.
//   usage: bsc.js <target> <check> <bsconfig> [--noEmit]
const { spawnSync } = require('child_process');
const path = require('path');
const { report } = require('./report');

const [target, check, project, ...extra] = process.argv.slice(2);
const bsc = path.resolve(__dirname, '../node_modules/.bin/bsc');
const r = spawnSync(bsc, ['--project', project, '--logLevel', 'warn', ...extra], { cwd: path.resolve(__dirname, '..'), encoding: 'utf8' });
const output = (r.stdout || '') + (r.stderr || '');
// bsc can print a copy/IO error and still exit 0, so treat that as a failure too.
if (r.status === 0 && !/errno|\[Error/.test(output)) {
  report(target, check, 'passed', (output.match(/\bwarning\b/g) || []).length ? 'with warnings' : '');
} else {
  process.stderr.write(output);
  report(target, check, 'failed', `bsc exited ${r.status}`);
}
