// Proliferate: "Smiles is looking for 2 more players" (Dec 28, 2026): one small quiet card in the menus while somebody hosts an open table, to join,
// say "Not now" to, or ignore; only for whoever switched on "Tell me when a game opens" (Dec 29, 2026). A window behind others: a silent message of the computer instead. The rules (docs/MULTIPLAYER.md "Somebody needs players") and the card. No sound, no focus, nothing during a game.
// The tables come from this PC's own server (/api/online/friends/listen, OpenTables.java). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { post } from './api.js';
import { announce, esc, icon } from './ui.js';
import { gameMounted } from './game.js';
import { askTell, blocked, canTell, hushNote, looking, mayTell, plainName, quietNote } from './awaynote.js';
import { loadAppSettings, saveAppSettings } from './store.js';
import { limit, other, POWER, sortTables } from './findgame.js';
import { DISCORD_URL } from './bugreport.js';

const KEY = 'app.tableCard', MIN = 60_000;
/** GAP: one card in this time. QUIET: after "Not now" none, and none about the same host. OPEN: so long a table is open before anybody hears of it. SHOW: the card. */
export const GAP = 30 * MIN, QUIET = 120 * MIN, OPEN = 30_000, SHOW = 15_000;
const ASK = 15_000;

// ---------------------------------------------------------------- rules, no page in them
/** Would I sit there? me = {format, bracket (0 = not known), v}: my kind of game, one bracket up or down, a seat free, long enough open, the same rules version. */
export const fits = (t, me) => t.free > 0 && t.ms >= OPEN && t.format === me.format && !other(t, me) && (!me.bracket || !limit(t) || Math.abs(limit(t) - me.bracket) <= 1);
const lately = (at, now, ms) => at > 0 && at <= now && now - at < ms;   // (a clock that was set back holds nothing for ever)
/** "Not now" still counts. */
export const hushed = (mem, now) => lately(mem.no, now, QUIET);
/** The table for a card right now, or null. mem = {at: the last card, no: the last "Not now", ids: {table: when}, hosts: {name: when}}. */
export function choose(tables, me, mem, now) {
  if (hushed(mem, now) || lately(mem.at, now, GAP)) return null;
  return sortTables((tables || []).filter(t => fits(t, me) && !mem.ids?.[t.id] && !lately(mem.hosts?.[t.name], now, QUIET)), me)[0] || null;
}
/** What is remembered after a card: a table once for good, its host for two hours (opening another table brings no second card). */
export function shown(mem, t, now) {
  const keep = (o, ms) => Object.fromEntries(Object.entries(o || {}).filter(([, at]) => lately(at, now, ms)));
  return { ...mem, at: now, ids: { ...keep(mem.ids, 24 * 60 * MIN), [t.id]: now }, hosts: { ...keep(mem.hosts, QUIET), [t.name]: now } };
}
export const needs = t => `${t.name} is looking for ${t.free} more player${t.free === 1 ? '' : 's'}`;
export const kind = t => t.format === 'constructed' ? 'Constructed' : t.bracket ? `Bracket ${t.bracket}` : POWER[t.power] || POWER[0];

// ---------------------------------------------------------------- the page
const read = (k, s = localStorage) => { try { return JSON.parse(s.getItem(k) || '{}') || {}; } catch { return {}; } };
const save = m => { try { localStorage.setItem(KEY, JSON.stringify(m)); } catch { /* private mode */ } };
const root = () => document.documentElement;
/** Off until somebody switches it on; without it nothing is asked from the relay for this. */
export const wanted = () => loadAppSettings().openGames === true && !root().classList.contains('lite');
/** The switch (Join a game, Settings), from its click: the browser's question about messages comes with it. */
export async function switchTell(on) {
  const { tableCards, ...a } = loadAppSettings();   // (tableCards = the switch before this one, on for everybody)
  saveAppSettings({ ...a, openGames: !!on, ...(on ? {} : { tableCards: false }) });
  if (!on) return hushNote();
  save({ ...read(KEY), no: 0 });
  if (canTell() && Notification.permission === 'default') await askTell();
}
/** What it says about itself. */
export const tellSays = () => !wanted() ? "Off. You won't hear a thing unless you want to." : 'Games that fit your deck, never while you play.' + (blocked() ? ' Your browser blocks messages, so you see them in the menus only.' : '');
/** The pinned message about the tag "Looking to play" in find-a-game on our Discord. TAG_MESSAGE = its number, known once tools/discord_tags.py has written it; '' = the channel. */
const TAG_MESSAGE = '';
export const TAG_URL = 'https://discord.com/channels/1584682120440324228/1586214793654837328' + (TAG_MESSAGE && '/' + TAG_MESSAGE);

/** A seat at a friend's table is known to its window only; that one tells the others (a window behind looks once a minute at least). */
const SEAT = 'online.seated', seated = () => !!read('online.guest', sessionStorage).url;

/** Somebody is in the middle of something: no card. */
function busy() {
  const a = document.activeElement;
  return gameMounted() || root().classList.contains('in-game') || !looking() || /^#\/?(game|online|lab|tournament)(?![a-z])/.test(location.hash) || seated() || lately(+read(SEAT), Date.now(), 90_000)
    || !!document.querySelector('dialog[open], .tour-layer, .more-sheet') || !!a && (a.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(a.tagName));
}
/** Another window is in front (so it has the card), or a game runs in one: then nothing from a window behind. */
const FRONT = 'app.front', PLAYS = 'app.plays';
const taken = () => gameMounted() || root().classList.contains('in-game') || seated() || [[SEAT, 90_000], [FRONT, 15_000], [PLAYS, 90_000]].some(([k, ms]) => lately(+read(k), Date.now(), ms));
const mark = k => { try { localStorage.setItem(k, String(Date.now())); } catch { /* private mode */ } };
/** My deck of the last time, as Play with friends has it, and its bracket where one is known. */
async function mine(v) {
  const o = read('app.online'), format = o.format === 'constructed' ? 'constructed' : 'commander';
  if (format === 'constructed' || !/^(file|precon):/.test(o.deck || '')) return { format, bracket: 0, v };
  try { const m = await import('./decktile.js'); await m.ensureExtras(); return { format, bracket: +(/^B(\d)$/.exec(m.tileShort(o.deck)) || [])[1] || 0, v }; } catch { return { format, bracket: 0, v }; }
}
const ask = more => post('/api/online/friends/listen', { on: true, relay: read('app.online').relay || '', ...more });

let card = null, told = '', asked = 0, asking = false, testing = false;
/** The shell's look every five seconds. s = /api/status. */
export async function openTables(s, now = Date.now()) {
  testing = s.status === 'running';
  if (seated()) mark(SEAT);
  if (card && (busy() || testing)) card.close();
  if (!s.online || !wanted()) { if (asked) { asked = 0; card?.close(); hushNote(); badge(0); post('/api/online/friends/listen', { on: false }).catch(() => {}); } return; }
  if (looking()) mark(FRONT);
  if (gameMounted()) mark(PLAYS);
  if (asking || document.hidden && !mayTell() || now - asked < (card ? 4000 : ASK - 1000)) return;
  asked = now; asking = true;
  try {
    const r = await ask(), l = r?.tables || [], me = l.length ? await mine(r.v) : null, open = me && !r.busy ? l.filter(t => fits(t, me)) : [], mem = read(KEY);
    if (!wanted()) return;
    badge(hushed(mem, now) ? 0 : open.length);
    if (card) { const t = open.find(t => t.id === card.id); if (t) card.paint(t); else card.close(); return; }
    if (told && !open.some(t => t.id === told)) { told = ''; hushNote(); }   // (the message is about a table that is gone)
    const behind = !looking(), no = () => behind ? looking() || !mayTell() || taken() : busy();
    const t = r.busy || testing || no() ? null : choose(open, me, mem, now);
    if (!t || !behind && !room(t)) return;   // (no place that covers nothing: nothing is used up, and the number is there)
    const again = await ask({ show: true }), still = again?.card && (again.tables || []).find(x => x.id === t.id && fits(x, me));   // (one window only; and the seat is free at this very moment)
    if (!still || no()) return;
    save(shown(read(KEY), still, now));
    if (!behind) return show(still);
    told = still.id;
    quietNote(needs({ ...still, name: plainName(still.name, 'Somebody') }), kind(still) + '. Click to see the table.', () => { if (!gameMounted()) location.hash = '#/online'; });
  } catch { /* no word about it: the next look */ } finally { asking = false; }
}

/** The quiet number at Play with friends; invites and requests (friendnews.js) go before it. */
function badge(n) {
  const nav = document.querySelector('.nav-item[data-route="online"]');
  let b = nav?.querySelector('.ot-num');
  if (!n || nav?.querySelector('.fr-badge')) { b?.remove(); return; }
  if (!nav) return;
  if (!b) { b = document.createElement('span'); b.className = 'ot-num'; nav.append(b); }
  if (b.textContent !== String(n)) b.textContent = n;
  b.title = `${n} open table${n === 1 ? '' : 's'} you could join`;
  b.setAttribute('aria-label', b.title);
}

/** Under the menu, on nothing; a little tighter where that is not enough. False = no room for it (a low or narrow window, a phone): then the number in the menu is all. */
function place(el) {
  const items = [...document.querySelectorAll('.nav .nav-item')].map(e => e.getBoundingClientRect()).filter(r => r.height), foot = document.getElementById('serverDot')?.getBoundingClientRect(), nav = document.querySelector('.nav')?.getBoundingClientRect();
  if (!nav || nav.width < 190 || !items.length || !foot?.height) return false;
  const top = Math.max(...items.map(r => r.bottom)), z = parseFloat(globalThis.getComputedStyle?.(document.getElementById('toasts')).zoom) || 1;   // (larger text zooms the notices)
  el.style.left = (nav.left + 12) / z + 'px'; el.style.width = (nav.width - 24) / z + 'px';
  for (const [low, gap] of [[false, 10], [true, 6]]) {
    el.classList.toggle('ot-low', low);
    el.style.bottom = (innerHeight - foot.top + gap) / z + 'px';
    if (foot.top - gap - el.offsetHeight * z >= top + gap) return true;
  }
  return false;
}
/** Is there room for this card? (Looked at without showing anything.) */
function room(t) {
  const box = document.getElementById('toasts'), el = box && draw(t);
  if (!el) return false;
  el.style.visibility = 'hidden'; box.append(el);
  const ok = place(el);
  el.remove();
  return ok;
}
function draw(t) {
  const el = document.createElement('div');
  el.className = 'toast ot-card';
  el.setAttribute('role', 'group'); el.setAttribute('aria-label', 'Somebody needs players'); el.setAttribute('aria-live', 'off');   // (said once, by announce)
  el.innerHTML = `<div class="ot-top"><div class="ot-text"><b></b><span></span></div><button type="button" class="ot-x" aria-label="Close" title="Close">${icon('close', 'sm')}</button></div>
    <div class="ot-acts"><button type="button" class="btn sm primary" data-ot="join">Join</button><button type="button" class="btn sm" data-ot="no" title="No card for two hours">Not now</button></div>`;
  el.querySelector('b').textContent = needs(t); el.querySelector('.ot-text span').textContent = kind(t);
  return el;
}

function show(t) {
  const box = document.getElementById('toasts');
  if (!box) return;
  const el = draw(t);
  const q = s => el.querySelector(s), move = () => { if (!place(el)) { close(); el.remove(); } }, close = () => { clearTimeout(timer); removeEventListener('resize', move); if (card === me) card = null; el.classList.add('out'); setTimeout(() => el.remove(), 300); };
  let timer = 0, left = SHOW;
  const run = () => { clearTimeout(timer); timer = setTimeout(close, left); }, hold = () => { clearTimeout(timer); left = 5000; };
  const me = card = { id: t.id, close, paint(x) { q('b').textContent = needs(x); q('.ot-text span').textContent = kind(x); move(); } };
  q('.ot-x').onclick = close;
  q('[data-ot="no"]').onclick = () => { save({ ...read(KEY), no: Date.now() }); badge(0); close(); };
  q('[data-ot="join"]').onclick = () => { close(); location.hash = '#/online?ask=' + encodeURIComponent(t.id); };
  el.addEventListener('keydown', e => { if (e.key === 'Escape') { e.stopPropagation(); close(); } });
  el.addEventListener('pointerenter', hold); el.addEventListener('focusin', hold);   // (it waits while the pointer or the keyboard is on it)
  el.addEventListener('pointerleave', () => { if (!el.contains(document.activeElement)) run(); }); el.addEventListener('focusout', e => { if (!el.contains(e.relatedTarget)) run(); });
  box.append(el);
  move(); addEventListener('resize', move);
  announce(`${needs(t)}. ${kind(t)}. Join and Not now are in the notice.`);
  run();
}

/** The result screen of an own game: one line, if somebody still needs players. leave = closes the table. */
export async function overLine(box, leave) {
  try {
    if (root().classList.contains('lite') || hushed(read(KEY), Date.now())) return;
    if (!wanted()) return;   // (off: not a word, the line about Discord neither)
    const r = await ask().catch(() => null), l = r?.tables || [];
    if (r?.busy) return;
    const me = l.length ? await mine(r.v) : null, t = me && sortTables(l.filter(x => fits(x, me)), me)[0], at = box.querySelector('.tw-over-stats');
    if (!at || box.querySelector('.tw-over-open')) return;
    if (!t) return discordLine(box, at);
    const p = document.createElement('p');
    p.className = 'tw-dim tw-over-open';
    p.innerHTML = `${esc(needs(t))}, ${esc(kind(t))}. <button type="button" class="tw-link">Join</button>`;
    p.querySelector('button').onclick = () => { leave(); setTimeout(() => { location.hash = '#/online?ask=' + encodeURIComponent(t.id); }, 50); };
    at.after(p);   // (seen without scrolling)
  } catch { /* nothing more than a line */ }
}

/** Nobody needs players right now: where people are. Once a day at most, never again after somebody went there (from here or from Home), and not under another request of ours. */
export const DISCORD = 'app.discordLine';
export const discordDue = (m, now) => !m.been && !(now - (m.at || 0) < 24 * 3600_000 && now >= (m.at || 0));
export const beenToDiscord = () => { try { localStorage.setItem(DISCORD, JSON.stringify({ ...read(DISCORD), been: true })); } catch { /* private mode */ } };
for (const e of ['click', 'auxclick']) globalThis.document?.addEventListener?.(e, x => { if (x.target.closest?.('[data-discord]')) beenToDiscord(); }, true);
function discordLine(box, at) {
  const m = read(DISCORD), now = Date.now();
  if (!discordDue(m, now) || box.querySelector('.support-note, .tw-over-rate')) return;
  localStorage.setItem(DISCORD, JSON.stringify({ ...m, at: now }));   // (cannot be written down: then no line, or it would come after every game)
  const p = document.createElement('p');
  p.className = 'tw-dim tw-over-open';
  p.innerHTML = `Want to play this deck against people? <a href="${DISCORD_URL}" target="_blank" rel="noopener" data-discord>Find players on Discord</a>.`;
  at.after(p);
}
