// Card image loading for the table. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// Order (QA #36): /pic on ONE local origin (tried once per card), then Scryfall's API by set + collector
// number (used only when that printing is English), then Scryfall's default English printing by exact name.
// Scryfall is asked through the pages' one queue (common/scryqueue.js: its limits, a pause for all after a refusal). Every answer (working url or "none") is cached
// for the session, in memory and in sessionStorage, so a reload asks nothing twice. The image itself is
// never altered or cropped.

import { scrySet, foreignPicked, tokenNames } from '../common/printfacts.js';
import { ask } from '../common/scryqueue.js';

const SS_KEY = 'tw.img.v2';
const cache = new Map();          // card key -> url | 'none'
const waiting = new Map();        // card key -> Promise<url|null>
let picBase = '/pic';
let picDead = 0;                  // consecutive /pic failures with no success at all: stop asking a dead origin
let picOk = 0;

// R9c: picture addresses are kept between launches (localStorage), so the table's first pictures appear at once
try { for (const [k, v] of JSON.parse(localStorage.getItem(SS_KEY) || sessionStorage.getItem(SS_KEY) || '[]')) if (v !== 'none') cache.set(k, v); } catch { /* none */ }
// QA #36: names the local /pic cache does not have. A known miss is never asked again this session (every
// miss is a console 404), whatever the printing; the card goes straight to Scryfall.
const MISS_KEY = 'tw.picmiss.v1';
const picMiss = new Set();
try { for (const n of JSON.parse(sessionStorage.getItem(MISS_KEY) || '[]')) picMiss.add(n); } catch { /* none */ }
let saveTimer = 0;
function persist() {
  if (saveTimer) return;
  saveTimer = setTimeout(() => {
    saveTimer = 0;
    { const keep = [...cache].filter(([, v]) => v !== 'none' && /^https:/.test(v)).slice(-2000);
      try { localStorage.setItem(SS_KEY, JSON.stringify(keep)); } catch { try { sessionStorage.setItem(SS_KEY, JSON.stringify(keep)); } catch { /* full */ } } }
    try { sessionStorage.setItem(MISS_KEY, JSON.stringify([...picMiss].slice(-3000))); } catch { /* full or private */ }
  }, 1500);
}

/** Tell the loader where the game server lives: its /pic is used only when this page is not served over http. */
export function setGameServer(wsUrl) {
  try {
    if (location.protocol.startsWith('http')) { picBase = '/pic'; return; }
    const u = new URL(wsUrl);
    picBase = `${u.protocol === 'wss:' ? 'https' : 'http'}://${u.host}/pic`;
  } catch { picBase = '/pic'; }
}

// Round 8: a token made from a token script has no card printing ("tokenSet"/"tokenNumber"/"imageKey" instead of
// set/collectorNumber, see ViewJson.addLooks). Its picture comes ONLY from token art that matches it (name, colours, P/T,
// rules text) or the plain frame with the engine's own name/type/text: never from a card looked up by name or number.
// (A token that is a copy of a real card keeps that card's printing and is looked up like the card; fb-0123: also when Forge
// gives it a token picture's key: Tarmogoyf Nest's Tarmogoyf is "set":"FRA" with "t:tarmogoyf|M3C|22".)
export const isScriptToken = c => !!c && !!c.token && (c.tokenSet != null || !c.set && /^t:/.test(c.imageKey || ''));
// 0.3.3 (F-31): an emblem or an effect such as The Monarch as a choice: Forge's own picture by its key, else the frame with its name
export const isKeyed = c => !!c && !!c.imageKey && (c.imageKind === 'emblem' || c.imageKind === 'effect');
const keyOf = c => isKeyed(c) ? `key|${c.imageKey}` : isScriptToken(c)
  ? `tok2|${c.name}|${c.imageKey || ''}|${c.tokenSet || ''}|${c.tokenNumber || ''}|${(c.colors || []).join('')}|${c.tokenPT || ''}`
  : `${c.name}|${c.set || ''}|${c.collectorNumber || ''}|${c.art || ''}${c.melded ? '|meld' : ''}`;   // (melded: the addresses saved before fb-0428 show one half)

function probe(url) {
  return new Promise(resolve => {
    const img = new Image();
    img.decoding = 'async';
    img.onload = () => resolve(img.naturalWidth > 0);
    img.onerror = () => resolve(false);
    img.src = url;
  });
}

// t = {transient}: set when the answer was no answer (network error, Scryfall busy 429 or failing 5xx), not "not found"
async function scryJson(path, t) {
  const r = await ask({ path, prio: () => 1 });   // it stays in the queue until it is answered
  if (r.transient && t) t.transient = true;
  return r.json || null;
}
const imageOf = (j, name) => {
  if (!j) return null;
  if (j.image_uris?.normal) return j.image_uris.normal;
  const faces = j.card_faces || [];
  const f = faces.find(x => tokenNames(String(name)).includes(x.name) && x.image_uris) || faces.find(x => x.image_uris);
  return f?.image_uris?.normal || null;
};

// ---------------------------------------------------------------- tokens (Round 8)
const tokenName = n => String(n || '').replace(/\s+Token$/i, '').trim();
const normText = t => String(t || '').toLowerCase().replace(/\([^)]*\)/g, ' ').replace(/^[^.\n]* is legendary\.?$/gm, ' ')
  .replace(/\b(this (creature|token|artifact|enchantment|permanent)|cardname)\b/g, '~').replace(/[^a-z0-9{}~+\/-]+/g, ' ').trim();
/** Same rules text, give or take wording ("this token" / "this artifact", reminder text). Vanilla matches only vanilla. */
export function sameRulesText(a, b) {
  const x = normText(a), y = normText(b);
  if (!x || !y) return !x && !y;
  if (x === y) return true;
  const A = new Set(x.split(' ')), B = new Set(y.split(' '));
  let both = 0;
  for (const w of A) if (B.has(w)) both++;
  return both / (A.size + B.size - both) >= 0.6;
}
/** Does this Scryfall object show exactly this token? A token (not a card), same name, colours, P/T and rules text. */
export function tokenMatches(j, c) {
  if (!j || !c) return false;
  const want = tokenNames(tokenName(c.name));
  const faces = j.card_faces || [];
  const face = faces.find(f => want.includes(f.name)) || j;
  const type = face.type_line || j.type_line || '';
  if (!/\bToken\b/.test(type) && !/token/.test(j.layout || '')) return false;
  if (!want.includes(face.name || '')) return false;
  const cols = x => (x || []).slice().sort().join('');
  if (cols(face.colors || j.colors) !== cols(c.colors)) return false;
  const pt = (c.tokenPT || '').split('/');
  const pw = pt.length === 2 ? pt[0] : (c.basePower ?? c.power), th = pt.length === 2 ? pt[1] : (c.baseToughness ?? c.toughness);
  if (pw != null && String(face.power ?? '') !== String(pw)) return false;
  if (th != null && String(face.toughness ?? '') !== String(th)) return false;
  return sameRulesText(c.tokenText ?? c.text ?? '', face.oracle_text ?? j.oracle_text ?? '');
}
const colorQuery = cols => (cols && cols.length ? cols.join('').toLowerCase() : 'c');

async function resolveToken(c, t) {
  // 1. Forge's own downloaded token picture, by its token image key (never by name)
  const mk = 'tok:' + (c.imageKey || c.name);
  if (c.imageKey && (picDead < 6 || picOk) && !picMiss.has(mk)) {
    const url = `${picBase}?token=${encodeURIComponent(c.imageKey)}`;
    if (await probe(url)) { picOk++; picDead = 0; return url; }
    picDead++;
    picMiss.add(mk); persist();
  }
  // 2. Scryfall's token printing (token sets are "t" + the set: STX -> tstx), only if it really is this token
  if (c.tokenSet && c.tokenNumber) {
    const j = await scryJson(`/cards/t${encodeURIComponent(String(c.tokenSet).toLowerCase())}/${encodeURIComponent(c.tokenNumber)}`, t);
    if (j && (j.lang || 'en') === 'en' && tokenMatches(j, c)) { const u = imageOf(j, tokenName(c.name)); if (u) return u; }
  }
  // 3. Scryfall token search: tokens only, exact name, same colours and P/T; the rules text must match too
  const pt = (c.tokenPT || '').split('/');
  const pw = pt.length === 2 ? pt[0] : (c.basePower ?? c.power), th = pt.length === 2 ? pt[1] : (c.baseToughness ?? c.toughness);
  const names = tokenNames(tokenName(c.name)).map(n => `!"${n.replace(/"/g, '')}"`);
  let q = `t:token ${names.length > 1 ? `(${names.join(' or ')})` : names[0]} c=${colorQuery(c.colors)}`;
  if (pw != null && /^\d+$/.test(String(pw))) q += ` pow=${pw}`;
  if (th != null && /^\d+$/.test(String(th))) q += ` tou=${th}`;
  const res = await scryJson(`/cards/search?include_extras=true&q=${encodeURIComponent(q)}`, t);
  for (const j of (res && res.data) || []) {
    if ((j.lang || 'en') === 'en' && tokenMatches(j, c)) { const u = imageOf(j, tokenName(c.name)); if (u) return u; }
  }
  // 4. none: the table shows its plain frame with the engine's name, type line, P/T and rules text
  return null;
}

// R15 live-modes: Forge numbers the oversized planes / phenomena "OHOP9" in set HOP ("OPCA70" in PCA, "OPC21" in PC2);
// Scryfall files them as ohop/9, opca/70, opc2/1. The old request was a 404 (a console error) for every plane.
function scryPrinting(set, num) {
  const s = scrySet(set), n = String(num), pre = 'o' + s;
  const rest = n.toLowerCase().startsWith(pre) ? n.slice(pre.length) : '';
  return /^\d+[a-z]?$/i.test(rest) ? [pre, rest] : [s, n];
}

/**
 * fb-0428: a melded creature keeps the set and number of one of its halves, and Scryfall has the melded card as a card of its own.
 * half: the half's Scryfall card. The meld's version with the half's border, frame and finish (each Final Fantasy half names the
 * same last version, so its own link isn't enough); null when this isn't one of its halves or it has no picture.
 */
async function meldPicture(half, name, t) {
  const q = `!"${name.replace(/"/g, '')}" set:${half.set}`;
  const r = await scryJson(`/cards/search?unique=prints&include_extras=true&q=${encodeURIComponent(q)}`, t);
  const same = (a, b) => [...(a || [])].sort().join() === [...(b || [])].sort().join();
  const like = j => (j.border_color === half.border_color ? 4 : 0) + (same(j.frame_effects, half.frame_effects) ? 4 : 0) + (same(j.promo_types, half.promo_types) ? 1 : 0) + (same(j.finishes, half.finishes) ? 1 : 0);
  const all = (r?.data || []).filter(j => j.name === name && (j.lang || 'en') === 'en' && j.image_uris?.normal);
  return all.length ? imageOf(all.reduce((a, b) => like(b) > like(a) ? b : a), name) : null;
}
const isHalfOf = (j, name) => j?.layout === 'meld' && j.name !== name && (j.all_parts || []).some(p => p.component === 'meld_result' && p.name === name);

/**
 * fb-0099: Alchemy's version of a card ("A-Moon-Circuit Hacker", number "A-67") has no picture anywhere: the paper card it was
 * made from, same set and number (null for every other name).
 */
export const paperCard = c => /^A-\S/.test(c.name || '') && !isScriptToken(c) ? { ...c, name: c.name.slice(2), collectorNumber: String(c.collectorNumber || '').replace(/^A-?/i, '') } : null;

async function resolve(c, t) {
  const url = await resolveExact(c, t);
  if (url || t.transient) return url;
  const paper = paperCard(c);   // only when the name as it stands has none
  return paper ? resolveExact(paper, t) : null;
}

async function resolveExact(c, t) {
  if (isKeyed(c)) {   // never looked up by name: that would be another card
    const url = `${picBase}?token=${encodeURIComponent(c.imageKey)}`;
    return (picDead < 6 || picOk) && await probe(url) ? url : null;
  }
  if (isScriptToken(c)) return resolveToken(c, t);
  // 1. the local Forge / NeoForge image cache (one origin, one try)
  if ((picDead < 6 || picOk) && !picMiss.has(c.name)) {
    const url = `${picBase}?set=${encodeURIComponent(c.set || '')}&name=${encodeURIComponent(c.name)}&art=${c.art || ''}`;
    if (await probe(url)) { picOk++; picDead = 0; return url; }
    picDead++;
    picMiss.add(c.name); persist();
  }
  // 2. this exact printing, if it is English
  if (c.set && c.collectorNumber) {
    const [ss, sn] = scryPrinting(c.set, c.collectorNumber);
    const j = await scryJson(`/cards/${encodeURIComponent(ss)}/${encodeURIComponent(sn)}`, t);
    if (isHalfOf(j, c.name)) { const u = await meldPicture(j, c.name, t); if (u || t.transient) return u; }   // fb-0428: never the half
    else if (j && ((j.lang || 'en') === 'en' || foreignPicked(c.set, c.collectorNumber))) { const u = imageOf(j, c.name); if (u) return u; }
  }
  // fb-0123 (a Tarmogoyf token): a token with a card's own printing is a copy of that card, so its name finds the card;
  // any other token is never looked up by a card's name
  if (c.token && !c.set) return null;
  // 3. Scryfall's default printing for the name (always English)
  const j = await scryJson(`/cards/named?exact=${encodeURIComponent(c.name)}`, t);
  return imageOf(j, c.name);
}

const printed = c => ({ ...c, name: c.picName, picName: null });
/** Resolve the best working URL for a card (cached), or null. */
export function imageUrl(card) {
  if (card && card.picName != null) { if (!card.picName) return Promise.resolve(null); card = printed(card); }   // 0.3.3 (G-4): a Room with both doors locked
  // R15 live-owner: a hidden card has no picture (it asked Scryfall for "(hidden)": a 404 in the console)
  if (!card || !card.name || /^\(hidden( card)?\)$/i.test(card.name)) return Promise.resolve(null);
  // R15 live-modes: a rules object with no card types and no printing (Forge's "Planar Dice" effect) has no picture either
  if (!isKeyed(card) && !card.set && !card.token && Array.isArray(card.types) && !card.types.length) return Promise.resolve(null);
  const key = keyOf(card);
  const known = cache.get(key);
  if (known) return Promise.resolve(known === 'none' ? null : known);
  if (waiting.has(key)) return waiting.get(key);
  const t = { transient: false };   // set when there was no answer: only a real "not found" is remembered
  const p = resolve(card, t).then(url => { if (url || !t.transient) { cache.set(key, url || 'none'); persist(); } return url || null; }, () => { cache.set(key, 'none'); return null; });
  waiting.set(key, p);
  p.finally(() => waiting.delete(key));
  return p;
}

/** Known url right now (no network), or null. */
export function cachedUrl(card) {
  if (card && card.picName) card = printed(card);
  const u = card && cache.get(keyOf(card));
  return u && u !== 'none' ? u : null;
}

/** Is it certain that this card has no picture (as opposed to: nobody answered)? */
export function noPicture(card) {
  if (!card || !card.name || card.picName === '' || /^\(hidden( card)?\)$/i.test(card.name)) return true;
  return cache.get(keyOf(card.picName ? printed(card) : card)) === 'none' || !isKeyed(card) && !card.set && !card.token && Array.isArray(card.types) && !card.types.length;
}
export const LOAD_AGAIN = [3000, 15000, 60000];   // a picture that didn't come: again after so long

/** Bigger version for the inspector (Scryfall 'large'); local images are already full size. */
export const largeUrl = url => url ? url.replace('version=normal', 'version=large').replace('/normal/', '/large/') : url;
