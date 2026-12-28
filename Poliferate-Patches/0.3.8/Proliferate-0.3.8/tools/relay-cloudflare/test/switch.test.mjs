// Host switching (docs/MULTIPLAYER.md, "The host is gone"): a friend's app takes the room over. Never two hosts, whatever comes at the same moment.
// Run: npm test. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, test } from 'node:test';
import { KEY, host, open, sleep } from './client.mjs';
import { apps } from './app.mjs';
import { ready, start } from './serve.mjs';

const PORT = 27904, OFF = 27905, at = p => ['http://127.0.0.1:' + p, 'ws://127.0.0.1:' + p], [HTTP, WS] = at(PORT), [HTTP2, WS2] = at(OFF);
let mf, off;
before(async () => {
  mf = start({ port: PORT, header: 'X-Forwarded-For', probe: true }); await ready(mf, PORT);
  off = start({ port: OFF, header: 'X-Forwarded-For', probe: true, more: { HOST_SWITCH: '' } }); await ready(off, OFF);
});
after(async () => { await mf.dispose(); await off.dispose(); });

const get = async (p, base = HTTP) => (await fetch(base + p)).json();
const state = () => get('/test/state');
const room = async (code, base) => (await get('/test/state', base)).rooms.find(r => r.code === code);
const row = async (key, base) => (await get('/test/storage', base)).find(([k]) => k === key)?.[1];
const age = (code, ms) => fetch(HTTP + '/test/age?code=' + code + '&ms=' + ms);
const alarm = (base = HTTP) => fetch(base + '/test/alarm');
const abort = async () => { await fetch(HTTP + '/test/abort').catch(() => {}); await sleep(400); };
const hash = t => createHash('sha256').update(t).digest('hex');
const T = n => 'ticket_' + n + '-'.repeat(20), K = n => ('key' + n).padEnd(24, 'q');
const WAIT = 180_000;
/** Until the object was taken out of memory (ten quiet seconds; the look every 30 seconds starts them anew). */
const asleep = async () => { const was = (await state()).born; for (let i = 0; i < 4; i++) { await sleep(12500); if ((await state()).born !== was) return; } assert.fail('it never slept'); };

/** Says "H..." on a new link; [link, answer]. */
async function knock(hello, ip, base = WS) { const l = await open(base, '/host', ip); assert.ok(l, 'let in'); l.send(hello); return [l, await l.next()]; }
const first = async (code, ip, key = KEY) => { const [h, k] = await knock('H' + code + ':' + key + ':w:b', ip); assert.match(k, new RegExp('^K' + code + ':w\\d+:b$')); return h; };
const heir = (code, n, ip, t = n) => knock('H' + code + ':' + K(n) + ':x' + T(t) + ':b', ip);
const tickets = async (h, ...n) => { h.send('W' + n.map(x => hash(T(x))).join(',')); await sleep(120); };
const lose = async h => { h.ws.terminate(); await sleep(150); };

test('the whole way: too early, then taken; the friends come to the new host; the old one hears that it moved', async () => {
  const h = await first('WAYA23', '10.1.0.1'), g = await open(WS, '/g/WAYA23', '10.1.0.2'); assert.equal(await h.next(), 'O1');
  await tickets(h, 1, 2);
  const [l0, early] = await heir('WAYA23', 1, '10.1.0.2'); assert.equal(early, 'Ewait:180', 'its host is there'); assert.equal(await l0.closed(), 1000);
  g.send('x'); assert.equal(await h.next(), 'M1:x', 'and nothing happened to it');
  await lose(h);
  const [, soon] = await heir('WAYA23', 1, '10.1.0.2'); assert.match(soon, /^Ewait:1(80|79)$/);
  assert.equal(await g.closed(9000), 1012); assert.equal(g.reason, 'host reconnecting');
  await age('WAYA23', 100_000); assert.match((await heir('WAYA23', 1, '10.1.0.2'))[1], /^Ewait:(7\d)$/);
  await age('WAYA23', 80_000);
  const [n, k] = await heir('WAYA23', 1, '10.1.0.2'); assert.equal(k, 'KWAYA23:w2:b');
  const g2 = await open(WS, '/g/WAYA23', '10.1.0.3'); assert.equal(await n.next(), 'O2', 'the numbers go on'); g2.send('hi'); assert.equal(await n.next(), 'M2:hi'); n.send('M2:board'); assert.equal(await g2.next(), 'board');
  const [o, moved] = await knock('HWAYA23:' + KEY + ':w:b', '10.1.0.1'); assert.equal(moved, 'Emoved'); assert.equal(await o.closed(), 1000);
  assert.equal((await knock('HWAYA23:' + KEY + ':b', '10.1.0.1'))[1], 'Etaken', 'an app that knows nothing of this');
  assert.equal((await knock('HWAYA23:' + 'z'.repeat(24) + ':w:b', '10.1.0.9'))[1], 'Etaken', 'a stranger');
  assert.equal((await heir('WAYA23', 2, '10.1.0.3'))[1], 'Eheir', 'the list was used up');
  assert.equal((await heir('WAYA23', 3, '10.1.0.3', 1))[1], 'Eheir', 'a ticket is good once');
  g2.send('still'); assert.equal(await n.next(), 'M2:still');
  // it closes the room: the old host may not open its old game under this code
  n.ws.close(1000, 'closed'); assert.equal(await g2.closed(), 1001);
  assert.equal((await knock('HWAYA23:' + KEY + ':w:b', '10.1.0.1'))[1], 'Emoved');
  const again = await first('WAYA23', '10.1.0.2', K(1)); again.ws.close(1000, 'closed');
});

test('"V": a friend may come at once, the friends hear it as after a break; nobody to come: the room closes', async () => {
  const h = await first('LEVA23', '10.1.1.1'), g = await open(WS, '/g/LEVA23', '10.1.1.2'); assert.equal(await h.next(), 'O1'); g.send('x'); await h.next();
  await tickets(h, 1);
  h.send('V'); assert.deepEqual([await h.closed(), h.reason], [1000, 'left']); assert.equal(g.code, 0);
  const [n, k] = await heir('LEVA23', 1, '10.1.1.2'); assert.equal(k, 'KLEVA23:w2:b');
  assert.deepEqual([await g.closed(1500), g.reason], [1012, 'host is back']);
  n.send('V'); await n.closed(); assert.equal(await room('LEVA23'), undefined, 'no heirs: over');
  // "V" and "closed" in one breath; it comes back itself: "V" is forgotten
  const b = await first('LEVB23', '10.1.1.1'); await tickets(b, 1); b.send('V'); b.ws.close(1000, 'closed'); await sleep(200);
  assert.ok(await room('LEVB23'));
  const b2 = await first('LEVB23', '10.1.1.1'); await lose(b2); assert.match((await heir('LEVB23', 1, '10.1.1.2'))[1], /^Ewait:1/);
  // without "V", "closed" ends it as ever
  const c = await first('LEVC23', '10.1.1.1'); await tickets(c, 1); c.ws.close(1000, 'closed'); await sleep(200); assert.equal(await room('LEVC23'), undefined);
  assert.equal((await heir('LEVC23', 1, '10.1.1.2'))[1], 'Eheir', 'and no heir opens it');
});

test('races: many heirs and the old host in the same moment, 25 times: always exactly one host', async () => {
  const won = { old: 0, heir: 0 };
  for (let i = 0; i < 25; i++) {
    const code = 'RACE' + (22 + i), ip = '10.2.' + i + '.';
    const h = await first(code, ip + 1); await tickets(h, 1, 2, 3, 4);
    if (i % 2) { h.send('V'); await h.closed(); } else { await lose(h); await age(code, WAIT); }
    const links = await Promise.all([1, 2, 3, 4, 5].map(n => open(WS, '/host', ip + n)));
    const say = [1, 2, 3, 4].map(n => () => links[n].send('H' + code + ':' + K(n) + ':x' + T(n) + ':b'));
    say.splice(i % 5, 0, () => links[0].send('H' + code + ':' + KEY + ':w:b'));
    say.forEach(f => f());
    const said = await Promise.all(links.map(l => l.next()));
    const hosts = said.filter(s => s?.[0] === 'K');
    assert.equal(hosts.length, 1, said.join(' '));
    const at = said.indexOf(hosts[0]);
    won[at ? 'heir' : 'old']++;
    assert.equal(hosts[0], 'K' + code + (at ? ':w2:b' : ':w1:b'));
    for (const [n, s] of said.entries()) if (n !== at) assert.match(s, at ? n ? /^Eheir$/ : /^Emoved$/ : /^Ewait:180$/);
    await sleep(60);
    assert.deepEqual(links.map(l => !l.code), links.map((l, n) => n === at), 'only its link is open');
    links[at].ws.close(1000, 'closed');
  }
  assert.ok(won.old && won.heir, 'both happened: ' + JSON.stringify(won));
});

test('friends in one home who look for their host do not use up the lines of the app that goes on', async () => {
  const h = await first('HMEA23', '10.9.0.1'); await tickets(h, 1); await lose(h); await age('HMEA23', WAIT);
  for (let i = 0; i < 130; i++) assert.equal(await open(WS, '/g/HMEA23', '10.9.0.2'), null);
  const [n, k] = await heir('HMEA23', 1, '10.9.0.2'); assert.equal(k, 'KHMEA23:w2:b');
  n.ws.close(1000, 'closed');
});

test('the same ticket twice in one moment, and an answer that got lost', async () => {
  const h = await first('TWCE23', '10.1.3.1'); await tickets(h, 1); h.send('V'); await h.closed();
  const [a, b] = await Promise.all([open(WS, '/host', '10.1.3.2'), open(WS, '/host', '10.1.3.3')]);
  a.send('HTWCE23:' + K(1) + ':x' + T(1) + ':b'); b.send('HTWCE23:' + K(2) + ':x' + T(1) + ':b');
  assert.deepEqual([await a.next(), await b.next()].sort(), ['Eheir', 'KTWCE23:w2:b']);
  const n = a.code ? 2 : 1, now = n === 1 ? a : b; await sleep(50); assert.ok(!now.code);
  const [c, k] = await heir('TWCE23', n, '10.1.3.4', 1); assert.equal(k, 'KTWCE23:w2:b', 'its own key: its own room, not one more turn'); assert.equal(await now.closed(), 4000);
  c.ws.close(1000, 'closed');
});

test('two messages in one breath do not make two hosts out of one link', async () => {
  const h = await first('BRTH23', '10.1.4.1'); await tickets(h, 1); h.send('V'); await h.closed();
  const l = await open(WS, '/host', '10.1.4.2');
  l.send('HBRTH23:' + K(1) + ':x' + T(1) + ':b'); l.send('HBRTX23:' + K(1) + ':w:b'); await sleep(300);
  assert.equal(await room('BRTX23'), undefined, 'one link, one room at most');
  assert.match((await heir('BRTH23', 1, '10.1.4.2'))[1], /^KBRTH23:w2:b$/);
});

test('sleep: list, time and turn are still there; the new host too', async () => {
  const h = await first('SLPS23', '10.1.5.1'); await tickets(h, 1, 2);
  await asleep();
  await lose(h); await asleep();
  assert.match((await heir('SLPS23', 1, '10.1.5.2'))[1], /^Ewait:1[2-6]\d$/);
  await age('SLPS23', WAIT);
  const [n, k] = await heir('SLPS23', 2, '10.1.5.2'); assert.equal(k, 'KSLPS23:w2:b'); await tickets(n, 5);
  await asleep();
  assert.equal((await knock('HSLPS23:' + KEY + ':w:b', '10.1.5.1'))[1], 'Emoved');
  const g = await open(WS, '/g/SLPS23', '10.1.5.3'); assert.equal(await n.next(), 'O1'); g.send('x'); assert.equal(await n.next(), 'M1:x');
  n.ws.close(1000, 'closed');
});

test('a new version or a move of the object: before the switch, after "V", after the takeover', async () => {
  const h = await first('MOVA23', '10.1.6.1'), v = await first('MOVB23', '10.1.6.2'), kept = await first('MOVC23', '10.1.6.3');
  await tickets(h, 1); await tickets(v, 1); await tickets(kept, 1); v.send('V'); await v.closed();
  await abort();
  assert.match((await heir('MOVA23', 1, '10.1.6.4'))[1], /^Ewait:1(80|79)$/);
  const [w, k] = await heir('MOVB23', 1, '10.1.6.4'); assert.equal(k, 'KMOVB23:w2:b');
  const back = await first('MOVC23', '10.1.6.3'); await lose(back); await age('MOVC23', WAIT);
  assert.equal((await heir('MOVC23', 1, '10.1.6.4'))[1], 'KMOVC23:w2:b', 'the list of a host who came back counts until it says a new one');
  await age('MOVA23', WAIT); await abort();
  assert.equal((await heir('MOVA23', 1, '10.1.6.4'))[1], 'KMOVA23:w2:b');
  assert.equal((await knock('HMOVB23:' + KEY + ':w:b', '10.1.6.2'))[1], 'Emoved');
  const w2 = await first('MOVB23', '10.1.6.4', K(1)); assert.ok(w2);
});

test('switched off while games run: the host hears it on its open line or when it comes back, the game goes on, nobody takes a room over', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'relay-off-')), port = 27906, [, W3] = at(port), up = s => start({ port, header: 'X-Forwarded-For', probe: true, state: dir, more: { HOST_SWITCH: s } });
  let m = up('on'); await ready(m, port);
  const [h, k] = await knock('HFFFA23:' + KEY + ':w:b', '10.1.11.1', W3); assert.equal(k, 'KFFFA23:w1:b'); await tickets(h, 1);
  await m.dispose(); m = up(''); await ready(m, port);      // (as an update that does not wait: every line breaks once)
  const [h2, k2] = await knock('HFFFA23:' + KEY + ':w:b', '10.1.11.1', W3); assert.equal(k2, 'KFFFA23:b');
  const g = await open(W3, '/g/FFFA23', '10.1.11.2'); assert.equal(await h2.next(), 'O1');
  h2.send('W' + hash(T(1))); assert.equal(await h2.next(), 'KFFFA23:b', 'who asks all the same hears it again, and keeps its line');
  g.send('x'); assert.equal(await h2.next(), 'M1:x'); h2.send('M1:y'); assert.equal(await g.next(), 'y');
  assert.equal((await knock('HFFFA23:' + K(1) + ':x' + T(1) + ':b', '10.1.11.2', W3))[1], 'Eheir');
  h2.send('V'); assert.equal(await g.closed(), 1001, 'it leaves: the room is over, as ever');
  await m.dispose(); rmSync(dir, { recursive: true, force: true, maxRetries: 5 });
});

test('back to the first host, and on again', async () => {
  const h = await first('BACK23', '10.1.7.1'); await tickets(h, 1); h.send('V'); await h.closed();
  const [n] = await heir('BACK23', 1, '10.1.7.2'); await tickets(n, 7); await lose(n); await age('BACK23', WAIT);
  const [o, k] = await knock('HBACK23:' + KEY + ':x' + T(7) + ':b', '10.1.7.1'); assert.equal(k, 'KBACK23:w3:b', 'even with its first key');
  assert.equal((await knock('HBACK23:' + K(1) + ':w:b', '10.1.7.2'))[1], 'Emoved');
  await lose(o); const o2 = await first('BACK23', '10.1.7.1'); await tickets(o2, 8); o2.send('V'); await o2.closed();
  assert.equal((await heir('BACK23', 8, '10.1.7.3'))[1], 'KBACK23:w4:b');
  assert.equal((await knock('HBACK23:' + KEY + ':w:b', '10.1.7.1'))[1], 'Emoved');
});

test('an old app on this relay: every word as ever; the same app without ":w" takes its offer back', async () => {
  const h = await host(WS, 'OLDA23', '10.1.8.1'); await lose(h);
  assert.equal((await heir('OLDA23', 1, '10.1.8.2'))[1], 'Eheir');
  const h2 = await host(WS, 'OLDA23', '10.1.8.1'); await lose(h2); await age('OLDA23', 121_000); await alarm(); assert.equal(await room('OLDA23'), undefined, 'two minutes, as ever');
  const [, no] = await knock('HOLDA23:short', '10.1.8.1'); assert.equal(no, 'Ebad');
  const n = await first('OLDB23', '10.1.8.1'); await tickets(n, 1); await lose(n);
  const [n2, k] = await knock('HOLDB23:' + KEY + ':b', '10.1.8.1'); assert.equal(k, 'KOLDB23:b'); await lose(n2); await age('OLDB23', WAIT);
  assert.equal((await heir('OLDB23', 1, '10.1.8.2'))[1], 'Eheir');
  // a room that was opened on the relay before this one, which took ":w" for a part of the key
  await fetch(HTTP + '/test/put?' + encodeURIComponent(JSON.stringify(['room:OLDC23', { key: KEY + ':w', created: Date.now(), seen: Date.now(), gone: Date.now(), next: 1, bytes: 0 }]))); await abort();
  assert.ok(await first('OLDC23', '10.1.8.3'));
});

test('the list: the newest counts, empty = nobody, nonsense and too many are left out; written down also when it changes all the time', async () => {
  const h = await first('LIST23', '10.1.9.1'); await tickets(h, 1); await tickets(h, 2);
  assert.deepEqual((await row('room:LIST23')).heirs, [hash(T(2))]);
  const puts = (await state()).puts; await tickets(h, 2); assert.equal((await state()).puts, puts, 'the same again costs nothing');
  h.send('W' + ['x', hash('1'), 'ab'.repeat(40), ...[...Array(12)].map((_, i) => hash('h' + i))].join(',')); await sleep(100);
  assert.deepEqual((await row('room:LIST23')).heirs, ['1', 'h0', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6'].map(hash));
  h.send('W' + 'a'.repeat(5000)); h.send('W'); await sleep(100); assert.equal((await row('room:LIST23')).heirs, undefined); assert.equal(h.code, 0);
  const before = (await state()).puts; for (let i = 0; i < 500; i++) h.send('W' + hash('f' + i)); await tickets(h, 3);
  const cost = (await state()).puts - before; assert.ok(cost <= 20, cost + ' rows');
  assert.notDeepEqual((await row('room:LIST23')).heirs, [hash(T(3))]); await alarm(); assert.deepEqual((await row('room:LIST23')).heirs, [hash(T(3))]);
  h.send('W' + hash(T(4))); await asleep();               // (asleep before it is written down: it stands on the link)
  await lose(h); await age('LIST23', WAIT); assert.equal((await heir('LIST23', 4, '10.1.9.2'))[1], 'KLIST23:w2:b');
});

test('nobody comes: the room waits 15 minutes for an heir, then everything of it is gone', async () => {
  const h = await first('WAIT23', '10.1.10.1'); await tickets(h, 1); await lose(h);
  await age('WAIT23', 14 * 60_000); await alarm(); assert.ok(await room('WAIT23')); assert.equal(await open(WS, '/g/WAIT23', '10.1.10.2'), null);
  await age('WAIT23', 61_000); await alarm(); assert.equal(await room('WAIT23'), undefined); assert.equal(await row('room:WAIT23'), undefined);
  assert.deepEqual(Object.keys(await row('code:WAIT23')).sort(), ['spent', 'until']);
  assert.equal((await heir('WAIT23', 1, '10.1.10.2'))[1], 'Eheir');
});

test('a host that only fell silent: heirs wait from its last sign of life, not from when the relay noticed', async () => {
  const h = await first('MUTE23', '10.1.11.1'); await tickets(h, 1); h.send('P'); await h.next();
  await age('MUTE23', 130_000); await alarm(); assert.equal((await room('MUTE23')).host, false);
  const [, s] = await heir('MUTE23', 1, '10.1.11.2'); assert.match(s, /^Ewait:(4\d|50)$/);
});

test('guessing: the 21st wrong ticket shuts the door for that address; nothing but hashes is kept', async () => {
  const h = await first('GUES23', '10.1.12.1'); await tickets(h, 1); await lose(h); await age('GUES23', WAIT);
  assert.equal((await heir('GUES23', 1, '10.1.12.3', 'no'))[1], 'Eheir');
  assert.equal((await knock('HGUES23:' + K(1) + ':x' + hash(T(1)) + ':b', '10.1.12.3'))[1], 'Eheir', 'the hash is no ticket');
  assert.equal((await knock('HGUES23:' + K(1) + ':x:b', '10.1.12.3'))[1], 'Eheir');
  for (let i = 0; i < 21; i++) assert.equal((await heir('GUES23', 1, '10.1.12.2', 'g' + i))[1], 'Eheir');
  assert.equal(await open(WS, '/host', '10.1.12.2'), null, 'shut');
  assert.equal((await heir('GUES23', 1, '10.1.12.3'))[1], 'KGUES23:w2:b', 'the right one comes in from elsewhere');
  const all = JSON.stringify(await get('/test/storage')); assert.ok(!all.includes('ticket_') && !all.includes('10.1.12.'));
});

test('waiting is no guessing: 40 times too early, then in', async () => {
  const h = await first('EARL23', '10.1.13.1'); await tickets(h, 1); await lose(h);
  for (let i = 0; i < 40; i++) assert.match((await heir('EARL23', 1, '10.1.13.2'))[1], /^Ewait:/);
  await age('EARL23', WAIT); assert.equal((await heir('EARL23', 1, '10.1.13.2'))[1], 'KEARL23:w2:b');
});

test('an open table goes with its host; the new one may show it, the old one not', async () => {
  const App = apps('127.0.0.1:' + PORT, '10.9.'), a = await new App('Ann').on(), b = await new App('Ben').on(), c = await new App('Cat').on();
  const h = await first('TBLE23', a.ip), say = key => ({ t: 'table', open: true, code: 'TBLE23', key, format: 'commander', power: 2, people: 3, free: 1 });
  a.say(say(KEY)); assert.equal((await a.get('table')).ok, true);
  c.say({ t: 'find', on: true }); let list = (await c.get('tables')).list; if (!list.length) list = (await c.get('tables')).list; assert.equal(list[0].name, 'Ann');
  await tickets(h, 1); h.send('V'); await h.closed(); assert.deepEqual((await c.get('tables')).list, []);
  const [n, k] = await heir('TBLE23', 1, b.ip); assert.equal(k, 'KTBLE23:w2:b'); await sleep(500);
  a.say(say(KEY)); assert.equal((await a.get('table')).ok, false);
  b.say(say(K(1))); assert.equal((await b.get('table')).ok, true);
  assert.deepEqual((await c.get('tables')).list.map(t => t.name), ['Ben']);
  n.ws.close(1000, 'closed');
});

test('switched off: ":w" is never answered, no heir gets in, two minutes as ever', async () => {
  const [h, k] = await knock('HOFFA23:' + KEY + ':w:b', '10.1.14.1', WS2); assert.equal(k, 'KOFFA23:b'); await lose(h);
  assert.equal((await knock('HOFFA23:' + K(1) + ':x' + T(1) + ':b', '10.1.14.2', WS2))[1], 'Eheir');
  assert.equal((await knock('HOFFA23:' + KEY + ':b', '10.1.14.1', WS2))[1], 'KOFFA23:b', 'the same room with and without');
  const [w, kw] = await knock('HOFFB23:' + KEY + ':w', '10.1.14.1', WS2); w.send('W' + hash(T(1))); assert.equal(await w.next(), 'KOFFB23', 'it hears once more that nobody can'); assert.equal(kw, 'KOFFB23');
  assert.equal((await row('room:OFFB23', HTTP2)).heirs, undefined);
});

test('switched off, and an app that hands over: it calls its key "<key>:w" as for an older relay; its invites and its open table work', async () => {
  const App = apps('127.0.0.1:' + OFF, '10.8.'), a = await new App('Ann').keys(), b = await new App('Ben').keys(); a.friends = [b.id]; b.friends = [a.id]; await a.on(); await b.on(); await a.get('on'); await b.get('on');
  const [h, k] = await knock('HTFFA23:' + KEY + ':w:b', '10.8.3.1', WS2); assert.equal(k, 'KTFFA23:b');
  const say = key => ({ t: 'table', open: true, code: 'TFFA23', key, format: 'commander', power: 2, people: 2, free: 1 });
  for (const key of [KEY, KEY + ':w']) { a.say({ t: 'invite', to: b.id, code: 'TFFA23', key, free: 1, format: 'commander' }); assert.equal((await b.get('invite')).code, 'TFFA23'); assert.equal((await a.get('sent')).ok, true); a.say(say(key)); assert.equal((await a.get('table')).ok, true); }
  for (const key of ['z'.repeat(24) + ':w', KEY + ':w:w', ':w', 5]) { a.say(say(key)); assert.equal((await a.get('table')).ok, false); }
  h.ws.close(1000, 'closed');
});

test('what it costs: rows written for a room with a list that changes ten times and one takeover', async () => {
  const p0 = (await state()).puts, h = await first('COST23', '10.1.15.1'); for (let i = 0; i < 10; i++) await tickets(h, i);
  const p1 = (await state()).puts; h.send('V'); await h.closed(); const [n] = await heir('COST23', 9, '10.1.15.2'); await sleep(100);
  const p2 = (await state()).puts; n.ws.close(1000, 'closed'); await sleep(200);
  assert.deepEqual([p1 - p0, p2 - p1, (await state()).puts - p2], [11, 2, 2]);
});
