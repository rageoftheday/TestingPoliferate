// Proliferate: what happens at my table, or to my request to join one, while another window is in front (awaynote.js says it).
// Browsers slow down a page nobody sees, so while there is something to wait for a small clock of its own (a worker) keeps asking this PC's server.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { get } from './api.js';
import { gameMounted } from './game.js';
import { awayNote, over, looking, plainName, telling } from './awaynote.js';
import { says } from './findgame.js';

/** Why nothing came of asking at a table (Join a game shows the same words). */
export const KNOCK_WORDS = { no: 'The host said no this time. Try another table.', full: 'Somebody else was faster: that table is full.', gone: 'That table has closed.', slow: 'You asked a lot of tables in a short time. Wait a minute, then ask again.',
  over: 'That table is not looking for players any more. Look under Join a game for another one.', away: 'That host is away for a moment. Try again in half a minute.',
  busy: 'Too many people are asking at that table. Try again in a minute.', own: 'You have a table of your own. Close it first, then ask at another one.', late: "The host didn't answer. Try another table." };
const ANSWER = { in: 'The host lets you in', no: 'The host said no', full: 'That table is full', gone: 'That table has closed', late: "The host didn't answer" };
export const toTable = () => { if (!gameMounted() && !/^#\/?online/.test(location.hash)) location.hash = '#/online'; };
const names = l => { const [a, ...more] = l.map(p => plainName(p.name)); return more.length > 1 ? `${a} and ${more.length} others` : [a, ...more].join(' and '); };

/** A game against the AI while my table is open (waitgame.js): then its news is told during the game too, while another window is in front. */
let during = false;
export const inGame = on => { during = on; };
const silent = () => gameMounted() && !during, kindOf = k => gameMounted() && !telling() ? 'friend' : k;   // (not ticked: only the window's title; the game has enough sounds of its own)

let hosting = false, asking = false, asks = 0, words = 0, heard = '', here = null, free = 0;
const waiting = { list: new Set(), room: new Set() };
/** Who wants in at my table. from = 'list' (All open tables, Friends.knocks) or 'room' (with the link, the room's door). */
export function askNews(list, from = 'list') {
  const now = new Set(list.map(p => from + p.id));
  for (const k of waiting[from]) if (!now.has(k)) over(k);
  waiting[from] = now;
  if (silent()) return;
  for (const p of list) awayNote(from + p.id, kindOf('ask'), 'Someone wants to join', `${names([p, ...list.filter(x => x !== p)])} ${list.length > 1 ? 'want' : 'wants'} to join your table.`, toTable);
}
/** The friends list's view: who asks at my table, and what became of my own request. */
export function friendsNews(v) {
  if (v.knocks) { if (v.knocks.length) hosting = true; askNews(v.knocks); }
  const s = v.knock?.state || '', was = asking;
  asking = s === 'waiting';
  if (asking && !was) asks++;
  const S = v.knock?.said, said = S ? asks + JSON.stringify(S) : '';   // (the host has written a ready sentence)
  if (asking && said && said !== heard && !gameMounted()) awayNote('said' + ++words, 'answer', `${plainName(v.knock.name, 'The host')} wrote to you`, says(S.n, S.t, S.d), toTable);
  heard = said;
  if (was && s && !asking && !gameMounted()) awayNote('answer' + asks, 'answer', ANSWER[s] || 'Your request was answered', s === 'in' ? `${plainName(v.knock.name, 'The host')} lets you in. Come back to the table.` : KNOCK_WORDS[s] || KNOCK_WORDS.gone, toTable);
  clock();
}
/** My table (GET /api/online/lobby): who came in, and that it is full. */
export function roomNews(v) {
  hosting = !!v.hosting;
  if (!hosting) { here = null; askNews([], 'room'); clock(); return; }
  const people = v.seats.filter(s => s.kind === 'friend' && s.id), first = !here, came = first ? [] : people.filter(s => !here.has(s.id)), full = v.free === 0 && free > 0;
  here ||= new Set();
  for (const s of people) here.add(s.id);
  free = v.free || 0;
  askNews(v.started ? [] : v.door || [], 'room');
  if (came.length && !v.started && !silent()) awayNote('', kindOf(full ? 'full' : 'join'), full ? 'Your table is full' : 'Someone has joined', `${names(came)} ${came.length > 1 ? 'have' : 'has'} joined your table.${full ? ' Every seat is taken.' : ''}`, toTable);
  clock();
}

// ---------------------------------------------------------------- the clock
let stop = null;
const pages = new Set();
/** The page that is shown asks for itself while nobody sees it: fn(hidden). Returns how to end it. */
export function whileAway(fn) { pages.add(fn); return () => pages.delete(fn); }
function tick() {
  if (looking() || silent()) return;
  if (pages.size) { for (const f of pages) f(document.hidden); return; }
  if (hosting) get('/api/online/lobby').then(roomNews, () => {});
  get('/api/online/friends').then(friendsNews, () => {});
}
function clock() {
  if (!(hosting || asking)) { stop?.(); stop = null; return; }
  if (stop || typeof document === 'undefined') return;
  try {
    const url = URL.createObjectURL(new Blob(['setInterval(() => postMessage(0), 2000)'], { type: 'text/javascript' })), w = new Worker(url);
    w.onmessage = tick; stop = () => { w.terminate(); URL.revokeObjectURL(url); };
  } catch { const t = setInterval(tick, 2000); stop = () => clearInterval(t); }
}
