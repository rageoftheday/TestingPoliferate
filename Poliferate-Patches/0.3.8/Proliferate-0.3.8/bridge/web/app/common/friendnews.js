// Proliferate: invites, friend requests and who asks to join your table, said on every page (the shell's look at /api/status brings them: Friends.news).
// A short message with one button, a number on the menu, and nothing during a game. While another window is in front an invite is also heard, once (awaynote.js). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { post } from './api.js';
import { toast } from './ui.js';
import { gameMounted } from './game.js';
import { askNews, toTable } from './joinnotes.js';
import { awayNote, over, plainName } from './awaynote.js';
import { says } from './findgame.js';

/** "Smiles invites you: Bracket 2, 2 seats free"; from an app or relay that says no bracket: the format. */
const invites = i => `${i.name} invites you: ${i.bracket ? `Bracket ${i.bracket}` : i.format === 'constructed' ? 'Constructed' : 'Commander'}, ${i.free} seat${i.free === 1 ? '' : 's'} free`;

const said = new Set();
let playing = null, first = true;
/** Play with friends is open: it takes the invite itself, without being drawn anew (its room and what it knows stay). */
export const taker = { take: null };

/** p = status.people (undefined while the friends list isn't used). */
export function friendNews(p) {
  const nav = document.querySelector('.nav-item[data-route="online"]'), n = p ? p.invites.length + p.asks.length + p.knocks.length : 0;
  let b = nav?.querySelector('.fr-badge');
  if (!n) b?.remove();
  else if (nav) { if (!b) { b = document.createElement('span'); b.className = 'fr-badge'; nav.append(b); } b.textContent = n; b.setAttribute('aria-label', `${n} new`); }
  if (!p) return;
  askNews(p.knocks);   // (another window is in front: a sound and the title)
  const now = gameMounted();   // friends see "In a game" and don't expect an answer
  if (now !== p.playing && now !== playing) { playing = now; post('/api/online/friends/state', { playing: now }).catch(() => {}).then(() => { playing = null; }); }
  const news = [...p.invites.map(i => ['i' + i.id + ' ' + i.at, invites(i), 'Join', '#/online?invite=' + encodeURIComponent(i.id), { label: 'No thanks', run: () => post('/api/online/friends/answer', { id: i.id, ok: false }).catch(() => {}) }]),
    ...p.asks.map(a => ['a' + a.id, `${a.name} wants to be your friend`, 'Look', '#/online?tab=friends']),
    ...p.knocks.map(k => ['k' + k.id, `${k.name} asks to join your table`, 'Look', '#/online']),
    ...(p.letIn ? [['l' + p.letIn, `${p.letIn} lets you in: your seat waits a minute`, 'Go there', '#/online?tab=friends']] : []),
    ...(p.hostSays ? [['s' + JSON.stringify(p.hostSays), `${p.hostSays.name}: ${says(p.hostSays.n, p.hostSays.t, p.hostSays.d)}`, 'Answer', '#/online?tab=friends']] : [])];   // (the host's ready sentence to me)
  const here = /^#\/?online/.test(location.hash), keys = new Set(news.map(x => x[0]));
  for (const k of said) if (!keys.has(k)) { said.delete(k); over(k.split(' ')[0]); }   // (asked again later: said again)
  if (now) return;
  for (const [key, text, label, to, other] of news) {
    if (said.has(key)) continue;
    said.add(key);
    if (key[0] === 'i') awayNote(key.split(' ')[0], 'invite', `${plainName(p.invites.find(i => key.startsWith('i' + i.id + ' ')).name, 'A friend')} invites you to a game`, text, toTable);
    if (key[0] === 'a' && !first) awayNote(key, 'friend', `${plainName(p.asks.find(a => key === 'a' + a.id).name)} wants to be your friend`);
    if (here && !(key[0] === 'i' && !document.querySelector('#frMain')) || first && key[0] === 'a') continue;   // (in a room the list isn't on the screen)
      // (old requests: the number on the menu is enough)
    toast(text, '', 15000, { label, run: () => { if (key[0] === 'i' && here && taker.take) taker.take(key.slice(1).split(' ')[0]); else location.hash = to; }, other });
  }
  first = false;
}
