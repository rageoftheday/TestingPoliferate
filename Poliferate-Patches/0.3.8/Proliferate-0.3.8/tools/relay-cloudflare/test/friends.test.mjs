// Friends and open tables (src/friends.js): two and four apps on one relay, and people who try what they may not.
// Run: npm test. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { after, before, test } from 'node:test';
import { cleanName } from '../src/names.js';
import { KEY, Link, host, open, sleep } from './client.mjs';
import { apps, b64 } from './app.mjs';
import { ready, start } from './serve.mjs';

const PORT = 27901, HOST = '127.0.0.1:' + PORT, HTTP = 'http://' + HOST, WS = 'ws://' + HOST;
let mf;
const state = async () => (await fetch(HTTP + '/test/state')).json();
before(async () => { mf = start({ port: PORT, header: 'X-Forwarded-For', probe: true }); await ready(mf, PORT); });
after(() => mf.dispose());

const App = apps(HOST);
/** Two who have each other, both there. */
async function friends(a = 'Ann', b = 'Ben') {
  const x = await new App(a).keys(), y = await new App(b).keys();
  x.friends = [y.id]; y.friends = [x.id];
  await x.on(); await y.on();
  assert.equal((await x.get('on')).name, y.name); assert.equal((await y.get('on')).name, x.name);
  return [x, y];
}
const rows = async a => (await a.get('tables')).list;
async function table(a, code, more = {}) {
  const h = await host(WS, code, a.ip);
  a.say({ t: 'table', open: true, code, key: KEY, format: 'commander', power: 2, people: 2, free: 1, ...more });
  assert.equal((await a.get('table')).ok, true);
  return h;
}

test('a request by friend code: asked, accepted, both see each other; who comes and goes, who plays', async () => {
  const a = await new App('Ann').on(), b = await new App('Ben').on();
  a.list({ wants: [b.code] });
  assert.deepEqual(await b.get('ask'), { t: 'ask', id: a.id, code: a.code, name: 'Ann' });
  await a.nothing();                                       // (whether that code is there is not told)
  a.list({}); await b.nothing();                           // (said once)
  b.list({ friends: [a.id] });
  assert.deepEqual(await a.get('on'), { t: 'on', id: b.id, code: b.code, name: 'Ben', s: 'online' });
  assert.equal((await b.get('on')).id, a.id);
  a.list({ wants: [], friends: [b.id] }); await a.nothing(); await b.nothing();
  a.say({ t: 'state', s: 'game' }); assert.equal((await b.get('on')).s, 'game');
  a.off(); assert.deepEqual(await b.get('off'), { t: 'off', id: a.id });
  await a.on({ name: 'Anna' }); assert.equal((await a.get('on')).name, 'Ben'); assert.equal((await b.get('on')).name, 'Anna');
});

test('a request waits in the app that made it until the other one is there; accepted while that one is away', async () => {
  const a = await new App('Ann').keys(), b = await new App('Ben').keys();
  a.wants = [b.code]; await a.on(); await a.nothing(200);
  await b.on(); assert.equal((await b.get('ask')).name, 'Ann');
  b.off(); await sleep(100); await b.on(); assert.equal((await b.get('ask')).name, 'Ann', 'told again: Ben had closed the app without an answer');
  a.off(); await sleep(200);
  b.list({ friends: [a.id] }); await b.nothing();
  await a.on(); assert.equal((await a.get('on')).id, b.id); assert.equal((await b.get('on')).id, a.id);
});

test('no thanks, remove, block', async () => {
  const a = await new App('Ann').keys(), b = await new App('Ben').on();
  a.wants = [b.code]; await a.on(); await b.get('ask');
  b.say({ t: 'refuse', to: a.id }); assert.deepEqual(await a.get('no'), { t: 'no', code: b.code });
  const [c, d] = await friends('Cat', 'Dan');
  c.list({ friends: [] });
  assert.equal((await d.get('off')).id, c.id); assert.equal((await d.get('gone')).id, c.id); assert.equal((await c.get('off')).id, d.id);
  d.list({ friends: [] }); await c.nothing(200);
  const [e, f] = await friends('Eve', 'Fay');
  e.list({ friends: [], blocked: [f.code] });
  assert.equal((await f.get('off')).id, e.id); await e.get('off');
  f.list({ friends: [], wants: [e.code] }); await f.nothing(); await e.nothing(100);   // (no "gone", no request: it looks as if Eve were away)
  f.say({ t: 'invite', to: e.id, code: 'AAAAAA', free: 1 }); assert.equal((await f.get('sent')).ok, false); await e.nothing(100);
});

test('nobody can pretend to be somebody else', async () => {
  const [a, b] = await friends('Ann', 'Ben'), thief = await new App('Thief').keys();
  const tries = {
    'the public key with a made-up signature': async n => ({ key: b64(a.pub), sig: await thief.sign(n) }),
    'a signature from another line': async () => ({ key: b64(a.pub), sig: await a.sign('an-old-question') }),
    'a signature for another relay': async n => ({ key: b64(a.pub), sig: await a.sign(n, 'evil.example') }),
    'only the code': async () => ({ code: a.code, id: a.id }),
    'a key of the wrong size': async n => ({ key: b64(a.pub.slice(0, 40)), sig: await a.sign(n) }),
  };
  for (const [what, make] of Object.entries(tries)) {
    const n = await thief.line();
    thief.say({ t: 'hi', name: 'Ann', friends: [b.id], ...await make(n) });
    assert.equal(await thief.link.closed(), 4003, what);
  }
  await thief.on({ name: 'Ann', friends: [b.id] });        // his own key: he is himself, whatever he calls himself
  await thief.nothing(); await b.nothing(100);             // (nor does he hear whether Ben is there)
  assert.equal(a.link.code, 0, 'the real one was never disturbed');
  const first = await thief.line(); assert.notEqual(first, await thief.line(), 'every line has its own question');
  const early = await open(WS, '/friends', '10.9.9.9'); await early.next(); early.send('{"t":"find","on":true}'); assert.equal(await early.closed(), 1002, 'first who you are');
});

test('invite: only to a friend, only into a room that is open here; answer; called back; the host leaves', async () => {
  const [a, b] = await friends(), c = await new App('Cat').on();
  a.say({ t: 'invite', to: b.id, code: 'NVTA23', free: 1, format: 'commander' }); assert.deepEqual(await a.get('sent'), { t: 'sent', to: b.id, ok: false, why: 'room' });
  const h = await host(WS, 'NVTA23', a.ip);
  a.say({ t: 'invite', to: b.id, code: 'NVTA23', key: KEY, free: 1, format: 'commander', text: 'free words', name: 'Somebody else' });
  assert.deepEqual(await b.get('invite'), { t: 'invite', from: a.id, name: 'Ann', code: 'NVTA23', free: 1, format: 'commander' });
  assert.equal((await a.get('sent')).ok, true);
  b.say({ t: 'answer', to: a.id, ok: false }); assert.deepEqual(await a.get('answer'), { t: 'answer', from: b.id, ok: false });
  a.say({ t: 'invite', to: b.id, code: 'NVTA23', key: KEY, free: 2, format: 'commander', bracket: 2, people: 4 }); await a.get('sent');
  assert.deepEqual(await b.get('invite'), { t: 'invite', from: a.id, name: 'Ann', code: 'NVTA23', free: 2, format: 'commander', bracket: 2, people: 4 }, 'what the table is for');
  for (const odd of [{ bracket: 9, people: 'x' }, { bracket: 2, format: 'constructed' }]) { a.say({ t: 'invite', to: b.id, code: 'NVTA23', key: KEY, free: 1, ...odd }); await a.get('sent'); assert.equal('bracket' in await b.get('invite'), false); }
  a.say({ t: 'uninvite', to: b.id }); await b.get('uninvite');
  a.say({ t: 'invite', to: c.id, code: 'NVTA23', key: KEY, free: 1 }); assert.equal((await a.get('sent')).why, 'away'); await c.nothing(100);
  const g = await open(WS, '/g/NVTA23', b.ip); assert.ok(g, 'the invited friend joins with the code'); assert.equal(await h.next(), 'O1');
  h.ws.close(1000, 'closed'); await sleep(200);
  a.say({ t: 'invite', to: b.id, code: 'NVTA23', key: KEY, free: 1 }); assert.equal((await a.get('sent')).why, 'room');
  a.off(); await b.get('off');
});

test('ten invites a minute', async () => {
  const [a, b] = await friends(), h = await host(WS, 'NVTB23', a.ip);
  for (let i = 0; i < 12; i++) a.say({ t: 'invite', to: b.id, code: 'NVTB23', key: KEY, free: 1 });
  const got = []; for (let i = 0; i < 12; i++) got.push((await a.get('sent')).why || 'ok');
  assert.deepEqual(got, [...Array(10).fill('ok'), 'slow', 'slow']);
  await sleep(100); assert.equal(b.link.in.length, 10);
  h.ws.close(1000, 'closed');
});

test('find a game: four apps; the list, a knock, let in, full, started, the host leaves', async () => {
  const [a, b, c, d] = await Promise.all(['Ann', 'Ben', 'Cat', 'Dan'].map(n => new App(n).on()));
  b.say({ t: 'find', on: true }); assert.deepEqual(await rows(b), [], 'nobody plays: an empty list');
  const h = await table(a, 'PENA23', { people: 3, free: 2, power: 1 }), [t] = await rows(b);
  assert.deepEqual({ ...t, id: 0 }, { id: 0, name: 'Ann', format: 'commander', power: 1, people: 3, free: 2 });
  assert.ok(!JSON.stringify(t).includes('PENA23') && !JSON.stringify(t).includes(a.ip) && !JSON.stringify(t).includes(a.id), 'no code, no address, not who it is');
  c.say({ t: 'find', on: true }); assert.equal((await rows(c)).length, 1);
  b.say({ t: 'knock', table: t.id }); assert.deepEqual(await a.get('knock'), { t: 'knock', from: b.id, code: b.code, name: 'Ben' });
  a.say({ t: 'let', to: c.id, ok: true }); await c.nothing(200);                // (Cat never knocked: nobody is dragged in)
  assert.equal((await a.get('unknock')).from, c.id, 'and the host hears that there is nobody');
  a.say({ t: 'let', to: b.id, ok: true, pass: 'p'.repeat(20) }); assert.deepEqual(await b.get('let'), { t: 'let', ok: true, code: 'PENA23', host: a.code, pass: 'p'.repeat(20) });
  assert.ok(await open(WS, '/g/PENA23', b.ip));
  a.say({ t: 'table', open: true, code: 'PENA23', key: KEY, format: 'commander', power: 1, people: 3, free: 1 }); await a.get('table');
  assert.equal((await rows(c))[0].free, 1); await rows(b);
  c.say({ t: 'knock', table: t.id }); await a.get('knock'); a.say({ t: 'let', to: c.id, ok: false }); assert.deepEqual(await c.get('let'), { t: 'let', ok: false, why: 'no' });
  d.say({ t: 'knock', table: t.id }); await a.get('knock');
  a.say({ t: 'table', open: true, code: 'PENA23', key: KEY, format: 'commander', power: 1, people: 3, free: 0 }); await a.get('table');
  assert.deepEqual(await rows(c), [], 'full: off the list'); assert.deepEqual(await d.get('let'), { t: 'let', ok: false, why: 'full' }); assert.equal((await a.get('unknock')).from, d.id);
  d.say({ t: 'knock', table: t.id }); assert.equal((await d.get('let')).why, 'gone');
  await rows(b);
  a.say({ t: 'table', open: true, code: 'PENA23', key: KEY, format: 'constructed', power: 9, people: 3, free: 1 }); await a.get('table');
  const [again] = await rows(c); assert.deepEqual([again.id, again.format, again.power], [t.id, 'constructed', 0]); await rows(b);
  a.say({ t: 'table', open: false }); assert.deepEqual(await rows(c), [], 'started: off the list'); await rows(b);
  a.say({ t: 'table', open: true, code: 'PENA23', key: KEY, people: 3, free: 1 }); await a.get('table'); const [next] = await rows(c); await rows(b);
  c.say({ t: 'knock', table: next.id }); await a.get('knock'); c.say({ t: 'unknock' }); assert.equal((await a.get('unknock')).from, c.id);
  c.say({ t: 'knock', table: next.id }); await a.get('knock');
  const left = Date.now(); h.ws.terminate();               // (the PC is gone without a word)
  assert.deepEqual((await c.get('tables')).list, []); assert.ok(Date.now() - left < 1500, 'off the list at once');
  await c.nothing(1000); assert.equal((await c.get('let', 22000)).why, 'gone', 'who waited at the door hears it when the host stays away'); assert.ok(Date.now() - left > 9000);
  assert.equal((await a.get('unknock')).from, c.id);
  b.say({ t: 'find', on: false }); await sleep(100); b.link.in.length = 0;
  const h2 = await host(WS, 'PENA23', a.ip); assert.equal((await rows(c)).length, 1, 'the host is back: so is the table'); await b.nothing(100);
  a.link.ws.terminate(); assert.deepEqual(await rows(c), [], 'or the app itself is gone'); h2.ws.close(1000, 'closed');
});

test('a table is only on the list with the key of its room, never for somebody blocked, three for each address', async () => {
  const a = await new App('Ann').on(), b = await new App('Ben').on(), h = await host(WS, 'PENB23', a.ip);
  for (const bad of [{ code: 'PENB23', key: 'x'.repeat(24) }, { code: 'NPEB23', key: KEY }, { code: 'PENB23' }]) { b.say({ t: 'table', open: true, people: 2, free: 1, ...bad }); assert.equal((await b.get('table')).ok, false); }
  a.list({ blocked: [b.code] }); a.say({ t: 'table', open: true, code: 'PENB23', key: KEY, people: 2, free: 1 }); await a.get('table');
  b.say({ t: 'find', on: true }); assert.deepEqual(await rows(b), []);
  const c = await new App('Cat').on(); c.say({ t: 'find', on: true }); const [t] = await rows(c);
  b.say({ t: 'knock', table: t.id }); assert.equal((await b.get('let')).why, 'gone'); await a.nothing(100);
  c.list({ blocked: [a.code] }); assert.deepEqual(await rows(c), [], 'blocked by the one who looks: gone too');
  h.ws.close(1000, 'closed');
  const many = []; for (let i = 0; i < 4; i++) { const x = new App('X' + i); x.ip = '10.7.7.7'; many.push(await x.on()); }
  const r = await host(WS, 'PENC23', '10.7.7.8'), said = [];
  for (const x of many) { x.say({ t: 'table', open: true, code: 'PENC23', key: KEY, people: 2, free: 1 }); said.push((await x.get('table')).ok); }
  assert.deepEqual(said, [true, true, true, false]); for (const x of many) x.off(); r.ws.close(1000, 'closed');
});

test('a knock with a deck, another deck, ready sentences; free words and unknown numbers never get through', async () => {
  const a = await new App('Ann').on(), b = await new App('Ben').on(), c = await new App('Cat').on();
  const r = await table(a, 'DECK23', { people: 4, free: 3, power: 1, bracket: 2 }); b.say({ t: 'find', on: true }); const [t] = await rows(b); assert.equal(t.bracket, 2);
  b.say({ t: 'knock', table: t.id, w: 1, deck: { bracket: 4, commander: ["Tymna the Weaver", 'Sm\u00e9agol, Helpful Guide', 'Third'], list: ['99 Forest'], note: 'hi' } });
  assert.deepEqual(await a.get('knock'), { t: 'knock', from: b.id, code: b.code, name: 'Ben', deck: { bracket: 4, commander: ['Tymna the Weaver', 'Sm\u00e9agol, Helpful Guide'] }, words: true });
  b.say({ t: 'say', n: 1 }); await a.nothing(150);                               // (nothing to answer yet)
  for (const n of [0, 4, 99, '1', 'hello', { x: 1 }, null]) a.say({ t: 'say', to: b.id, n, text: 'free words' });
  a.say({ t: 'say', to: c.id, n: 1 }); c.say({ t: 'say', to: b.id, n: 1 }); await b.nothing(200); await c.nothing(50);   // (only the host, only to who asks him)
  a.say({ t: 'say', to: b.id, n: 1, text: 'free words' }); assert.deepEqual(await b.get('said'), { t: 'said', n: 1, b: 2 });
  b.say({ t: 'say', n: 7 }); await a.nothing(100); b.say({ t: 'say', n: 1, text: 'x' }); assert.deepEqual(await a.get('said'), { t: 'said', from: b.id, n: 1 }); b.say({ t: 'say', n: 1 }); await a.nothing(100);   // (one answer)
  b.say({ t: 'deck', deck: { bracket: 2, commander: ['<b>http://x</b>', 'x'.repeat(81), 7] } }); assert.deepEqual((await a.get('knock')).deck, { bracket: 2 });
  b.say({ t: 'deck', deck: { bracket: 9 } }); assert.equal('deck' in await a.get('knock'), false);
  a.say({ t: 'say', to: b.id, n: 2 }); await b.get('said'); a.say({ t: 'say', to: b.id, n: 3 }); await b.get('said'); a.say({ t: 'say', to: b.id, n: 2 }); await b.nothing(150);   // (three are enough)
  a.say({ t: 'let', to: b.id, ok: false }); await b.get('let'); a.say({ t: 'say', to: b.id, n: 2 }); b.say({ t: 'deck', deck: { bracket: 1 } }); await b.nothing(100); await a.nothing(100);   // (over)
  c.say({ t: 'knock', table: t.id }); assert.deepEqual(await a.get('knock'), { t: 'knock', from: c.id, code: c.code, name: 'Cat' }); a.say({ t: 'say', to: c.id, n: 2 }); await c.nothing(100);   // (an older app: it could not show it)
  for (let i = 0; i < 12; i++) c.say({ t: 'deck', deck: { bracket: 3 } }); for (let i = 0; i < 10; i++) await a.get('knock'); await a.nothing(150);   // (ten decks a minute)
  r.ws.close(1000, 'closed');
});

test('ten knocks a minute; names strangers read are clean', async () => {
  const a = await new App('visit evil.example.com').on(), b = await new App('F.u.c.k you').on(), h = await table(a, 'PEND23');
  b.say({ t: 'find', on: true }); const [t] = await rows(b); assert.equal(t.name, 'Player');
  for (let i = 0; i < 11; i++) b.say({ t: 'knock', table: t.id });
  assert.equal((await b.get('let')).why, 'slow'); assert.equal((await a.get('knock')).name, 'Player');
  h.ws.close(1000, 'closed');
  const names = JSON.parse(readFileSync(new URL('names.json', import.meta.url), 'utf8'));
  for (const [n, want] of Object.entries(names)) assert.equal(cleanName(n), want, JSON.stringify(n));
});

/** A host with an open table, and who looks: [host, table row, room]. */
async function hosted(name, code, more, looker) {
  const a = await new App(name).on(), h = await table(a, code, more); if (!looker) return [a, h];
  looker.say({ t: 'find', on: true }); const t = (await rows(looker)).find(t => t.name === name); looker.say({ t: 'find', on: false }); return [a, h, t];
}

test('a room code can not be guessed with invites: only the room\'s own key opens it, and a right code answers like a wrong one', async () => {
  const a = await new App('Guess').on(), h = await host(WS, 'SECR23', '10.55.0.1'), said = [];
  for (const m of [{ code: 'SECR24' }, { code: 'SECR23' }, { code: 'SECR23', key: 'x'.repeat(24) }, { code: 'SECR24', key: KEY }]) { a.say({ t: 'invite', to: 'nobody', free: 1, ...m }); said.push(await a.get('sent')); }
  assert.deepEqual(said, Array(4).fill({ t: 'sent', to: 'nobody', ok: false, why: 'room' })); h.ws.close(1000, 'closed');
});

test('nobody stays at the door who is gone: full, a yes too late', async () => {
  const d = await new App('Dan').on(), [h, r, t] = await hosted('Hana', 'GHST23', {}, d);
  d.say({ t: 'knock', table: t.id }); await h.get('knock');
  h.say({ t: 'table', open: true, code: 'GHST23', key: KEY, people: 2, free: 0 }); await h.get('table'); assert.equal((await d.get('let')).why, 'full'); assert.equal((await h.get('unknock')).from, d.id);
  h.say({ t: 'let', to: d.id, ok: true, pass: 'p'.repeat(24) }); assert.equal((await h.get('unknock')).from, d.id, 'the host keeps no seat for him'); await d.nothing(200);
  h.off(); r.ws.close(1000, 'closed'); d.off();
});

test('one table for each person: let in at one, asking at the next gives the first seat back; a host asks nowhere', async () => {
  const d = await new App('Dan').on(), [h, r1] = await hosted('H1', 'ATKE23'), [k, r2] = await hosted('H2', 'ATKF23');
  await sleep(300); d.say({ t: 'find', on: true }); const l = await rows(d), id = n => l.find(t => t.name === n).id; d.say({ t: 'find', on: false });
  d.say({ t: 'knock', table: id('H1') }); await h.get('knock'); h.say({ t: 'let', to: d.id, ok: true }); assert.equal((await d.get('let')).ok, true);
  d.say({ t: 'knock', table: id('H2') }); assert.equal((await h.get('unknock')).from, d.id); assert.equal((await k.get('knock')).from, d.id);
  k.say({ t: 'knock', table: id('H1') }); assert.equal((await k.get('let')).why, 'own'); await h.nothing(200);
  d.off(); assert.equal((await k.get('unknock')).from, d.id); h.off(); k.off(); r1.ws.close(1000, 'closed'); r2.ws.close(1000, 'closed');
});

test('a new code or a short break of the host: who waits at the door goes on waiting, the table keeps its place', async () => {
  const c = await new App('Cat').on(), [h, r, t] = await hosted('Hana', 'BRKA23', {}, c);
  c.say({ t: 'find', on: true }); await rows(c);
  c.say({ t: 'knock', table: t.id }); await h.get('knock');
  r.ws.close(1000, 'closed'); assert.deepEqual(await rows(c), []); await c.nothing(500);
  const r2 = await host(WS, 'BRKB23', h.ip); h.say({ t: 'table', open: true, code: 'BRKB23', key: KEY, format: 'commander', power: 2, people: 2, free: 1 }); await h.get('table');
  assert.equal((await rows(c))[0].id, t.id, 'on a new code: the same table');
  h.link.ws.terminate(); assert.deepEqual(await rows(c), []); await c.nothing(300);
  await h.on(); h.say({ t: 'table', open: true, code: 'BRKB23', key: KEY, format: 'commander', power: 2, people: 2, free: 1 }); await h.get('table');
  assert.equal((await h.get('knock')).from, c.id, 'his new line hears who is at the door'); assert.equal((await rows(c))[0].id, t.id);
  h.say({ t: 'let', to: c.id, ok: true, pass: 'p'.repeat(24) }); assert.equal((await c.get('let')).code, 'BRKB23');
  h.off(); r2.ws.close(1000, 'closed'); c.off();
});

test('a request taken back is gone at the other one; asked again although still in the list; said once', async () => {
  const a = await new App('Ann').on(), b = await new App('Ben').on();
  a.list({ wants: [b.code] }); await b.get('ask'); a.list({ wants: [] }); assert.deepEqual(await b.get('unask'), { t: 'unask', id: a.id });
  const [c, d] = await friends('Cat', 'Dan'); c.off(); await d.get('off'); d.list({ friends: [] }); await c.on({}); await c.nothing(200);
  c.list({ wants: [d.code] }); assert.equal((await d.get('ask')).id, c.id, 'Dan had removed Cat while she was away: she can ask again');
  d.list({ friends: [c.id] }); await c.get('on'); await d.get('on'); c.list({ wants: [] }); await d.nothing(200);
});

test('many tables from one place do not hide the others; the newest first; a friend on top', async () => {
  const all = [], rooms = [];
  for (let i = 0; i < 66; i++) { const a = new App('Bot' + i); a.ip = `2001:db8:7:${(i / 3 | 0).toString(16)}::1`; await a.on(); const code = 'BT' + String(1000 + i).replace(/[01]/g, m => 'XY'[m]); rooms.push(await host(WS, code, a.ip)); a.say({ t: 'table', open: true, code, key: KEY, people: 2, free: 1 }); assert.equal((await a.get('table')).ok, true); all.push(a); }
  const [pal, v] = await friends('Pal', 'Viewer'), r1 = await table(pal, 'PALA23'), [old, r2] = await hosted('Old', 'QLDA23'), [real, r3] = await hosted('New', 'NEWA23');
  v.say({ t: 'find', on: true }); const l = await rows(v);
  assert.equal(l.length, 60); assert.deepEqual(l.slice(0, 3).map(t => t.name), ['Pal', 'New', 'Old']);
  for (const x of [...all, pal, old, real]) x.link.ws.terminate(); for (const x of [...rooms, r1, r2, r3]) x.ws.close(1000, 'closed');
});

test('flooding, junk and too many lines', async () => {
  const [a, b] = await friends();
  for (let i = 0; i < 200; i++) a.say({ t: 'state', s: i % 2 ? 'game' : 'online' });
  assert.equal(await a.link.closed(), 1008); await sleep(200); assert.ok(b.link.in.length < 70, 'and the friend got no more than that');
  for (const junk of ['nonsense', '[]', '{"t":5}', 'null']) { const x = await new App('X').on(); x.link.send(junk); assert.equal(await x.link.closed(), 1002, junk); }
  const y = await new App('Y').on(); for (const odd of ['constructor', '__proto__', 'nothing']) y.say({ t: odd }); y.say({ t: 'list', friends: 7, wants: [1, {}], blocked: 'x' }); y.say({ t: 'let', to: {} }); y.say({ t: 'invite', to: [], code: 5 }); assert.equal((await y.get('sent')).ok, false);
  const big = await new App('Big').on(); big.link.send(JSON.stringify({ t: 'list', friends: Array(2000).fill('A'.repeat(22)) })); assert.equal(await big.link.closed(), 1009);
  const all = []; for (let i = 0; i < 17; i++) all.push(await open(WS, '/friends', '10.8.8.8'));
  assert.deepEqual(all.map(x => !!x), [...Array(16).fill(true), false]);
  assert.ok(await open(WS, '/host', '10.8.8.8'), 'a game still opens from there');
  let n = 0; for (let i = 0; i < 40; i++) { const x = await open(WS, '/friends', '10.8.8.9'); if (x) { n++; x.ws.terminate(); await sleep(5); } }
  assert.equal(n, 30, 'new lines a minute');
  assert.equal((await fetch(HTTP + '/friends')).status, 400, 'so an app can tell this relay from an older one (404)');
});

test('full lists sleep and wake: 200 friends, 200 blocked; nobody is told anything twice', async () => {
  const [a, b] = await friends(), id = i => ('F' + i).padEnd(22, 'x'), code = i => 'B' + String(i).padStart(3, '2').replace(/[01]/g, 'Q').padEnd(11, 'Z');
  a.list({ friends: [b.id, ...Array.from({ length: 220 }, (_, i) => id(i))], blocked: Array.from({ length: 220 }, (_, i) => code(i)), wants: [] });
  const h = await table(a, 'SLPF23'), c = await new App('Cat').on(); c.say({ t: 'find', on: true }); const [t] = await rows(c);
  await sleep(500); const was = (await state()).born; await sleep(32000); const now = await state();   // (the hosts the other tests left without a word are waited for first)
  assert.notEqual(was, now.born, 'taken out of memory and built again'); assert.ok(now.people >= 3);
  await a.nothing(0); await b.nothing(0); await c.nothing(0);
  a.link.send('P'); assert.equal(await a.link.next(), 'P');
  a.say({ t: 'state', s: 'game' }); assert.equal((await b.get('on')).s, 'game');
  c.say({ t: 'knock', table: t.id }); assert.equal((await a.get('knock')).name, 'Cat');
  a.off(); assert.equal((await b.get('off')).id, a.id); assert.equal((await c.get('tables')).list.length, 0);
  h.ws.close(1000, 'closed');
});

test('the same person twice: the newer line counts', async () => {
  const [a, b] = await friends(), old = a.link;
  await a.on(); assert.equal(await old.closed(), 4000); assert.equal((await a.get('on')).id, b.id); assert.equal((await b.get('on')).id, a.id); await b.nothing(200);
  await fetch(HTTP + '/test/abort').catch(() => {}); assert.ok(await a.link.closed());
  await a.on(); await b.on(); assert.equal((await a.get('on')).id, b.id, 'after a restart the apps say it all again');
});
