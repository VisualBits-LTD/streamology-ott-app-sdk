#!/usr/bin/env node
// Finishes a build: copies the generated config into the staged app, applies title/version
// from it to the manifest, swaps in the branded logo/splash when present, and zips the package.
//   usage: stage-package.js <stageDir> <outZip>
const fs = require('fs');
const path = require('path');
const { rokuDeploy } = require('roku-deploy');
const { report } = require('./report');

const rokuDir = path.resolve(__dirname, '..');
const repoRoot = path.resolve(rokuDir, '..');
const [stage, outZip] = process.argv.slice(2).map((p) => path.resolve(rokuDir, p));
const config = JSON.parse(fs.readFileSync(path.join(rokuDir, 'build/generated/app.config.json'), 'utf8'));

fs.mkdirSync(path.join(stage, 'config'), { recursive: true });
fs.copyFileSync(path.join(rokuDir, 'build/generated/app.config.json'), path.join(stage, 'config/app.config.json'));

const [major, minor, patch] = config.version.split('.');
const manifestPath = path.join(stage, 'manifest');
const set = (text, key, value) => (new RegExp(`^${key}=.*$`, 'm').test(text) ? text.replace(new RegExp(`^${key}=.*$`, 'm'), `${key}=${value}`) : `${text.trimEnd()}\n${key}=${value}\n`);
let manifest = fs.readFileSync(manifestPath, 'utf8');
manifest = set(set(set(set(manifest, 'title', config.appName), 'major_version', major), 'minor_version', minor), 'build_version', patch);
manifest = set(manifest, 'splash_color', config.branding.backgroundColor || '#101418');
fs.writeFileSync(manifestPath, manifest);

const brand = (rel, dest) => {
  if (!rel) return;
  for (const base of [repoRoot, rokuDir]) {
    const p = path.join(base, rel);
    if (fs.existsSync(p)) { fs.copyFileSync(p, path.join(stage, dest)); return; }
  }
};
brand(config.branding.logo, 'images/logo.png');
brand(config.branding.splash, 'images/splash_fhd.png');

fs.mkdirSync(path.dirname(outZip), { recursive: true });
rokuDeploy.zipFolder(stage, outZip).then(() => {
  report(process.env.REPORT_TARGET || 'build', 'package', 'passed', path.relative(rokuDir, outZip));
}).catch((e) => { report(process.env.REPORT_TARGET || 'build', 'package', 'failed', e.message); });
