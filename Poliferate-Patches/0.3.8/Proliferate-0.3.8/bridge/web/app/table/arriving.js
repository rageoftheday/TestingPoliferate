// A commander being cast lies on its player's board while it is on the stack, the same for everybody's. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//
// Owner: "just put it directly on the board, but also put it on the stack just in case anybody has any responses". With Fast and
// Normal an opponent's commander nearly always resolved while its entrance was still playing, so it flew straight to the board; your
// own waited on the stack for the others first. Now the picture doesn't depend on how long that takes.
// Only the picture: the state's battlefield is never touched, so nothing counts it, taps it or offers it as a permanent.

import { taxNext } from './util.js';

const PERMANENT = /^(Creature|Artifact|Enchantment|Planeswalker|Battle)$/, NOT = /^(Instant|Sorcery)$/;
const made = new WeakMap();   // state -> its answer: asked several times while one state is drawn

/** Player name -> the commanders that player is casting and that will lie on the board, as the stack's own card objects. */
export function arrivals(s) {
  if (!s) return new Map();
  let m = made.get(s);
  if (m) return m;
  made.set(s, m = new Map());
  for (const it of s.stack || []) {
    const c = it.source, types = c?.types || [];
    if (!it.spell || !c?.commander || c.token || c.faceDown || c.id == null || !c.name || c.name === '(hidden)') continue;
    if (types.some(t => NOT.test(t)) || !types.some(t => PERMANENT.test(t))) continue;   // an adventure's spell, a signature spell
    // mutating, bestowed or an Aura: it joins the permanent its arrow points at, it takes no place of its own
    if ((it.targetCards || []).length || (it.targetPlayers || []).length || it.noTargetLeft) continue;
    if ((s.players || []).some(p => (p.battlefield || []).some(x => x.id === c.id))) continue;
    if (!m.has(it.controller)) m.set(it.controller, []);
    m.get(it.controller).unshift(c);   // (the stack is top first; the older one comes down first or is the partner next to it)
  }
  return m;
}

const PLACE = { Command: 'Back to the command zone.', Exile: 'It is in exile now.' };
/**
 * What is said when a commander leaves the stack without coming into play: "Kilo was countered by Counterspell (Pia). Back to the
 * command zone." cm = its entry in "commanders" (offStack: {what, by, player}, absent from an older server). whose: "your" / "Ann's".
 */
export function offStackText(name, cm, whose, me) {
  const o = cm.offStack, place = PLACE[cm.zone] || { Graveyard: `It is in ${whose} graveyard now.`, Hand: `Back to ${whose} hand.`, Library: `It went into ${whose} library.` }[cm.zone] || '';
  if (!o && !place) return '';
  const by = o?.by ? ` by ${o.by}${o.player ? ` (${o.player === me ? 'you' : o.player})` : ''}` : '';
  const why = !o ? 'did not come into play' : o.what === 'noTarget' ? 'had no target left' : `${{ countered: 'was countered', exiled: 'was exiled', returned: 'was sent back' }[o.what] || 'did not come into play'}${by}`;
  return `${name || 'The commander'} ${why}.${place ? ' ' + place : ''}${cm.zone === 'Command' && whose === 'your' && (cm.tax || cm.taxLife) ? ` ${taxNext(cm).replace(/^t/, 'T')}.` : ''}`;
}
