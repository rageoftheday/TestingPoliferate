// fb-0468: the ×N of a pile and "Got it" are dark on yellow, not white: desktop and phone.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/yellowbuttons.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> keeps pictures
// Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS;
const fixture = f => [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures', f + '.json'), 'utf8')));
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const board = fixture('qa-bighand');
for (const m of board) if (m.state) m.state.players.forEach((p, pi) => {
  const pile = (n, k, c) => Array.from({ length: n }, (_, i) => ({ id: 50000 + pi * 1000 + k * 100 + i, colors: [], tapped: false, counters: {}, attachments: [], controller: p.name, owner: p.name, ...c }));
  p.battlefield = [...pile(7, 0, { name: 'Island', types: ['Land'], supertypes: ['Basic'], subtypes: ['Island'] }), ...pile(4, 1, { name: 'Soldier Token', token: true, types: ['Creature'], subtypes: ['Soldier'], colors: ['W'], power: 1, toughness: 1 })];
});
const shown = fixture('qa3-reveal'), look = [{ type: 'reveal', text: "Cards from Player 2's library", look: true, cards: shown.find(m => m.type === 'reveal').cards }, shown.find(m => m.type === 'decision')];
/** The contrast of the words with what is behind them (WCAG), rounded down. */
const contrast = (p, sel) => p.evaluate(sel => {
  const e = [...document.querySelectorAll(sel)].find(x => x.getClientRects().length); if (!e) return `no ${sel}`;
  const s = getComputedStyle(e), lum = c => { const v = c.match(/[\d.]+/g).slice(0, 3).map(x => (x /= 255) <= .03928 ? x / 12.92 : ((x + .055) / 1.055) ** 2.4); return .2126 * v[0] + .7152 * v[1] + .0722 * v[2]; };
  const [a, b] = [lum(s.color), lum(s.backgroundColor)].sort((x, y) => y - x); return Math.floor((a + .05) / (b + .05) * 10) / 10;
}, sel);
const b = await browser();
try {
  for (const phone of [false, true]) for (const [what, messages, sel] of [['pile', board, '.tw-card.tw-pile > .tw-countb'], ['got-it', look, '.tw-look-ok']]) {
    const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone });
    await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: messages }));
    await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector(sel, { state: 'attached' }); await sleep(1200);
    const c = await contrast(p, sel); console.log(`${phone ? 'phone' : 'desktop'} ${what}: ${c}`);
    eq(`${phone ? 'phone: ' : ''}${what} can be read (4.5 or more)`, c >= 4.5, true);
    if (what === 'pile' && !phone) {   // the mouse over it, and the pile spread out, keep their own colours
      await p.locator(sel).first().hover(); await sleep(300); eq('under the mouse', await contrast(p, sel + ':hover') >= 4.5, true);
      await p.mouse.move(5, 5);
    }
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `${what}${phone ? '-phone' : ''}.png`) });
    await close();
  }
  eq('no page errors', b.errors, []);
} finally { await b.close(); }
console.log(failed ? `${failed} FAILED` : `ALL ${passed} PASSED`);
process.exitCode = failed || !passed ? 1 : 0;
