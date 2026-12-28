// Watch the AI: the stack and the box that says what the AI does never overlap, whatever is on the stack and however long the
// words are; no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/watchbox.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> saves pictures; REAL=1 real card pictures
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS, TAG = process.env.TAG || 'after';
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const table = (players, n) => {
  const s = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/bigboard.json'), 'utf8')))[0].state, opp = s.players.filter(x => x.name !== 'You');
  s.players = [s.players.find(x => x.name === 'You'), ...Array.from({ length: players - 1 }, (_, i) => opp[i] || Object.assign(JSON.parse(JSON.stringify(opp[0]).replace(/"id":(\d+)/g, (_, d) => `"id":${+d + (i + 1) * 100000}`)), { name: `Player ${i + 2}` }))];
  const src = [['Sauron, Lord of the Rings', 'Whenever a commander an opponent controls dies, the Ring tempts you.'], ['Counterspell', 'Counter target spell.'], ['Rhystic Study', 'Whenever an opponent casts a spell, you may draw a card unless that player pays {1}.']];
  return Object.assign(s, { watch: { paused: false, speed: 'normal', showHands: false }, phase: 'MAIN1', activePlayer: s.players[0].name, stack: Array.from({ length: n }, (_, i) => ({ id: 900 + i, spell: i % 3 === 1, controller: s.players[1 + i % (players - 1)].name, text: src[i % 3][1], card: { id: 7000 + i, name: src[i % 3][0], types: [i % 3 === 1 ? 'Instant' : 'Creature'], subtypes: [], colors: ['U'], manaCost: '{U}{U}' } })) });
};
const short = { kind: 'cast', caption: 'Casts Fellwar Stone', why: 'More mana for later' };
const mid = { kind: 'block', caption: 'Blocks Inferno Titan with Roaming Throne, Orc Army Token with Roaming Throne, The Balrog of Moria with Roaming Throne', why: 'A chump block, to save life' };
const long = { kind: 'attack', caption: 'Attacks ' + ['Ashling, Flame Dancer', 'Sakashima of a Thousand Faces', 'Kilo, Apogee Mind'].map(d => `${d} with Roaming Throne, Inferno Titan, Orc Army Token and The Balrog of Moria`).join('; '), why: 'Enough damage to finish two players this turn, and the blockers left at home still hold the ground' };
const b = await browser();
for (const [w, h, players, phone] of [[1366, 700, 4], [1920, 1080, 4], [1920, 1080, 2], [1920, 1080, 6], [1366, 700, 6], [2560, 1300, 3], [393, 852, 4, 1], [852, 393, 4, 1]]) for (const n of phone ? [3] : [1, 3, 12]) {
  if (n !== 3 && players !== 4) continue;
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, ctx: { viewport: { width: w, height: h }, ...(phone ? { hasTouch: true, isMobile: true } : {}) } });
  await p.setViewportSize({ width: w, height: h });
  if (process.env.REAL) await ctx.route(/scryfall\.(com|io)/, r => r.continue());
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [{ type: 'update', event: 'TurnBegan', turn: 3, log: [], state: table(players, n) }] }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-stack .tw-sitem'); await sleep(process.env.REAL ? 7000 : 800);
  const say = async m => { await p.evaluate(m => window.__sock.emit({ type: 'watch', player: 'You', turn: 3, ...m }), m); await sleep(350); };
  const look = () => p.evaluate(() => {
    const r = q => document.querySelector(q).getBoundingClientRect(), s = r('.tw-stack'), a = r('.tw-actions'), box = document.querySelector('.tw-wcap'), line = box.querySelector('.tw-wcap-line'), t = line.querySelector('.tw-wcap-t'), why = line.querySelector('small'), list = document.querySelector('.tw-stack-list'), first = r('.tw-stack .tw-sitem');
    const hit = (x, y) => x.left < y.right - 1 && x.right > y.left + 1 && x.top < y.bottom - 1 && x.bottom > y.top + 1;
    const cards = [...document.querySelectorAll('.tw-myfield .tw-card, .tw-hand .tw-card')].filter(c => hit(c.getBoundingClientRect(), a) || hit(c.getBoundingClientRect(), s)).length, B = box.getBoundingClientRect();
    const inside = q => { const x = r(q); return x.top >= a.top && x.bottom <= a.bottom && x.left >= a.left && x.right <= a.right; };
    return { overlap: hit(s, a), gap: Math.round(a.top - s.bottom), cards, words: t.scrollHeight <= t.clientHeight + 1 && t.scrollWidth <= t.clientWidth + 1 && why.getBoundingClientRect().bottom <= B.bottom + 1, first: first.top >= s.top && Math.min(first.bottom, s.bottom) - first.top > 34, wide: Math.abs(s.width - a.width) < 2, leave: inside('.tw-wleave') && inside('.tw-whands'), h: Math.round(a.height), lines: [...box.querySelectorAll('.tw-wcap-line')].filter(e => e.offsetHeight).length, list: list.scrollHeight > list.clientHeight ? getComputedStyle(list).overflowY : 'fits' };
  });
  const name = `${w}x${h}, ${players} players, ${n} on the stack${phone ? ', phone' : ''}: `, heights = [];
  for (const [k, m] of [['a short play', short], ['a block in three lines', mid], ['a very long attack', long], ['a short play again', short]]) {
    await say(m); const r = await look(); heights.push(r.h);
    eq(name + k + ': apart', r.overlap, false); eq(name + k + ': Leave and Show all hands there', r.leave, true); eq(name + k + ': at most the play before it on a phone', !phone || r.lines <= 2, true);
    if (!phone) { eq(name + k + ': the newest stack entry in sight', r.first, true); eq(name + k + ': all its words and the reason', r.words, true); eq(name + k + ': no card under them', r.cards, 0); eq(name + k + ': one column', r.wide && r.gap >= 4 && r.gap <= 8, true); }
    if (SHOTS && (k === 'a short play again' || k === 'a very long attack')) await p.screenshot({ path: path.join(SHOTS, `D-${TAG}-${w}x${h}-${players}p-${n}${k === 'a very long attack' ? '-long' : ''}.png`) });
  }
  if (!phone) eq(name + 'the same height for a short and a middle play, and back after a long one', [heights[1], heights[3]], [heights[0], heights[0]]);
  if (w === 1920) eq(name + 'the earlier plays stay in sight', (await look()).lines, 4);
  if (w === 1920 && players === 4) {   // the owner's picture: once the box had been taller it stayed so, over the stack
    await p.evaluate(() => { document.querySelector('.tw-wcap').style.minHeight = '290px'; }); await sleep(300); await p.evaluate(() => { document.querySelector('.tw-wcap').style.minHeight = ''; }); await sleep(300); await say(mid);
    const r = await look(); eq(name + 'the box was tall for a moment: apart again, the usual height', [r.overlap, r.h], [false, heights[0]]);
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `D-${TAG}-owner-${n}.png`) });
    await p.setViewportSize({ width: w, height: 900 }); await sleep(700); eq(name + 'the window made lower: apart', (await look()).overlap, false);
  }
  await close();
}
eq('no page errors', b.errors, []);
await b.close();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
