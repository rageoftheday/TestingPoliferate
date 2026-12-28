// The menu of a card with several ways to play it (fb-0300): all of it on screen at every text size, wherever the card is.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/menu.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> keeps pictures
// exit code 0 = every case passed. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };

/** A hand of 8 in which every card can be played in `ways` ways. */
function hand(ways) {
  const m = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/qa-bighand.json'), 'utf8'))), q = m[0], me = q.state.players.find(p => p.name === q.state.you), seed = me.hand;
  me.hand = Array.from({ length: 8 }, (_, i) => ({ ...seed[i % seed.length], id: 9000 + i }));
  q.options = [{ button: 'pass', id: 0, label: 'Pass' }];
  for (const c of me.hand) for (let w = 0; w < ways; w++) q.options.push({ card: c, zone: 'Hand', id: q.options.length, label: `Cast ${c.name} ${w}`, kindOf: 'spell', affordable: true, cost: '{1}{U}',
    ability: `Way ${w}`, ...(w ? { altCost: 'Way' + w, altCostText: `Pay ${w} life and exile a blue card from your hand` } : {}) });
  return m;
}
const b = await browser(), jobs = [];
for (const [width, height, phone] of [[1366, 768], [1920, 1080], [900, 620], [390, 844, true]]) for (const size of ['100', '115', '130']) for (const ways of [2, 9, 25]) jobs.push(async () => {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone: !!phone });
  await p.setViewportSize({ width, height });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: hand(ways) }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&steps=reply`); await sleep(1400);
  await p.evaluate(s => { if (s !== '100') document.documentElement.dataset.textSize = s; }, size); await sleep(200);
  if (!await p.evaluate(() => [...document.styleSheets].some(s => /a11y/.test(s.href || '')))) await p.addStyleTag({ url: '/app/common/a11y.css' });
  for (const i of [0, 7]) {
    const name = `${width}x${height}, text ${size} %, ${ways} ways, ${i ? 'last' : 'first'} card`;
    await p.waitForFunction(c => { const e = document.querySelector(c), r = e && e.getBoundingClientRect(), was = window.__at; window.__at = r && r.left + ' ' + r.top; return r && was === window.__at; }, `.tw-hand > .tw-card[data-cid="${9000 + i}"]`, { polling: 250, timeout: 15000 });   // dealt, and lying still
    const at = await p.evaluate(i => {   // a point where that card is in front; its options as the table opens them
      const e = document.querySelector(`.tw-hand > .tw-card[data-cid="${9000 + i}"]`); e.scrollIntoView({ inline: 'nearest' }); const r = e.getBoundingClientRect();
      for (let y = r.top + 8; y < Math.min(innerHeight, r.bottom); y += 5) for (let x = Math.max(2, r.left + 4); x < Math.min(innerWidth, r.right); x += 5) if (document.elementFromPoint(x, y)?.closest('.tw-card') === e) return { x, y };
      return null;
    }, i);
    await p.mouse.move(at.x, at.y); await sleep(150); await p.mouse.down(); await p.mouse.up(); await p.waitForSelector('.tw-menu:not([hidden]) button', { timeout: 5000 }).catch(() => { /* told below */ }); await sleep(300);   // a busy PC is slow to open it
    const look = () => p.evaluate(() => {
      const m = document.querySelector('.tw-menu'); if (!m || m.hidden) return 'no menu';
      const r = m.getBoundingClientRect(), t = document.querySelector('.tw-table').getBoundingClientRect(), out = [];
      if (r.left < t.left - 1) out.push('left'); if (r.top < t.top - 1) out.push('top'); if (r.right > t.right + 1) out.push('right'); if (r.bottom > t.bottom + 1) out.push('bottom');
      return out.length ? `off screen: ${out.join(', ')} (${[r.left, r.top, r.right, r.bottom].map(Math.round)} of ${Math.round(t.width)}x${Math.round(t.height)})` : `${m.querySelectorAll('button').length} ways on screen`;
    });
    let got = await look(); for (let i = 0; i < 12 && !/ways on screen/.test(got); i++) { await sleep(400); got = await look(); }   // it slides in: a busy PC draws 5 to 10 frames a second
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `menu-${width}-${size}-${ways}-${i}.png`) });
    eq(name, got, `${ways} ways on screen`);
    await p.keyboard.press('Escape'); await sleep(200);
  }
  await close();
});
await Promise.all(Array.from({ length: 6 }, async () => { while (jobs.length) { const j = jobs.shift(); try { await j(); } catch (e) { failed++; console.log(`FAIL stopped: ${e && e.message || e}`); } } }));
eq('no page errors', b.errors, []);
await b.close();
console.log(failed ? `${failed} FAILED, ${passed} passed` : `ALL ${passed} PASSED`);
process.exitCode = failed || !passed ? 1 : 0;
