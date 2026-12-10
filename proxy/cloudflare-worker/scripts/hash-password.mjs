#!/usr/bin/env node
// Prints a PBKDF2 hash for VIEWER_USERS. Usage: npm run hash-password -- <username>
// The password is read from a hidden prompt (or stdin when piped); it is never echoed or logged.
import { webcrypto as crypto } from "node:crypto";
import readline from "node:readline";

const ITERATIONS = 100000; // workerd's PBKDF2 maximum
const b64u = (b) => Buffer.from(b).toString("base64url");

async function readPassword() {
  if (!process.stdin.isTTY) {
    let s = "";
    for await (const c of process.stdin) s += c;
    return s.replace(/\r?\n$/, "");
  }
  const rl = readline.createInterface({ input: process.stdin, output: process.stderr, terminal: true });
  rl._writeToOutput = () => {};
  process.stderr.write("Password: ");
  return new Promise((res) => rl.question("", (a) => { process.stderr.write("\n"); rl.close(); res(a); }));
}

const username = process.argv[2];
if (!username) {
  console.error("usage: npm run hash-password -- <username>");
  process.exit(2);
}
const password = await readPassword();
if (!password) {
  console.error("empty password");
  process.exit(2);
}
const salt = crypto.getRandomValues(new Uint8Array(16));
const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(password), "PBKDF2", false, ["deriveBits"]);
const bits = await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt, iterations: ITERATIONS }, key, 256);
const hash = `pbkdf2-sha256$${ITERATIONS}$${b64u(salt)}$${b64u(new Uint8Array(bits))}`;
console.log(JSON.stringify({ username, password_hash: hash }));
