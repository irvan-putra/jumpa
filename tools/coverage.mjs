#!/usr/bin/env node
// Measures what the site's own scripts execute in a real browser.
//
//     node tools/coverage.mjs
//
// Serves the repository root over http, loads web/index.html in headless
// Chrome, walks the demo list, searches it, switches to the real list, adds a
// person and opens that person's page, then prints the ranges V8 executed in
// the page's own scripts. Exits non-zero when a check fails, so a run that
// breaks the page is red.
//
// The page asks for a name with window.prompt, which would block a headless
// run, so the harness answers it before the page's own script runs.
//
// Needs Node 22 or newer (the CDP client is the global WebSocket) and a
// Chrome/Chromium binary (CHROME_PATH overrides the search).

import { readFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { createRequire } from 'node:module';
import { dirname, extname, join, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';

const require = createRequire(import.meta.url);
const { collect } = require('./v8-coverage.cjs');

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.png': 'image/png',
};

const server = createServer(async (request, response) => {
  const path = normalize(decodeURIComponent(new URL(request.url, 'http://x').pathname));
  const file = join(ROOT, path === '/' ? 'web/index.html' : path);
  try {
    const body = await readFile(file);
    response.writeHead(200, { 'content-type': TYPES[extname(file)] || 'application/octet-stream' });
    response.end(body);
  } catch {
    response.writeHead(404);
    response.end('not found');
  }
});
await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
const base = `http://127.0.0.1:${server.address().port}/web/index.html`;

const checks = [];
function check(name, ok, detail) {
  checks.push({ name, ok, detail });
}

async function evaluate(cdp, sessionId, expression) {
  const result = await cdp.send(
    'Runtime.evaluate',
    { expression, returnByValue: true, awaitPromise: true },
    sessionId
  );
  if (result.exceptionDetails) {
    throw new Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
  }
  return result.result.value;
}

async function waitFor(cdp, sessionId, sleep, expression, done, tries = 200) {
  let value = '';
  for (let i = 0; i < tries; i += 1) {
    value = await evaluate(cdp, sessionId, expression);
    if (done(value)) return value;
    await sleep(100);
  }
  return value;
}

let result;
try {
  result = await collect({
    url: base,
    settleMs: 300,
    beforeNavigate: async ({ cdp, sessionId }) => {
      await cdp.send(
        'Page.addScriptToEvaluateOnNewDocument',
        { source: 'window.prompt = function () { return "Rina Wijaya"; };' },
        sessionId
      );
    },
    setup: async ({ cdp, sessionId, sleep }) => {
      const demo = await waitFor(
        cdp,
        sessionId,
        sleep,
        'JSON.stringify([document.querySelectorAll("#list .person").length, document.body.textContent.indexOf("Demo mode: three invented people") !== -1])',
        (v) => JSON.parse(v)[0] > 0
      );
      check('the demo list opens with three people', demo === '[3,true]', demo);

      await evaluate(
        cdp,
        sessionId,
        '(function () { var q = document.querySelector("#app input[type=search]"); q.value = "zzz-no-such-name"; q.dispatchEvent(new Event("input", {bubbles: true})); })()'
      );
      const empty = await evaluate(cdp, sessionId, 'document.getElementById("list").textContent');
      check('search with no match says so', empty.includes('No one matches.'), empty.slice(0, 40));

      await evaluate(
        cdp,
        sessionId,
        '(function () { var b = Array.prototype.find.call(document.querySelectorAll("#app button"), function (x) { return x.textContent === "My people"; }); b.click(); })()'
      );
      const own = await waitFor(
        cdp,
        sessionId,
        sleep,
        'document.body.textContent.indexOf("Your own list. Saved in this browser only.") !== -1',
        (v) => v === true
      );
      check('switching to the real list changes the banner', own === true, String(own));

      await evaluate(
        cdp,
        sessionId,
        '(function () { var b = Array.prototype.find.call(document.querySelectorAll("#app button"), function (x) { return x.textContent === "Add person"; }); b.click(); })()'
      );
      const added = await waitFor(
        cdp,
        sessionId,
        sleep,
        'JSON.stringify([location.hash.slice(0, 4), (document.querySelector("#app input[aria-label=Name]") || {}).value])',
        (v) => JSON.parse(v)[0] === '#/p/'
      );
      check('a new person opens on their own page', added === '["#/p/","Rina Wijaya"]', added);

      await evaluate(
        cdp,
        sessionId,
        '(function () { var b = Array.prototype.find.call(document.querySelectorAll("#app button"), function (x) { return x.textContent.indexOf("People") !== -1; }); b.click(); })()'
      );
      const listed = await waitFor(
        cdp,
        sessionId,
        sleep,
        'JSON.stringify([document.getElementById("list").textContent.indexOf("Rina Wijaya") !== -1, document.querySelectorAll("#list .person").length])',
        (v) => JSON.parse(v)[1] === 1
      );
      check('the real list holds the one person added', listed === '[true,1]', listed);
    },
  });
} finally {
  server.close();
}

for (const { name, ok, detail } of checks) {
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name}${ok ? '' : ' :: got ' + detail}`);
}

const totals = new Map();
for (const entry of result.scripts) {
  if (!entry.url) continue;
  let covered = 0;
  let total = 0;
  for (const fn of entry.functions) {
    for (const range of fn.ranges) {
      total += 1;
      if (range.count > 0) covered += 1;
    }
  }
  const previous = totals.get(entry.url) || { covered: 0, total: 0 };
  totals.set(entry.url, { covered: previous.covered + covered, total: previous.total + total });
}
const files = [...totals.entries()]
  .map(([url, counts]) => ({ url, ...counts }))
  .sort((a, b) => a.url.localeCompare(b.url));
const covered = files.reduce((n, f) => n + f.covered, 0);
const total = files.reduce((n, f) => n + f.total, 0);
console.log(`browser coverage (jumpa): ${files.length} scripts, ranges ${covered}/${total}`);
for (const f of files) console.log(`  ${new URL(f.url).pathname} ${f.covered}/${f.total}`);
for (const error of result.consoleErrors) console.error(`page error: ${error}`);

process.exit(checks.every((c) => c.ok) ? 0 : 1);
