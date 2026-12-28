// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// Splitting a stack of identical creatures between the players they attack, by number (fb-0152, fb-0161: "I made a bunch of
// tokens and had to select them all separately"). Plain functions, no page: decide.js draws the row.

/** How many of this stack attack each defender: Map defender -> count. */
export function splitOf(atk, members, options) {
  const by = new Map(), all = new Map(options.map(o => [o.id, o]));
  for (const id of members) { const o = atk.has(id) && all.get(atk.get(id)); if (o) by.set(o.defender, (by.get(o.defender) || 0) + 1); }
  return by;
}

/**
 * Exactly n of the stack attack x (fewer when fewer can). More: the ones at home go first, then the ones aimed at the player who
 * has the most. Fewer: they stay home, a creature that must attack last. must = ids that must attack. Changes atk; returns the count.
 */
export function setSplit(atk, members, options, x, n, must = new Set()) {
  const all = new Map(), toX = new Map();   // looked up once: a stack can be hundreds of tokens
  for (const o of options) { all.set(o.id, o); if (o.defender === x && (!o.mustAttack || o.mustBest !== false) && !toX.has(o.card.id)) toX.set(o.card.id, o.id); }
  const aimed = id => atk.has(id) ? all.get(atk.get(id))?.defender : null;
  n = Math.max(0, Math.min(members.length, Math.floor(Number(n) || 0)));
  const here = members.filter(id => aimed(id) === x);
  if (n < here.length) {
    const back = [...here].reverse().sort((a, b) => must.has(a) - must.has(b));
    for (const id of back.slice(0, here.length - n)) atk.delete(id);
    return n;
  }
  let need = n - here.length;
  for (const id of members) { if (!need) break; if (!atk.has(id) && toX.has(id)) { atk.set(id, toX.get(id)); need--; } }
  const count = splitOf(atk, members, options), movable = new Map();
  for (const id of members) { const from = aimed(id); if (from != null && from !== x && toX.has(id)) { if (!movable.has(from)) movable.set(from, []); movable.get(from).push(id); } }
  while (need && movable.size) {
    const from = [...movable.keys()].sort((a, b) => count.get(b) - count.get(a))[0], ids = movable.get(from);
    const id = ids.shift();
    atk.set(id, toX.get(id)); need--;
    count.set(from, count.get(from) - 1);
    if (!ids.length) movable.delete(from);
  }
  return n - need;
}

/** May any of the stack attack x? A creature that must attack goes where that is satisfied (goaded: another player). */
export const canAttack = (options, members, x) => options.some(o => o.defender === x && members.includes(o.card.id) && (!o.mustAttack || o.mustBest !== false));

/**
 * No. 46: how many creatures may attack (Silent Arbiter), and how many each player or planeswalker (Crawlspace): {max, each:
 * Map defender -> number, legal: Map card -> option of the smallest attack Forge accepts, null when not known}. From the server's
 * "attackRules" (AttackRules.java), else from the reason of a refused attack.
 */
export function attackRules(d, state) {
  const r = state?.attackRules, options = d.options || [], each = new Map();
  const is = (o, x) => x.defenderId != null ? o.defenderId === x.defenderId : o.defenderId == null && o.defender === x.defender;
  if (r) {
    for (const x of r.each || []) { const o = options.find(o => is(o, x)); if (o) each.set(o.defender, x.max); }
    const legal = new Map();
    for (const x of r.legal || []) { const o = options.find(o => o.card.id === x.card && is(o, x)); if (o) legal.set(x.card, o.id); }
    return { max: r.max ?? Infinity, each, legal };
  }
  const m = /At most (\d+) creatures? can attack(?: (.+?))? each combat/i.exec(d.prompt || '');
  if (m && m[2]) each.set(m[2], Number(m[1]));
  return { max: m && !m[2] ? Number(m[1]) : Infinity, each, legal: null };
}
const defenderOf = (atk, options, id) => options.find(o => o.id === atk.get(id))?.defender;
/** The limit this attack breaks: {max, x} (x = the player attacked by too many; missing = too many in all), or null. */
export function tooMany(atk, options, rules) {
  for (const [x, n] of splitOf(atk, [...atk.keys()], options)) if (n > (rules.each.get(x) ?? Infinity)) return { max: rules.each.get(x), x };
  return atk.size > rules.max ? { max: rules.max } : null;
}
/** Takes creatures out until the attack keeps to the limits: the last ones of `first` go last, the others before them. */
export function trimAttack(atk, options, rules, first = []) {
  const order = [...atk.keys()].filter(id => !first.includes(id)).reverse().concat([...first].reverse().filter(id => atk.has(id)));
  for (let t; (t = tooMany(atk, options, rules));) atk.delete(order.splice(order.findIndex(id => t.x == null || defenderOf(atk, options, id) === t.x), 1)[0]);
}
/**
 * Goaded by Ben and Cora, and only two creatures can attack Anna (Crawlspace): one more may attack Ben or Cora ("mustNext"), but
 * only while Anna has her two. Sets mustBest of those options for the attack as it is now.
 */
export function goadRoom(atk, options, rules) {
  if (!options.some(o => o.mustNext)) return;
  const by = splitOf(atk, [...atk.keys()], options), at = new Map(), first = new Map();
  for (const o of options) {
    if (atk.get(o.card.id) === o.id) at.set(o.card.id, o.defender);
    if (o.mustAttack && o.mustBest !== false && !o.mustNext) first.set(o.card.id, [...(first.get(o.card.id) || []), o.defender]);
  }
  for (const o of options) if (o.mustNext) o.mustBest = (first.get(o.card.id) || []).every(x => (by.get(x) || 0) - (at.get(o.card.id) === x ? 1 : 0) >= (rules.each.get(x) ?? Infinity));
}
/** These creatures, when there was no room where they must go first: each to x if it may, else to somebody else it may attack. */
export function sendRest(atk, ids, options, x, rules) {
  for (const id of ids) {
    if (atk.has(id)) continue;
    goadRoom(atk, options, rules);
    const next = options.filter(o => o.card.id === id && o.mustNext && o.mustBest).sort((a, b) => (b.defender === x) - (a.defender === x));
    for (const o of next) { atk.set(id, o.id); if (!tooMany(atk, options, rules)) break; atk.delete(id); }
  }
}
/** "Only 2 creatures can attack Bob each combat" */
export const limitSaid = t => `Only ${t.max} creature${t.max === 1 ? '' : 's'} can attack${t.x == null ? '' : ` ${t.x}`} each combat`;

/**
 * fb-0234: these creatures attack x from now on. One that can't, or that must attack somebody else (goaded by x), or is one too
 * many there, stays as it is. Changes atk; returns the ones that stay.
 */
export function sendTo(atk, ids, options, x, rules = null) {
  return ids.filter(id => {
    const mine = options.filter(o => o.card.id === id), ok = o => !o.mustAttack || o.mustBest !== false, free = !mine.some(ok);
    const o = mine.find(o => o.defender === x && (free || ok(o))), was = atk.get(id);
    if (!o) return true;
    atk.set(id, o.id);
    if (was === o.id || !rules || !tooMany(atk, options, rules)) return false;
    if (was == null) atk.delete(id); else atk.set(id, was);
    return true;
  });
}

/**
 * fb-0265 ("I can't seem to attack multiple opponents"): the buttons "→ Bob" sent every creature, so the second one took them all
 * back from the first player. Whom they send now, and the word that says so: what you just picked ("These 2"), else the ones that
 * don't attack yet ("Rest"), else everyone ("All"). ids = all that can attack, loose = picked since the last player, filled = put
 * in by the page.
 */
export function whoGoes(atk, ids, loose, filled = new Set()) {
  const picked = ids.filter(id => loose.has(id) && atk.has(id)), rest = ids.filter(id => !atk.has(id) || filled.has(id));
  if (picked.length) return { word: picked.length > 1 ? `These ${picked.length}` : 'It', what: 'picked', ids: picked };
  return rest.length && rest.length < ids.length ? { word: 'Rest', what: 'rest', ids: rest } : { word: 'All', what: 'all', ids };
}

/** fb-0179: the words on the button each opponent wears while you attack with two or more of them at the table. */
export const aimLabel = (aimed, n, any) => n ? `${n} attacking here${aimed ? '' : ' \u00b7 add more'}` : aimed ? (any ? 'Now pick creatures' : 'Attacking here') : any ? 'Attack here too' : 'Attack here';

/** The whole stack, spread as evenly as it goes over these defenders. */
export function splitEven(atk, members, options, defs, must = new Set()) {
  for (const id of members) atk.delete(id);
  const n = members.length, k = defs.length;
  defs.forEach((x, i) => setSplit(atk, members, options, x, Math.floor(n / k) + (i < n % k ? 1 : 0), must));
  // a creature that can't go where its share was goes wherever it can
  const left = members.filter(id => !atk.has(id));
  for (const id of left) { const o = options.find(x => x.card.id === id && defs.includes(x.defender) && (!x.mustAttack || x.mustBest !== false)); if (o) atk.set(id, o.id); }
}
