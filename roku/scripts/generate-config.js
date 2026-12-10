#!/usr/bin/env node
// Validates the app config against app.config.schema.json and writes
// build/generated/app.config.json, which the build copies into the package as
// pkg:/config/app.config.json. The config permits no secrets; token-like values are rejected.
// APP_CONFIG selects the input (default: examples/config/roku.app.config.json).
const fs = require('fs');
const path = require('path');
const Ajv2020 = require('ajv/dist/2020');
const { report } = require('./report');

const rokuDir = path.resolve(__dirname, '..');
const repoRoot = path.resolve(rokuDir, '..');
const input = path.resolve(process.env.APP_CONFIG || path.join(repoRoot, 'examples/config/roku.app.config.json'));
const target = process.env.REPORT_TARGET || 'validate';

function fail(detail) {
  report(target, 'config', 'failed', detail);
  process.exit(1);
}

let config;
try {
  config = JSON.parse(fs.readFileSync(input, 'utf8'));
} catch (e) {
  fail(`cannot read ${path.relative(repoRoot, input)}: ${e.message}`);
}

const schema = JSON.parse(fs.readFileSync(path.join(repoRoot, 'app.config.schema.json'), 'utf8'));
const ajv = new Ajv2020({ allErrors: true, strict: false });
if (!ajv.validate(schema, config)) {
  fail(ajv.errorsText(ajv.errors));
}

const tokenLike = /(eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,})|(\b[A-Fa-f0-9]{40,}\b)|(Bearer\s+\S{16,})/;
if (tokenLike.test(JSON.stringify(config))) {
  fail('config contains a token-like value; the app must never ship a token');
}

const outDir = path.join(rokuDir, 'build/generated');
fs.mkdirSync(outDir, { recursive: true });
fs.writeFileSync(path.join(outDir, 'app.config.json'), JSON.stringify(config, null, 2) + '\n');
report(target, 'config', 'passed', path.relative(repoRoot, input));
