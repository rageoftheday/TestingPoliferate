// Lists of cards with a big preview: walking the mouse down picks exactly the next card each time, and the preview stands beside the
// list, never on it; no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/listpreview.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> saves pictures
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, go, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const all15 = Array.from({ length: 15 }, (_, i) => i), names = 'ABCDEFGHIJKLMNOPQRST'.split('').map(l => `Card ${l}`);
const b = await browser();
for (const [w, h] of [[1366, 700], [1920, 1080], [2560, 1300]]) {
  // the Deck Lab's Cards tab, as stacks
  const { page: p, close } = await b.open(fakeServer({ decks: { 'Elves.txt': `Commander\n1 Kilo, Apogee Mind\nDeck\n${names.map(n => '1 ' + n).join('\n')}\n79 Forest` } }), { web: WEB, state: { 'stackwise.labCards': 'stacks' } });
  await p.setViewportSize({ width: w, height: h }); await go(p, '#/decks', 1000);
  await p.locator('.dtile[data-file="Elves.txt"] .dtile-main').click(); await sleep(1200);
  await p.click('[data-tab=cards]'); await sleep(500);
  await p.evaluate(() => { const g = [...document.querySelectorAll('.lc-group')].pop(); g.id = 'pile'; g.scrollIntoView({ block: 'start', behavior: 'instant' }); }); await sleep(900);
  const at = await p.evaluate(() => [...document.querySelectorAll('#pile .lc-card')].map(e => { const q = e.getBoundingClientRect(); return [q.left + q.width / 2, q.top + q.width * .1]; }));
  const look = () => p.evaluate(() => {
    const c = [...document.querySelectorAll('#pile .lc-card')], i = c.findIndex(e => e.matches(':hover') || e.contains(document.activeElement)), pv = document.querySelector('.preview.on'), q = pv?.getBoundingClientRect(), G = document.getElementById('pile').getBoundingClientRect();
    const lit = c.filter(e => /inset/.test(getComputedStyle(e, '::after').boxShadow));
    return { i, shows: pv?.querySelector('.card-img')?.dataset.card === c[i]?.cardShown.name, clear: !!q && (q.left >= G.right + 10 || q.right <= G.left - 10) && q.left >= 0 && q.right <= innerWidth && q.top >= 0 && q.bottom <= innerHeight, lit: lit.length === 1 && lit[0] === c[i], thin: lit[0] ? parseFloat(getComputedStyle(lit[0], '::after').height) <= (i === c.length - 1 ? 999 : c[1].getBoundingClientRect().top - c[0].getBoundingClientRect().top + 2) : false };
  });
  const seen = [];
  for (const i of all15) { if (at[i][1] > h - 4) break; await p.mouse.move(at[i][0], at[i][1], { steps: 4 }); await sleep(i ? 60 : 350); seen.push(await look()); }
  const n = seen.length, n0 = `stacks ${w}x${h}: `;
  eq(n0 + 'every card on the way is picked, in order', seen.map(x => x.i), all15.slice(0, n)); eq(n0 + `${n} cards walked`, n >= 10, true);
  eq(n0 + 'the preview shows each at once', seen.every(x => x.shows), true); eq(n0 + 'and stands beside the stack', seen.every(x => x.clear), true);
  eq(n0 + 'one thin line, around that card only', seen.every(x => x.lit && x.thin), true);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `list-${w}.png`) });
  await p.mouse.move(5, 5); await sleep(300);
  await p.evaluate(() => document.querySelector('#pile .lc-card .card-img').focus()); await p.keyboard.press('Shift'); await sleep(250);
  const first = await look(); await p.keyboard.press('Tab'); await p.keyboard.press('Tab'); await sleep(250); const second = await look();
  eq(n0 + 'the keyboard: the same', [first, second].map(x => [x.i, x.shows, x.clear, x.lit]), [[0, true, true, true], [1, true, true, true]]);
  await close();
  // in a game: a graveyard of 30
  const board = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/bigboard.json'), 'utf8')))[0].state, me = board.players.find(x => x.name === 'You');
  Object.assign(board, { stack: [], phase: 'MAIN1' }); me.graveyard = Array.from({ length: 30 }, (_, i) => ({ id: 8000 + i, name: `Dead ${i}`, types: ['Creature'], subtypes: [], colors: ['G'], manaCost: '{G}', text: 'When this creature dies, draw a card.' })); me.graveyardSize = 30;
  const t = await b.open(fakeServer(), { web: WEB }), q = t.page;
  await t.ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [{ type: 'update', event: 'TurnBegan', turn: 3, log: [], state: board }] }));
  await q.setViewportSize({ width: w, height: h }); await q.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await q.waitForSelector('.tw-table'); await sleep(1200);
  await q.evaluate(() => [...document.querySelectorAll('.tw-zone[data-zone=graveyard]')].pop().click()); await q.waitForSelector('.tw-viewer-box .tw-card'); await sleep(400);
  const walk = [];
  for (let i = 0; i < 15; i++) {
    const c = await q.evaluate(i => { const e = document.querySelectorAll('.tw-viewer-box .tw-card')[i], r = e.getBoundingClientRect(); return [r.left + r.width / 2, r.top + Math.min(r.height, 60) / 2]; }, i);
    await q.mouse.move(c[0], c[1], { steps: 3 }); await sleep(i ? 80 : 700);
    walk.push(await q.evaluate(i => { const all = [...document.querySelectorAll('.tw-viewer-box .tw-card')], pv = document.querySelector('.tw-preview'), a = pv.hidden ? null : pv.getBoundingClientRect(), e = all[i].getBoundingClientRect(), B = document.querySelector('.tw-viewer-box').getBoundingClientRect();
      const over = r => a && a.left < r.right && a.right > r.left && a.top < r.bottom && a.bottom > r.top;
      return { i: all.findIndex(x => x.matches(':hover')), shows: !!a && new RegExp(`Dead ${29 - i}(?!\\d)`).test(pv.textContent), card: !!over(e), list: !!over(B), out: !a || a.left < 0 || a.right > innerWidth || a.bottom > innerHeight }; }, i));
  }
  const g = `graveyard ${w}x${h}: `;
  eq(g + 'each card in order, shown', walk.map(x => x.shows ? x.i : -1), all15); eq(g + 'never on the card pointed at, never off the screen', walk.some(x => x.card || x.out), false);
  eq(g + 'beside the list', walk.some(x => x.list), false);
  if (SHOTS) await q.screenshot({ path: path.join(SHOTS, `graveyard-${w}.png`) });
  await t.close();
}
eq('no page errors', b.errors, []);
await b.close();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
