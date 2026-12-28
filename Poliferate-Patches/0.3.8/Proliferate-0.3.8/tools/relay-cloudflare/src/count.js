// Proliferate relay for Cloudflare Workers: how many. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
//
// Is "Play with friends" used, and does it work? Totals for each day (US Eastern), from KEYS below and nothing else: no name, code, address, id or
// time of a single event is ever in them. Off unless COUNT_DAYS (wrangler.jsonc) says for how many days they are kept; off also deletes them.
//
//   Where       this.plus      since the last save, in memory
//               "count:<day>"  storage, one row for each day: {key: number}
//               r.n            a few numbers of a room that is open, in its own row and on its host's link; gone with the room
//   Saved       when a room closes, else at most every 20 seconds. A restart of the relay loses what came since.
//   People      Relay messages are never read, so what is counted is links: a friend at the table has two (the lobby and the table), both from
//               one address. A friend = an address with a link here for STAY; two friends in one home count as one.
//   Lost        a friend's last link broke without a goodbye. Back = somebody comes in within WAIT (the time the relay gives a host).
//   Never       in the way of a game: whatever goes wrong here is swallowed.
const MIN = 60_000, HOUR = 60 * MIN, DAY = 24 * HOUR;
const STAY = 10_000, WAIT = 2 * MIN, SAVE = 20_000, SOON = 1_000, AGAIN = 10 * MIN, SEEN = 5_000;

export const KEYS = [
  'rooms',                                                 // opened
  'played',                                                // of these: a friend came in
  'people.2', 'people.3', 'people.4', 'people.5', 'people.6',   // closed rooms with a friend, by the most people at once, the host too (6 = 6 or more)
  'friends.web', 'friends.app',                            // the friends of those rooms at that moment: in a web browser, in the app
  'time.0', 'time.10', 'time.30', 'time.60', 'time.120',   // closed rooms with a friend: minutes from the first friend's coming to the last one's going, at least
  'end.closed', 'end.gone', 'end.idle', 'end.limit',       // rooms with a friend: closed by the host, host never came back, nobody said anything, a limit
  'alone.closed', 'alone.gone', 'alone.idle', 'alone.limit',   // rooms nobody joined
  'host.back',                                             // the host's link broke while a friend was there, and he came back
  'friend.back', 'friend.gone',                            // a friend's
  'restart',                                               // the relay itself started again with rooms open
  'no.code', 'no.over', 'no.full', 'no.host', 'no.limit',  // tries to join refused: no such code, room is over, room full, by the host's app, a limit
  'open.limit',                                            // a room could not be opened: a limit
  'talk', 'talk.full',                                     // presses on the voice room link; all voice rooms taken
  'seek', 'seek.ask',                                      // searches for players on Discord; seats asked for through one
];
const KNOWN = new Set(KEYS), STEPS = [120, 60, 30, 10, 0];
const END = { 'closed by its host': 'closed', 'host gone': 'gone', idle: 'idle' };
const EAST = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/New_York', year: 'numeric', month: '2-digit', day: '2-digit' });
/** The day in New York, "2026-12-25". */
export const day = now => EAST.format(now);

export class Counts {
  constructor(kv, env) {
    this.kv = kv;
    this.days = Math.min(400, Number(env.COUNT_DAYS) || 0);
    this.stay = Number(env.COUNT_STAY_MS) || STAY;         // (the tests' times are shorter)
    this.wait = Number(env.COUNT_WAIT_MS) || WAIT;
    this.every = Number(env.COUNT_SAVE_MS) || SAVE;
    this.plus = {}; this.day = ''; this.saved = 0; this.timer = 0;
    this.lately = new Map();                               // reason and address -> when: a page that tries again by itself is one try (memory only)
    this.clear();
  }

  get on() { return this.days > 0; }

  /** Switched off: what was counted goes too. */
  clear() { if (!this.on) for (const [k] of [...this.kv.list({ prefix: 'count:' })]) this.kv.delete(k); }

  add(key, n = 1) {
    if (!this.on || !KNOWN.has(key) || !(n > 0)) return;
    const now = Date.now(), d = day(now);
    if (this.day && this.day !== d) this.save();
    this.day = d;
    this.plus[key] = (this.plus[key] || 0) + n;
    if (!this.timer) this.timer = setTimeout(() => this.save(), Math.max(Math.min(SOON, this.every), this.saved + this.every - now));
  }

  save() {
    clearTimeout(this.timer);
    this.timer = 0;
    if (!this.day || !Object.keys(this.plus).length) return;
    const k = 'count:' + this.day, plus = this.plus, now = Date.now(), old = this.kv.get(k);
    this.plus = {};
    this.saved = now;
    this.kv.put(k, sum(old, plus));
    if (!old) for (const [x] of [...this.kv.list({ prefix: 'count:', end: 'count:' + day(now - this.days * DAY) })]) this.kv.delete(x);
  }

  /** For the owner's PC: {day: {key: number}}. */
  answer() {
    const days = {};
    for (const [k, v] of [...this.kv.list({ prefix: 'count:' })]) days[k.slice(6)] = sum(v, {});
    if (this.day && Object.keys(this.plus).length) days[this.day] = sum(days[this.day], this.plus);
    return { days };
  }

  /** One person's page tries again and again: that is one. */
  once(key, ip) {
    const now = Date.now(), k = key + ' ' + ip, was = this.lately.get(k);
    if (this.lately.size > SEEN) this.lately.clear();
    this.lately.set(k, now);
    if (!(now - was < AGAIN)) this.add(key);
  }

  sweep(now) { for (const [k, at] of this.lately) if (now - at > AGAIN) this.lately.delete(k); }

  // ------------------------------------------------------------------ one room (r.n: m most friends, w of them in a browser, a and z = first and last seen, away = breaks; times in ms since it opened)

  /** Who is here? True = more friends than ever before. */
  look(r, now) {
    if (!this.on || !r.guests.size) return false;
    const here = new Map();
    for (const g of r.guests.values()) if (now - g.at >= this.stay) here.set(g.ip, here.get(g.ip) || !!g.web);
    if (!here.size) return false;
    const n = r.n ||= {}, first = !n.m;
    if (first) { n.a = Math.max(0, Math.min(...[...r.guests.values()].map(g => g.at)) - r.created); this.add('played'); }
    n.z = now - r.created;
    if (here.size <= (n.m || 0)) return false;
    n.m = here.size;
    n.w = [...here.values()].filter(Boolean).length;
    return true;
  }

  /** A friend's link was made: is it one who was lost? */
  came(r, c, now) {
    if (!this.on || !r.n?.away?.length || this.has(r, c)) return;
    this.late(r, now);
    if (r.n.away.length) { r.n.away.shift(); this.add('friend.back'); }
  }

  /** A friend's link broke (it is out of the room already). True = that was the last one of a friend. */
  lost(r, c, now) {
    if (!this.on || !r.n?.m || this.has(r, c)) return false;
    (r.n.away ||= []).push(now - r.created);
    return true;
  }
  has(r, c) { for (const g of r.guests.values()) if (g !== c && g.ip === c.ip) return true; return false; }

  /** Who is away too long does not come back. */
  late(r, now) {
    const all = r.n?.away;
    while (all?.length && now - r.created - all[0] > this.wait) { all.shift(); this.add('friend.gone'); }
  }

  back(r) { if (r.n?.m) this.add('host.back'); }

  /** The room is over. */
  over(r, why) {
    if (!this.on) return;
    const n = r.n || {}, end = END[why] || 'limit';
    this.add((n.m ? 'end.' : 'alone.') + end);
    if (n.m) {
      this.add('people.' + Math.min(6, n.m + 1));
      this.add('friends.web', n.w);
      this.add('friends.app', n.m - n.w);
      this.add('time.' + STEPS.find(s => (n.z - n.a) / MIN >= s));
      this.add('friend.gone', n.away?.length || 0);
    }
    this.save();
  }
}

// nothing here may ever reach a game
for (const k of Object.getOwnPropertyNames(Counts.prototype)) {
  const d = Object.getOwnPropertyDescriptor(Counts.prototype, k);
  if (k === 'constructor' || typeof d.value !== 'function') continue;
  const f = d.value;
  Counts.prototype[k] = function (...a) { try { return f.apply(this, a); } catch { return undefined; } };
}

/** Two rows in one; only what is on the list, only whole numbers. */
function sum(a, b) {
  const all = {};
  for (const k of KEYS) { const n = whole(a?.[k]) + whole(b?.[k]); if (n) all[k] = n; }
  return all;
}
const whole = n => Number.isSafeInteger(n) && n > 0 ? n : 0;
