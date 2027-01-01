// Proliferate: when the quiet support line may be there, and when never again.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// One line, at a good moment only: on the result screen after a win, or under the win rate of a finished deck test. It is never on Home (there is only a plain button to the Support page),
// never during a game and never in the way of anything. All of this must be true:
//   - regular: 5 finished games or 3 finished tests, on at least 2 different evenings (after midnight is still the same evening)
//   - whoever just looks past it sees it at most 3 times ever: then after 25 games and tests and 14 days, then after 100 and 60 days
//   - ANY button on it ends it for good (also "No thanks"), so did every button on the two lines there were before 0.3.8
//   - quiet for 7 days after trouble: a game that broke or got stuck, a server that stopped, "Report a bug"
//   - never on the same evening as the rating line (ratenote.js), and never at a friend's table (table/supportnote.js)
// Settings can switch it off, and on again. Everything is counted in this browser only ("stackwise.supportNudge", kept in
// Documents\Proliferate\prefs.json by prefsync.js); nothing about it is sent anywhere.
import { loadAppSettings, linkIsSet, KOFI_PLACEHOLDER, bannerDismissed } from './store.js';

const KEY = 'stackwise.supportNudge', RATE_KEY = 'stackwise.rateLine';
const DAY = 86400000;
export const RULES = Object.freeze({ games: 5, tests: 3, evenings: 2, used: [0, 25, 100], gapDays: [7, 14, 60], quietDays: 7 });
const DEFAULTS = { games: 0, tests: 0, wins: 0, evenings: 0, lastEvening: '', shown: 0, lastShown: 0, ended: false, supported: false, troubleAt: 0, counted: [] };

/** The evening a moment belongs to: a game that ends at 4 in the morning is still last evening's. */
export function evening(t = Date.now()) { const d = new Date(t - 6 * 3600000); return `${d.getFullYear()}-${d.getMonth() + 1}-${d.getDate()}`; }

function load() {
  let s;
  try { s = Object.assign({}, DEFAULTS, JSON.parse(localStorage.getItem(KEY) || '{}')); } catch { s = { ...DEFAULTS }; }
  if (!Array.isArray(s.counted)) s.counted = [];
  if (s.v !== 2) {   // from the lines before 0.3.8: whoever pressed anything on them is not asked again; games count on
    let off = false;
    try { off = !!(bannerDismissed() || localStorage.getItem('stackwise.supportNoteOff')); } catch { /* none */ }
    s.ended = !!(s.ended || off || s.dismissals || s.clickedAt);
    if (s.games || s.tests) s.evenings = Math.max(1, s.evenings);
    for (const k of ['dismissals', 'clickedAt', 'snoozeUntil', 'snoozeGames', 'homeFrom', 'homeTo', 'migrated']) delete s[k];
    s.v = 2;
    save(s);
  }
  return s;
}
function save(s) { try { localStorage.setItem(KEY, JSON.stringify(s)); } catch { /* private mode */ } }

export function donateLink() {
  const a = loadAppSettings();
  return a.showSupportBanner !== false && linkIsSet(a.donateUrl, KOFI_PLACEHOLDER) ? a.donateUrl : null;
}
function due(s, now) {
  if (!donateLink() || s.ended || s.supported || s.shown >= RULES.used.length) return false;
  if (s.games < RULES.games && s.tests < RULES.tests || s.evenings < RULES.evenings) return false;
  if (s.games + s.tests < RULES.used[s.shown] || now - s.lastShown < RULES.gapDays[s.shown] * DAY) return false;
  if (now - s.troubleAt < RULES.quietDays * DAY) return false;
  let rated = 0; try { rated = +localStorage.getItem(RATE_KEY) || 0; } catch { /* none */ }
  return !rated || evening(rated) !== evening(now);
}
/** Counts one finished game or test, once. Returns the state when it is new, else null. */
function count(kind, id, now) {
  const s = load();
  if (id && s.counted.includes(id)) return null;
  if (id) s.counted = [...s.counted, id].slice(-60);
  s[kind] += 1;
  const e = evening(now);
  if (s.lastEvening !== e) { s.lastEvening = e; s.evenings += 1; }
  return s;
}
function offer(s, good, now) {
  const show = good && due(s, now);
  if (show) { s.shown += 1; s.lastShown = now; }
  save(s);
  return { show, time: s.shown, games: s.games };
}

/** A finished game (repeats of the same one are ignored, practice doesn't count). friends: somebody else sits at the table, so nothing is shown. */
export function gameOver({ id, won, practice, stuck, friends }, now = Date.now()) {
  if (practice) return { show: false };
  if (stuck) trouble(now);
  const s = count('games', id, now);
  if (!s) return { show: false };
  if (won) s.wins += 1;
  return offer(s, !!won && !stuck && !friends, now);
}
/** A finished Test vs AI run (not a cancelled or failed one). good: it has numbers to look at. */
export function testFinished(id, good = true, now = Date.now()) {
  const s = count('tests', id && 'test:' + id, now);
  return s ? offer(s, !!good, now) : { show: false };
}
/** Something went wrong, or a bug is being reported: no line for a week. */
export function trouble(now = Date.now()) { const s = load(); s.troubleAt = now; save(s); }

/** Any button on the line: it never comes back by itself. */
export function end() { const s = load(); s.ended = true; save(s); }
/** "I already do", and the Support page's check box (which can take it back). */
export function markSupporter(on = true) { const s = load(); s.supported = !!on; if (on) s.ended = true; save(s); }
/** Settings: the line switched on again by the player. Whoever supports it already is still left alone. */
export function reenable() { const s = load(); s.ended = false; s.shown = 0; s.lastShown = 0; save(s); }

export const gamesFinished = () => load().games;   // ratenote.js
export const isSupporter = () => load().supported;
/** Was the line there this evening? (The rating line waits for another one.) */
export const shownThisEvening = (now = Date.now()) => { const s = load(); return !!s.lastShown && evening(s.lastShown) === evening(now); };
