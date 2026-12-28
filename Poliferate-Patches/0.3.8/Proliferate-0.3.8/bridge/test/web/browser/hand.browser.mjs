// A big hand (fb-0051, fb-0127, fb-0262): every card can be brought on screen, read and clicked, whatever the window.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/hand.browser.mjs [case ...]      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> keeps pictures
// exit code 0 = every case passed. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), only = process.argv.slice(2), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const fixture = f => [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures', f + '.json'), 'utf8')));

/** The question of a fixture with n cards in your hand, all playable; tray = cards you may play from your graveyard ("Playable now"). */
function hand(n, { from = 'qa-bighand', tray = 0, keep = false } = {}) {
  const m = fixture(from), q = m[0], me = q.state.players.find(p => p.name === q.state.you), seed = me.hand.length ? me.hand : fixture('qa-bighand')[0].state.players[0].hand;
  me.hand = Array.from({ length: n }, (_, i) => ({ ...seed[i % seed.length], id: 9000 + i }));
  const gy = Array.from({ length: tray }, (_, i) => ({ ...seed[i % seed.length], id: 9500 + i }));
  if (tray) me.graveyard = [...me.graveyard || [], ...gy];
  if (!keep) q.options = [{ button: 'pass', id: 0, label: 'Pass' }, ...[...me.hand.map(c => [c, 'Hand']), ...gy.map(c => [c, 'Graveyard'])].map(([c, zone], i) => ({ card: c, zone, ...(zone === 'Hand' ? {} : { playFrom: { zone, owner: q.state.you, mine: true, where: 'your graveyard', how: 'Flashback', untilKind: 'lasting' } }), ability: 'x', kindOf: 'spell', affordable: true, cost: '{1}', id: i + 1, label: `Cast ${c.name}` }))];
  return m;
}
/** Which of the hand's cards can't be brought on screen by the wheel and reached by the pointer; and which are cut off or covered then. */
async function lost(p, touch) {
  const box = await p.evaluate(() => { const r = document.querySelector('.tw-hand').getBoundingClientRect(); return { x: r.left + r.width / 2, y: r.top + r.height * .6 }; });
  const seen = new Set(), n = await p.locator('.tw-hand > .tw-card').count();
  const look = () => p.evaluate(() => [...document.querySelectorAll('.tw-hand > .tw-card')].filter(e => {
    // a strip of it 34 px wide and 60% of its height is on screen with nothing in front
    const r = e.getBoundingClientRect(); let own = 0;
    for (let x = Math.max(3, r.left); x < Math.min(innerWidth, r.right); x += 6) for (let y = Math.max(3, r.top); y < Math.min(innerHeight, r.bottom); y += 6) if (document.elementFromPoint(x, y)?.closest('.tw-card') === e) own += 36;
    return own >= 34 * e.offsetHeight * .6;
  }).map(e => Number(e.dataset.cid) - 9000));
  const away = async () => { await p.mouse.move(3, 3); await sleep(280); };   // (the card under the pointer lifts and covers its neighbours)
  const to = x => touch ? p.evaluate(x => { document.querySelector('.tw-hand').scrollLeft += x; }, x) : p.mouse.move(box.x, box.y).then(() => p.mouse.wheel(0, x));
  await to(-9000); await sleep(100); await away();
  for (let i = 0; i < 60; i++) {
    for (const c of await look()) seen.add(c);
    const at = await p.evaluate(() => document.querySelector('.tw-hand').scrollLeft); await to(120); await away();
    if (await p.evaluate(() => document.querySelector('.tw-hand').scrollLeft) === at) break;
  }
  for (const c of await look()) seen.add(c);
  return Array.from({ length: n }, (_, i) => i).filter(i => !seen.has(i));
}
/** A very large board takes up to 3 s to open (phone, several hundred permanents), in two or three steps: wait until the hand has not moved for 1.2 s, 15 s at most. */
async function settled(p) {
  for (let was = '', same = 0, i = 0; i < 75 && same < 6; i++) { const now = await p.evaluate(() => [...document.querySelectorAll('.tw-hand > .tw-card')].map(e => { const r = e.getBoundingClientRect(); return Math.round(r.left / 4) + ',' + Math.round(r.top / 4); }).join(' ')); same = now && now === was ? same + 1 : 0; was = now; await sleep(200); }
}
const SIZES = [['1366x768', 1366, 768], ['1920x1080', 1920, 1080], ['900x620', 900, 620], ['390x844', 390, 844, true], ['844x390', 844, 390, true]];
const cases = {};
for (const [name, width, height, phone] of SIZES) for (const [what, o] of Object.entries({ plain: {}, tray: { tray: 3 }, board: { from: 'r14b-extreme' }, attack: { from: 'r18a-goad', keep: true }, large: { large: true, log: true } }))
  cases[`${name} ${what}`] = async b => {
    const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone: !!phone, state: o.large ? { 'app.settings': '{"cardSize":"lg"}' } : {} });
    await p.setViewportSize({ width, height });
    let m; await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: m }));
    for (const n of [8, 12, 20, 30]) {
      m = hand(n, o); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&steps=reply&n=${n}`); await sleep(1000); await settled(p);
      if (o.log && !phone) { await p.locator('.tw-top button').filter({ hasText: 'Log' }).first().click(); await sleep(500); }
      const look = () => p.evaluate(() => [...document.querySelectorAll('.tw-hand > .tw-card')].map(e => Math.round(e.getBoundingClientRect().left / 4)).join()), at = [];
      for (let i = 0; i < 6; i++) { at.push(await look()); await sleep(70); }
      eq(`${name} ${what}: ${n} cards lie still`, new Set(at).size, 1);
      const l = await lost(p, phone);
      if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `hand-${name}-${what}-${n}.png`) });
      eq(`${name} ${what}: ${n} cards, none out of reach`, l, []);
    }
    await close();
  };

// keyboard, the buttons at the ends, and a finger on a phone
cases['1366x768 keys'] = async b => {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB }); await p.setViewportSize({ width: 1366, height: 768 });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: hand(30) })); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&steps=reply`); await sleep(1600);
  const right = () => p.evaluate(() => { const h = document.querySelector('.tw-hand'), b = document.querySelector('.tw-handnav-r'); return [Math.round(h.scrollWidth - h.clientWidth - h.scrollLeft) < 4, b.hidden]; });
  eq('30 cards: more to the right, said by a button', await right(), [false, false]);
  for (let i = 0; i < 20; i++) await p.keyboard.press('ArrowRight'); await sleep(300); eq('the right arrow key goes to the last card', await right(), [true, true]);
  for (let i = 0; i < 20; i++) await p.keyboard.press('ArrowLeft'); await sleep(300); eq('... the left one back', await p.evaluate(() => document.querySelector('.tw-hand').scrollLeft), 0);
  for (let i = 0; i < 6 && !(await right())[0]; i++) { await p.locator('.tw-handnav-r').click(); await sleep(700); } eq('the button too', await right(), [true, true]);
  await close();
};
for (const [name, width, height] of SIZES.filter(s => s[3])) cases[`${name} finger`] = async b => {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone: true }); await p.setViewportSize({ width, height });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: hand(30, { from: 'r14b-extreme' }) })); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&steps=reply`); await sleep(1600);
  const c = await ctx.newCDPSession(p), box = await p.evaluate(() => { const r = document.querySelector('.tw-hand').getBoundingClientRect(); return { l: r.left, w: r.width, y: r.top + r.height * .6 }; });
  const touch = (type, x) => c.send('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' ? [] : [{ x, y: box.y }] });
  for (let k = 0; k < 9; k++) { await touch('touchStart', box.l + box.w * .8); for (let i = 1; i <= 8; i++) { await touch('touchMove', box.l + box.w * (.8 - i * .08)); await sleep(16); } await touch('touchEnd'); await sleep(350); }
  eq(`${name}: a finger swipes to the last card`, await p.evaluate(() => { const h = document.querySelector('.tw-hand'); return Math.round(h.scrollWidth - h.clientWidth - h.scrollLeft) < 4; }), true);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `hand-${name}-finger.png`) });
  await close();
};

// a fresh Chrome for each case: after some ten cases in one its page fell over (c0000005, a fault in Chrome), whatever the copy
const errors = [];
{
  for (const [name, run] of Object.entries(cases)) {
    if (only.length && !only.some(o => name.includes(o))) continue;
    const b = await browser();
    try { await run(b); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${e && e.message || e}`); } finally { errors.push(...b.errors); await b.close(); }
  }
  eq('no page errors', errors, []);
}
console.log(failed ? `${failed} FAILED` : `ALL ${passed} PASSED`);
process.exitCode = failed || !passed ? 1 : 0;
