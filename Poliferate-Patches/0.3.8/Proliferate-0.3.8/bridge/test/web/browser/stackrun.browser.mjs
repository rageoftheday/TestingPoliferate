// A pile of the same trigger is one entry with its number (2,762 Scute Swarms).  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/stackrun.browser.mjs      WEB=<another copy's bridge/web>; SHOTS=<folder> keeps pictures; exit code 0 = passed
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const LAND = 'Landfall — Whenever a land you control enters, create a 1/1 green Insect creature token. If you control six or more lands, create a token that\'s a copy of Scute Swarm instead.';
const base = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/qa-bighand.json'), 'utf8')))[0];
const src = (id, name) => ({ id, name, types: ['Creature'], subtypes: ['Insect'], colors: ['G'], power: 1, toughness: 1, basePower: 1, baseToughness: 1, damage: 0 });
/** `n` Scute Swarm triggers (ids go down as they resolve), a Soul Warden trigger and a spell of the opponent's under them. */
function step(n, seq, targets) {
  const m = structuredClone(base), me = m.state.you, foe = m.state.players.find(p => p.name !== me).name;
  m.seq = seq; m.log = [];
  m.state.stack = [];
  for (let i = n; i > 0; i--) m.state.stack.push({ id: 90000 + i, text: LAND, source: src(70000 + i, 'Scute Swarm'), controller: me, spell: false, ...(targets ? { targetPlayers: [foe] } : {}) });
  m.state.stack.push({ id: 80001, text: 'You gain 1 life.', source: src(60001, 'Soul Warden'), controller: me, spell: false }, { id: 80000, text: 'Draw two cards.', source: { ...src(60000, 'Divination'), types: ['Sorcery'] }, controller: foe, spell: true });
  return m;
}
const b = await browser(), jobs = [];
const open = async (steps, size, touch) => {
  const o = await b.open(fakeServer(), { web: WEB });
  await o.page.setViewportSize(size);
  await o.ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: steps }));
  await o.page.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&steps=reply`); await o.page.waitForSelector('.tw-sitem'); await sleep(700);
  return o;
};
const look = p => p.evaluate(() => [[...document.querySelectorAll('.tw-stack-list > .tw-sitem')].map(e => e.querySelector('.tw-sitem-n')?.textContent || (e.querySelector('.tw-card')?._card?.name ?? '?')), document.querySelector('.tw-stack-n').textContent]);
for (const [width, height] of [[1920, 1080], [1366, 768]]) jobs.push(async () => {
  const { page: p, close } = await open([step(2762, 1), step(2761, 2), step(40, 3), step(3, 4)], { width, height });
  eq(`${width}: 2,762 triggers are one entry, what waits behind them is in sight`, await look(p), [['×2,762', 'Soul Warden', 'Divination'], '2,764']);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `run-${width}.png`) });
  await p.evaluate(() => { window.__run = document.querySelector('.tw-srun'); });
  const ms = [];
  for (const want of [['×2,761', '2,763'], ['×40', '42']]) {
    await sleep(700);   // one press never answers two questions
    const t = Date.now(); await p.keyboard.press('Space');
    await p.waitForFunction(w => document.querySelector('.tw-stack-n').textContent === w, want[1], { timeout: 8000 }); ms.push(Date.now() - t);
    eq(`${width}: then ${want[0]}, in the same entry`, [(await look(p))[0][0], await p.evaluate(() => document.querySelector('.tw-srun') === window.__run)], [want[0], true]);
  }
  await sleep(700); await p.keyboard.press('Space'); await p.waitForFunction(() => document.querySelector('.tw-stack-n').textContent === '5'); 
  eq(`${width}: three are shown one by one`, (await look(p))[0], ['Scute Swarm', 'Scute Swarm', 'Scute Swarm', 'Soul Warden', 'Divination']);
  console.log(`     ${width}: next states drawn after ${ms.join(' and ')} ms`);
  await close();
});
jobs.push(async () => {
  const { page: p, close } = await open([step(12, 1, true)], { width: 1366, height: 768 });
  eq('triggers with targets stay apart', (await look(p))[0].length, 14);
  await close();
});
jobs.push(async () => {   // Strionic Resonator: each trigger can be chosen
  const m = step(6, 1), s = m.state.stack;
  Object.assign(m, { kind: 'target', prompt: 'Strionic Resonator - Select target triggered ability you control', min: 1, max: 1, options: s.slice(0, 7).map((x, i) => ({ id: i, label: x.text, stackId: x.id, stackItem: true, card: x.source })) });
  const { page: p, close } = await open([m], { width: 1366, height: 768 });
  eq('while one of them is to be chosen each is on its own', (await look(p))[0].length, 8);
  await close();
});
await Promise.all(jobs.map(async j => { try { await j(); } catch (e) { failed++; console.log(`FAIL stopped: ${e && e.message || e}`); } }));
eq('no page errors', b.errors, []);
await b.close();
console.log(failed ? `${failed} FAILED, ${passed} passed` : `ALL ${passed} PASSED`);
process.exitCode = failed || !passed ? 1 : 0;
