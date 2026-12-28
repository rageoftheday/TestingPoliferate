// The marks beside a player's name (experience, energy, the monarch...) say what they are: by mouse, keyboard and finger; no Java.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/marks.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> saves pictures; REAL=1 real card pictures
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS, TAG = process.env.TAG || 'after';
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const base = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/bigboard.json'), 'utf8')))[0].state;
const all = { monarch: true, initiative: true, dungeon: { name: 'Tomb of Annihilation', room: 'Trapped Entry' }, ring: { level: 2, tempted: 2 }, blessing: true, enduringStory: true, speed: 2, energy: 3, experience: 4, rad: 2, tickets: 1 };
const board = (status, more = {}) => { const s = JSON.parse(JSON.stringify(base)); Object.assign(s, { stack: [], phase: 'MAIN1', dayNight: 'day', activePlayer: 'Player 2' }); for (const p of s.players) Object.assign(p, { status: { ...status }, preventNext: 0, poison: 2 }, more); return s; };
const b = await browser();
const open = async (state, o = {}) => {
  const t = await b.open(fakeServer(), { web: WEB, ...o.open }), p = t.page;
  if (process.env.REAL) await t.ctx.route(/scryfall\.(com|io)/, r => r.continue());
  await t.ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [{ type: 'update', event: 'TurnBegan', turn: 3, log: [], state }] }));
  await p.setViewportSize(o.size || { width: 1920, height: 1080 });
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-table'); await sleep(process.env.REAL ? 7000 : 1300);
  return { ...t, p, tip: () => p.evaluate(() => { const e = document.querySelector('.tw-stat-tip.tw-on'); if (!e) return null; const r = e.getBoundingClientRect(); return r.left >= 0 && r.right <= innerWidth && r.top >= 0 && r.bottom <= innerHeight ? e.textContent : 'off the screen'; }) };
};
{ // the mouse: every mark, on your side, an opponent's side, their tab and the top bar
  const { p, tip, close } = await open(board(all, { preventNext: 3, lifeCant: ['gain'] }));
  for (const where of ['.tw-me-marks', '.tw-opp-marks', '.tw-otab-marks', '.tw-top']) {
    const seen = p.locator(`${where} .tw-mark:visible`), k = await seen.count(), bad = [];
    for (let i = 0; i < k; i++) {
      const r = await seen.nth(i).boundingBox(), label = await seen.nth(i).getAttribute('aria-label');
      const hit = await p.evaluate(([x, y]) => document.elementFromPoint(x, y)?.closest('.tw-mark')?.getAttribute('aria-label'), [r.x + r.width / 2, r.y + r.height / 2]);
      if (hit !== label) continue;   // (cut off by its box)
      await p.mouse.move(r.x + r.width / 2, r.y + r.height / 2, { steps: 3 }); await sleep(60);
      if (await tip() !== label) bad.push(label.slice(0, 30));
    }
    eq(`${where}: marks there`, k > 0, true); eq(`${where}: each says at once what it is`, bad, []);
  }
  await close();
}
{ // experience goes up while you read it, as in the report; then the keyboard
  const { p, tip, close } = await open(board({ experience: 4 }));
  for (const [who, q] of [['yours', '.tw-me-marks'], ["an opponent's", '.tw-opp-marks:visible']]) {
    await p.locator(`${q} .tw-mark-experience`).first().hover(); await sleep(150);
    eq(`${who}: experience`, await tip(), '4 experience counters: some cards grow stronger with them.');
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `E-${TAG}-${who === 'yours' ? 'you' : 'opponent'}.png`) });
    await p.evaluate(s => window.__sock.emit({ type: 'update', event: 'CounterAdded', turn: 3, log: [], state: s }), board({ experience: 5 })); await sleep(600);
    eq(`${who}: one more`, await tip(), '5 experience counters: some cards grow stronger with them.');
    await p.evaluate(s => window.__sock.emit({ type: 'update', event: 'CounterAdded', turn: 3, log: [], state: s }), board({ experience: 4 })); await sleep(400);
    await p.mouse.move(960, 640); await sleep(150); eq(`${who}: gone with the mouse`, await tip(), null);
  }
  let found = null;
  for (let i = 0; i < 80 && !found; i++) { await p.keyboard.press('Tab'); found = await p.evaluate(() => document.activeElement.closest('.tw-me-marks') ? document.activeElement.getAttribute('aria-label') : null); }
  eq('Tab: the same words', [found, await tip()], Array(2).fill('4 experience counters: some cards grow stronger with them.'));
  await p.keyboard.press('Tab'); eq('and gone with the next Tab', await tip() === found, false);
  await close();
}
for (const [w, h] of [[393, 852], [852, 393]]) { // a phone: a tap
  const { p, tip, close } = await open(board({ experience: 4, energy: 3 }), { size: { width: w, height: h }, open: { phone: true } });
  const at = async q => { const m = p.locator(q); for (let i = 0; i < await m.count(); i++) { const r = await m.nth(i).boundingBox(); if (r && await p.evaluate(([x, y]) => !!document.elementFromPoint(x, y)?.closest('.tw-mark-experience'), [r.x + r.width / 2, r.y + r.height / 2])) return r; } return null; };
  for (const [who, q, chip] of [["an opponent's", '.tw-opp-marks .tw-mark-experience', '.tw-otab[data-name="Player 2"]'], ['yours', '.tw-me-marks .tw-mark-experience', '.tw-me']]) {
    let r = await at(q); if (!r) { await p.locator(chip).first().tap({ position: { x: 14, y: 14 } }); await sleep(600); r = await at(q); }
    if (r) { await p.touchscreen.tap(r.x + r.width / 2, r.y + r.height / 2); await sleep(400); }
    eq(`${w}x${h}, a tap on ${who}`, [!!r, await tip()], [true, '4 experience counters: some cards grow stronger with them.']);
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `E-${TAG}-phone-${w}-${who === 'yours' ? 'you' : 'opponent'}.png`) });
    if (who !== 'yours') { const k = await p.locator('.tw-opp .tw-stat-bad[data-tip^="Poison"]:visible').first().boundingBox(); await p.touchscreen.tap(k.x + k.width / 2, k.y + k.height / 2); await sleep(300); eq(`${w}x${h}, a tap on their poison`, /^Poison counters on Player 2: 2\./.test(await tip() || ''), true); }
    await p.keyboard.press('Escape'); await sleep(300);
  }
  await close();
}
eq('no page errors', b.errors, []);
await b.close();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
