// A host is somebody else's PC: whatever it sends to a friend's page, no script of its own may run there (that page can ask this PC's app for anything).  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/hostile.browser.mjs [fixture ...]      RAW=1 = as it was before common/packed.js harmless; EVERY=6 = every sixth recorded table
// Recorded table messages, once with a piece of HTML behind every text and once behind every number. Not part of run.mjs: it needs Playwright and a Chrome.
import fs from 'node:fs'; import path from 'node:path'; import { pathToFileURL } from 'node:url';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const APP = path.join(root, 'bridge/web/app'), FX = path.join(APP, 'table/fixtures'), only = process.argv.slice(2);
const { harmless } = await import('data:text/javascript;base64,' + Buffer.from(fs.readFileSync(path.join(APP, 'common/packed.js'), 'utf8')).toString('base64'));
const BAD = `"'><img src=zzq onerror="window.__ran=(window.__ran||0)+1;(window.__at||=[]).push(this.parentElement&&this.parentElement.className)">`;
const KEEP = new Set(['type', 'kind', 'button', 'phase', 'event', 'id', 'seq', 'seat', 'min', 'max', 'code']);
const spoil = (v, what, key) => Array.isArray(v) ? v.map(x => spoil(x, what, key)) : v && typeof v === 'object' ? Object.fromEntries(Object.entries(v).map(([k, x]) => [k, spoil(x, what, k)]))
  : KEEP.has(key) || typeof v !== what ? v : v + BAD;
const b = await browser(), { ctx, page: p } = await b.open(fakeServer(), {});
let what = 'string', ran = 0, runs = 0, drawn = 0; const where = new Map();
await ctx.route(/\/fixtures\/[\w-]+\.json$/, r => { const m = spoil(JSON.parse(fs.readFileSync(path.join(FX, path.basename(new URL(r.request().url()).pathname)), 'utf8')), what); return r.fulfill({ json: process.env.RAW ? m : harmless(m) }); });
const names = only.length ? only : fs.readdirSync(FX).filter(f => f.endsWith('.json') && f !== 'index.json').map(f => f.slice(0, -5)).filter((f, i) => i % +(process.env.EVERY || 6) === 0);
for (const n of names) for (what of ['string', 'number']) {
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=${n}&_=${what}`); await sleep(350);
  const [x, at, ok] = await p.evaluate(() => [Math.max(window.__ran || 0, document.querySelectorAll('img[src=zzq]').length), window.__at || [], !!document.querySelector('.tw-root, .tw-table, .tw-prompt')]);
  runs++; ran += x; if (ok) drawn++; for (const a of at) where.set(`${what}: ${a}`, (where.get(`${what}: ${a}`) || 0) + 1);
}
await b.close?.();
for (const [k, v] of [...where].sort((a, c) => c[1] - a[1]).slice(0, 12)) console.log(`  ${v}x ${k}`);
console.log(`${runs} tables, ${drawn} drawn, ${ran} times a script of the host ran`);
process.exit(ran || drawn < runs * 0.9 ? 1 : 0);
