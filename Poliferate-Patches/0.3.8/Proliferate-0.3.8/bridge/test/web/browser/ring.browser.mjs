// The keyboard's ring: none around a button that was clicked, whole around one reached with Tab; no Java.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/ring.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> saves pictures
import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS, TAG = process.env.TAG || 'after';
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const b = await browser(), { page: p } = await b.open(fakeServer(), { web: WEB, ctx: { deviceScaleFactor: 3 } });
await p.setViewportSize({ width: 1920, height: 1080 });
await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=bigboard`); await p.waitForSelector('.tw-playgrp button'); await sleep(900);
await p.locator('.tw-playgrp button', { hasText: 'Fast' }).click();   // (the owner's: with Smart lit up the bar beside Pause is under it)
const shot = async n => { if (!SHOTS) return; const r = await p.evaluate(() => { const a = document.querySelector('.tw-viewsel').getBoundingClientRect(), z = document.querySelector('.tw-playgrp').getBoundingClientRect(); return { x: a.left - 12, y: Math.max(0, a.top - 8), width: z.right - a.left + 24, height: a.height + 16 }; }); await p.screenshot({ path: path.join(SHOTS, `C-${TAG}-${n}.png`), clip: r }); };
const ring = () => p.evaluate(() => {
  const e = document.activeElement, s = getComputedStyle(e), r = e.getBoundingClientRect(), on = s.outlineStyle !== 'none' && parseFloat(s.outlineWidth) > 0, out = parseFloat(s.outlineWidth) + parseFloat(s.outlineOffset);
  let cut = false; for (let a = e.parentElement; a && on; a = a.parentElement) { if (getComputedStyle(a).overflowX === 'visible') continue; const q = a.getBoundingClientRect(); if (r.left - out < q.left - .5 || r.right + out > q.right + .5 || r.top - out < q.top - .5 || r.bottom + out > q.bottom + .5) cut = true; }
  return { what: e.textContent.trim() || e.title, group: e.closest('.tw-viewsel, .tw-playgrp')?.className.split(' ')[0] || '', on, cut };
});
const groups = ['.tw-playgrp', '.tw-viewsel'];
for (const g of groups) for (let i = 0; i < await p.locator(`${g} button:visible`).count(); i++) {
  const btn = p.locator(`${g} button:visible`).nth(i); await btn.click(); await sleep(120); await p.keyboard.press('Shift'); await sleep(80);
  const r = await ring();
  eq(`clicked, then a key: no ring (${r.what})`, r.on, false);
  await btn.click(); await sleep(60);   // (Pause: play again)
  if (i === 0) { await p.keyboard.press('Shift'); await sleep(80); await shot('clicked-' + g.slice(4)); }
}
await p.evaluate(() => { document.activeElement.blur(); }); for (let i = 0; i < 14; i++) await p.keyboard.press('Shift+Tab'); const seen = {};
for (let i = 0; i < 60; i++) { await p.keyboard.press('Tab'); const r = await ring(); if (!r.group) continue; seen[r.group] = (seen[r.group] || 0) + 1; if (seen[r.group] === 1) await shot('tab-' + r.group.slice(3)); eq(`Tab: a whole ring (${r.what})`, [r.on, r.cut], [true, false]); }
eq('both groups reached with Tab', Object.keys(seen).sort(), ['tw-playgrp', 'tw-viewsel']);
eq('no page errors', b.errors, []);
await b.close();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
