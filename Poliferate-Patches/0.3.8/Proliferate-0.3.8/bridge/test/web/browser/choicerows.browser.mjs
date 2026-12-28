// Windows with cards to choose from: six in a row where they fit, more in even rows (7 = 4 + 3, never 5 + 1), cards to order in the middle;
// six players in "All": no card outside its player's box or on the commander, and a crowded board's cards stay big enough to tell apart.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/choicerows.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy
// exit code 0 = every case passed. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), fixture = f => [].concat(JSON.parse(fs.readFileSync(path.join(root, `bridge/web/app/table/fixtures/${f}.json`), 'utf8')));
let passed = 0, failed = 0;
const ok = (name, good, got) => { if (good) passed++; else { failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}`); } };
/** The same question with n cards (more than were asked about: other ids, so each is a tile of its own, big ones with names). */
const asks = (f, n) => fixture(f).map(m => { const c = m.options.filter(o => o.card), rest = m.options.filter(o => !o.card); return { ...m, max: Math.min(m.max, n), options: [...Array.from({ length: n }, (_, i) => { const o = structuredClone(c[i % c.length]); if (n > c.length) { delete o.group; o.id = 9000 + i; o.card.id = 90000 + i; } return o; }), ...rest] }; });
/** A crowded board for six: the three opponents of the recorded one, and two of them again. */
const six = () => { const s = fixture('qa6-board4'); for (const m of s) if (m.state?.players) { const o = m.state.players; while (o.length < 6) { const c = o[1 + o.length % 3], n = o.length + 1; o.push(JSON.parse(JSON.stringify(c).replaceAll(`"${c.name}"`, `"Player ${n}"`).replace(/"id":(\d+)/g, (_, i) => `"id":${+i + 100000 * n}`))); } } return s; };

const b = await browser();
for (const [width, height] of [[1366, 700], [1536, 864], [1920, 1080], [2560, 1440]]) {
  const at = `${width}x${height}`, { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB });
  await p.setViewportSize({ width, height });
  let now = null; await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: now }));
  const show = async j => { now = j; await p.goto('about:blank'); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-table'); await sleep(1100); };
  const rows = sel => p.evaluate(sel => { const l = document.querySelector(sel), d = l.closest('.tw-dlg').getBoundingClientRect(), by = new Map(); for (const t of l.children) { const r = t.getBoundingClientRect(), y = Math.round(t.offsetTop / 8); (by.get(y) || by.set(y, []).get(y)).push(r); }
    return { n: [...by.values()].map(r => r.length), off: Math.max(...[...by.values()].map(r => Math.abs((r[0].left + r.at(-1).right) / 2 - (d.left + d.right) / 2))), in: d.left >= 0 && d.right <= innerWidth && l.scrollWidth <= l.clientWidth + 1 }; }, sel);
  for (const [n, want] of [[3, [3]], [6, [6]], [7, null], [9, null], [13, null]]) {
    await show(asks('select', n)); const r = await rows('.tw-dlg .tw-tiles');
    ok(`${at}: ${n} cards to choose from`, r.in && r.off < 6 && (want ? r.n.join() === want.join() : Math.max(...r.n) - Math.min(...r.n) <= 1 && r.n.reduce((a, c) => a + c) === n), r);
  }
  for (const n of [3, 7]) { await show(asks('libraryTop', n)); const r = await rows('.tw-dlg .tw-olist-cards'); ok(`${at}: ${n} cards to order stand in the middle`, r.in && r.off < 6 && Math.max(...r.n) - Math.min(...r.n) <= 1, r); }
  await show(six()); await p.click('.tw-viewsel [data-view=all]'); await sleep(1500);
  const s = await p.evaluate(() => { const bad = [], thin = []; let least = 999;
    for (const o of document.querySelectorAll('.tw-opp:not([hidden])')) { const P = o.getBoundingClientRect(), C = o.querySelector('.tw-opp-cmd').getBoundingClientRect(), rows = [...o.querySelectorAll('.tw-row')].filter(r => r.children.length);
      for (const r of rows) { const k = [...r.children].map(e => e.getBoundingClientRect()), name = `${o.querySelector('.tw-opp-name, .tw-name')?.textContent || ''} ${r.dataset.row}`;
        for (const q of k) { if (q.left < P.left || q.right > P.right || q.top < P.top || q.bottom > P.bottom) bad.push(name + ' outside'); if (q.right > C.left + 1 && q.left < C.right && q.top < C.bottom - 1 && q.bottom > C.top) bad.push(name + ' on the commander'); }
        if (/oth|land/.test(r.dataset.row)) { least = Math.min(least, ...k.map(q => Math.min(q.width, q.height))); k.slice(1).forEach((q, i) => { if (q.left - k[i].left < 6) thin.push(`${name} ${Math.round(q.left - k[i].left)}`); }); }
        for (const x of rows) if (x !== r && x.dataset.row !== 'pw' && r.dataset.row !== 'pw') { const y = [...x.children].map(e => e.getBoundingClientRect()); if (k.some(a => y.some(c => a.left < c.right - 2 && c.left < a.right - 2 && a.top < c.bottom - 3 && c.top < a.bottom - 3))) bad.push(`${name} on ${x.dataset.row}`); } } }
    return { bad: [...new Set(bad)], thin, least: Math.round(least) }; });
  ok(`${at}: six players, every card in its box`, !s.bad.length, s.bad); ok(`${at}: six players, lands and artifacts can be told apart`, s.least >= width / 50 && !s.thin.length, s);
  await close();
}
await b.close?.();
console.log(failed ? `${failed} FAILED, ${passed} passed` : `ALL ${passed} PASSED`); process.exit(failed ? 1 : 0);
