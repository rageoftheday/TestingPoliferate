// Proliferate relay for Cloudflare Workers: the rooms. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
//
// One Durable Object holds every room, and does what tools/relay/Relay.java does: same frames, same limits, same close codes (the protocol
// is described there and in docs/MULTIPLAYER.md). It only passes text on: it never reads a game message and logs nothing.
//
// Sleeping. After ten quiet seconds Cloudflare takes the object out of memory and leaves the WebSockets open ("hibernation"); the next message
// builds it again. So whatever a room needs is kept twice:
//   in memory      this.rooms, this.conns: what the code works with
//   attachments    on each WebSocket: who it is (host/friend, room, number, address), and on the host's its room's counters. Survives sleep, not a lost link.
//   storage        one small row per open room (code, the host's key, times, bytes) and per closed code. Survives a restart or a move of the object, where
//                  all links drop: the host takes its room back with its key, friends who are quicker are told to wait. No addresses, names or messages.
//                  And one for each host who looks for players on Discord (seek.js).
import { DurableObject } from 'cloudflare:workers';
import { FRAME as FRIEND_FRAME, People } from './friends.js';
import { Seeking } from './seek.js';

const MIN = 60_000, HOUR = 60 * MIN, DAY = 24 * HOUR, MB = 1024 * 1024;
const GUEST_FRAME = 64 * 1024, HOST_FRAME = 2 * MB, MAX_GUESTS = 24, MAX_ROOMS = 500;
const MAX_CONNS_PER_IP = 32, MAX_NEW_PER_MIN = 120, MAX_UNKNOWN_CODES = 20, UNKNOWN_MS = 10 * MIN, MAX_CONNS = 2000;
const ROOM_LIFE = 12 * HOUR, IDLE = 30 * MIN, HOST_GONE = 2 * MIN, SILENT = 2 * MIN, KNOWN = 30 * MIN, START = 5 * MIN;
const ROOM_MSGS_PER_MIN = 20_000, HOST_PAUSE = 5;          // a room over this goes on, but its host is read one message every 5 ms
const GUEST_RATE = 60 / 1000, GUEST_BURST = 300;           // a friend over 60 messages a second is read more slowly; nothing is lost ...
const SLOWED_MAX = 900, WAITING_BYTES = MB;                // ... until this much waits: that is a flood, and it is cut
const HOST_WAITING_BYTES = 4 * MB, HOST_WAITING = 20_000;   // (tiny ones count too: every message is billed, whatever is in it)
const BEHIND = MB, BEHIND_ALL = 40 * MB;                   // who has this much not yet taken is cut; so is the worst one when all together have too much (we have 128 MB)
const SWEEP = 30_000, QUIET = 25_000;
const CALM = 5 * MIN;                                      // with friends' lines only (friends.js) a look every five minutes is enough: each one is a request
const HOLD = 6_000;                                        // a host whose link broke is mostly back within a second: so long its friends keep theirs
const ALIVE = '{"type":"alive"}';                          // to a friend on a quiet link, so that nobody on the way closes it (pages ignore it)

const bytes = new TextEncoder();
const size = t => typeof t === 'string' ? t.length : t.byteLength;
const tooBig = (t, max) => typeof t !== 'string' ? t.byteLength > max : t.length > max || t.length * 3 > max && bytes.encode(t).length > max;
const refuse = (status, t) => new Response(t + '\n', { status, headers: { 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'no-store' } });
const same = (a, b) => { const x = bytes.encode(a), y = bytes.encode(b); return x.length === y.length && crypto.subtle.timingSafeEqual(x, y); };

export class Relay extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.roomBytes = (Number(env.ROOM_MB) || 3072) * MB;
    this.ipBytesDay = (Number(env.IP_MB_DAY) || 6144) * MB;
    this.roomsPerIp = Number(env.ROOMS_PER_IP) || 3;
    this.talkRest = Number(env.TALK_REST_MS) || 10 * 60_000;
    this.kv = ctx.storage.kv;
    this.conns = new Map();                                // WebSocket -> {ws, kind, ip, at, seen, room, id, ...}
    this.rooms = new Map();                                // code -> {code, key, host, hostIp, guests, next, created, seen, gone, bytes, ...}
    this.leaving = new Map();                              // WebSocket we closed -> address, until it is really gone: what it didn't take still fills our memory
    this.behind = 0;                                       // about what all links together have not taken yet
    this.usage = new Map();                                // address -> {since, bytes}
    this.news = new Map(); this.unknown = new Map();       // address -> times
    this.blocked = new Map();                              // address -> until
    this.people = new People(this, { rate, same, lines: Number(env.FRIEND_LINES) });        // friends' lines and open tables
    this.seeking = new Seeking(this, env);                 // "Look for players on Discord"
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair('P', 'P'));   // the host's "are you there?" is answered without waking us
    this.wake();
  }

  /** Built again after sleep (the links are still there) or after a restart (they are not). */
  wake() {
    const now = Date.now();
    this.started = this.kv.get('started');
    if (!this.started) this.kv.put('started', this.started = now);
    for (const [k, r] of [...this.kv.list({ prefix: 'room:' })]) {
      const code = k.slice(5);
      this.rooms.set(code, { ...r, code, host: null, hostIp: '', guests: new Map(), minute: now, msgs: 0, stored: r.bytes });
    }
    for (const ws of this.ctx.getWebSockets()) this.adopt(ws);
    this.people.relink();
    for (const r of this.rooms.values()) if (!r.host && !r.gone) { r.seen = now; this.hostLeft(r); }
    if (this.seeking.rows.size) this.seeking.check(now);
  }

  /** A link from before we slept: who it is stands on its attachment. */
  adopt(ws) {
    const a = ws.deserializeAttachment();
    if (!a) return null;
    if (a.gone) { this.leaving.set(ws, a.gone); return null; }   // (closed by us: its goodbye comes late)
    const c = { ws, kind: a.kind, ip: a.ip, at: a.at, seen: a.seen, saved: a.seen, id: a.id, room: null, ...fresh() };
    const u = this.usage.get(a.ip);
    if (a.used && (!u || a.used.bytes > u.bytes)) this.usage.set(a.ip, a.used);
    if (c.kind === 'friend') { this.conns.set(ws, c); this.people.unpack(c, a); return c; }
    const r = a.room && this.rooms.get(a.room);
    if (a.room && !r) return null;
    if (r) {
      c.room = r;
      if (c.kind === 'host') Object.assign(r, { host: c, hostIp: a.ip, gone: 0, next: a.next, bytes: a.bytes, seen: a.roomSeen });
      else r.guests.set(c.id, c);
    }
    this.conns.set(ws, c);
    return c;
  }

  /** What must outlive a sleep, onto the link. At most once a second: sleep only comes after ten quiet ones. */
  keep(c, now, must) {
    if (!c || !this.conns.has(c.ws) || !must && now - c.saved < 1000) return;
    c.saved = now;
    const a = { kind: c.kind, ip: c.ip, at: c.at, seen: c.seen, used: this.usage.get(c.ip) };
    if (c.kind === 'friend') Object.assign(a, this.people.pack(c));
    const r = c.room;
    if (r) { a.room = r.code; a.id = c.id; if (c.kind === 'host') Object.assign(a, { next: r.next, bytes: r.bytes, roomSeen: r.seen }); }
    try { c.ws.serializeAttachment(a); } catch { /* closed */ }
  }

  store(r) {
    r.stored = r.bytes;
    this.kv.put('room:' + r.code, { key: r.key, created: r.created, seen: r.seen, gone: r.gone, next: r.next, bytes: r.bytes, talk: r.talk, talkAt: r.talkAt });
  }

  // ------------------------------------------------------------------ a new connection

  async fetch(request) {
    const now = Date.now(), ip = request.headers.get('x-relay-ip'), path = new URL(request.url).pathname;
    if (path === '/health') return new Response('ok\n');   // (?rooms: worker.js)
    if (this.blocked.get(ip) > now || this.blocked.get((path === '/host' ? 'host' : path.startsWith('/g/') ? 'guest' : '') + ip) > now) return refuse(429, 'slow down');
    if (!rate(this.news, ip, MAX_NEW_PER_MIN, MIN, now)) return refuse(429, 'slow down');
    if (path.startsWith('/talk/')) return this.talk(path.slice(6).toUpperCase(), Number(request.headers.get('x-relay-tables')) || 0, ip, now);
    if (path.startsWith('/t/')) return this.table(path.slice(3, 19).toUpperCase(), path.slice(20), Number(request.headers.get('x-relay-tables')) || 0, ip, now);
    if (path === '/friends') {
      const no = this.people.refuses(ip, now);
      if (no) return refuse(429, no);
      const [client, ws] = Object.values(new WebSocketPair());
      this.ctx.acceptWebSocket(ws);
      const c = { ws, kind: 'friend', ip, at: now, seen: now, saved: 0, room: null, ...fresh() };
      this.conns.set(ws, c);
      this.people.opened(c, new URL(request.url).host);
      this.keep(c, now, true);
      await this.lookAgain(CALM);
      return new Response(null, { status: 101, webSocket: client });
    }
    let mine = 0, all = this.leaving.size;                 // (friends' lines have limits of their own: they never take a game's place)
    for (const c of this.conns.values()) if (c.kind !== 'friend') { all++; if (c.ip === ip) mine++; }
    for (const x of this.leaving.values()) if (x === ip) mine++;
    if (mine >= MAX_CONNS_PER_IP || all >= MAX_CONNS || this.behind > BEHIND_ALL && this.tooFull()) return refuse(429, 'too many connections');
    let room = null;
    if (path !== '/host') {
      const code = path.slice(3).toUpperCase();
      room = this.rooms.get(code);
      if (!room) {
        if (this.guessing(code, now) && !rate(this.unknown, ip, MAX_UNKNOWN_CODES, UNKNOWN_MS, now)) this.blocked.set(ip, now + UNKNOWN_MS);
        return refuse(404, 'no such room');
      }
      if (!room.host) return refuse(404, 'the host is reconnecting');
      if (room.guests.size >= MAX_GUESTS) return refuse(503, 'room full');
    }
    const [client, ws] = Object.values(new WebSocketPair());
    this.ctx.acceptWebSocket(ws);
    const c = { ws, kind: room ? 'guest' : 'host', ip, at: now, seen: now, saved: 0, room, ...fresh() };
    this.conns.set(ws, c);
    if (room) {
      c.id = room.next++;
      room.guests.set(c.id, c);
      this.keep(room.host, now, true);                     // (the next number: two friends must never get the same one)
      this.send(room.host, 'O' + c.id);
    }
    this.keep(c, now, true);
    await this.lookAgain(SWEEP);
    return new Response(null, { status: 101, webSocket: client });
  }

  /** The link of a message on Discord (seek.js): what it says ("info"), or its table's voice room ("talk"). Its number can't be guessed. */
  table(ticket, what, tables, ip, now) {
    if (what === 'info') return Response.json(this.seeking.info(ticket), { headers: { 'Cache-Control': 'no-store' } });
    const code = this.seeking.room(ticket);
    return code ? this.talk(code, tables, ip, now) : refuse(404, 'over');
  }

  /** The next sweep, in this time at the latest. */
  async lookAgain(ms) {
    const at = await this.ctx.storage.getAlarm(), want = Date.now() + ms;
    if (at == null || at > want) await this.ctx.storage.setAlarm(want);
  }

  /**
   * Which voice room a table has: the first free one, its own until the room closes. The rooms of one host are one table ("New code" opens a
   * second room while friends still come in by the first).
   */
  talk(code, tables, ip, now) {
    const r = this.rooms.get(code);
    if (!r) {
      if (this.guessing(code, now) && !rate(this.unknown, ip, MAX_UNKNOWN_CODES, UNKNOWN_MS, now)) this.blocked.set(ip, now + UNKNOWN_MS);
      return refuse(404, 'no such room');
    }
    if (!(r.talk > 0 && r.talk <= tables)) {
      const all = [...this.rooms.values()], same = r.hostIp && all.find(x => x !== r && x.hostIp === r.hostIp && x.talk > 0 && x.talk <= tables);
      const n = same ? same.talk : this.freeTalk(all, tables, now);
      if (!n) return refuse(503, 'all taken');
      r.talk = n;
    }
    r.talkAt = now;
    this.store(r);
    return new Response(String(r.talk));
  }

  /**
   * A voice room for one more table: one nobody had yet, then the one that has been free the longest (the last table may still be talking
   * in a room that was given back just now). All in use: the one of a table that has nobody at it any more (no friend there, or its host
   * is gone) and asked for it a while ago (talkRest); that table gets another one when it asks again. 0 = every room has a real table.
   */
  freeTalk(all, tables, now) {
    let best = 0, since = Infinity, idle = 0, asked = Infinity;
    for (let n = 1; n <= tables; n++) {
      const at = all.filter(x => x.talk === n);
      if (!at.length) { const t = this.kv.get('talk:' + n) || 0; if (t < since) { best = n; since = t; } continue; }
      if (at.some(x => x.host && x.guests.size)) continue;
      const last = Math.max(...at.map(x => x.talkAt || 0));
      if (now - last > this.talkRest && last < asked) { idle = n; asked = last; }
    }
    if (best || !idle) return best;
    for (const x of all) if (x.talk === idle) { x.talk = 0; this.store(x); }
    return idle;
  }

  /** Friends who keep trying while their host is away are not guessing: the codes of the last half hour are known, and in the very first minutes nobody's is. */
  guessing(code, now) {
    if (now - this.started <= START) return false;
    const known = this.kv.get('code:' + code);
    return !(known && known.until > now);
  }

  // ------------------------------------------------------------------ messages

  webSocketMessage(ws, t) {
    const c = this.conns.get(ws) || this.adopt(ws);
    if (!c) return;
    if (tooBig(t, c.kind === 'host' ? HOST_FRAME : c.kind === 'friend' ? FRIEND_FRAME : GUEST_FRAME)) return this.end(c, 1009, 'message too big');
    c.seen = Date.now();
    if (c.kind === 'friend') return this.people.message(c, t);
    if (c.kind === 'host' && !c.room) return this.register(c, t);
    if (!c.waiting.length && !this.wait(c, c.seen)) return this.handle(c, t, c.seen);
    // over the pace: it waits its turn here (Relay.java stops reading for a moment; here messages can't be left unread)
    c.waiting.push(t);
    c.waitingBytes += size(t);
    const flood = c.kind === 'guest' ? c.waiting.length > SLOWED_MAX || c.waitingBytes > WAITING_BYTES : c.waiting.length > HOST_WAITING || c.waitingBytes > HOST_WAITING_BYTES;
    // no game sends like that: that address waits (as a guest or as a host: a household is one address), or one person who comes again and again uses up everybody's requests of the day within a minute
    if (flood) { this.blocked.set(c.kind + c.ip, c.seen + UNKNOWN_MS); c.waiting = []; return c.kind === 'guest' ? this.end(c, 1008, 'too many messages') : this.end(c, 1013, 'too many messages'); }
    if (!c.timer) c.timer = setTimeout(() => this.drain(c), 50);
  }

  /** Whether this link's next message has to wait. */
  wait(c, now) {
    if (c.kind === 'host') {
      if (c.room.msgs <= ROOM_MSGS_PER_MIN) return false;
      if (now - c.room.minute > MIN) return false;
      c.tokens = Math.min(20, c.tokens + (now - c.last) / HOST_PAUSE);
    } else c.tokens = Math.min(GUEST_BURST, c.tokens + (now - c.last) * GUEST_RATE);
    c.last = now;
    if (c.tokens < 1) return true;
    c.tokens--;
    return false;
  }

  drain(c) {
    c.timer = 0;
    const now = Date.now();
    while (c.waiting.length && !this.wait(c, now)) this.next(c, now);
    if (c.waiting.length) c.timer = setTimeout(() => this.drain(c), 50);
  }

  next(c, now) {
    const t = c.waiting.shift();
    c.waitingBytes -= size(t);
    this.handle(c, t, now);
  }

  handle(c, t, now) {
    const r = c.room, n = size(t);
    r.seen = now;
    if (c.kind === 'guest') {
      if (!this.spendIp(c.ip, n, now)) return this.end(c, 1008, 'traffic limit');
      if (!this.spend(r, n, now)) return this.overBudget(r, 'guest');
      this.send(r.host, typeof t === 'string' ? 'M' + c.id + ':' + t : join('M' + c.id + ':', t));
      this.keep(r.host, now);
    } else {
      if (!n) return;
      if (!this.spend(r, n, now)) return this.overBudget(r, 'host');
      this.fromHost(c, r, t);
    }
    this.keep(c, now);
  }

  fromHost(c, r, t) {
    if (typeof t !== 'string') {                           // packed messages (binary) go the same way: "M<id>:" and then the message, both directions
      const b = new Uint8Array(t), i = b.subarray(0, 12).indexOf(58);
      if (b[0] !== 77 || i < 2) return this.end(c, 1002, 'unknown frame');
      return this.send(r.guests.get(Number(new TextDecoder().decode(b.subarray(1, i)))), b.subarray(i + 1));
    }
    const k = t[0], colon = t.indexOf(':');
    const g = colon > 1 ? r.guests.get(Number(t.slice(1, colon))) : null;
    if (k === 'M' && colon > 1) {
      if (g) this.send(g, t.slice(colon + 1));
    } else if (k === 'C' && colon > 1) {
      if (!g) return;
      const rest = t.slice(colon + 1), i = rest.indexOf(':');
      r.guests.delete(g.id);                               // (the host knows: no "C" back)
      this.end(g, Number(i < 0 ? rest : rest.slice(0, i)), i < 0 ? '' : rest.slice(i + 1));
    } else if (k === 'P') this.send(c, 'P');               // (only if it was not answered on the way)
    else if (k !== 'H') this.end(c, 1002, 'unknown frame');
  }

  // ------------------------------------------------------------------ rooms

  register(c, t) {
    const now = c.seen, colon = typeof t === 'string' ? t.indexOf(':') : -1;
    if (colon < 0 || t[0] !== 'H') return this.end(c, 1002, 'expected H<room>:<key>');
    const packs = t.endsWith(':b');                        // may this host send packed messages? (Relay.java says the same; an older relay says nothing)
    const code = t.slice(1, colon).toUpperCase(), key = t.slice(colon + 1, packs ? -2 : undefined);
    const no = (e, status, why) => { this.send(c, 'E' + e); this.end(c, status, why); };
    if (!/^[A-Z0-9]{6}$/.test(code) || key.length < 16 || key.length > 64) return no('bad', 1002, 'bad room');
    const old = this.kv.get('code:' + code);
    if (old && old.spent && old.until > now) return no('limit', 1013, 'traffic limit');
    let r = this.rooms.get(code);
    if (r && !same(r.key, key)) return no('taken', 1000, 'taken');
    if (!r) {
      if (this.rooms.size >= MAX_ROOMS) return no('full', 1013, 'relay full');
      let mine = 0;
      for (const x of this.rooms.values()) if (x.hostIp === c.ip) mine++;
      if (mine >= this.roomsPerIp) return no('toomany', 1013, 'too many rooms from this address');
      r = { code, key, host: null, hostIp: '', guests: new Map(), next: 1, created: now, seen: now, gone: 0, bytes: 0, minute: now, msgs: 0 };
      this.rooms.set(code, r);
    }
    const before = r.host;
    Object.assign(r, { host: c, hostIp: c.ip, gone: 0, seen: now });
    c.room = r;
    if (before) this.end(before, 4000, 'replaced');
    clearTimeout(r.hold);
    this.store(r);
    this.keep(c, now, true);
    this.send(c, 'K' + code + (packs ? ':b' : ''));
    this.people.changed();
    this.sendAway(r, 'host is back');                      // its friends were known to the old link only: they connect again, to this one, at once
  }

  /** The host's link is gone: the room waits two minutes for it, its friends a few seconds; then they are told, and try again by themselves. */
  hostLeft(r) {
    r.host = null;
    r.gone = Date.now();
    this.store(r);
    this.people.changed();                                 // (an open table leaves the list with its host)
    clearTimeout(r.hold);
    if (r.guests.size) r.hold = setTimeout(() => { if (!r.host) this.sendAway(r, 'host reconnecting'); }, HOLD);
  }

  sendAway(r, why) {
    const all = [...r.guests.values()];
    r.guests.clear();
    for (const g of all) this.end(g, 1012, why);
  }

  closeRoom(r, why, spent) {
    if (this.rooms.get(r.code) !== r) return;
    this.rooms.delete(r.code);
    this.people.changed();
    this.kv.delete('room:' + r.code);
    if (r.talk > 0) this.kv.put('talk:' + r.talk, Date.now());
    this.kv.put('code:' + r.code, { spent: !!spent, until: Date.now() + (spent ? ROOM_LIFE : KNOWN) });
    const host = r.host, all = [...r.guests.values()];
    r.host = null;
    r.guests.clear();
    if (host) this.end(host, 1000, 'room ' + why);
    for (const g of all) this.end(g, 1001, 'room ' + why);
  }

  // ------------------------------------------------------------------ traffic budgets (nobody uses the relay as a free pipe)

  spend(r, n, now) {
    if (now - r.minute > MIN) { r.minute = now; r.msgs = 0; }
    r.msgs++;
    r.bytes += n;
    return this.spendIp(r.hostIp, n, now) && r.bytes <= this.roomBytes;
  }

  spendIp(ip, n, now) {
    let u = this.usage.get(ip);
    if (!u || now - u.since > DAY) this.usage.set(ip, u = { since: now, bytes: 0 });
    return (u.bytes += n) <= this.ipBytesDay;
  }

  overBudget(r, who) {
    if (r.host) this.send(r.host, 'Elimit');
    this.closeRoom(r, 'traffic limit (' + who + ')', true);
  }

  // ------------------------------------------------------------------ links

  send(c, t) {
    if (!c || !this.conns.has(c.ws)) return;
    // asked before sending, so that one big message to somebody quick is no reason. Cut, a friend comes back by itself and gets the whole table anew.
    if (c.ws.bufferedAmount > BEHIND) return this.end(c, 1013, 'too slow');
    try { c.ws.send(t); } catch { return; /* closed: its close event comes */ }
    c.sent = Date.now();
    this.behind += c.ws.bufferedAmount - c.behind;
    c.behind = c.ws.bufferedAmount;
    if (this.behind > BEHIND_ALL) this.tooFull();
  }

  /** Counts again what all links have not taken; if it is too much the worst are cut. Still too much (cut ones that hold on)? */
  tooFull() {
    let all = 0;
    for (const ws of this.leaving.keys()) all += ws.bufferedAmount;
    const list = [...this.conns.values()];
    for (const c of list) all += (c.behind = c.ws.bufferedAmount) + c.waitingBytes;
    this.behind = all;
    if (all <= BEHIND_ALL) return false;
    list.sort((a, b) => b.behind - a.behind);
    for (const c of list) { if (all <= BEHIND_ALL * 0.8 || c.behind < 64 * 1024) break; all -= c.behind; this.end(c, 1013, 'too slow'); }
    return true;
  }

  /** We close this link. */
  end(c, code, reason) {
    if (!this.conns.has(c.ws)) return;
    const bad = !(code >= 1000 && code < 5000) || [1004, 1005, 1006, 1015].includes(code);
    this.forget(c);
    this.leaving.set(c.ws, c.ip);
    try { c.ws.serializeAttachment({ gone: c.ip }); } catch { /* closed */ }
    try { c.ws.close(bad ? 1000 : code, fit(reason)); } catch { /* closed */ }
  }

  /** The link is over, whoever ended it: out of the maps, and the other side hears of it. */
  forget(c) {
    if (!this.conns.delete(c.ws)) return;
    clearTimeout(c.timer);
    this.behind -= c.behind;
    if (c.kind === 'friend') return this.people.leave(c);
    const r = c.room;
    if (!r) return;
    const now = Date.now();
    while (c.waiting.length && this.rooms.get(r.code) === r) this.next(c, now);   // what it said before it left still counts
    c.waiting = [];
    if (c.kind === 'host') { if (r.host !== c) return; if (c.over) { r.host = null; this.closeRoom(r, 'closed by its host'); } else this.hostLeft(r); }
    else if (r.guests.get(c.id) === c) { r.guests.delete(c.id); this.send(r.host, 'C' + c.id); }
  }

  /** A host that closes its room says so (1000 "closed"): the room goes at once and doesn't count for its address any more. A lost link waits. */
  webSocketClose(ws, code, reason) {
    const c = this.conns.get(ws) || this.adopt(ws);
    if (c) c.over = code === 1000 && reason === 'closed';
    this.leaving.delete(ws);
    if (c) this.forget(c);
    try { ws.close(); } catch { /* closed already */ }
  }

  webSocketError(ws) { this.webSocketClose(ws); }

  // ------------------------------------------------------------------ every 30 seconds while there is anybody

  async alarm() {
    const now = Date.now();
    for (const m of [this.news, this.unknown]) for (const [ip, times] of m) if (now - times[times.length - 1] > UNKNOWN_MS) m.delete(ip);
    for (const [ip, until] of this.blocked) if (until <= now) this.blocked.delete(ip);
    for (const [ip, u] of this.usage) if (now - u.since > DAY) this.usage.delete(ip);
    let codes = 0;
    for (const [k, v] of [...this.kv.list({ prefix: 'code:' })]) if (v.until <= now) this.kv.delete(k); else codes = Math.min(codes || Infinity, v.until);
    this.people.sweep(now);
    this.seeking.check(now);
    for (const c of [...this.conns.values()]) {
      if (c.kind === 'friend') continue;
      if (c.kind === 'host') {
        const p = this.ctx.getWebSocketAutoResponseTimestamp(c.ws);   // its last "P": a sign of life, for the room too
        if (p) { c.seen = Math.max(c.seen, p.getTime()); if (c.room) c.room.seen = Math.max(c.room.seen, c.seen); }
        if (c.room ? p && now - c.seen > SILENT : now - c.at > SILENT) this.end(c, 1001, 'no answer');
        else this.keep(c, now);
      } else if (now - Math.max(c.seen, c.sent) > QUIET) {
        this.send(c, ALIVE);
        c.seen = now;
        this.keep(c, now);
      }
    }
    for (const r of [...this.rooms.values()]) {
      const why = now - r.created > ROOM_LIFE ? 'expired' : now - r.seen > IDLE ? 'idle' : !r.host && now - r.gone > HOST_GONE ? 'host gone' : null;
      if (why) this.closeRoom(r, why);
      else if (!r.host && r.guests.size && now - r.gone > HOLD) this.sendAway(r, 'host reconnecting');   // (we were moved meanwhile, and the timer with us)
      else if (r.bytes - r.stored > 64 * MB) this.store(r);   // (so a restart doesn't hand out a new budget)
    }
    const games = this.rooms.size || [...this.conns.values()].some(c => c.kind !== 'friend');
    const next = Math.min(this.conns.size || games ? now + (games ? SWEEP : CALM) : codes || Infinity, this.seeking.due(now));
    if (next < Infinity) await this.ctx.storage.setAlarm(next);
  }
}

/** The pace of a new link: a full bucket, nothing waiting. */
function fresh() { return { tokens: GUEST_BURST, last: Date.now(), waiting: [], waitingBytes: 0, timer: 0, sent: 0, behind: 0 }; }

/** "M12:" in front of a packed message. */
function join(head, body) {
  const h = bytes.encode(head), b = new Uint8Array(h.length + body.byteLength);
  b.set(h);
  b.set(new Uint8Array(body), h.length);
  return b;
}

/** At most max in this time (a refused one is not counted: who keeps trying gets in again). */
function rate(map, ip, max, ms, now) {
  let d = map.get(ip);
  if (!d) map.set(ip, d = []);
  while (d.length && now - d[0] > ms) d.shift();
  if (d.length >= max) return false;
  d.push(now);
  return true;
}

/** A close reason has room for 123 bytes. */
function fit(reason) {
  let s = String(reason || '');
  while (bytes.encode(s).length > 120) s = s.slice(0, -1);
  return s;
}
