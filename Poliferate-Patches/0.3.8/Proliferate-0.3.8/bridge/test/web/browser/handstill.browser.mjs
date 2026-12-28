// A phone's table rests when nothing happens (0.3.8): with a full hand it was laid out anew without end, swipes stood still and Details opened by itself.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/handstill.browser.mjs [size ...]      WEB=<another copy's bridge/web>
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), only = process.argv.slice(2);
let passed = 0, failed = 0;
const ok = (name, yes, got) => { if (yes) passed++; else { failed++; console.log(`FAIL ${name}: ${JSON.stringify(got)}`); } };
const fixture = f => [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures', f + '.json'), 'utf8')));
function hand(n, from) {
  const m = fixture(from), q = m[0], me = q.state.players.find(p => p.name === q.state.you), seed = me.hand.length ? me.hand : fixture('qa-bighand')[0].state.players[0].hand;
  me.hand = Array.from({ length: n }, (_, i) => ({ ...seed[i % seed.length], id: 9000 + i }));
  q.options = [{ button: 'pass', id: 0, label: 'Pass' }, ...me.hand.map((c, i) => ({ card: c, zone: 'Hand', id: i + 1, label: c.name }))];
  return m;
}
const b = await browser();
for (const [w, h] of [[390, 844], [360, 640], [430, 932], [844, 390]]) {
  if (only.length && !only.includes(`${w}x${h}`)) continue;
  await Promise.all(['qa-bighand', 'r14b-extreme'].map(async from => {
    const { ctx, page: p, errors = [], close } = await b.open(fakeServer(), { web: WEB, phone: true });
    await p.setViewportSize({ width: w, height: h });
    let m; await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: m }));
    for (const n of [5, 7, 10, 13, 20, 30]) {
      m = hand(n, from); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&steps=reply&n=${n}`); await p.waitForSelector('.tw-hand > .tw-card', { timeout: 20000 });
      let c = 99;   // (a very big board opens in steps: it may take a while to come to rest, not for ever)
      for (let i = 0; i < 6 && c > 1; i++) { await sleep(500); c = await p.evaluate(() => new Promise(done => { let k = 0; const o = new MutationObserver(l => { k += l.length; }); o.observe(document.querySelector('.tw-table'), { attributes: true, attributeFilter: ['style'] }); setTimeout(() => { o.disconnect(); done(k); }, 500); })); }
      ok(`${w}x${h} ${from}: ${n} cards, the table rests`, c <= 1, c);
    }
    ok(`${w}x${h} ${from}: no page errors`, !errors.length, errors);
    await close();
  }));
}
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
