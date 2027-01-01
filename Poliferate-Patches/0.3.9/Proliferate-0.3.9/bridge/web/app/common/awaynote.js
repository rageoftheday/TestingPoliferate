// Proliferate: somebody asks to join, an answer came, the game starts, and the player is looking at another window (player wish fb-0427): one soft sound,
// the window's title, and a message of the computer for whoever asked for it. Nothing while they look. The app (joinnotes.js), join.html and seek.html use it.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
const KEY = 'app.joinNote', ICON = new URL('../assets/brand/proliferate-bloom-256.png', import.meta.url).href;
const GAP = 20000, AGAIN = 60000;   // one sound for many requests at once; and who asks over and over is not said each time
/** Replaced in the page checks. */
export const parts = { play: chosen => import('./audio.js').then(a => a.playAway(chosen)).catch(() => {}), now: () => Date.now() };

/** The player has this window in front. */
export const looking = () => !document.hidden && (typeof document.hasFocus !== 'function' || document.hasFocus());

/** A name a stranger chose, as plain text for a message of the computer: no markup, nothing that reads as a link, not long. */
export function plainName(name, or = 'Someone') {
  const n = String(name ?? '').replace(/[\p{Cc}\p{Cf}\p{Zl}\p{Zp}<>]/gu, ' ').replace(/\s+/g, ' ').trim();
  if (!n || /:\/\/|www\.|[\p{L}\p{N}]\.\p{L}{2,}/iu.test(n)) return or;
  const l = [...n];
  return l.length > 24 ? l.slice(0, 23).join('').trim() + '…' : n;
}

// ---------------------------------------------------------------- saying it
const said = new Map(), sounded = new Map();   // key -> {at, gone}; kind -> when it was heard last
let count = 0, base = null, ours = '', watch = null, shown = null;
/**
 * Something happened. key = this one event (said once; '' = always new), kind = 'ask' | 'join' | 'full' | 'answer' | 'start' | 'invite' (one sound for many of a kind) | 'friend' (a request: only the title).
 * Returns whether the player was told: false when they look at the window, or know it already.
 */
export function awayNote(key, kind, title, text = '', run = null) {
  const now = parts.now(), old = said.get(key ||= 'n' + ++count);
  if (old && !(old.gone && now - old.at > AGAIN)) { old.gone = false; return false; }
  said.set(key, { at: now, gone: false });
  if (looking()) return false;
  if (kind === 'friend') { if (base === null) setTitle(title); return true; }   // (it can wait: no sound, and it never covers other news)
  const loud = now - (sounded.get(kind) ?? -1e9) >= GAP;
  if (loud) { sounded.set(kind, now); parts.play(telling()); }   // (ticked: heard also with "Silent when Proliferate is in the background")
  setTitle(title);
  tell(title, text, run, loud);
  return true;
}
/** It is over (they went away again): the same key is news again after a while. */
export const over = key => { const s = said.get(key); if (s) s.gone = true; };

function setTitle(t) {
  if (base === null) {
    base = document.title;
    const el = document.querySelector?.('title');
    if (el && typeof MutationObserver === 'function') {   // (the page shows another screen meanwhile, a game for example: the word stays)
      watch = new MutationObserver(() => { if (base !== null && !document.title.includes(ours)) { base = document.title; document.title = ours; } });
      watch.observe(el, { childList: true, characterData: true, subtree: true });
    }
  }
  document.title = ours = t + ' · Proliferate';
}
function back() {
  if (!looking()) return;
  try { shown?.close(); } catch { /* gone */ }
  shown = null; hushNote();
  setTimeout(() => {   // (after the table's own "Your move!" has put back what it found)
    if (base === null || !looking()) return;
    watch?.disconnect(); watch = null;
    if (document.title === ours) document.title = base;
    base = null; ours = '';
  }, 0);
}

// ---------------------------------------------------------------- a message of the computer, only for whoever asked for it with a click
/** Not in every browser: none on iPhones, not from a page on Android, not on a page without https (a home game's address). */
export const canTell = () => typeof Notification === 'function' && globalThis.isSecureContext === true && !/Android/i.test(navigator.userAgent);
const wish = on => { try { if (on == null) return localStorage.getItem(KEY) === '1'; if (on) localStorage.setItem(KEY, '1'); else localStorage.removeItem(KEY); } catch { /* private mode */ } return !!on; };
export const telling = () => canTell() && Notification.permission === 'granted' && wish();
function tell(title, body, run, loud) {
  if (!telling()) return;
  try {
    const n = shown = new Notification(title, { body, icon: ICON, tag: 'proliferate-join', renotify: loud, silent: true });   // (one at a time; the sound is ours, with its volume)
    n.onclick = () => { try { window.focus(); n.close(); } catch { /* gone */ } run?.(); };
  } catch { /* the browser has them, but not for pages */ }
}
/** An open game, for whoever switched that on (opentable.js): a message without any sound; it goes when they come back. */
export const mayTell = () => canTell() && Notification.permission === 'granted';
export const blocked = () => canTell() && Notification.permission === 'denied';
/** The browser's own question, only from a click. Resolves to its answer. */
export const askTell = () => new Promise(r => { const x = Notification.requestPermission(r); x?.then?.(r, () => r('default')); });   // (Safari once had only the callback)
let quiet = null;
export function quietNote(title, body, run) {
  hushNote();
  if (!mayTell()) return;
  try {
    const n = quiet = new Notification(title, { body, icon: ICON, tag: 'proliferate-open', silent: true });
    n.onclick = () => { try { window.focus(); n.close(); } catch { /* gone */ } run?.(); };
  } catch { /* the browser has them, but not for pages */ }
}
export function hushNote() { try { quiet?.close(); } catch { /* gone */ } quiet = null; }
/** The quiet choice, '' where there is nothing to choose: there the title tells it, and the sound if it is not silent in the background. */
export const tellChoice = label => canTell() ? `<label class="ol-check ol-tell" title="A sound and a message on your screen while another window is in front"><input type="checkbox" data-tell ${telling() ? 'checked' : ''}><span>${label} <span data-tellsays role="status"></span></span></label>` : '';
async function choose(box) {
  const says = box.closest('label')?.querySelector('[data-tellsays]'), word = t => { if (says) says.textContent = t; };
  word('');
  if (!box.checked) { wish(false); return; }
  let p = Notification.permission;
  if (p === 'default') { box.checked = false; p = await askTell(); }
  box.checked = p === 'granted';
  if (p === 'granted') wish(true);
  else if (p === 'denied') word('· Your browser blocks messages from this page. The title of this window still tells you.');
}

if (typeof document !== 'undefined' && document.addEventListener) {
  document.addEventListener('visibilitychange', back);
  globalThis.addEventListener?.('focus', back);
  document.addEventListener('change', e => { if (e.target.matches?.('[data-tell]')) choose(e.target); });
}
