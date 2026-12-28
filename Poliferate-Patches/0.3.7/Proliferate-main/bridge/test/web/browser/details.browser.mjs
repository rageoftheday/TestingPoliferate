// The open Details panel keeps your place in the text while the game goes on (seen by Julian Neill): no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/details.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web');
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const b = await browser();
for (const phone of [false, true]) {
  const at = phone ? 'phone' : 'desktop', q = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/priority.json'), 'utf8')))[0];
  const long = (id, name) => ({ id, name, types: ['Creature'], text: Array.from({ length: 60 }, (_, i) => `Line ${i + 1}: this creature does one more thing.`).join('\n'), power: 2, toughness: 2, basePower: 2, baseToughness: 2, tapped: false });
  q.state.players[0].battlefield.push(long(9001, 'Wordy Bear'), long(9002, 'Wordy Wolf'));
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [q] }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-card[data-cid="9001"]'); await sleep(900);
  const open = id => p.evaluate(id => { const i = window.__table?.ctx?.inspect || window.__table?.inspect, e = document.querySelector(`.tw-card[data-cid="${id}"]`); if (i) i.openPin(e._card); else e.dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true, button: 2 })); }, id);
  const goOn = async n => { q.seq = (q.seq || 0) + 1; q.state.players[0].life = n; await p.evaluate(m => window.__sock.emit(m), q); await sleep(400); };
  const look = () => p.evaluate(() => { const e = document.querySelector('.tw-pin'), t = e.querySelector('.tw-pin-body'); return { open: !e.hidden, top: Math.round(t.scrollTop), room: t.scrollHeight > t.clientHeight + 300, sliding: e.getAnimations().length }; });
  await open(9001); await sleep(700);
  eq(`${at}: the panel opens at the top`, await look(), { open: true, top: 0, room: true, sliding: 0 });
  await p.evaluate(() => { document.querySelector('.tw-pin-body').scrollTop = 200; });
  await p.evaluate(() => { window.__slid = 0; document.querySelector('.tw-pin').addEventListener('animationstart', e => { if (e.target.matches('.tw-pin')) window.__slid++; }); });
  await goOn(33); await goOn(32);
  eq(`${at}: the game goes on: same place, no sliding in`, [(await look()).top, await p.evaluate(() => window.__slid)], [200, 0]);
  await open(9002); await sleep(500);
  eq(`${at}: another card starts at the top`, (await look()).top, 0);
  await close();
}
await b.close?.();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
