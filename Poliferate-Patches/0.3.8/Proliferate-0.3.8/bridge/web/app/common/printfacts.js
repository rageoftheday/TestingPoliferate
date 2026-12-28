// Proliferate: what the picture loaders and the printing window know about printings, apart from the page so it can be
// tested. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.

// The sets Forge files under another code than Scryfall (res/editions: Code / ScryfallCode)
const SCRY = { '6ED_AA': '6ed', CFX: 'con', DRC94: 'pdrc', FVE: 'v09', INV_AA: 'inv', MPS_KLD: 'mps', TD1: 'td0', MB1: 'plst', MPS_GRN: 'med', MPS_RNA: 'med', MPS_WAR: 'med',
  NMS: 'nem', PO2: 'p02', PDS: 'h09', MBP: 'prm', UGF: 'ugin', VAN: 'pvan' };
/** Scryfall's code for a set as the game names it. */
export const scrySet = set => SCRY[String(set).toUpperCase()] || String(set).toLowerCase();

// Printings that exist only in another language (the Japanese planeswalkers): the loaders show the English picture instead,
// unless the player picked that very printing
const KEY = 'app.foreignPrints';
const load = () => { try { return JSON.parse(localStorage.getItem(KEY) || '[]'); } catch { return []; } };
const id = (set, number) => `${scrySet(set)}/${number}`.toLowerCase();
export const foreignPicked = (set, number) => load().includes(id(set, number));
export function rememberForeign(set, number) {
  const all = load(), k = id(set, number);
  if (all.includes(k)) return;
  try { localStorage.setItem(KEY, JSON.stringify([...all, k].slice(-300))); } catch { /* full or private */ }
}

// The foil kinds with a name of their own, by Scryfall's word for them; any other "...foil" names itself (surgefoil: Surge foil)
const FOILS = { serialized: 'Serialized', doublerainbow: 'Double rainbow foil', textured: 'Textured foil', neonink: 'Neon ink foil', oilslick: 'Oil slick foil', gilded: 'Gilded foil', stepandcompleat: 'Step-and-compleat foil', invisibleink: 'Invisible ink foil' };
function foilKind(types) {
  const t = Object.keys(FOILS).find(k => types.includes(k)), own = types.find(k => /.foil$/.test(k));
  return t ? FOILS[t] : own ? own[0].toUpperCase() + own.slice(1, -4) + ' foil' : '';
}
// The name of a foil copy that was picked, for the deck page ("PIP 887 · Surge foil"): the list itself only says *F*
const NAMES = 'app.foilNames';
const names = () => { try { return JSON.parse(localStorage.getItem(NAMES) || '{}'); } catch { return {}; } };
export function rememberFoil(set, number, name) {
  try { localStorage.setItem(NAMES, JSON.stringify(Object.fromEntries([...Object.entries(names()), [id(set, number), name]].slice(-300)))); } catch { /* full or private */ }
}
/** "Foil", "Surge foil" ... for a line of the deck check, '' for a regular card. */
export const foilName = l => !l || !l.finish ? '' : l.finish === 'etched' ? 'Etched foil' : names()[id(l.set, l.number)] || 'Foil';

const LANGS = { ja: 'Japanese', de: 'German', fr: 'French', it: 'Italian', es: 'Spanish', pt: 'Portuguese', ru: 'Russian', ko: 'Korean', zhs: 'Chinese', zht: 'Chinese', ph: 'Phyrexian', la: 'Latin', grc: 'Greek', he: 'Hebrew', ar: 'Arabic', sa: 'Sanskrit', qya: 'Quenya' };
/** The words that tell two printings apart, in the order the filter shows them. */
export const TAGS = ['Borderless', 'Showcase', 'Full art', 'Extended art', 'Alternate art', 'Old frame', 'Etched foil', 'Foil only', 'Promo'];

/** A Scryfall card as the window keeps it (short: it is stored): s set, n number, u picture, i artwork, f finishes (n regular, f foil, e etched), k foil kind, t words, l language, m set name, d date, a artist, x digital. */
export function slim(j, name) {
  const face = j.image_uris ? j : (j.card_faces || []).find(f => f.name === name && f.image_uris) || (j.card_faces || []).find(f => f.image_uris) || {};
  const fx = j.frame_effects || [], fin = j.finishes || [], t = [];
  if (j.border_color === 'borderless') t.push('Borderless');
  if (fx.includes('showcase')) t.push('Showcase');
  if (j.full_art) t.push('Full art');
  if (fx.includes('extendedart')) t.push('Extended art');
  if (j.frame === '1993' || j.frame === '1997') t.push('Old frame');
  if (fin.length && fin.every(f => f === 'etched')) t.push('Etched foil');
  if (fin.length && fin.every(f => f === 'foil')) t.push('Foil only');
  if (j.promo) t.push('Promo');
  const o = { s: j.set, n: j.collector_number, u: ((face.image_uris || {}).normal || '').replace('https://cards.scryfall.io/normal/', ''), t, m: j.set_name, d: j.released_at || '', a: j.artist || '' };
  if (fin.length) o.f = fin.map(f => f[0]).join('');
  const kind = foilKind(j.promo_types || []);
  if (kind) o.k = kind;
  const art = face.illustration_id || j.illustration_id;
  if (art) o.i = art.slice(0, 8);
  if (j.lang && j.lang !== 'en') o.l = LANGS[j.lang] || j.lang;
  if (j.digital || j.oversized) o.x = 1;
  return o;
}
export const pictureUrl = u => !u ? '' : /^https?:/.test(u) ? u : 'https://cards.scryfall.io/normal/' + u;

/**
 * The game's printings (/api/deck/printings) with what Scryfall adds: pictures, words (Borderless ...), and printings newer than the
 * game's own files, of the sets it knows (newer = the server can write them). Returns {prints, unknown}: unknown = left out, their set is too new.
 */
const YEARS = /^(sld|slp|plst)$/i;   // Secret Lair, its promos, The List: one "set" that goes on for years, so its own date says nothing about a card
export function mergePrints(own, scry, { sets = [], newer = true } = {}) {
  const out = own.map(p => ({ ...p, tags: p.kind ? [p.kind] : [] })), at = new Map(), known = new Set(sets.map(s => s.toLowerCase()));
  for (const p of out) at.set(`${p.scry}/${p.number}`.toLowerCase(), p);
  for (const p of out) if (YEARS.test(p.scry)) p.year = '';
  let unknown = 0, moved = false;
  for (const c of scry || []) {
    const p = at.get(`${c.s}/${c.n}`.toLowerCase());
    if (p) { p.url = pictureUrl(c.u); p.lang = c.l; p.look = c.i; p.fin = c.f; p.foilKind = c.k; p.tags = TAGS.filter(t => c.t.includes(t) || p.tags.includes(t)); if (c.d) { moved ||= c.d !== p.date; p.date = c.d; p.year = c.d.slice(0, 4); } continue; }
    if (c.x) continue;
    if (!newer || !known.has(c.s)) { unknown++; continue; }
    out.push({ set: c.s.toUpperCase(), code: c.s.toUpperCase(), scry: c.s, number: c.n, art: 99, setName: c.m, date: c.d, year: c.d.slice(0, 4), artist: c.a, url: pictureUrl(c.u), lang: c.l, look: c.i, fin: c.f, foilKind: c.k, tags: c.t });
  }
  // Each printing says which foils it has: foils = [{name, finish, print}], regular = also without foil. A set often gives a foil kind
  // its own number (Fallout's Sol Ring 359, and 887 in surge foil): the very same picture here, so it is one card with one more foil
  for (const p of out) {
    const f = p.fin || (p.kind === 'Etched foil' ? 'e' : 'nf');
    p.regular = f.includes('n');
    p.foils = [...(f.includes('f') ? [{ name: p.foilKind || 'Foil', finish: 'foil', print: p }] : []), ...(f.includes('e') ? [{ name: 'Etched foil', finish: 'etched', print: p }] : [])];
  }
  const look = p => [p.scry, p.look, p.lang || '', p.tags.filter(t => t !== 'Foil only' && t !== 'Promo')].join('|');
  const base = new Map();
  for (const p of [...out].sort((a, b) => b.regular - a.regular || !!a.foilKind - !!b.foilKind)) {
    const q = p.look && base.get(look(p));
    if (!q) base.set(look(p), p);
    else if (!p.regular && !p.foils.some(f => q.foils.some(g => g.name === f.name))) { q.foils.push(...p.foils); p.twin = true; }
  }
  if (moved || out.length > own.length) out.sort((a, b) => b.date.localeCompare(a.date));
  return { prints: out, unknown };
}

const fold = s => String(s || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replace(/[’']/g, '');
/** Does a printing fit what is typed? Every word must: a set's name or code, a year, "#472", an artist, or one of the words. */
export function printFits(p, q) {
  const words = fold(q).split(/[\s,()]+/).filter(Boolean);
  if (!words.length) return true;
  const codes = [fold(p.code), fold(p.scry), fold(p.set), p.year, fold(p.number)], text = ' ' + fold([p.setName, ...(p.tags || []), p.foilKind, p.lang, p.artist].join(' '));
  return words.every(w => w[0] === '#' ? fold(p.number) === w.slice(1) : codes.includes(w) || text.includes((w.length < 3 ? ' ' : '') + w));
}
/** Those that fit, a card with its foils as one; a set's exact code or name comes first ("commander legends" before Commander Legends: Battle for Baldur's Gate). */
export function searchPrints(prints, q, tag = '') {
  const w = fold(q).trim(), code = p => [fold(p.code), fold(p.scry), fold(p.setName)].includes(w);
  const got = prints.filter(p => !p.twin && (!tag || (p.tags || []).includes(tag)) && (printFits(p, q) || (p.foils || []).some(f => f.print !== p && printFits(f.print, q))));
  return w ? [...got.filter(code), ...got.filter(p => !code(p))] : got;
}
/** Which foil of this card is meant: the one in the deck (cur), the one whose number is typed, the only kind there is; null = the regular card. */
export function foilOf(p, cur, q = '') {
  const typed = fold(q).split(/[\s,()]+/).map(x => x.replace(/^#/, ''));
  return p.foils.find(f => f.print !== p && typed.includes(fold(f.print.number)))
    || p.foils.find(f => samePrint(f.print, cur) && (f.print !== p || cur.finish === f.finish)) || (p.regular ? null : p.foils[0]);
}
export const inDeck = (p, cur) => samePrint(p, cur) || p.foils.some(f => samePrint(f.print, cur));
/** The same printing? cur = {set, number} as the deck check says it. */
export const samePrint = (p, cur) => !!cur && String(p.number) === String(cur.number) && [p.set, p.code, p.scry].some(s => String(s).toLowerCase() === String(cur.set).toLowerCase());

/**
 * The names a token goes by on its own prints, its rules name first. Tokens printed before "Phyrexian" became a creature type are
 * filed without it (Wurmcoil Engine's two are plain "Wurm"), and one Faerie is filed as "Faerie Spy". The callers still compare
 * colours, power / toughness and rules text, so another Wurm never slips in.
 */
export const tokenNames = name => [name, ...(/^Phyrexian \S/.test(name) ? [name.slice(10)] : name === 'Faerie' ? ['Faerie Spy'] : [])];
