// Shared status reporting. Every make target prints one JSON line per check:
// {"component":"roku","target":"...","check":"...","status":"passed|failed|blocked","detail":"..."}
// Exit codes: 0 passed or blocked, 1 failed. Never claim a device run that did not happen.
exports.report = function report(target, check, status, detail = '') {
  console.log(JSON.stringify({ component: 'roku', target, check, status, detail }));
  if (status === 'failed') process.exitCode = 1;
};
