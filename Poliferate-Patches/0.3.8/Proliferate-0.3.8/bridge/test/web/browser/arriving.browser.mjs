// A commander being cast lies on its player's board at once and is on the stack too, the same for yours and everybody else's; no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/arriving.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web');
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const copy = x => JSON.parse(JSON.stringify(x));
const board = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/bigboard.json'), 'utf8')))[0].state;
const base = Object.assign(copy(board), { phase: 'MAIN1', combat: [], stack: [], turn: 9 });
for (const p of base.players) { p.battlefield = p.battlefield.filter(c => !c.commander).slice(0, 14); p.hand = (p.hand || []).slice(0, 3); }
const seat = (s, who) => s.players.find(p => p.name === who), at = (f, s) => { const n = copy(s); f(n); return n; };
const cmdOf = who => seat(base, who).command.find(c => c.commander);
const up = (state, event, more = {}) => ({ type: 'update', event, turn: 9, log: [], state, ...more });
/** who casts a commander: on the stack, out of the command zone. */
const cast = (s, who, o = {}) => at(n => {
  const p = seat(n, who), c = Object.assign(copy(o.card || cmdOf(who)), { power: 3, toughness: 4, basePower: 3, baseToughness: 4 }, o.src);
  p.command = p.command.filter(x => x.id !== c.id); p.graveyard = (p.graveyard || []).filter(x => x.id !== c.id);
  const cm = p.commanders.find(x => x.id === c.id) || p.commanders[p.commanders.push({ id: c.id, name: c.name }) - 1]; Object.assign(cm, { zone: 'Stack', timesCast: 1, tax: 2 });
  n.activePlayer = n.priorityPlayer = who; n.stack.unshift({ id: o.sid || 500, controller: who, spell: true, source: c, text: c.name, ...o.item });
}, s);
const resolve = (s, who, id) => at(n => { const it = n.stack.find(x => x.source.id === id && x.spell); n.stack = n.stack.filter(x => x !== it); seat(n, who).battlefield.push({ ...it.source, tapped: false, summoningSick: true }); Object.assign(seat(n, who).commanders.find(c => c.id === id), { zone: 'Battlefield' }); }, s);
const goes = (s, who, id, zone, offStack) => at(n => { const it = n.stack.find(x => x.source.id === id && x.spell); n.stack = []; if (zone !== 'Library') (seat(n, who)[zone.toLowerCase()] ||= []).push(it.source); Object.assign(seat(n, who).commanders.find(c => c.id === id), { zone }, offStack && { offStack }); }, s);

const b = await browser();
async function table({ phone, w = 1600, h = 900, first = base, speed, entrance = 'short' } = {}) {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone, state: { 'app.settings': JSON.stringify({ cmdEntrance: entrance }) } });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [up(first, 'TurnBegan')] }));
  await p.setViewportSize({ width: w, height: h });
  const open = async () => { await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-table'); await sleep(1300); };
  await open();
  if (speed === 2) await p.locator('.tw-playgrp button', { hasText: 'Fast' }).click();
  if (speed === 0) { await p.click('.tw-b-settings'); await sleep(300); await p.evaluate(() => { const i = document.querySelector('.tw-instant'); (i.matches('input') ? i : i.querySelector('input')).click(); }); await p.click('.tw-b-settings'); await sleep(300); }
  return { p, close, ctx, open,
    emit: async (m, ms = 500) => { await p.evaluate(m => window.__sock.emit(m), m); await sleep(ms); },
    look: id => p.evaluate(id => {
      const all = [...document.querySelectorAll(`.tw-card[data-cid="${id}"]`)], on = all.filter(e => e.closest('.tw-row')), st = all.filter(e => e.closest('.tw-stack-list'));
      const r = on[0]?.getBoundingClientRect(), row = on[0]?.closest('.tw-opp')?.dataset.name || (on[0] ? 'You' : '');
      return { board: on.length ? row : '', copies: on.length, stack: st.length, at: r && [r.left, r.top, r.width].map(Math.round), see: on[0] ? +getComputedStyle(on[0]).opacity : 0,
        marks: on[0] ? ['tw-playable', 'tw-choosable', 'tw-tapped', 'tw-sick'].filter(c => on[0].classList.contains(c)) : [] };
    }, id),
    shown: () => p.evaluate(() => document.querySelectorAll('.tw-cfx').length),
    says: () => p.evaluate(() => [...document.querySelectorAll('.tw-toasts .tw-toast:not(.tw-out)')].map(e => e.textContent)) };
}
const brief = l => ({ board: l.board, stack: l.stack });

// yours and an opponent's, at every speed: on the board and on the stack; it resolves without a jump or a second entrance
for (const who of ['You', 'Player 2']) for (const speed of [undefined, 2, 0]) {
  const n = `${who}, animation speed ${speed ?? 1}: `, id = cmdOf(who).id, t = await table({ speed });
  const s1 = cast(base, who); await t.emit(up(s1, 'SpellAbilityCast', { player: who, name: cmdOf(who).name, card: id, spell: true }), 700);
  eq(n + 'on the board and on the stack', brief(await t.look(id)), { board: who, stack: 1 });
  eq(n + 'the entrance', await t.shown(), speed === 0 ? 0 : 1);
  await sleep(1700);
  const before = await t.look(id);
  eq(n + 'nothing to do with it yet, and not faded', [before.marks, before.see], [[], 1]);
  await t.emit(up(resolve(s1, who, id), 'SpellResolved'), 60);
  const after = await t.look(id);
  eq(n + 'resolved: one card at the same place', [after.at, after.copies, after.stack, await t.shown()], [before.at, 1, 0, 0]);
  await t.close();
}
// countered: it leaves the board, and one line says why, by whom and where it is
for (const [who, zone, off, want] of [
  ['You', 'Command', { what: 'countered', by: 'Counterspell', player: 'Player 3' }, 'Firesong and Sunspeaker was countered by Counterspell (Player 3). Back to the command zone. The next cast costs 2 mana more.'],
  ['Player 2', 'Command', { what: 'countered', by: 'Counterspell', player: 'You' }, 'Giada, Font of Hope was countered by Counterspell (you). Back to the command zone.'],
  ['Player 2', 'Exile', { what: 'exiled', by: 'Mindbreak Trap', player: 'Player 4' }, 'Giada, Font of Hope was exiled by Mindbreak Trap (Player 4). It is in exile now.'],
  ['Player 2', 'Hand', { what: 'returned', by: 'Remand', player: 'You' }, 'Giada, Font of Hope was sent back by Remand (you). Back to Player 2\u2019s hand.'],
  ['You', 'Graveyard', { what: 'noTarget' }, 'Firesong and Sunspeaker had no target left. It is in your graveyard now.'],
  ['You', 'Command', null, 'Firesong and Sunspeaker did not come into play. Back to the command zone. The next cast costs 2 mana more.'],
]) {
  const id = cmdOf(who).id, t = await table(), s1 = cast(base, who);
  await t.emit(up(s1, 'SpellAbilityCast', { player: who, card: id, spell: true }), 1700);
  const s2 = goes(s1, who, id, zone === 'Command' ? 'Graveyard' : zone, off);
  await t.emit(up(s2, 'SpellResolved'), 450);
  eq(`${who} ${zone}: off the board and the stack`, brief(await t.look(id)), { board: '', stack: 0 });
  if (zone === 'Command') await t.emit(up(at(n => { const p = seat(n, who), c = p.graveyard.pop(); p.command.push(c); p.commanders.find(x => x.id === id).zone = 'Command'; }, s2), 'ZoneChange'), 300);
  await sleep(1300);
  eq(`${who} ${zone}: says why, once`, (await t.says()).filter(x => /Firesong|Giada/.test(x)), [want]);
  await t.close();
}
{ // taken back: no such line, it is where it was
  const id = cmdOf('You').id, t = await table(), s1 = cast(base, 'You');
  await t.emit(up(s1, 'SpellAbilityCast', { player: 'You', card: id, spell: true }), 1500);
  await t.emit(up(base, 'Undo', { undone: 'Cast Firesong and Sunspeaker' }), 1600);
  eq('undone: off the board', brief(await t.look(id)), { board: '', stack: 0 });
  eq('undone: nothing about "why"', (await t.says()).filter(x => /come into play|counter/.test(x)), []);
  await t.close();
}
{ // the rest, one table each: [name, the state, the card, what is to be seen]
  const you = cmdOf('You'), second = { ...copy(you), id: 7001, name: 'Second Partner' };
  const s1 = cast(base, 'You'), trig = at(n => n.stack.unshift({ id: 501, controller: 'You', spell: false, source: copy(n.stack[0].source), text: 'When you cast this spell, draw a card.' }), s1);
  for (const [n, s, id, want] of [
    ['a cast trigger over it', trig, you.id, { board: 'You', stack: 2 }],
    ['partners, both waiting', cast(cast(base, 'You'), 'You', { card: second, sid: 502 }), 7001, { board: 'You', stack: 1 }],
    ['from the graveyard', cast(at(p => { const y = seat(p, 'You'); y.graveyard = [y.command.pop()]; }, base), 'You', { card: you }), you.id, { board: 'You', stack: 1 }],
    ['mutating onto a creature: with its arrow, no place of its own', cast(base, 'You', { item: { targetCards: [seat(base, 'You').battlefield[0].id] } }), you.id, { board: '', stack: 1 }],
    ['face down, yours: as any face-down spell', cast(base, 'You', { src: { faceDown: true } }), you.id, { board: '', stack: 1 }],
    ['an adventure\u2019s spell', cast(base, 'You', { src: { types: ['Instant'] } }), you.id, { board: '', stack: 1 }],
    ['an ordinary creature stays as it was', cast(base, 'You', { src: { commander: false } }), you.id, { board: '', stack: 1 }],
  ]) { const t = await table(); await t.emit(up(s, 'SpellAbilityCast', { player: 'You', card: id, spell: true }), 1500); eq(n, brief(await t.look(id)), want); await t.close(); }
  // a face-down one of somebody else: nothing at the table says which card or whose commander it is
  const t = await table(), hid = at(n => { n.activePlayer = 'Player 2'; n.stack = [{ id: 510, controller: 'Player 2', spell: true, source: { name: '(hidden)', faceDown: true, types: ['Creature'] }, text: 'Face-down spell' }]; }, base);
  await t.emit(up(hid, 'SpellAbilityCast', { player: 'Player 2', spell: true }), 700);
  eq('hidden: not on the board, no entrance', await t.p.evaluate(() => [document.querySelectorAll('.tw-arriving, .tw-cfx').length, document.querySelectorAll('.tw-stack-list .tw-sitem').length]), [0, 1]);
  await t.close();
  // reloaded while it waits: there at once, without the entrance
  const r = await table({ first: s1 });
  eq('reloaded in the middle', [brief(await r.look(you.id)), await r.shown()], [{ board: 'You', stack: 1 }, 0]);
  // Counterspell asks for its target: the spell on the stack is lit, never the card on the board
  const s2 = at(n => n.stack.push({ id: 503, controller: 'Player 3', spell: true, source: { id: 7003, name: 'Shock', types: ['Instant'], subtypes: [], colors: ['R'] }, text: 'Shock' }), s1);
  await r.emit({ type: 'decision', kind: 'target', seq: 5, min: 1, max: 1, prompt: 'Counterspell - Select targets for Counterspell (Counter target spell.)', state: s2, source: { id: 9, name: 'Counterspell', types: ['Instant'] }, options: [{ id: 0, stackId: 500, stackItem: true, card: { id: you.id, name: you.name }, label: you.name }, { id: 1, stackId: 503, stackItem: true, card: { id: 7003, name: 'Shock' }, label: 'Shock' }, { id: 2, button: 'cancel', label: 'Cancel' }] }, 700);
  eq('Counterspell points at the stack', await r.p.evaluate(id => [...document.querySelectorAll('.tw-choosable')].map(e => e.closest('.tw-stack-list') ? 'stack' : 'board'), you.id), ['stack', 'stack']);
  await r.close();
}
for (const [w, h] of [[390, 844], [844, 390]]) {   // a phone
  const id = cmdOf('You').id, t = await table({ phone: true, w, h }), s1 = cast(base, 'You');
  await t.emit(up(s1, 'SpellAbilityCast', { player: 'You', card: id, spell: true }), 2300);
  const l = await t.look(id);
  eq(`phone ${w}x${h}: on the board and on the stack`, brief(l), { board: 'You', stack: 1 });
  await t.emit(up(resolve(s1, 'You', id), 'SpellResolved'), 60);
  eq(`phone ${w}x${h}: no jump`, (await t.look(id)).at, l.at);
  await t.close();
}
eq('no page errors', b.errors, []);
await b.close();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
