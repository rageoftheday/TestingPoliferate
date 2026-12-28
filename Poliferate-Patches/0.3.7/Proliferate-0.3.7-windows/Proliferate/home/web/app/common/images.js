// Proliferate: card image loader for the app shell. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// Same rules as the table (table/images.js, QA #36):
//   1. the local Forge/NeoForge cache (/pic?set=&name=&art=) on this server only, tried once per card;
//   2. Scryfall's API for that exact printing (set + collector number), used only when the printing is English;
//   3. Scryfall's default printing for the exact name (always English).
// Everything goes through one queue (common/scryqueue.js: Scryfall's limits, what is on the screen first, a pause for all after a refusal).
// Cards that are wanted at the same moment are asked for together, up to 75 in one question. Every answer, a working URL or "none", is
// cached, so nothing that isn't there is asked again this session. Card images are never altered or cropped;
// deck banners use Scryfall's own art_crop image of the card.
// While an image loads (or if none exists) a styled text frame shows the card name.
import { url as apiUrl } from './api.js';
import { peekCard, lookupCard } from './cards.js';
import { scrySet, foreignPicked, tokenNames } from './printfacts.js';
import { ask, nudge } from './scryqueue.js';

const SS_KEY = 'stackwise.img.v2';
const cache = new Map();          // key -> url | 'none'
const doubted = new Map();        // key -> url that didn't load: kept on disk until there is a new answer (perhaps only the connection was gone)
const waiting = new Map();        // key -> {p: Promise<url|null>, t: {prio}}
// R9c: kept between launches (localStorage; it was sessionStorage, so every start looked every picture up again and
// the Home deck tiles took seconds). 'none' answers are not kept across launches: a picture may exist next time.
try { for (const [k, v] of JSON.parse(localStorage.getItem(SS_KEY) || sessionStorage.getItem(SS_KEY) || '[]')) if (v !== 'none') cache.set(k, v); } catch { /* none */ }
try { localStorage.removeItem('stackwise.img.v1'); } catch { /* old cache: it kept non-English printings */ }

let saveTimer = 0;
function persist() {
  if (saveTimer) return;
  saveTimer = setTimeout(() => {
    saveTimer = 0;
    const keep = [...doubted, ...cache].filter(([, v]) => v !== 'none' && /^https:/.test(v)).slice(-2000);
    try { localStorage.setItem(SS_KEY, JSON.stringify(keep)); } catch { try { sessionStorage.setItem(SS_KEY, JSON.stringify(keep)); } catch { /* full */ } }
  }, 1500);
}

let picDead = 0, picOk = 0;       // stop asking /pic if it never answers (old server or no local cache)

// ------------------------------------------------------------------ Scryfall
const AT_ONCE = 75, GATHER = 30;
/** One question, one try (the "Change printing" window). t = {transient}: set when there was no answer, not "not found". */
export async function scryJson(path, t) {
  const r = await ask({ path, once: true, prio: () => 3 });
  if (t && r.transient) t.transient = true;
  return r.json || null;
}
/** One question that stays in the queue until it is answered. t = {prio, transient}. */
async function scryGet(path, t) {
  const r = await ask({ path, prio: () => t.prio });
  if (r.transient) t.transient = true;
  return r.json || null;
}

/* Cards wanted by set and number, or by name: everything that waits goes out in one question, the most urgent first. */
const wishes = [];
let gather = 0, gatherFrom = 0;
const pathOf = w => w.set ? `/cards/${encodeURIComponent(w.set)}/${encodeURIComponent(w.number)}` : `/cards/named?exact=${encodeURIComponent(w.name)}`;
const plain = s => String(s || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
const isIt = (d, w) => w.set ? d.set === w.set && String(d.collector_number) === w.number
  : plain(d.name) === plain(w.name) || (d.card_faces || []).some(f => plain(f.name) === plain(w.name)) || plain(d.name.split(' // ')[0]) === plain(w.name.split(' // ')[0]);
function wish(w, t) {
  return new Promise(done => {
    wishes.push({ ...w, t, done });
    const now = Date.now();
    if (!gather) gatherFrom = now;
    clearTimeout(gather);
    gather = setTimeout(sendWishes, Math.max(0, Math.min(GATHER, gatherFrom + 4 * GATHER - now)));   // (the last of a page come a moment after the first)
  });
}
let asking = 0;   // questions that have not taken their cards yet
async function sendWishes() {
  gather = 0;
  if (scouts && Date.now() - gatherFrom < 300) { gather = setTimeout(sendWishes, GATHER); return; }   // more are on their way: this PC is just asked for its own pictures
  if (!wishes.length || asking * AT_ONCE >= wishes.length) return;
  let part = [], took = false;
  asking++;
  const top = l => l.reduce((n, w) => Math.max(n, w.t.prio), -9);
  const r = await ask({
    prio: () => top([...part, ...wishes]),
    slow: () => { const l = [...part, ...wishes]; return !(l.length === 1 && l[0].set); },
    make: () => {
      if (!took) { took = true; asking--; }
      wishes.unshift(...part);   // a second try takes the most urgent of now
      part = wishes.map((w, i) => [w, i]).sort((a, b) => b[0].t.prio - a[0].t.prio || a[1] - b[1]).slice(0, AT_ONCE).map(x => x[0]);
      for (const w of part) wishes.splice(wishes.indexOf(w), 1);
      sendWishes();
      if (!part.length) return null;
      if (part.length === 1) return { path: pathOf(part[0]) };
      const ids = new Map(part.map(w => [pathOf(w), w.set ? { set: w.set, collector_number: w.number } : { name: w.name }]));
      return { path: '/cards/collection', body: { identifiers: [...ids.values()] } };
    },
  });
  if (part.length === 1 || r.transient) { for (const w of part) { if (r.transient) w.t.transient = true; w.done(r.json || null); } return; }
  for (const w of part) {
    const hit = r.json && (r.json.data || []).find(d => isIt(d, w));
    // a name it doesn't know in a list, or a list it didn't want: that card alone, as before
    if (hit || r.json && w.set) w.done(hit || null); else scryGet(pathOf(w), w.t).then(w.done);
  }
}

function imageOf(j, name, version) {
  if (!j) return null;
  if (j.image_uris && j.image_uris[version]) return j.image_uris[version];
  const faces = j.card_faces || [];
  const f = faces.find(x => tokenNames(String(name)).includes(x.name) && x.image_uris) || faces.find(x => x.image_uris);
  return (f && f.image_uris && f.image_uris[version]) || null;
}

// #36: the server answers 204 No Content for a card it has no local picture of (a 404 used to put an error in the
// console for every miss). fetch() sees the status: 204 (or any non-image answer) is a miss, 200 is a hit (and the
// browser keeps the bytes, max-age=86400, so the <img> that follows loads from its cache).
async function askLocal(src) {
  try {
    const r = await fetch(src);
    if (r.status !== 200) return false;
    const type = r.headers.get('Content-Type') || '';
    if (!type.startsWith('image/')) return false;
    const b = await r.blob();
    return b.size > 0;
  } catch { return false; }
}

// Six tries tell whether this PC has pictures at all: the others wait for them, so that a hundred cards don't ask a hundred times for nothing
let scouts = 0, scoutBack = [];
async function probeLocal(src) {
  while (!picOk && picDead < 6 && picDead + scouts >= 6) await new Promise(r => scoutBack.push(r));
  if (picDead >= 6 && !picOk) return false;
  scouts++;
  const ok = await askLocal(src);
  scouts--;
  if (ok) { picOk++; picDead = 0; } else picDead++;
  const l = scoutBack; scoutBack = []; l.forEach(f => f());
  return ok;
}

// Round 8: a token made from a token script ("tokenSet"/"imageKey" from the server, no set/collectorNumber) is never
// looked up by name or number: only token art that matches it (same rules as table/images.js), else the text frame.
const isScriptToken = c => !!c && !!c.token && (c.tokenSet != null || !c.set && /^t:/.test(c.imageKey || ''));
const tokenName = n => String(n || '').replace(/\s+Token$/i, '').trim();
const normText = t => String(t || '').toLowerCase().replace(/\([^)]*\)/g, ' ').replace(/^[^.\n]* is legendary\.?$/gm, ' ')
  .replace(/\b(this (creature|token|artifact|enchantment|permanent)|cardname)\b/g, '~').replace(/[^a-z0-9{}~+\/-]+/g, ' ').trim();
function sameRulesText(a, b) {
  const x = normText(a), y = normText(b);
  if (!x || !y) return !x && !y;
  if (x === y) return true;
  const A = new Set(x.split(' ')), B = new Set(y.split(' '));
  let both = 0;
  for (const w of A) if (B.has(w)) both++;
  return both / (A.size + B.size - both) >= 0.6;
}
function tokenPT(c) {
  const pt = (c.tokenPT || '').split('/');
  return pt.length === 2 ? pt : [c.basePower ?? c.power, c.baseToughness ?? c.toughness];
}
function tokenMatches(j, c) {
  if (!j || (j.lang || 'en') !== 'en') return false;
  const want = tokenNames(tokenName(c.name));
  const face = (j.card_faces || []).find(f => want.includes(f.name)) || j;
  const type = face.type_line || j.type_line || '';
  if (!/\bToken\b/.test(type) && !/token/.test(j.layout || '')) return false;
  if (!want.includes(face.name || '')) return false;
  const cols = x => (x || []).slice().sort().join('');
  if (cols(face.colors || j.colors) !== cols(c.colors)) return false;
  const [pw, th] = tokenPT(c);
  if (pw != null && String(face.power ?? '') !== String(pw)) return false;
  if (th != null && String(face.toughness ?? '') !== String(th)) return false;
  return sameRulesText(c.tokenText ?? c.text ?? '', face.oracle_text ?? j.oracle_text ?? '');
}
async function resolveToken(c, version, t) {
  const name = tokenName(c.name);
  if (version === 'normal' && c.imageKey && (picDead < 6 || picOk)) {   // Forge's own token picture, by its image key
    const u = apiUrl(`/pic?token=${encodeURIComponent(c.imageKey)}`);
    if (await probeLocal(u)) return u;
  }
  if (c.tokenSet && c.tokenNumber) {   // Scryfall's token printing ("t" + set), only if it really is this token
    const j = await scryGet(`/cards/t${encodeURIComponent(String(c.tokenSet).toLowerCase())}/${encodeURIComponent(c.tokenNumber)}`, t);
    if (tokenMatches(j, c)) { const u = imageOf(j, name, version); if (u) return u; }
  }
  const [pw, th] = tokenPT(c);
  const names = tokenNames(name).map(n => `!"${n.replace(/"/g, '')}"`);
  let q = `t:token ${names.length > 1 ? `(${names.join(' or ')})` : names[0]} c=${(c.colors && c.colors.length ? c.colors.join('') : 'c').toLowerCase()}`;
  if (pw != null && /^\d+$/.test(String(pw))) q += ` pow=${pw}`;
  if (th != null && /^\d+$/.test(String(th))) q += ` tou=${th}`;
  const res = await scryGet(`/cards/search?include_extras=true&q=${encodeURIComponent(q)}`, t);
  for (const j of (res && res.data) || []) if (tokenMatches(j, c)) { const u = imageOf(j, name, version); if (u) return u; }
  return null;
}

function printing(card) {
  if (isScriptToken(card)) {
    return { name: card.name, set: '', collectorNumber: '', art: '', token: true, scriptToken: true, imageKey: card.imageKey || '',
      tokenSet: card.tokenSet || '', tokenNumber: card.tokenNumber || '', tokenText: card.tokenText, tokenPT: card.tokenPT,
      text: card.text, colors: card.colors || [], basePower: card.basePower, baseToughness: card.baseToughness,
      power: card.power, toughness: card.toughness };
  }
  const known = !card.set || !card.collectorNumber ? peekCard(card.name) : null;
  return {
    name: card.name,
    set: card.set || (known && known.set) || '',
    collectorNumber: card.collectorNumber || (known && known.collectorNumber) || '',
    art: card.art ?? (known && known.art) ?? '',
    token: !!card.token && !card.set,   // (fb-0123: with a card's own printing it is a copy of that card, found by name too)
  };
}

/** fb-0099: the paper card an Alchemy version ("A-Moon-Circuit Hacker", number "A-67") was made from, or null (as in table/images.js). */
const paperCard = c => /^A-\S/.test(c.name || '') && !c.scriptToken ? { ...c, name: c.name.slice(2), collectorNumber: String(c.collectorNumber || '').replace(/^A-?/i, '') } : null;

async function resolve(c, version, t) {
  const u = await resolveExact(c, version, t);
  if (u || t.transient) return u;
  const paper = paperCard(c);   // only when the name as it stands has none
  return paper ? resolveExact(paper, version, t) : null;
}

async function resolveExact(c, version, t) {
  if (c.scriptToken) return resolveToken(c, version, t);
  // 1. the local image cache (full card images only), one origin, one try
  if (version === 'normal' && c.set && (picDead < 6 || picOk)) {
    const u = apiUrl(`/pic?set=${encodeURIComponent(c.set)}&name=${encodeURIComponent(c.name)}&art=${c.art || ''}`);
    if (await probeLocal(u)) return u;
  }
  // 2. this exact printing, if it is English
  if (c.set && c.collectorNumber) {
    const j = await wish({ set: scrySet(c.set), number: String(c.collectorNumber) }, t);
    if (j && ((j.lang || 'en') === 'en' || foreignPicked(c.set, c.collectorNumber))) { const u = imageOf(j, c.name, version); if (u) return u; }
  }
  if (c.token) return null;
  // 3. Scryfall's default printing for the name (English)
  const u = imageOf(await wish({ name: c.name }, t), c.name, version);
  if (u || t.transient) return u;
  // 4. a card Scryfall calls by another name ("Eleven, the Mage" is "Cecily, Haunted Mage" there): the game knows the set and number
  //    of the printing with this name on it, and that is the same card
  const own = await lookupCard(c.name).catch(() => null);
  if (!own || !own.set || !own.collectorNumber || own.set === c.set && String(own.collectorNumber) === String(c.collectorNumber)) return null;
  const j = await wish({ set: scrySet(own.set), number: String(own.collectorNumber) }, t);
  return j && (j.lang || 'en') === 'en' ? imageOf(j, c.name, version) : null;
}

const keyOf = (c, version) => c.scriptToken ? `${version}|tok2|${c.name}|${c.imageKey}|${c.tokenSet}|${c.tokenNumber}|${c.colors.join('')}|${c.tokenPT || ''}`
  : `${version}|${c.name}|${c.set}|${c.collectorNumber}|${c.art}`;

/**
 * 0.3.6 (Deck Builder): the pictures of a whole deck or page at once, before anything that waits (prio 2; less = not on the screen yet).
 * each(card, url | null) is called as soon as a picture is known.
 */
export const imageUrls = (list, each = () => {}, version = 'normal', prio = 2) => Promise.all(list.map(card => imageUrl(card, version, prio).then(u => { each(card, u || null); return u; })));

/**
 * What Scryfall says about certain printings: list = [{set, number}] -> Map "set|number" -> {pid (TCGplayer), usd, foil, borderless}.
 * Asked once per printing and session. Offline: an empty map.
 */
const facts = new Map();
export async function printingFacts(list) {
  const key = p => `${scrySet(p.set)}|${p.number}`, out = new Map(), want = [...new Map(list.map(p => [key(p), p])).values()].filter(p => !facts.has(key(p)));
  for (let i = 0; i < want.length; i += 75) {
    const r = await ask({ once: true, path: '/cards/collection', body: { identifiers: want.slice(i, i + 75).map(p => ({ set: scrySet(p.set), collector_number: String(p.number) })) } });
    for (const c of r.json && r.json.data || []) facts.set(`${c.set}|${c.collector_number}`, { pid: c.tcgplayer_id || 0, usd: +c.prices?.usd || null, foil: +(c.prices?.usd_foil || c.prices?.usd_etched) || null, borderless: c.border_color === 'borderless' });
  }
  for (const p of list) if (facts.has(key(p))) out.set(`${p.set}|${p.number}`, facts.get(key(p)));
  return out;
}

/**
 * Resolve the image URL for a card ({name, set?, collectorNumber?, art?}); null if there is none. While Scryfall is busy or away it stays open
 * and answers when the picture is known. version: normal | art_crop; prio: 0 = when there is time, 1 = a tile, 2 = the page that is open.
 */
export function imageUrl(card, version = 'normal', prio = 0) {
  // R15 live-owner: a hidden card has no picture (it asked Scryfall for "(hidden)": a 404 in the console)
  if (!card || !card.name || /^\(hidden( card)?\)$/i.test(card.name)) return Promise.resolve(null);
  const c = printing(card);
  const key = keyOf(c, version);
  const known = cache.get(key);
  if (known) return Promise.resolve(known === 'none' ? null : known);
  const w = waiting.get(key);
  if (w) { if (prio > w.t.prio) { w.t.prio = prio; nudge(); } return w.p; }
  const t = { prio, transient: false };
  const p = resolve(c, version, t).then(u => { if (u || !t.transient) { doubted.delete(key); cache.set(key, u || 'none'); persist(); } return u || null; },
    () => { cache.set(key, 'none'); persist(); return null; }).finally(() => waiting.delete(key));
  waiting.set(key, { p, t });
  return p;
}

/** The address of this card's picture didn't load: it is looked up again next time. */
export function forget(card, version = 'normal') {
  const c = printing(card), key = keyOf(c, version);
  if (/^https:/.test(cache.get(key) || '')) { doubted.set(key, cache.get(key)); cache.delete(key); }
}
export const LOAD_AGAIN = [3000, 15000, 60000];   // a picture that didn't load: again after so long

/** The picture of exactly this printing, in whatever language it has, or null: never another printing's (the "Change printing" window). */
export async function exactUrl({ name, set, collectorNumber, art }) {
  if ((art || 0) < 99) {
    const u = apiUrl(`/pic?set=${encodeURIComponent(set)}&name=${encodeURIComponent(name)}&art=${art || ''}`);
    if ((picDead < 6 || picOk) && await probeLocal(u)) return u;
  }
  return imageOf(await scryJson(`/cards/${encodeURIComponent(scrySet(set))}/${encodeURIComponent(collectorNumber)}`), name, 'normal');
}

/**
 * A card picture element: a text frame at once, the image fades in when it arrives.
 * opts.width (px) sets --w; opts.version (normal | art_crop).
 */
export function cardImage(card, opts = {}) {
  const box = document.createElement('div');
  box.className = 'card-img';
  if (opts.width) box.style.setProperty('--w', opts.width + 'px');
  box.dataset.card = card.name;
  if (opts.noPreview) box.dataset.nopreview = '';
  const frame = document.createElement('div');
  frame.className = 'frame';
  frame.innerHTML = `<div class="t"></div><div class="art-ph skeleton"></div><div class="ty"></div>`;
  frame.querySelector('.t').textContent = card.name;
  frame.querySelector('.ty').textContent = card.typeLine || '';
  box.appendChild(frame);
  box.setAttribute('role', 'img');
  box.setAttribute('aria-label', card.name);
  const version = opts.version || 'normal', ph = frame.querySelector('.art-ph');
  const calm = () => { ph.classList.remove('skeleton'); ph.style.background = 'rgba(255,255,255,.04)'; };
  const slow = setTimeout(calm, 20000);   // no connection: it doesn't shimmer for ever; the picture still comes when there is one
  const show = n => imageUrl(card, version, 1).then(src => {
    clearTimeout(slow);
    if (!src) return calm();
    const img = document.createElement('img');
    img.alt = card.name;
    img.decoding = 'async';
    img.onload = () => { img.classList.add('loaded'); box.classList.add('has-img'); };
    img.onerror = () => { img.remove(); calm(); if (n < LOAD_AGAIN.length) setTimeout(() => { if (!box.isConnected) return; forget(card, version); show(n + 1); }, LOAD_AGAIN[n]); };
    img.src = src;
    box.appendChild(img);
  });
  show(0);
  return box;
}

/** Fill an <img> with Scryfall's art crop of a card (deck banners). */
export function artInto(img, name) {
  imageUrl({ name }, 'art_crop').then(src => {
    if (!src) return;
    img.alt = img.alt || '';
    img.onload = () => img.classList.add('loaded');
    img.src = src;
  });
}
