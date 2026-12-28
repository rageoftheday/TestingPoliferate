// A crowded opponent's creatures (two lines before names are covered), the block message that goes with its combat, and what a player
// who is out reads on the join page.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import fs from 'node:fs'; import path from 'node:path';
export default async function ({ eq, page, root }) {
  const u = await page('table/util.js'), T = 1.396;
  if (!u.linesFor) { eq('two lines for a crowded opponent', 'missing', 'there'); return; }
  const l = (units, most, room, high) => { const r = u.linesFor(units, most, room, high); return r && [r.lines, r.c, r.ov]; };
  eq('eight tapped, a panel of six players at 1920: two lines, nothing covered', l(Array(8).fill(T), 104, 440, 240), [2, 76, 0]);
  eq('five untapped: one line of slightly smaller cards beats two lines', l(Array(5).fill(1), 104, 440, 180), [1, 84, 0]);
  eq('too many even for two lines of small cards: they overlap, still on two lines', l(Array(12).fill(T), 80, 330, 200)?.slice(0, 2), [2, 40]);
  eq('no height for two lines and no width for one: as before', l(Array(12).fill(T), 80, 300, 60), null);
  eq('forty creatures: two lines, 12 px of each at least', l(Array(40).fill(1), 80, 380, 200), [2, 40, 27]);
  eq('three never go on two lines', l([T, T, 1], 104, 250, 240), [1, 62, 0]);
  // the message
  const had = globalThis.setTimeout, waits = []; globalThis.setTimeout = (f, ms) => { waits.push([ms, f]); };
  try {
    const go = (from, at) => { let gone = 0; const ctx = { fightNote: { t: { remove: () => gone++ }, turn: 7, at: Date.now() - at } }; waits.length = 0; u.fightNoteGoes(ctx, from); const ms = waits[0]?.[0]; waits[0]?.[1](); return [gone, ms > 0]; };
    eq('while the fight lasts it stays', go({ turn: 7, phase: 'COMBAT_FIRST_STRIKE_DAMAGE' }, 100), [0, false]);
    eq('the fight is over', go({ turn: 7, phase: 'COMBAT_END' }, 3000), [1, false]);
    eq('your own turn', go({ turn: 8, phase: 'COMBAT_BEGIN' }, 3000), [1, false]);
    eq('everything goes fast: still a moment to read it', go({ turn: 7, phase: 'MAIN2' }, 100), [1, true]);
  } finally { globalThis.setTimeout = had; }
  const src = f => fs.readFileSync(path.join(root, 'bridge', f), 'utf8');
  eq('the server marks it, the table keeps hold of it', [/addProperty\("combat", true\)/.test(src('src/mtgar/bridge/Decider.java')), /if \(m\.combat\) ctx\.fightNote/.test(src('web/app/table/table.js')), /fightNoteGoes\(ctx, s\)/.test(src('web/app/table/table.js'))], [true, true, true]);
  // the join page
  const line = src('web/app/join.html').match(/\$\('#readyNote'\)\.textContent = (.*);\r?\n/)[1], say = (started, me) => new Function('deckBad', 'me', 'missed', 'm', 'others', `return ${line}`)(false, { deck: 'x', ...me }, started && !me.inGame, { host: 'Ann', started }, 0);
  eq('out, and the others play on', say(true, { ready: true, inGame: true }), 'The game is still being played. When it is over, you can play in the next one.');
  eq('before the game, and for somebody who came too late', [say(false, { ready: true }), say(true, { ready: true })], ['You are ready. Ann starts the game.', 'You are ready for the next game.']);
  // the waiting line leaves no old words behind
  const { createFriends } = await page('table/friends.js'), hidden = { hidden: false, textContent: 'Waiting for Gus…' };
  const doc = globalThis.document; globalThis.document = { hidden: false, title: '', addEventListener() {} };
  try { createFriends({ root: { classList: { remove() {} }, querySelector: s => s === '.tw-waiting' ? hidden : null }, ctx: {}, el() {}, toast() {}, send() {} }).waiting(null); } finally { globalThis.document = doc; }
  eq('nobody is waited for: the line is empty, not only hidden', [hidden.hidden, hidden.textContent], [true, '']);
}
