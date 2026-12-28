// The ×N of a pile on a crowded board (fb-0303): cards that overlap leave the number in sight.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/pilecount.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> keeps pictures
// exit code 0 = every case passed. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };

/** Everybody has `kinds` different creatures; every second one is a pile of tokens (2 to 14 of them), tapped as attackers are, or not. */
function board(kinds, tapped) {
  const m = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/qa-bighand.json'), 'utf8')));
  for (const s of m) if (s.state) s.state.players.forEach((p, pi) => {
    p.battlefield = []; let id = 50000 + pi * 1000;
    for (let k = 0; k < kinds; k++) for (let i = 0, n = k % 2 ? 1 : 2 + k % 13; i < n; i++) p.battlefield.push({ id: id++, name: `Tribble ${k}`, types: ['Creature'], subtypes: ['Tribble'], colors: ['G'], power: k, toughness: 2,
      token: k % 2 === 0, tapped: tapped && k % 2 === 0, counters: {}, attachments: [], controller: p.name, owner: p.name });
  });
  return m;
}
const b = await browser(), jobs = [];
for (const [width, height] of [[1366, 768], [1920, 1080], [1100, 700]]) for (const view of ['Focus', 'Split', 'All']) for (const kinds of [12, 20]) for (const tapped of [false, true]) jobs.push(async () => {
  const name = `${width}x${height} ${view}, ${kinds} kinds${tapped ? ', piles tapped' : ''}`;
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB });
  await p.setViewportSize({ width, height });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: board(kinds, tapped) }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&steps=reply`); await p.waitForSelector('.tw-card.tw-pile'); await sleep(900);
  await p.locator('.tw-top button').filter({ hasText: new RegExp(`^${view}$`) }).first().click(); await sleep(900);
  const r = await p.evaluate(() => {
    const piles = [...document.querySelectorAll('.tw-table .tw-card.tw-pile')].filter(e => e.getClientRects().length), hidden = [];
    for (const e of piles) {
      const c = e.querySelector(':scope > .tw-countb'), text = c?.lastChild; if (!text) { hidden.push(e._card?.name); continue; }
      const g = document.createRange(); g.setStart(text, text.data[0] === '×' ? 1 : 0); g.setEnd(text, text.length);   // the digits, without the ×
      const R = g.getBoundingClientRect(); let n = 0, seen = 0;
      for (let i = 1; i < 8; i++) for (let j = 1; j < 4; j++) { n++; const t = document.elementFromPoint(R.left + R.width * i / 8, R.top + R.height * j / 4); if (t && c.contains(t)) seen++; }
      if (seen < n * .85) hidden.push(`${c.textContent}: ${Math.round(seen / n * 100)} %`);
    }
    // dark figures on the gold (they were white), and power is not under the number where the card has room for both
    const first = piles[0] && piles[0].querySelector(':scope > .tw-countb'), over = [];
    for (const e of piles) { const c = e.querySelector(':scope > .tw-countb'), s = e.querySelector(':scope > .tw-ov .tw-st-pt'); if (!c || !s || !s.offsetWidth || e.closest('.tw-row')?.classList.contains('tw-squeezed')) continue; const a = c.getBoundingClientRect(), b = s.getBoundingClientRect(); if (a.width + b.width <= e.offsetWidth + 2 && a.right > b.left + 3 && a.left < b.right && a.bottom > b.top + 2 && a.top < b.bottom) over.push(`${c.textContent} on ${s.textContent}`); }
    return [piles.length > 3, hidden, first && getComputedStyle(first).color.match(/\d+/g).slice(0, 3).every(x => x < 90), over];
  });
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `pile-${width}-${view}-${kinds}${tapped ? '-tapped' : ''}.png`) });
  eq(`${name}: every number can be read`, r, [true, [], true, []]);
  await close();
});
await Promise.all(Array.from({ length: 6 }, async () => { while (jobs.length) { const j = jobs.shift(); try { await j(); } catch (e) { failed++; console.log(`FAIL stopped: ${e && e.message || e}`); } } }));
eq('no page errors', b.errors, []);
await b.close();
console.log(failed ? `${failed} FAILED, ${passed} passed` : `ALL ${passed} PASSED`);
process.exitCode = failed || !passed ? 1 : 0;
