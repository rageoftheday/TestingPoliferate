// Proliferate relay for Cloudflare Workers: "Look for players on Discord". Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
//
// The host of an open table (friends.js) asks for players for 5, 10 or 20 minutes: one message goes into one Discord channel, with a link and a
// countdown, follows the free seats, and is taken away again. Everything in it is made here; the only words of a person are a cleaned name.
//
//   The address     DISCORD_TABLES_WEBHOOK, a secret of the Worker. Whoever has it can write into the channel: it is never logged, stored or sent to
//                   anybody. Without it all this is off, and the apps are not told that it exists.
//   The link        /t/<16 letters>, a number of its own for each search. It opens nothing: who comes with it asks, and the host says yes (friends.js "knock").
//                   The room's code is not in it. When the search is over the link says so.
//   It goes away    when the time is up, the table is full, the host stops, closes the room or starts the game ("table" with open: false), or his app
//                   or room has been away for AWAY.
//   The ping        TABLES_ROLE, the number of the role people give themselves on Discord ("Looking to play"); empty = nobody is pinged. A table pings once,
//                   however often it looks again, and between two pings of all tables PING_PAUSE_MIN minutes go by: the messages in between come without one.
//   What is kept    in storage, one row for each search: whose it is, until when, the number of the message. So it goes away also after a restart, by the
//                   object's alarm. A second row for the last hour's searches (numbers made of address and person, not the address) keeps the limits.
//   One gap         If this object dies between "Discord has it" and "Discord's answer is here", nobody knows the message's number. Its countdown ends, its
//                   link says that the table looks no more, but somebody has to delete it by hand. (A webhook can't list its messages.)
import { sum } from './friends.js';

const MIN = 60_000, HOUR = 60 * MIN;
export const MINUTES = [5, 10, 20];
const LOOK = 60_000;
const AWAY = 30_000;                                       // so long a host may be gone (a short break, a restart of the relay) before his message goes
const REST = 60_000;                                       // between two messages of one host
const PER_IP_HOUR = 10, LIVE_PER_IP = 3, LIVE = 40;
const EDITS = 12;                                          // a minute, at most: seats that change quickly are one change
const PER_MIN = 25, NEW_PER_MIN = 15;                      // Discord takes 30 a minute for a channel; taking away always has room
const PING_PAUSE = 10;                                     // minutes between two pings, of all tables together
const AT_ONCE = 3, POST_WAIT = 60_000, WAIT = 20_000;
const TRIES = 6, GIVE_UP = 24 * HOUR;
const ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const HOOK = /^(https:\/\/(?:\w+\.)?discord(?:app)?\.com\/api\/(?:v\d+\/)?webhooks\/\d+\/[\w-]+|http:\/\/127\.0\.0\.1:\d+\/[\w\/-]+)\/?$/;
const POWER = ['Any deck', 'Casual decks', 'Strong decks', 'No limits'];   // (as in bridge/web/app/common/findgame.js)
const BRACKET = ['', 'just for fun', 'like a precon', 'stronger than a precon', 'high power', 'no limits'];   // (as in bridge/web/app/common/bracket.js)

/** A name inside Discord's markup: every sign is only a sign (no bold, no link, no mention, no emoji). */
export const plain = name => String(name).replace(/[!-/:-@[-`{-~]/g, '\\$&');

/** The message. t = the table as friends.js has it, until = ms, talk = the table's voice room or '', role = the role that is pinged or ''. */
export function message({ name, t, until, link, talk, role = '' }) {
  const n = t.free, game = t.format === 'constructed' ? 'Constructed' : 'Commander', seats = n ? `${n} of ${t.people} seats open` : 'the last seat is being taken';
  const lines = [
    `### ${plain(name)} is hosting a ${t.bracket ? 'Bracket ' + t.bracket : game} game`,
    `${game} · ${t.format === 'constructed' ? '' : `${t.bracket ? BRACKET[t.bracket] : POWER[t.power] || POWER[0]} · `}**${seats}**`,
    ...(talk ? [`They talk on Discord: [go to their voice room](${talk})`] : []),
    '',
    `**[Ask to join](${link})** · in your web browser or in Proliferate. The host says yes to each player.`,
    `This message goes away <t:${Math.ceil(until / 1000)}:R>.`,
  ];
  return { ...(role ? { content: `<@&${role}>` } : {}), embeds: [{ description: lines.join('\n'), color: 0xd4a94e }], allowed_mentions: { parse: [], ...(role ? { roles: [role] } : {}) } };
}

export class Seeking {
  /** relay: the Relay; people = its People. */
  constructor(relay, env) {
    this.relay = relay;
    this.kv = relay.kv;
    this.hook = (HOOK.exec(String(env.DISCORD_TABLES_WEBHOOK || '').trim()) || [])[1] || '';
    this.where = /^[\w -]{1,60}$/.test(env.TABLES_CHANNEL || '') ? env.TABLES_CHANNEL : 'find-a-game';
    this.role = (/^\d{15,22}$/.exec(String(env.TABLES_ROLE || '').trim()) || [''])[0];
    this.voices = String(env.TALK_LINKS || '').split(',').some(s => s.trim());
    this.minute = Number(env.SEEK_MINUTE_MS) || MIN;       // (the tests' minutes are shorter)
    this.pingPause = (Number(env.PING_PAUSE_MIN) > 0 ? Number(env.PING_PAUSE_MIN) : PING_PAUSE) * this.minute;
    this.away = Number(env.SEEK_AWAY_MS) || AWAY;
    this.rest = Number(env.SEEK_REST_MS) || REST;
    this.dead = 0;                                         // Discord says that this address is not good (any more): off until then
    this.pause = 0;                                        // Discord asked us to wait until then
    this.sent = [];                                        // when we wrote, in the last minute
    this.rows = new Map();                                 // ticket -> {id, who, until, talk, msg, sum, over, away, next, tries, out}; busy: a request is on its way
    for (const [k, r] of [...this.kv.list({ prefix: 'seek:' })]) {
      if (r.out && !r.msg) this.kv.delete(k);              // (the gap: see above)
      else this.rows.set(r.id, { ...r, edited: 0, busy: false });
    }
  }

  get on() { return !!this.hook && this.dead < Date.now(); }
  /** For an app's "ready": what it may offer. Undefined = nothing. */
  offer() { return this.on ? { talk: this.voices, where: this.where } : undefined; }

  save(r) { const { edited, busy, ...keep } = r; this.kv.put('seek:' + r.id, keep); }
  of(who) { for (const r of this.rows.values()) if (r.who === who && !r.over) return r; return null; }

  // ------------------------------------------------------------------ the host

  start(c, m, now) {
    const no = (why, wait) => this.relay.people.say(c, { t: 'seek', on: false, why, ...(wait ? { wait } : {}) });
    const t = c.p.table, minutes = MINUTES.includes(m.minutes) ? m.minutes : 10;
    if (!this.on) return no('off');
    if (this.of(c.p.id)) return this.tell(c);
    if (!t || !this.relay.people.open(c)) return no('table');
    const log = (this.kv.get('seeks') || []).filter(x => now - x.a < HOUR), salt = this.salt(), ip = sum(salt + c.ip), who = sum(salt + c.p.id);
    const last = Math.max(0, ...log.filter(x => x.w === who).map(x => x.e || x.a));
    if (now - last < this.rest) return no('wait', this.rest - (now - last));
    const mine = log.filter(x => x.i === ip);
    if (mine.length >= PER_IP_HOUR || mine.filter(x => this.rows.has(x.r) && !this.rows.get(x.r).over).length >= LIVE_PER_IP) return no('many');
    if (this.rows.size >= LIVE) return no('busy');
    const id = [...crypto.getRandomValues(new Uint8Array(16))].map(b => ALPHABET[b & 31]).join('');
    const r = { id, who: c.p.id, until: now + minutes * this.minute, talk: m.talk === true && this.voices, msg: '', sum: 0, over: '', away: 0, next: 0, tries: 0, out: false, edited: 0, busy: false };
    if (this.role && !t.pinged && now - (this.kv.get('pinged') || 0) >= this.pingPause) { r.ping = t.pinged = true; this.kv.put('pinged', now); this.relay.people.save(c); }
    this.rows.set(id, r);
    this.save(r);
    this.relay.counts.add('seek');
    log.push({ a: now, w: who, i: ip, r: id });
    this.kv.put('seeks', log);
    this.tell(c);
    this.pump();
  }

  salt() { let s = this.kv.get('salt'); if (!s) this.kv.put('salt', s = crypto.randomUUID()); return s; }

  /** It is over: the message goes, the host hears why. */
  end(r, why) {
    if (r.over) return;
    const now = Date.now();
    Object.assign(r, { over: why, next: 0, tries: 0, ended: now });
    this.save(r);
    const log = this.kv.get('seeks') || [], x = log.find(y => y.r === r.id);
    if (x) { x.e = now; this.kv.put('seeks', log); }
    const c = this.relay.people.by.get(r.who);
    if (c) this.relay.people.say(c, { t: 'seek', on: false, why, wait: this.rest });
    this.pump();
  }
  stop(who, why) { const r = this.of(who); if (r) this.end(r, why); }

  /** The host's app: is it looking, and how long still? Said also to every new line of his. */
  tell(c) {
    const r = this.of(c.p.id);
    this.relay.people.say(c, r ? { t: 'seek', on: true, left: Math.max(0, r.until - Date.now()), up: !!r.msg, talk: r.talk } : { t: 'seek', on: false });
  }

  // ------------------------------------------------------------------ the link

  /** What the link says to a stranger. Never the room's code. */
  info(id) {
    const r = this.rows.get(id), h = r && this.relay.people.by.get(r.who), t = h && h.p.table;
    if (!r || r.over || r.until <= Date.now()) return { open: false };
    if (!t || !this.relay.people.open(h) && t.free) return { open: true, away: true };
    return { open: true, name: h.p.name, format: t.format, power: t.power, ...(t.bracket ? { bracket: t.bracket } : {}), people: t.people, free: t.free, talk: r.talk };
  }
  /** The host whom somebody with this link asks: his line, or why not. */
  host(id) {
    const i = this.info(id);
    if (!i.open) return 'over';
    if (i.away) return 'away';
    return i.free ? this.relay.people.by.get(this.rows.get(id).who) : 'full';
  }
  /** The room whose voice room this link leads to, or null. */
  room(id) { const h = this.host(id), r = this.rows.get(id); return r && r.talk && h !== 'over' && h !== 'away' ? this.relay.people.by.get(r.who).p.table.code : null; }

  // ------------------------------------------------------------------ what is true now

  /** Called whenever tables or rooms changed, and by the alarm. */
  check(now = Date.now()) {
    for (const r of [...this.rows.values()]) {
      if (r.over) continue;
      const h = this.relay.people.by.get(r.who), t = h && h.p.table;
      if (now >= r.until) this.end(r, 'time');
      else if (h && t && !t.free && !t.hold) this.end(r, 'full');
      else if (t && (this.relay.people.open(h) || !t.free)) { if (r.away) { r.away = 0; this.save(r); } }
      else if (!r.away) { r.away = now; this.save(r); }
      else if (now - r.away >= this.away) this.end(r, 'gone');
    }
    this.pump(now);
  }

  body(r) {
    const h = this.relay.people.by.get(r.who), t = h && h.p.table;
    if (!t || r.away) return null;
    const at = `${/^(127\.0\.0\.1|localhost)(:|$)/.test(h.p.host) ? 'http' : 'https'}://${h.p.host}/t/${r.id}`;
    return message({ name: h.p.name, t, until: r.until, link: at, talk: r.talk ? at + '/talk' : '', role: r.ping ? this.role : '' });   // (a change of the message pings nobody again: Discord does that only for a new one)
  }

  /** What there is to do for this one, and from when on. */
  todo(r) {
    if (r.busy) return null;
    if (r.over) return { what: r.msg ? 'DELETE' : 'forget', at: r.next };
    if (!r.msg) return { what: 'POST', at: r.next };
    const b = this.body(r);
    return b && sum(JSON.stringify(b)) !== r.sum ? { what: 'PATCH', at: Math.max(r.next, r.edited + this.minute / EDITS) } : null;
  }

  pump(now = Date.now()) {
    let busy = 0;
    for (const r of this.rows.values()) if (r.busy) busy++;
    this.sent = this.sent.filter(t => now - t < this.minute);
    const all = [...this.rows.values()].map(r => ({ r, ...this.todo(r) })).filter(x => x.what && x.at <= now);
    const order = { forget: 0, DELETE: 1, POST: 2, PATCH: 3 };
    all.sort((a, b) => order[a.what] - order[b.what]);
    for (const { r, what } of all) {
      if (what === 'forget') { this.drop(r); continue; }
      if (busy >= AT_ONCE || now < this.pause || this.sent.length >= (what === 'DELETE' ? PER_MIN : NEW_PER_MIN)) continue;
      busy++;
      this.sent.push(now);
      r.busy = true;
      this.relay.ctx.waitUntil(this.send(r, what).finally(() => { r.busy = false; this.pump(); }));
    }
    const at = this.due(now);
    if (at < Infinity) this.relay.ctx.waitUntil(this.relay.lookAgain(Math.max(0, at - now)));
  }

  drop(r) { this.rows.delete(r.id); this.kv.delete('seek:' + r.id); }

  /** When to look again (the alarm): the first end, the first retry, the first host who is away too long. */
  due(now) {
    let at = Infinity;
    for (const r of this.rows.values()) {
      if (!r.over) at = Math.min(at, r.until, r.away ? r.away + this.away : now + LOOK);   // (a look each minute: after a restart nobody else may come and wake us)
      const x = this.todo(r);
      if (x) at = Math.min(at, Math.max(x.at, this.pause, now + 1000, x.what !== 'DELETE' && this.sent.length >= NEW_PER_MIN ? this.sent[this.sent.length - NEW_PER_MIN] + this.minute : 0));
    }
    return at;
  }

  // ------------------------------------------------------------------ Discord

  async send(r, what) {
    const body = what === 'DELETE' ? null : this.body(r);
    if (what !== 'DELETE' && !body) { r.next = Date.now() + 2000; return; }   // (his table is away for a moment)
    const h = body ? sum(JSON.stringify(body)) : 0;
    if (what === 'POST') { r.out = true; this.save(r); }
    let q = null, late = false;
    try {
      q = await fetch(this.hook + (what === 'POST' ? '?wait=true' : '/messages/' + r.msg), {
        method: what, redirect: 'manual', signal: AbortSignal.timeout(what === 'POST' ? POST_WAIT : WAIT),
        ...(body ? { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(what === 'POST' ? { username: 'Proliferate', ...body } : body) } : {}),
      });
    } catch (e) { late = e && e.name === 'TimeoutError'; }   // (never logged: the error may name the address)
    let j = null;
    try { j = q && q.status !== 204 ? await q.json() : null; } catch { /* a page, or nothing */ }
    const now = Date.now(), status = q ? q.status : 0, head = n => { const v = Number(q && q.headers.get(n)); return v > 0 ? v * 1000 : 0; };
    if (q && head('X-RateLimit-Reset-After') && q.headers.get('X-RateLimit-Remaining') === '0') this.pause = Math.max(this.pause, now + head('X-RateLimit-Reset-After'));
    r.out = false;
    if (status >= 200 && status < 300 && (what !== 'POST' || /^\d+$/.test(j?.id))) {
      if (what === 'DELETE') return this.drop(r);
      Object.assign(r, { sum: h, edited: now, tries: 0, next: 0 });
      if (what === 'POST') { r.msg = j.id; const c = this.relay.people.by.get(r.who); if (c && !r.over) { this.save(r); return this.tell(c); } }
      return this.save(r);
    }
    if (status === 404 && what !== 'POST') {               // somebody took the message away already
      if (what === 'DELETE') return this.drop(r);
      r.msg = '';
      return this.end(r, 'removed');
    }
    const wait = status === 429 ? Math.max(1000, (Number(j?.retry_after) || 0) * 1000 || head('Retry-After') || 5000) : head('Retry-After');
    if (status === 429) this.pause = Math.max(this.pause, now + wait);
    r.tries++;
    r.next = now + Math.max(wait, Math.min(5 * MIN, 1000 * 2 ** Math.min(r.tries, 9)));
    if (what === 'DELETE') { if (now - r.ended > GIVE_UP) this.drop(r); else this.save(r); return; }
    const off = status === 401 || status === 403 || status === 404;   // this address is not good any more
    if (off) this.dead = now + HOUR;
    // not a second message where the first may have arrived late; and not one that is over before it is read
    if (what === 'POST' && (off || late || status === 400 || r.tries >= TRIES || r.next > r.until - this.minute)) return this.end(r, 'discord');
    this.save(r);
  }
}
