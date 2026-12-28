// fb-0396: a card with a billion +1/+1 counters: the label says it as short as the power badge does and stays on its card in a crowded row, the
// whole number is in the tooltip and the detail panel, which also say that numbers stop there. A power badge wider than its place in the row says 9.9K/9.9K.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/bigcounters.browser.mjs      SHOTS=<folder> keeps a picture
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const m = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/bigboard.json'), 'utf8'))).find(x => x.state), s = m.state, me = s.players.find(p => p.name === s.you) || s.players[0];
const N = [3, 9999, 12345, 2500000, 999999999, 1e9, 1e9], names = ['Hydra Omnivore', 'Primordial Hydra', 'Managorger Hydra', 'Mikaeus, the Unhallowed', 'Kalonian Hydra', 'Walking Ballista', 'Vorinclex, Monstrous Raider'];
s.combat = []; s.stack = [];
me.battlefield = me.battlefield.filter(c => c.types.includes('Land')).concat([...N, ...N].map((n, i) => ({ id: 7000 + i, name: names[i % 7], types: ['Creature'], controller: me.name, basePower: 0, baseToughness: 0, power: n, toughness: n, counters: { P1P1: n, ...(i === 6 ? { CHARGE: 40000 } : {}) } })));
const b = await browser(), { ctx, page: p, close } = await b.open(fakeServer(), {});
await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [{ type: 'decision', kind: 'priority', seq: 5, min: 1, max: 1, prompt: 'You have priority. Play something or pass.', options: [{ id: 0, label: 'Pass', button: 'ok' }], state: s }] }));
for (const [w, h] of [[1920, 1080], [1366, 768]]) {
  await p.setViewportSize({ width: w, height: h }); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-card[data-cid="7013"]'); await sleep(1200);
  const see = await p.evaluate(() => [0, 1, 2, 3, 4, 5, 6].map(i => { const c = document.querySelector(`.tw-card[data-cid="${7000 + i}"]`), l = c.querySelector('.tw-st-ctr i'), L = l.getBoundingClientRect(), C = c.getBoundingClientRect(); return [l.textContent, l.title, c.querySelector('.tw-st-pt').textContent, L.width < C.width, c.querySelector('.tw-st-pt').title]; }));
  eq(`${w}: the labels`, see.map(x => x[0]), ['+1/+1 ×3', '+1/+1 ×9,999', '+1/+1 ×12,345', '+1/+1 ×2.5M', '+1/+1 ×999.9M', '+1/+1 ×1B', '+1/+1 ×1B']);
  eq(`${w}: the crowded row's power badges`, see.map(x => x[2]), ['3/3', w === 1920 ? '9,999/9,999' : '9.9K/9.9K', '12.3K/12.3K', '2.5M/2.5M', '999M/999M', '1B/1B', '1B/1B']);
  eq(`${w}: ... and their whole numbers under the mouse`, [see[1][4], see[2][4], see[4][4]].map(x => x.split(': ')[1]), ['9,999/9,999', '12,345/12,345', '999,999,999/999,999,999']);
  eq(`${w}: no power badge over the next one`, await p.evaluate(() => { const B = [...document.querySelectorAll('.tw-myfield [data-row="cre"] .tw-st-pt')].map(e => e.getBoundingClientRect()); return B.slice(1).filter((x, i) => x.left < B[i].right - 1).length; }), 0);
  eq(`${w}: no label wider than its card`, see.map(x => x[3]), see.map(() => true));
  eq(`${w}: the whole number under the mouse`, [see[0][1], see[2][1], see[5][1]], ['+1/+1 counters', '12,345 +1/+1 counters', '1,000,000,000 +1/+1 counters. Numbers stop at 1 billion.']);
  if (process.env.SHOTS) await p.screenshot({ path: path.join(process.env.SHOTS, `bigcounters-${w}.png`) });
  for (const [id, stop] of [[7005, true], [7003, false]]) {
    await p.mouse.move(5, 5); await sleep(300); await p.locator(`.tw-card[data-cid="${id}"]`).first().hover({ position: { x: 12, y: 60 }, force: true }); await sleep(900);
    const t = await p.evaluate(() => [...document.querySelectorAll('.tw-ins-stats')].filter(e => e.offsetParent).map(e => e.parentElement.innerText).join(' '));
    eq(`${w}: the detail panel ${id}`, [t.includes(stop ? '+1/+1 counter ×1,000,000,000' : '+1/+1 counter ×2,500,000'), t.includes('Numbers stop at 1 billion.')], [true, stop]);
  }
}
// a row with room says the whole number, a crowded one the short one, and it goes back when there is room again
const four = structuredClone(s), mine = four.players.find(p => p.name === me.name); mine.battlefield = mine.battlefield.filter(c => !(c.id >= 7004 && c.id < 7100));
await ctx.unroute('**/fixtures/made-up.json'); await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [{ type: 'decision', kind: 'priority', seq: 5, min: 1, max: 1, prompt: 'You have priority. Play something or pass.', options: [{ id: 0, label: 'Pass', button: 'ok' }], state: four }] }));
await p.setViewportSize({ width: 1920, height: 1080 }); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-card[data-cid="7003"]'); await sleep(1200);
const four4 = () => p.evaluate(() => [1, 2, 3].map(i => document.querySelector(`.tw-card[data-cid="${7000 + i}"] .tw-st-pt`).textContent)), full = ['9,999/9,999', '12,345/12,345', '2.5M/2.5M'];
eq('a row with room: as it was', await four4(), full);
if (process.env.SHOTS) await p.screenshot({ path: path.join(process.env.SHOTS, 'bigcounters-room.png') });
await p.setViewportSize({ width: 1000, height: 560 }); await sleep(900); console.log('small window:', await four4());
await p.setViewportSize({ width: 1920, height: 1080 }); await sleep(900); eq('back to a big window: the whole numbers again', await four4(), full);
eq('rounded down', await p.evaluate(async () => { const { fmtNum, shortNum } = await import('/app/table/util.js'); return [999999, 1999999, 2e6, 1099999, 999999999, 1e9, -2590000, 123456789].map(n => fmtNum(n)).concat([999, 1000, 9999, 999999].map(n => shortNum(n)), shortNum(999999999, true), shortNum(12345, true)); }),
  ['999,999', '1.9M', '2M', '1M', '999.9M', '1B', '-2.5M', '123.4M', '999', '1K', '9.9K', '999.9K', '999M', '12.3K']);
eq('no page error', b.errors, []); await close(); await b.close(); console.log(`bigcounters  ${passed} passed, ${failed} failed`); process.exit(failed ? 1 : 0);
