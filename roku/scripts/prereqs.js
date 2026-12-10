#!/usr/bin/env node
// Checks Node >= 18 and that dependencies are installed (run `make bootstrap` first).
const fs = require('fs');
const path = require('path');
const { report } = require('./report');

const major = Number(process.versions.node.split('.')[0]);
if (major < 18) report('bootstrap', 'node', 'failed', `Node ${process.versions.node}; need >= 18`);
else report('bootstrap', 'node', 'passed', process.versions.node);
const ok = fs.existsSync(path.resolve(__dirname, '../node_modules/.bin/bsc'));
report('bootstrap', 'dependencies', ok ? 'passed' : 'failed', ok ? 'BrighterScript installed' : 'npm install did not provide bsc');
