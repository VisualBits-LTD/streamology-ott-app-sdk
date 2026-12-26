#!/usr/bin/env node
// Fails when the hand-written client drifts from contract/openapi.yaml:
//  - routes and required-field lists in ApiSchema.bs must match the contract
//  - the client source must not reference API v1
const fs = require('fs');
const path = require('path');
const YAML = require('yaml');
const { report } = require('./report');

const rokuDir = path.resolve(__dirname, '..');
const repoRoot = path.resolve(rokuDir, '..');
const spec = YAML.parse(fs.readFileSync(path.join(repoRoot, 'contract/openapi.yaml'), 'utf8'));
const src = fs.readFileSync(path.join(rokuDir, 'src/source/api/ApiSchema.bs'), 'utf8');
const errors = [];

const list = (body) => [...body.matchAll(/"([^"]+)"/g)].map((m) => m[1]);
const block = (name) => {
  const m = src.match(new RegExp(`${name}:\\s*\\[([^\\]]*)\\]`));
  return m ? list(m[1]) : null;
};

const routes = block('routes') || [];
const contractRoutes = Object.keys(spec.paths);
for (const r of contractRoutes) if (!routes.includes(r)) errors.push(`route missing in client: ${r}`);
for (const r of routes) if (r !== '/auth/login' && !contractRoutes.includes(r)) errors.push(`route not in contract: ${r}`);

const schemas = spec.components.schemas;
const required = {};
const reqBlock = src.match(/required:\s*\{([\s\S]*?)\n\s{8}\}/);
if (!reqBlock) errors.push('cannot parse required block');
else {
  for (const m of reqBlock[1].matchAll(/(\w+):\s*\[([^\]]*)\]/g)) required[m[1]] = list(m[2]);
}
for (const [name, fields] of Object.entries(required)) {
  const want = schemas[name] && schemas[name].required;
  if (!want) { errors.push(`schema not in contract: ${name}`); continue; }
  if (JSON.stringify([...want].sort()) !== JSON.stringify([...fields].sort())) {
    errors.push(`${name} required fields differ: contract=${want.join(',')} client=${fields.join(',')}`);
  }
}
for (const name of ['Pagination', 'PlaybackUrls', 'Stream', 'StreamStatus', 'ClipStreamRef', 'ClipMedia', 'Clip', 'PlayerConfigDocument']) {
  if (!required[name]) errors.push(`client has no required list for ${name}`);
}
const codes = block('problemCodes') || [];
const contractCodes = schemas.Problem.properties.code.enum;
if (JSON.stringify([...codes].sort()) !== JSON.stringify([...contractCodes].sort())) errors.push('problem codes differ from contract');

const walk = (d) => fs.readdirSync(d, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(path.join(d, e.name)) : [path.join(d, e.name)]));
for (const f of [...walk(path.join(rokuDir, 'src')), ...walk(path.join(rokuDir, 'tests'))].filter((f) => /\.(bs|brs|xml)$/.test(f))) {
  if (/api\/v1\b/.test(fs.readFileSync(f, 'utf8'))) errors.push(`API v1 reference in ${path.relative(rokuDir, f)}`);
}

report(process.env.REPORT_TARGET || 'validate', 'contract-sync', errors.length ? 'failed' : 'passed', errors.join('; '));
