// 0.3.6 "Back" while a watched game is paused: the table as it was one visible thing earlier, and forward again.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// ("my board would be wiped and I had no idea what card caused it", "I have to read the log to see the right order")
// Only pictures of the past: the states this seat was sent, kept in this window with the caption the table gave each one.
// Nothing is asked of or told to the server, and anything that comes from it brings the live board back first (table.js).
// A moment is what Next lets happen (server: OneStep): a turn, a land, something cast or put on the stack, something
// resolving, attackers, blocks, a damage step. In a game you play only the words of the last one are kept (the paused chip).

const ACTIONS = { TurnBegan: 'turn', LandPlayed: 'land', SpellAbilityCast: 'cast', SpellResolved: 'resolve', AttackersDeclared: 'attack', BlockersDeclared: 'block', DamageDealt: 'damage',
  PlanarDie: 'plane', Planeswalk: 'plane', SchemeSetInMotion: 'plane' };
export const MOST = 60;   // moments back

/**
 * keep() = states are kept (a watched game); show(state) draws an old board, live() the newest again; onChange = the group's
 * buttons and the chip change. most text of all kept boards together: a crowded one is 1 MB and more as text, several times that in memory.
 */
export function createLookback({ keep, show, live, onChange, mostText = 16e6 }) {
  let list = [], at = 0, said = null, fallen = [], damageAt = '', total = 0;
  const sizes = new WeakMap();

  function add(e) {
    if (!keep()) { list = [e]; e.s = null; e.size = 0; return; }
    list.push(e); total += e.size;
    while (list.length > MOST + 1 || (total > mostText && list.length > 2)) total -= list.shift().size;
  }
  const text = e => e.html + (e.died.length && !/tw-tk-sep/.test(e.html) ? ` <i class="tw-tk-sep">\u2014</i> ${e.died.length === 1 ? `<b class="tw-tk-c">${e.died[0]}</b> dies` : `${e.died.length} creatures die`}` : '');

  return {
    /** How long this state was as text (it came over the wire). */
    sized(s, n) { if (s && n) sizes.set(s, n); },
    /** The table's caption for an update: the first one of what is drawn now names the moment. */
    said(u, html, s) {
      const kind = ACTIONS[u?.event];
      if (!kind) return;
      if (kind === 'damage') {
        const step = `${s?.turn}|${s?.phase}`;
        if (!u.combat || step === damageAt) { if (said?.kind === 'damage' && u.combat) said.more++; return; }
        damageAt = step;
      }
      said = { kind, html, more: 0 };
    },
    /** A creature died (its name, escaped): told with the resolution or damage it belongs to. */
    fell(name) { if (name) fallen.push(name); },
    /** A state is on the screen, with everything that came with it said. */
    drawn(s) {
      const died = fallen; fallen = [];
      const last = list[list.length - 1];
      if (said) add({ s, html: said.html + (said.more ? ` and ${said.more} more` : ''), kind: said.kind, died, turn: s.turn, phase: s.phase, size: sizes.get(s) || 0 });
      // what a resolution or a damage step leaves behind comes a moment later (a spell off the stack, creatures dead): part of it
      else if (last && (last.kind === 'resolve' || last.kind === 'damage') && last.turn === s.turn && last.phase === s.phase) {
        last.died = last.died.concat(died);
        if (last.s) { const n = sizes.get(s) || 0; total += n - last.size; last.s = s; last.size = n; }
      } else return;
      said = null;
      onChange();
    },
    get at() { return at; },
    canBack: () => at + 1 < list.length,
    /** The words for the moment on the screen (html, names escaped), or ''. */
    words() { const e = list[list.length - 1 - at]; return e ? text(e) : ''; },
    back() { if (at + 1 >= list.length) return; at++; show(list[list.length - 1 - at].s); onChange(); },
    forward() { if (!at) return; at--; if (at) show(list[list.length - 1 - at].s); else live(); onChange(); },
    live() { if (!at) return; at = 0; live(); onChange(); },
    reset() { list = []; at = 0; said = null; fallen = []; damageAt = ''; total = 0; },
    get size() { return { moments: list.length, text: total }; },
  };
}
