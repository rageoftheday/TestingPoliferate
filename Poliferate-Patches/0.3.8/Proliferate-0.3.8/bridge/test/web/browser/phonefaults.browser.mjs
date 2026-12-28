// Faults friends met at the table from a phone's browser (Dec 25, 2026), each played again with made-up messages. No Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/phonefaults.browser.mjs     ENGINE=webkit: as an iPhone; WEB=<another copy's bridge/web>
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
let passed = 0, failed = 0;
const eq = (name, got, exp) => { if (JSON.stringify(got) === JSON.stringify(exp)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(exp)}`); };
const fixture = f => [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures', f + '.json'), 'utf8')));
const b = await browser(), o = await b.open(fakeServer(), { phone: true, web: process.env.WEB || path.join(root, 'bridge/web') }), p = o.page;
let made = []; await o.ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: made }));
const show = async (f, w, h) => { made = f; await p.setViewportSize({ width: w, height: h }); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-table'); await sleep(1500); };
const mid = id => p.evaluate(id => { const r = document.querySelector(`.tw-card[data-cid="${id}"] .tw-face`).getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + r.height / 2; return { x, y, own: document.elementFromPoint(x, y)?.closest('.tw-card')?.dataset.cid === String(id) }; }, id);
const tap = async id => { const q = await mid(id); await p.touchscreen.tap(q.x, q.y); await sleep(500); };

{ // 1. three attackers, one creature of yours, seven cards in hand: every attacker and your creature can be tapped, before and after the first block
  const f = structuredClone(fixture('block')), d = f[0], [me, op] = d.state.players, lands = l => l.filter(c => c.types.includes('Land')), att = [1303, 1304, 1305];
  d.state.players = [me, op]; me.battlefield = [me.battlefield.find(c => c.id === 1290), ...lands(me.battlefield)]; me.hand = me.hand.slice(0, 7);
  op.battlefield = [...op.battlefield.filter(c => att.includes(c.id)), ...lands(op.battlefield)]; d.options = d.options.filter(x => !x.card || x.card.id === 1290);
  for (const [w, h] of [[393, 659], [360, 640], [734, 343], [640, 360]]) {
    await show(f, w, h); const free = async () => { const l = []; for (const id of [...att, 1290]) l.push((await mid(id)).own); return l; };
    eq(`${w}x${h}: attackers and blocker can be tapped`, await free(), [true, true, true, true]);
    await tap(1304); await tap(1290);
    eq(`${w}x${h}: ... the block is set`, (await p.textContent('.tw-actions .tw-primary-btn')).trim(), 'Block (1)');
    eq(`${w}x${h}: ... and they still can be tapped`, await free(), [true, true, true, true]);
    await p.locator('.tw-btn-clear, .tw-dyn .tw-btn').last().tap(); await sleep(300);
    eq(`${w}x${h}: ... and it can be cleared`, (await p.textContent('.tw-actions .tw-primary-btn')).trim(), 'No blocks');
  }
}
{ // 2. the "..." menu of the table on its side: longer than the screen is high, every line can be reached
  for (const [w, h] of [[734, 343], [640, 300], [390, 700]]) {
    await show(fixture('priority'), w, h); await p.evaluate(() => { document.querySelector('.tw-topbtns .tw-b-more').click(); const m = document.querySelector('.tw-moremenu'), b = m.querySelector('button'); for (let i = 0; i < 4; i++) b.after(b.cloneNode(true)); }); await sleep(400);
    eq(`${w}x${h}: first and last line of the menu can be scrolled to`, await p.evaluate(() => { const m = document.querySelector('.tw-moremenu'), l = [...m.querySelectorAll('button')].filter(e => e.offsetWidth); m.scrollTop = 0; const a = l[0].getBoundingClientRect().top >= 0; m.scrollTop = 9e3; return [a, l.at(-1).getBoundingClientRect().bottom <= innerHeight]; }), [true, true]);
  }
}
{ // 3. which cards go to the bottom after a mulligan: big enough to know them, all seven in sight
  for (const [w, h] of [[393, 659], [734, 343], [360, 640], [640, 360]]) {
    await show(fixture('mulliganBottom'), w, h);
    const l = await p.evaluate(() => [...document.querySelectorAll('.tw-modal .tw-card')].filter(e => e.offsetWidth).map(e => e.getBoundingClientRect()).map(r => [r.width, r.left >= 0 && r.right <= innerWidth && r.bottom <= innerHeight]));
    eq(`${w}x${h}: seven cards of 64 px and more, all in sight`, [l.length, l.every(x => x[0] >= 63.5), l.every(x => x[1])], [7, true, true]);
  }
}
{ // 4. no connection for the pictures at first: they come once it is back, without the card having to move
  const DOT = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64'), headers = { 'access-control-allow-origin': '*' }; let api = true, pics = false;
  await o.ctx.route(/scryfall/, r => /api\.scry/.test(r.request().url()) ? api ? r.fulfill({ json: { lang: 'en', image_uris: { normal: 'https://cards.scryfall.io/normal/a.png' } }, headers }) : r.abort() : pics ? r.fulfill({ body: DOT, contentType: 'image/png', headers }) : r.abort());
  await show(fixture('priority'), 390, 700); await sleep(2500);
  const n = () => p.evaluate(() => [document.querySelectorAll('.tw-hand .tw-card.tw-has-img').length > 0, [...document.querySelectorAll('.tw-hand .tw-card')].every(e => e.classList.contains('tw-has-img'))]);
  eq('no pictures while the connection is away', await n(), [false, false]);
  pics = true; for (let i = 0; i < 24 && !(await n())[1]; i++) await sleep(1000);
  eq('... all of them when it is back', await n(), [true, true]);
}
eq('no page error', b.errors.slice(0, 3), []);
await b.close();
console.log(`phonefaults  ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
