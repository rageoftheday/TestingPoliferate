// Pause, Next and Back on a watched game, on the real table page with a made-up server: no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/pace.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> saves pictures
// Back shows the table as it was, view only: nothing is sent, logged, counted or heard; the game speaking, Play or a new game bring the live
// board back; Next goes forward again and at the newest moment asks the server for one more thing.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const copy = x => JSON.parse(JSON.stringify(x));
const board = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/bigboard.json'), 'utf8')))[0].state;

/** A short story in states: turn 9, a land, Toxic Deluge cast, it resolves (all creatures die a moment later), turn 10. */
function story(watch) {
  const base = Object.assign(copy(board), { phase: 'MAIN1', combat: [], stack: [], turn: 8, activePlayer: 'Player 2', priorityPlayer: 'Player 2' }, watch);
  const creature = c => (c.types || []).includes('Creature'), at = (f, s) => { const n = copy(s); f(n); return n; };
  const p3 = s => s.players.find(p => p.name === 'Player 3');
  const land = { id: 9100, name: 'Swamp', types: ['Land'], subtypes: ['Swamp'], colors: [], produces: ['B'], tapped: false };
  const deluge = { id: 9101, name: 'Toxic Deluge', types: ['Sorcery'], subtypes: [], colors: ['B'], manaCost: '{2}{B}', manaValue: 3, text: 'As an additional cost to cast this spell, pay X life.\nAll creatures get -X/-X until end of turn.' };
  const s1 = at(s => { s.turn = 9; s.activePlayer = s.priorityPlayer = 'Player 3'; s.phase = 'UPKEEP'; }, base);
  const s2 = at(s => { s.phase = 'MAIN1'; p3(s).battlefield.push(land); }, s1);
  const s3 = at(s => { s.stack = [{ id: 77, controller: 'Player 3', spell: true, source: deluge, text: 'All creatures get -X/-X until end of turn.' }]; p3(s).life -= 6; }, s2);
  const s4 = at(s => { s.stack = []; p3(s).graveyard = [...(p3(s).graveyard || []), deluge]; }, s3);
  const s5 = at(s => { for (const p of s.players) p.battlefield = p.battlefield.filter(c => !creature(c)); }, s4);
  const s6 = at(s => { s.turn = 10; s.activePlayer = s.priorityPlayer = 'Player 4'; s.phase = 'UPKEEP'; }, s5);
  const died = s4.players.flatMap(p => p.battlefield.filter(creature)).slice(0, 5).map(c => c.name);
  return [
    [{ type: 'update', event: 'TurnBegan', turn: 9, log: ['Turn: Turn 9 (Player 3)'], state: s1 }],
    [{ type: 'update', event: 'LandPlayed', turn: 9, player: 'Player 3', name: 'Swamp', card: 9100, log: ['Land: Player 3 played Swamp'], state: s2 }],
    [{ type: 'update', event: 'SpellAbilityCast', turn: 9, player: 'Player 3', name: 'Toxic Deluge', card: 9101, spell: true, log: ['Add To Stack: Player 3 cast Toxic Deluge'], state: s3 }],
    [{ type: 'update', event: 'SpellResolved', turn: 9, log: ['Resolve Stack: Toxic Deluge - All creatures get -6/-6 until end of turn.'], state: s4 },
      ...died.map((name, i) => ({ type: 'update', event: 'CreatureDied', turn: 9, name, card: 1, log: [], ...(i === died.length - 1 ? { state: s5 } : {}) }))],
    [{ type: 'update', event: 'TurnBegan', turn: 10, log: ['Turn: Turn 10 (Player 4)'], state: s6 }],
  ];
}
const watching = (paused, steps = 0) => ({ watch: { seat: 'You', paused, speed: 'smart', showHands: false, ...(steps === null ? {} : { steps }) } });

const b = await browser();
const VIEWS = [['1366x768', 1366, 768, false], ['1920x1080', 1920, 1080, false], ['390x844', 390, 844, true], ['844x390', 844, 390, true]];
async function table(first, phone, w, h) {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone, state: { 'tw.watch': '{"speed":"smart"}' } });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [first] }));
  await p.setViewportSize({ width: w, height: h });
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-playgrp'); await sleep(900);
  const t = {
    p, close,
    emit: async (...ms) => { for (const m of ms) await p.evaluate(m => window.__sock.emit(m), m); await sleep(350); },
    look: () => p.evaluate(() => {
      const v = s => { const e = document.querySelector('.tw-playgrp ' + s); return !!e && e.offsetWidth > 0; }, T = s => (document.querySelector(s)?.textContent || '').replace(/\s+/g, ' ').trim();
      return { back: v('.tw-back'), next: v('.tw-next'), chip: document.querySelector('.tw-pausedchip')?.hidden ? '' : T('.tw-pausedchip'),
        turn: window.__table?.ctx?.state?.turn, creatures: document.querySelectorAll('.tw-oppfield [data-row=cre] > .tw-card, .tw-myfield [data-row=cre] > .tw-card').length > 0, stack: document.querySelectorAll('.tw-stack-list .tw-sitem').length };
    }),
    turn: () => p.evaluate(() => document.querySelector('.tw-turn-num').textContent.trim()),
    press: async s => { await p.locator('.tw-playgrp ' + s).click(); await sleep(250); },
    key: async k => { await p.keyboard.press(k); await sleep(250); },
    sent: () => p.evaluate(() => window.__sock.sent.filter(m => m.type !== 'lookup' && m.type !== 'join')),
    logs: () => p.evaluate(() => document.querySelectorAll('.tw-log li, .tw-log-line, .tw-loglist > *').length),
    shot: async n => { if (SHOTS) await p.screenshot({ path: path.join(SHOTS, n + '.png') }); },
  };
  return t;
}
const started = w => ({ type: 'update', event: 'TurnPhase', turn: 8, log: [], state: Object.assign(copy(board), { phase: 'MAIN1', combat: [], stack: [], turn: 8, activePlayer: 'Player 2', priorityPlayer: 'Player 2' }, w) });
const pausedAt = (s, steps = 0) => ({ type: 'update', event: 'WatchSettings', turn: s.turn, log: [], state: Object.assign(copy(s), watching(true, steps)) });

for (const [at, w, h, phone] of VIEWS) {
  const t = await table(started(watching(false)), phone, w, h), run = story(watching(false)), end = run.at(-1)[0].state;
  await t.shot(`${at}-playing`);
  eq(`${at}: playing: no Back, no Next`, [(await t.look()).back, (await t.look()).next], [false, false]);
  for (const ms of run) await t.emit(...ms);
  await t.press('.tw-pp'); await t.emit(pausedAt(end)); await sleep(2600);
  let l = await t.look();
  eq(`${at}: paused: Back and Next are there, the chip says the last thing`, [l.back, l.next, l.chip], [true, true, 'PausedTurn 10 — Player 4']);
  await t.shot(`${at}-paused`);
  const fit = await t.p.evaluate(() => { const g = document.querySelector('.tw-playgrp').getBoundingClientRect(), k = [...document.querySelectorAll('.tw-topbtns > *')].filter(e => e.offsetWidth).map(e => e.getBoundingClientRect()), c = document.querySelector('.tw-pc-in').getBoundingClientRect(), n = document.querySelector('.tw-turn').getBoundingClientRect();
    return { in: k.every(r => r.left >= 0 && r.right <= innerWidth + 1), chip: c.width > 60 && (c.right <= g.left + 1 || c.top > g.bottom) && c.left >= 0 && c.right <= innerWidth, turn: n.right <= Math.min(g.left, c.left) + 1 || c.top >= n.bottom - 1 }; });
  eq(`${at}: everything fits in the top bar`, [fit.in, fit.chip], [true, true]);
  await t.p.evaluate(() => { window.__heard = 0; for (const k of ['AudioBufferSourceNode', 'OscillatorNode']) { const P = window[k]?.prototype, s = P?.start; if (s) P.start = function (...a) { window.__heard++; return s.apply(this, a); }; } });
  const sent0 = (await t.sent()).length, logs0 = await t.logs();
  await t.press('.tw-back'); l = await t.look();
  eq(`${at}: 1 back: the wipe has resolved, the board is empty`, [l.chip.replace(/\d+ creatures/, 'n creatures'), l.creatures, l.stack, await t.turn()], ['1 backToxic Deluge resolves — n creatures die', false, 0, 'Turn 9']);
  await t.press('.tw-back'); l = await t.look();
  eq(`${at}: 2 back: the spell on the stack, the creatures still there`, [l.chip, l.creatures, l.stack], ['2 backPlayer 3 casts Toxic Deluge', true, 1]);
  await t.shot(`${at}-back`);
  await t.press('.tw-back');
  eq(`${at}: 3 back`, [(await t.look()).chip, (await t.look()).stack], ['3 backPlayer 3 plays Swamp', 0]);
  await t.press('.tw-next');
  eq(`${at}: Next goes forward again`, [(await t.look()).chip, (await t.look()).stack], ['2 backPlayer 3 casts Toxic Deluge', 1]);
  // (4 presses: the table's own click sound for each button, nothing of the old boards)
  eq(`${at}: looking back sends, logs and plays nothing`, [(await t.sent()).length - sent0, (await t.logs()) - logs0, (await t.p.evaluate(() => window.__heard)) > 4], [0, 0, false]);
  eq(`${at}: an answer on an old board is not sent`, await t.p.evaluate(() => { const n = window.__sock.sent.length; window.__table.send({ seq: 3, choose: [0] }); return [window.__sock.sent.length - n, document.querySelector('.tw-pausedchip b').textContent]; }), [0, '2 back']);
  // the game speaks: its board
  await t.emit(pausedAt(end)); l = await t.look();
  eq(`${at}: a message from the game brings its board back`, [l.chip, l.creatures, await t.turn()], ['PausedTurn 10 — Player 4', false, 'Turn 10']);
  // Next at the newest moment asks for one more thing, once a press
  await t.press('.tw-next');
  eq(`${at}: Next asks the server`, (await t.sent()).slice(sent0), [{ type: 'settings', smartStops: { watch: { step: true } } }]);
  const s7 = Object.assign(copy(end), watching(true), { phase: 'MAIN1' });
  await t.emit({ type: 'update', event: 'LandPlayed', turn: 10, player: 'Player 4', name: 'Island', card: 1, log: [], state: s7 });
  eq(`${at}: and the chip says what happened`, (await t.look()).chip, 'PausedPlayer 4 plays Island');
  // Play from an old moment
  await t.press('.tw-back'); await t.press('.tw-back'); await t.press('.tw-pp'); l = await t.look();
  eq(`${at}: Play returns to the game`, [l.chip, l.back, l.next, l.creatures, await t.turn(), (await t.sent()).at(-1).smartStops.watch.paused], ['', false, false, false, 'Turn 10', false]);
  if (!phone) {
    await t.key('p'); await t.key('b'); eq(`${at}: B goes back`, /^1 back/.test((await t.look()).chip), true);
    await t.key('n'); eq(`${at}: N comes forward`, /^Paused/.test((await t.look()).chip), true);
    const n = (await t.sent()).length; await t.key('n'); eq(`${at}: N at the newest moment is Next`, (await t.sent()).slice(n).map(m => m.smartStops?.watch?.step), [true]);
    await t.key('l'); const n2 = (await t.sent()).length; await t.p.evaluate(() => { document.querySelector('.tw-settings').hidden = false; }); await t.key('n'); eq(`${at}: not behind an open window`, (await t.sent()).length, n2);
    await t.p.evaluate(() => { document.querySelector('.tw-settings').hidden = true; });
  }
  await t.close();
}
{ // an older server never says "steps": no Next; Back is the page's own
  const t = await table(started(watching(false, null)), false, 1366, 768), run = story(watching(false, null));
  for (const ms of run) await t.emit(...ms);
  await t.press('.tw-pp'); await t.emit(pausedAt(run.at(-1)[0].state, null));
  const l = await t.look(); eq('an older server: Back, no Next', [l.back, l.next], [true, false]);
  await t.close();
}
{ // a game you play, paused by you: Next, never Back; none while a question is open; the old limits of memory
  const me = { ...started({}), state: Object.assign(copy(board), { phase: 'MAIN1', combat: [], stack: [], turn: 8, activePlayer: 'Player 2', priorityPlayer: 'Player 2' }) };
  const t = await table(me, false, 1366, 768);
  await t.press('.tw-pp'); await t.emit({ type: 'pause', paused: true, steps: 0, by: 'You' });
  let l = await t.look(); eq('your own game: Next, no Back', [l.back, l.next, l.chip], [false, true, 'PausedP to play']);
  await t.shot('1366x768-own-paused');
  const n = (await t.sent()).length; await t.key('n');
  eq('your own game: what Next sends', (await t.sent()).slice(n), [{ type: 'settings', smartStops: { step: true } }]);
  await t.emit({ type: 'update', event: 'SpellAbilityCast', turn: 8, player: 'Player 2', name: 'Shock', card: 5, spell: true, log: [], state: { ...copy(me.state), pause: { paused: true, steps: 0, by: 'You' } } });
  eq('your own game: the chip says what happened', (await t.look()).chip, 'PausedPlayer 2 casts Shock');
  const q = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/bigboard.json'), 'utf8')))[0];
  await t.emit({ ...q, state: { ...q.state, pause: { paused: true, steps: 0, by: 'You' } } });
  eq('your own game: a question is open: no Next', (await t.look()).next, false);
  await t.close();
}
{ // many moments: at most 60 back, and fewer when the boards are heavy
  const t = await table(started(watching(true)), false, 1366, 768);
  const size = await t.p.evaluate(async () => {
    const { createLookback, MOST } = await import('/app/table/lookback.js'); const out = [];
    for (const heavy of [1000, 2e6]) { const l = createLookback({ keep: () => true, show() {}, live() {}, onChange() {} }); for (let i = 0; i < 200; i++) { const s = { turn: i }; l.sized(s, heavy); l.said({ event: 'TurnBegan' }, 'x', s); l.drawn(s); } out.push(l.size.moments); l.reset(); out.push(l.size.moments); }
    return [MOST, ...out];
  });
  eq('60 moments back, fewer of a heavy board', size, [60, 61, 0, 8, 0]);
  await t.close();
}
for (const [what, state, want, w] of [   // 0.3.6: the four speeds; Smart for whoever never chose
  ['a new player', {}, 'smart'], ['saved settings without a speed', { 'play.settings': '{"stops":{"stopWhenAttacked":true}}' }, 'smart'],
  ['a saved Normal', { 'play.settings': '{"stops":{"oppPace":"normal"}}' }, 'normal'], ['a saved Relaxed', { 'play.settings': '{"stops":{"oppPace":"relaxed"}}' }, 'slow'], ['a saved Fast', { 'play.settings': '{"stops":{"oppPace":"fast"}}' }, 'fast'],
  ['Watch the AI, new', {}, 'smart', true], ['Watch the AI, a saved Normal', { 'tw.watch': '{"speed":"normal"}' }, 'normal', true],
]) {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone: false, state });
  const first = started(w ? { watch: { seat: 'You', paused: false, steps: 0, showHands: false } } : {});
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [first] }));
  await p.setViewportSize({ width: 1366, height: 768 }); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-playgrp'); await sleep(700);
  const now = () => p.evaluate(() => [document.querySelector('.tw-playgrp [data-speed].tw-on')?.dataset.speed, [...document.querySelectorAll('.tw-playgrp [data-speed]')].map(e => e.textContent).join(' ')]);
  eq(`speed: ${what}`, await now(), [want, 'Smart Slow Normal Fast']);
  if (what === 'a new player') {
    eq('Smart says what it does', await p.locator('[data-speed=smart]').getAttribute('title'), "Smart: quick when it doesn't concern you, slower for big plays and attacks on you");
    const k = await p.evaluate(() => window.__sock.sent.length); await p.locator('[data-speed=slow]').click(); await p.locator('[data-speed=smart]').click(); await sleep(200);
    eq('the server hears smart', (await p.evaluate(k => window.__sock.sent.slice(k), k)).map(m => m.smartStops?.oppPace).filter(Boolean), ['relaxed', 'smart']);
  }
  if (want === 'smart') {   // the table's Settings: the same four
    await p.keyboard.press('s'); await sleep(400); await p.locator('#tw-tab-playing').click(); await sleep(100);
    eq(`${what}: Settings`, await p.evaluate(() => { const s = document.querySelector('.tw-pace'); return [[...s.options].map(o => o.text).join(' '), s.selectedOptions[0].text]; }), ['Smart Slow Normal Fast', 'Smart']);
    if (w) { const k = await p.evaluate(() => window.__sock.sent.length); await p.locator('.tw-pace').selectOption('relaxed'); await sleep(200);
      eq('Settings set the watched game\'s speed', [(await p.evaluate(k => window.__sock.sent.slice(k), k)).at(-1)?.smartStops?.watch?.speed, (await now())[0]], ['slow', 'slow']); }
  }
  await close();
}
// 0.3.6 (owner: "I don't need a pause when I equip it to my commander"): the only legal target is picked at once; only what may hurt
// you or yours is lit up for a moment first
for (const [what, prompt, name, text, foe, quick] of [
  ['equip, your only creature', 'Equip - Select target creature you control', 'Swiftfoot Boots', 'Equipped creature has hexproof and haste.\nEquip {1}', false, true],
  ['their only creature', 'Murder - Select target creature', 'Murder', 'Destroy target creature.', true, true],
  ['your own creature, about to die', 'Murder - Select target creature', 'Murder', 'Destroy target creature.', false, false],
]) {
  const s = started({}).state, me = s.players.find(p => p.name === s.you), them = s.players.find(p => p.name !== s.you), src = { id: 9301, name, types: ['Artifact'], colors: [], text };
  const bear = { id: 9300, name: 'Grizzly Bears', types: ['Creature'], colors: ['G'], power: 2, toughness: 2, text: '', controller: (foe ? them : me).name };
  (foe ? them : me).battlefield.push(bear); s.turn = 8; s.activePlayer = s.priorityPlayer = s.you;
  const t = await table({ type: 'update', event: 'TurnPhase', turn: 8, log: [], state: s }, false, 1366, 768);
  await t.p.evaluate(m => { const at = performance.now(), S = window.__sock, send = S.send.bind(S); window.__took = null; S.send = x => { if (/"choose"/.test(typeof x === 'string' ? x : JSON.stringify(x))) window.__took ??= performance.now() - at; return send(x); }; S.emit(m); },
    { type: 'decision', seq: 501, kind: 'target', prompt, source: src, min: 1, max: 1, canCancel: true, options: [{ id: 0, label: `Grizzly Bears (${bear.controller}, #9300)`, card: bear }], state: s });
  await sleep(1500); const took = await t.p.evaluate(() => window.__took);
  eq(`${what}: ${quick ? 'picked at once' : 'shown first'} (${Math.round(took)} ms)`, took != null && (quick ? took < 250 : took > 700), true); await t.close();
}
// 0.3.6 (owner: "While you were away" came after one press of a button): "What just happened", and only when something did
for (const [what, wait, change, shown, first] of [
  ['asked again after 7 seconds of the same turn, an opponent cast something', 7000, s => s, false],
  ['... a turn went by', 7000, s => { s.turn++; }, true],
  ['... you lost life', 7000, s => { s.players.find(p => p.name === s.you).life -= 3; }, true],
  ['asked again after a second', 1000, s => { s.turn++; }, false],
  ['the first turn of the game went by', 7000, s => { s.turn++; }, true, true],   // no "since turn 0"
]) {
  const s = started({}).state, ask = (seq, state) => ({ type: 'decision', seq, kind: 'priority', prompt: 'Priority', min: 1, max: 1, options: [{ id: 0, label: 'Pass', button: 'pass' }], state });
  if (first) s.turn = 0;
  s.activePlayer = s.priorityPlayer = 'Player 2'; const t = await table({ type: 'update', event: 'TurnPhase', turn: 8, log: [], state: s }, false, 1366, 768); await t.emit(ask(501, s));
  await t.p.locator('.tw-primary-btn').first().click(); const from = Date.now();
  const n = copy(s); change(n); await t.emit({ type: 'update', event: 'SpellAbilityCast', turn: 8, player: 'Player 2', name: 'Sol Ring', card: 9400, spell: true, log: [], state: s });
  await sleep(Math.max(0, wait - (Date.now() - from))); await t.emit(ask(502, n));
  eq(`${what}: ${shown ? 'told' : 'nothing to tell'}`, await t.p.evaluate(() => { const e = document.querySelector('.tw-away'); return e.hidden ? '' : e.querySelector('header b').textContent; }), shown ? 'What just happened' : '');
  if (shown) eq(`${what}: since when`, await t.p.evaluate(() => document.querySelector('.tw-away header .tw-dim')?.textContent || ''), first || n.turn === s.turn ? '' : `· since turn ${s.turn}`); await t.close();
}
eq('no page errors', b.errors, []);
await b.close();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
