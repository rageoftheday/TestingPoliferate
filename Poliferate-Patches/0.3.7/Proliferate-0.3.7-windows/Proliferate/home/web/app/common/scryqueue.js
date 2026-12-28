// Proliferate: the one queue for everything the pages ask Scryfall (common/images.js, table/images.js). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   - Scryfall's limits: 2 a second for named, search and collection, 10 a second for the rest (docs/api/rate-limits; we stay below both).
//   - What is on the screen goes first (prio), however much is waiting.
//   - A refusal (429, 403), a failing server (5xx), no connection or no answer in 12 seconds stops everybody: for as long as Retry-After
//     says, else 2, 6, 15, 30, 60 seconds. Then ONE question finds out whether it answers again, and only then come the others.
//   - A question that got no answer stays in the queue, so no picture is lost because Scryfall was busy for a moment. (A refusal often comes
//     without the headers a page needs to read it; it looks like no connection then and is treated the same.)
const GAP = 125, SLOW_GAP = 550, NO_ANSWER = 12000, PAUSE = [2000, 6000, 15000, 30000, 60000], LONGEST = 3600000, HOLD = 'stackwise.scryhold';
const list = [];
let nextAny = 0, nextSlow = 0, until = 0, told = false, bad = 0, badAt = 0, goodAt = 0, trying = false, timer = 0, seq = 0;
const isSlow = p => /^\/cards\/(named|search|collection|random)\b/.test(p);
const slow = j => j.slow ? j.slow() : isSlow(j.path);
/** Nobody asks before this moment. Kept for a reload, which must not ask again at once. */
function held() {
  let s = 0;
  try { s = +sessionStorage.getItem(HOLD) || 0; } catch { /* none */ }
  return Math.max(until, s > Date.now() + LONGEST ? 0 : s);
}
/** Retry-After in ms (seconds or a date), or 0. */
export function retryAfter(v, now = Date.now()) {
  if (!v) return 0;
  const ms = /^\s*\d+\s*$/.test(v) ? +v * 1000 : Date.parse(v) - now;
  return ms > 0 ? Math.min(ms, LONGEST) : 0;
}

/**
 * Ask https://api.scryfall.com. job: {path} or {make: () => ({path, body}), slow: () => is it one of the two a second}, both called when its turn comes (null = nothing left to ask);
 * prio() (the highest goes first), once = no second try and no long wait. Resolves {status, json} or {transient: true}: no answer to be had.
 */
export function ask(job) {
  if (job.once && held() > Date.now() + 3000) return Promise.resolve({ transient: true });
  return new Promise(done => { list.push({ prio: () => 0, ...job, done, seq: seq++, tries: 0, not: 0, badSince: 0 }); pump(); });
}
/** Something waiting became more urgent. */
export const nudge = () => pump();

function pump() {
  clearTimeout(timer); timer = 0;
  if (trying || !list.length) return;
  const now = Date.now(), from = Math.max(nextAny, held());
  // after a refusal whoever tried least finds out, so that one question the server chokes on doesn't hold up the others
  const before = (a, b) => (bad ? a.tries - b.tries : 0) || b.prio() - a.prio() || a.seq - b.seq;
  let best = null, soon = Infinity;
  for (const j of list) {
    const at = Math.max(from, j.not, slow(j) ? nextSlow : 0);
    if (at > now) soon = Math.min(soon, at);
    else if (!best || before(j, best) < 0) best = j;
  }
  if (!best) { timer = setTimeout(pump, soon - now); return; }
  list.splice(list.indexOf(best), 1);
  if (slow(best)) nextSlow = now + SLOW_GAP;
  nextAny = now + GAP;
  trying = bad > 0;
  send(best, now, trying);
  pump();
}

async function send(j, sent, alone) {
  const q = j.make ? j.make() : j;
  if (!q) { if (alone) trying = false; j.done({ status: 0, json: null }); return; }
  let r = null, json = null, stop = 0;
  j.tries++;
  try {
    const { path, body } = q, quit = new AbortController();
    stop = setTimeout(() => quit.abort(), NO_ANSWER);
    r = await fetch('https://api.scryfall.com' + path, { signal: quit.signal, headers: { Accept: 'application/json', ...(body ? { 'Content-Type': 'application/json' } : {}) }, ...(body ? { method: 'POST', body: JSON.stringify(body) } : {}) });
    if (r.ok) json = await r.json();
  } catch { r = null; }
  clearTimeout(stop);
  if (alone) trying = false;
  const now = Date.now();
  if (r && r.status !== 429 && r.status !== 403 && r.status !== 408 && r.status < 500) {
    goodAt = now;
    if (sent >= badAt) { bad = 0; until = 0; }
    j.done({ status: r.status, json });
    return pump();
  }
  let after = 0;
  try { after = r ? retryAfter(r.headers.get('Retry-After'), now) : 0; } catch { /* no headers */ }
  if (sent >= badAt || after) {   // (those sent before the first refusal say nothing new)
    if (sent >= badAt) bad++;
    badAt = now; told = !!r && r.status < 500;
    until = Math.max(until, now + (after || PAUSE[Math.min(bad, PAUSE.length) - 1]));
    if (told) try { sessionStorage.setItem(HOLD, until); } catch { /* full or private */ }
  }
  if (!j.badSince) j.badSince = now;
  j.not = now + PAUSE[Math.min(j.tries, PAUSE.length) - 1];
  // given up: only what fails again and again while everything else is answered
  if (j.once || j.tries >= 6 && goodAt > j.badSince) j.done({ transient: true }); else list.push(j);
  pump();
}
// back on the internet: no need to sit out a pause that nobody asked for
try { window.addEventListener('online', () => { if (told) return; until = 0; for (const j of list) j.not = 0; pump(); }); } catch { /* no window: the checks */ }
