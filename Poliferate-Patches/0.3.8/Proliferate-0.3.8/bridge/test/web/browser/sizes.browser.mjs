// How big the cards are, on the real table page with a desktop window: no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/sizes.browser.mjs [1920x1080 ...]      WEB=<another copy's bridge/web> runs it on that copy
// Your own cards are one size in Focus, Split and All, whatever view came before; nothing leaves its board or slides under your
// life box, the question panel or the stack; a crowded row uses the room beside it before its cards overlap.
import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), SIZES = process.argv.length > 2 ? process.argv.slice(2) : ['1366x768', '1920x1080', '2560x1440'];
let passed = 0, failed = 0;
const ok = (name, yes, got) => { if (yes) passed++; else { failed++; console.log(`FAIL ${name}: ${JSON.stringify(got)}`); } };
const LEAST = { '1366x768': [82, 56], '1920x1080': [130, 90], '2560x1440': [180, 124] };   // your creatures, your lands: never smaller than this
const b = await browser();
const measure = p => p.evaluate(() => {
  const R = e => e.getBoundingClientRect(), my = document.querySelector('.tw-myfield'), q = (f, r) => f.querySelector(`[data-row=${r}]`);
  const boxes = ['.tw-me', '.tw-actions', '.tw-stack:not(.tw-empty)'].map(s => document.querySelector(s)).filter(e => e && e.offsetHeight).map(R);
  let under = 0, outside = 0;
  for (const c of my.querySelectorAll('.tw-row > .tw-card')) { const r = R(c); if (r.left < -1 || r.right > innerWidth + 1) outside++; if (boxes.some(s => r.right > s.left + 3 && r.left < s.right - 3 && r.bottom > s.top + 3 && r.top < s.bottom - 3)) under++; }
  const opp = [...document.querySelectorAll('.tw-opp:not([hidden]):not(.tw-out)')].filter(P => P.offsetHeight);
  for (const P of opp) for (const c of P.querySelectorAll('.tw-oppfield .tw-row > .tw-card')) { const r = R(c), s = R(P); if (r.left < s.left - 1 || r.right > s.right + 1 || r.bottom > s.bottom + 2) outside++; }
  // a row whose cards overlap reaches both ends of its zone
  let short = 0;
  for (const f of [my, ...opp.map(P => P.querySelector('.tw-oppfield'))]) for (const row of f.querySelectorAll('.tw-row.tw-squeezed:not(.tw-tight, .tw-two)')) {
    const k = [...row.children]; if (k.length < 3 || k.some(c => c.classList.contains('tw-attacking') || c.classList.contains('tw-hosting'))) continue;
    if (R(row).width - (k.at(-1).offsetLeft + k.at(-1).offsetWidth - k[0].offsetLeft) > 60) short++;
  }
  return { cre: q(my, 'cre')._cw, land: q(my, 'land')._cw, opp: Math.max(...opp.map(P => q(P, 'cre')._cw || 0)), under, outside, short };
});
await Promise.all(SIZES.map(async size => {
  const [w, h] = size.split('x').map(Number), least = LEAST[size] || [54, 36];
  for (const f of ['qa6-board4', 'bigboard', 'r14b-extreme']) {
    const { page: p, close } = await b.open(fakeServer(), { web: WEB });
    await p.setViewportSize({ width: w, height: h });
    await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=${f}`); await p.waitForSelector('.tw-table'); await sleep(1300);
    let first = null; const seen = {};
    for (const v of ['focus', 'split', 'all', 'split', 'focus']) {
      await p.locator(`.tw-viewsel [data-view=${v}]`).click(); await sleep(700);   // (cards glide to their place)
      const m = await measure(p), at = `${size} ${f} ${v}`; first ||= m;
      ok(`${at}: your cards keep their size`, m.cre === first.cre && m.land === first.land, [m, first]);
      ok(`${at}: the same view, the same sizes`, !seen[v] || seen[v] === m.opp, [seen[v], m.opp]); seen[v] = m.opp;
      ok(`${at}: big enough`, m.cre >= least[0] && m.land >= least[1], m);
      ok(`${at}: theirs never bigger than yours`, m.opp <= m.cre, m);
      ok(`${at}: every card in its place`, !m.outside && !m.under, m);
      ok(`${at}: a crowded row uses its room`, !m.short, m);
    }
    await close();
  }
}));
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
