// Proliferate: invites, friend requests and who asks to join your table, said on every page (the shell's look at /api/status brings them: Friends.news).
// A short message with one button, a number on the menu, no sound, and nothing during a game. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { post } from './api.js';
import { toast } from './ui.js';
import { gameMounted } from './game.js';

const said = new Set();
let playing = null, first = true;

/** p = status.people (undefined while the friends list isn't used). */
export function friendNews(p) {
  const nav = document.querySelector('.nav-item[data-route="online"]'), n = p ? p.invites.length + p.asks.length + p.knocks.length : 0;
  let b = nav?.querySelector('.fr-badge');
  if (!n) b?.remove();
  else if (nav) { if (!b) { b = document.createElement('span'); b.className = 'fr-badge'; nav.append(b); } b.textContent = n; b.setAttribute('aria-label', `${n} new`); }
  if (!p) return;
  const now = gameMounted();   // friends see "In a game" and don't expect an answer
  if (now !== p.playing && now !== playing) { playing = now; post('/api/online/friends/state', { playing: now }).catch(() => {}).then(() => { playing = null; }); }
  const news = [...p.invites.map(i => ['i' + i.id + i.at, `${i.name} invites you to a game`, 'Join', '#/online?invite=' + encodeURIComponent(i.id)]),
    ...p.asks.map(a => ['a' + a.id, `${a.name} wants to be your friend`, 'Look', '#/online?tab=friends']),
    ...p.knocks.map(k => ['k' + k.id, `${k.name} asks to join your table`, 'Look', '#/online']),
    ...(p.letIn ? [['l' + p.letIn, `${p.letIn} lets you in: your seat waits a minute`, 'Go there', '#/online?tab=find']] : [])];
  const here = /^#\/?online/.test(location.hash), keys = new Set(news.map(x => x[0]));
  for (const k of said) if (!keys.has(k)) said.delete(k);   // (asked again later: said again)
  if (now) return;
  for (const [key, text, label, to] of news) {
    if (said.has(key)) continue;
    said.add(key);
    if (here || first && key[0] === 'a') continue;   // (old requests: the number on the menu is enough)
    toast(text, '', 15000, { label, run: () => { location.hash = to; } });
  }
  first = false;
}
