#!/usr/bin/env node
// Device-dependent steps. Without ROKU_HOST/ROKU_PASSWORD every step reports "blocked" (exit 0);
// it never reports passed for something that did not run on a device.
//   device.js test  <zip>   sideload the Rooibos build and read results from the debug console (8085)
//   device.js smoke <zip>   sideload the app build and confirm it is the active channel (ECP 8060)
// The developer password is read only from the environment; never put it in chat, files or logs.
const net = require('net');
const path = require('path');
const { rokuDeploy } = require('roku-deploy');
const { report } = require('./report');

const [mode, zipArg] = process.argv.slice(2);
const host = process.env.ROKU_HOST;
const password = process.env.ROKU_PASSWORD;
const zip = path.resolve(__dirname, '..', zipArg);
const check = mode === 'test' ? 'rooibos-device' : 'sideload-launch';

if (!host || !password) {
  report(mode, check, 'blocked', 'no Roku device: set ROKU_HOST and ROKU_PASSWORD (developer mode enabled)');
  process.exit(0);
}

function collectConsole(timeoutMs) {
  return new Promise((resolve) => {
    let out = '';
    const sock = net.connect(8085, host);
    const done = (why) => { sock.destroy(); resolve({ out, why }); };
    const timer = setTimeout(() => done('timeout'), timeoutMs);
    sock.on('data', (d) => {
      out += d.toString();
      if (/(RESULT:|\[Rooibos Result\]:)\s*(PASS|FAIL)/.test(out)) { clearTimeout(timer); setTimeout(() => done('result'), 500); }
    });
    sock.on('error', (e) => { clearTimeout(timer); out += `\n[console error] ${e.message}`; done('error'); });
  });
}

(async () => {
  try {
    // Open the console first so no early output is lost.
    const consolePromise = mode === 'test' ? collectConsole(180000) : null;
    await rokuDeploy.publish({ host, password, outDir: path.dirname(zip), outFile: path.basename(zip), failOnCompileError: true });
    if (mode === 'test') {
      const { out, why } = await consolePromise;
      const m = out.match(/(?:RESULT:|\[Rooibos Result\]:)\s*(PASS|FAIL)/);
      if (!m) return report(mode, check, 'failed', `no Rooibos result (${why})`);
      const n = (label) => (out.match(new RegExp(`${label}:\\s*(\\d+)`)) || [, '?'])[1];
      const summary = `total ${n('Total')}, failed ${n('Failed')}, crashed ${n('Crashed')}`;
      return report(mode, check, m[1] === 'PASS' ? 'passed' : 'failed', summary || m[1]);
    }
    await new Promise((r) => setTimeout(r, 4000));
    const res = await fetch(`http://${host}:8060/query/active-app`);
    const text = await res.text();
    const ok = /<app id="dev"/.test(text);
    report(mode, check, ok ? 'passed' : 'failed', ok ? 'sideloaded app is active' : 'sideloaded app is not the active channel');
  } catch (e) {
    report(mode, check, 'failed', String(e.message || e).replace(password, '***'));
  }
})();
