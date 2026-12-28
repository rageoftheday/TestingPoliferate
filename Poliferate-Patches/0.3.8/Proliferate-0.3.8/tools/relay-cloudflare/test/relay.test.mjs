// The Cloudflare relay's own tests: what only this version has to get right (sleep, restart, slow links, packed messages, the page).
// The protocol itself is tested by the Java tests (README.md). Run: npm test. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { address } from '../src/address.js';
import { KEY, Link, host, open, sleep } from './client.mjs';
import { ready, start } from './serve.mjs';

const PORT = 27900, HTTP = 'http://127.0.0.1:' + PORT, WS = 'ws://127.0.0.1:' + PORT;
let mf;
const state = async () => (await fetch(HTTP + '/test/state')).json();
before(async () => { mf = start({ port: PORT, header: 'X-Forwarded-For', probe: true, talk: 'one, two,three', talkRest: '4000' }); await ready(mf, PORT); });
after(() => mf.dispose());

test('sleep: nobody loses the link, the numbers go on, both directions work, the host is answered while it sleeps', async () => {
  const h = await host(WS, 'SLP234', '10.0.0.1'), g = await open(WS, '/g/SLP234', '10.0.0.2');
  assert.equal(await h.next(), 'O1');
  const a = await state();
  await sleep(6000); h.send('P'); assert.equal(await h.next(), 'P');
  await sleep(8000);                                       // (14 s without anything that wakes it)
  const b = await state();
  assert.notEqual(a.born, b.born, 'the object was taken out of memory and built again');
  assert.deepEqual(b.rooms, [{ code: 'SLP234', host: true, guests: [1], bytes: 0 }]);
  g.send('after'); assert.equal(await h.next(), 'M1:after');
  h.send('M1:back'); assert.equal(await g.next(), 'back');
  const g2 = await open(WS, '/g/SLP234', '10.0.0.3');
  assert.equal(await h.next(), 'O2');
  await sleep(12000);
  g2.ws.close();                                           // a goodbye that wakes it
  assert.equal(await h.next(), 'C2');
  h.ws.terminate();
  assert.equal(await g.closed(3000), 0, 'a few seconds long its friends keep their links');
  assert.equal(await g.closed(8000), 1012); assert.equal(g.reason, 'host reconnecting');
});

test('the host\'s line breaks for a moment: its friends keep theirs, and are told as soon as it is back', async () => {
  const h = await host(WS, 'BLP234', '10.0.9.1'), a = await open(WS, '/g/BLP234', '10.0.9.2'), b = await open(WS, '/g/BLP234', '10.0.9.3');
  a.send('hello'); b.send('hello'); await sleep(200);        // (as every page does; one that never spoke hears of its end late)
  h.ws.terminate(); await sleep(1500);
  a.send('click'); assert.equal(await open(WS, '/g/BLP234', '10.0.9.4'), null, 'nobody new meanwhile');
  assert.deepEqual([a.code, b.code], [0, 0]);
  const h2 = await host(WS, 'BLP234', '10.0.9.1');
  assert.deepEqual([await a.closed(1000), a.reason, await b.closed(1000), b.reason], [1012, 'host is back', 1012, 'host is back']);
  const again = await open(WS, '/g/BLP234', '10.0.9.2');
  assert.equal(await h2.next(), 'O3', 'a number nobody had'); again.send('x'); assert.equal(await h2.next(), 'M3:x');
  await sleep(6500); assert.equal(again.code, 0, 'the old clock cuts nobody');
  h2.ws.close(1000, 'closed'); assert.equal(await again.closed(1000), 1001, 'a room its host closes is no blip');
});

test('restart: all links drop; the room is kept for its host (with the key), friends are told to wait and are not blocked', async () => {
  const h = await host(WS, 'RST234', '10.0.1.1'), g = await open(WS, '/g/RST234', '10.0.1.2');
  assert.equal(await h.next(), 'O1');
  await fetch(HTTP + '/test/abort').catch(() => {});
  assert.ok(await h.closed()); assert.ok(await g.closed());
  for (let i = 0; i < 30; i++) assert.equal(await open(WS, '/g/RST234', '10.0.1.2'), null);
  const thief = await open(WS, '/host', '10.0.1.9'); thief.send('HRST234:' + 'x'.repeat(24));
  assert.equal(await thief.next(), 'Etaken');
  const h2 = await host(WS, 'RST234', '10.0.1.1'), g2 = await open(WS, '/g/RST234', '10.0.1.2');
  assert.match(await h2.next(), /^O\d+$/);
  h2.ws.close(); g2.ws.close();
});

test('Talk on Discord: every table its own voice room, the same for all its friends, after New code and after a restart', async () => {
  const go = async (code, ip) => { const r = await fetch(HTTP + '/talk/' + code, { redirect: 'manual', headers: { 'X-Forwarded-For': ip } }); return r.status === 302 ? r.headers.get('location').replace('https://discord.gg/', '') : r.status; };
  const a = await host(WS, 'TLKA23', '10.0.7.1'), b = await host(WS, 'TLKB23', '10.0.7.2');
  assert.equal(await go('TLKA23', '10.0.7.9'), 'one'); assert.equal(await go('tlkb23', '10.0.7.9'), 'two');
  assert.equal(await go('TLKA23', '10.0.7.8'), 'one', 'every friend the same');
  const a2 = await host(WS, 'TLKC23', '10.0.7.1');
  assert.equal(await go('TLKC23', '10.0.7.8'), 'one', 'a new code: the same table');
  await fetch(HTTP + '/test/abort').catch(() => {}); await sleep(500);
  assert.equal(await go('TLKB23', '10.0.7.9'), 'two', 'after a restart too');
  const c = await host(WS, 'TLKD23', '10.0.7.3'), d = await host(WS, 'TLKE23', '10.0.7.4');
  assert.equal(await go('TLKD23', '10.0.7.9'), 'three'); assert.equal(await go('TLKE23', '10.0.7.9'), 503, 'all taken');
  assert.equal(await go('NOPE23', '10.0.7.9'), 404);
  // all taken, but nobody is at the oldest tables any more (the restart cut their hosts): they give their rooms away, the longest unasked first
  const at = [await open(WS, '/g/TLKD23', '10.0.7.9')], f = await host(WS, 'TLKF23', '10.0.7.5'); assert.ok(at[0]);
  await sleep(4300);
  assert.equal(await go('TLKE23', '10.0.7.9'), 'one'); assert.equal(await go('TLKF23', '10.0.7.9'), 'two');
  at.push(await open(WS, '/g/TLKE23', '10.0.7.9'), await open(WS, '/g/TLKF23', '10.0.7.9')); assert.ok(at[1] && at[2]);
  await sleep(4300);
  const e = await host(WS, 'TLKG23', '10.0.7.6');
  assert.equal(await go('TLKG23', '10.0.7.9'), 503, 'every room has a table with a friend at it: nobody loses theirs');
  // given back: the one that has been free the longest comes first (the last table may still be talking in the other)
  f.ws.close(1000, 'closed'); await sleep(200); d.ws.close(1000, 'closed'); await sleep(200);
  assert.equal(await go('TLKG23', '10.0.7.9'), 'two');
  e.ws.close();
  for (const h of [a, b, a2, c, d]) h.ws.close();
});

test('a room its host closes is gone at once and leaves its place; a lost link keeps it', async () => {
  const open = async (code, how) => { const h = await host(WS, code, '10.0.8.1'); how === 'closed' ? h.ws.close(1000, 'closed') : how === 'lost' ? h.ws.terminate() : 0; await sleep(150); return h; };
  for (const c of ['CLSA23', 'CLSB23', 'CLSC23', 'CLSD23', 'CLSE23']) await open(c, 'closed');
  for (const c of ['LSTA23', 'LSTB23', 'LSTC23']) await open(c, 'lost');
  await assert.rejects(open('LSTD23'), 'three lost ones still count');
});

test('slow friends are cut, the room and the others go on', async () => {
  const h = await host(WS, 'SLW234', '10.0.2.1'), slow = [];
  const good = await open(WS, '/g/SLW234', '10.0.2.2'); await h.next();
  for (let i = 0; i < 20; i++) { const s = await open(WS, '/g/SLW234', '10.0.3.' + i); assert.ok(s); await h.next(); s.stall(); slow.push(s); }
  let got = 0; good.onmessage = () => got++;
  const board = 'x'.repeat(50_000);
  let top = 0;
  for (let i = 0; i < 200; i++) { for (let id = 1; id <= 21; id++) h.send('M' + id + ':' + board); await sleep(15); if (i % 20 === 0) top = Math.max(top, (await state()).behind); }
  await sleep(1000);
  assert.equal(got, 200, 'the quick friend got everything');
  assert.equal(h.code, 0);
  const s = await state();
  assert.deepEqual(s.rooms.find(r => r.code === 'SLW234').guests, [1], 'only the slow ones are out');
  assert.ok(top < 41 * 1048576, 'never more than the cap: ' + top);
  for (const x of slow) x.ws.terminate();
  await sleep(500);
  assert.equal((await state()).leaving, 0);
  h.ws.close();
});

test('packed (binary) messages pass unread, both ways', async () => {
  const h = await host(WS, 'BIN234', '10.0.4.1'), g = await open(WS, '/g/BIN234', '10.0.4.2');
  assert.equal(await h.next(), 'O1');
  const b = Buffer.from([0, 255, 58, 1, 2, 128]);
  g.send(b); assert.deepEqual(await h.next(), Buffer.concat([Buffer.from('M1:'), b]));
  h.send(Buffer.concat([Buffer.from('M1:'), b])); assert.deepEqual(await g.next(), b);
  const odd = await open(WS, '/host', '10.0.4.3'); odd.send(b); assert.equal(await odd.closed(), 1002, 'a host says which room first');
  const asks = await open(WS, '/host', '10.0.4.4'), key = 'k'.repeat(24);
  asks.send('HBYN234:' + key + ':b'); assert.equal(await asks.next(), 'KBYN234:b', 'a host that asks hears that they pass');
  const again = await open(WS, '/host', '10.0.4.4'); again.send('HBYN234:' + key); assert.equal(await again.next(), 'KBYN234', 'the same key without asking: the same room'); again.ws.close();
  h.send('C1:4001:äöü' + 'ü'.repeat(200)); assert.equal(await g.closed(), 4001);
  h.ws.close();
});

test('32 links per address, 24 friends per room', async () => {
  const h = await host(WS, 'FUL234', '10.0.5.1'), all = [];
  for (let i = 0; i < 24; i++) { const g = await open(WS, '/g/FUL234', '10.0.5.2'); assert.ok(g); all.push(g); }
  assert.equal(await open(WS, '/g/FUL234', '10.0.5.2'), null);
  for (let i = 0; i < 8; i++) { const g = await open(WS, '/host', '10.0.5.2'); assert.ok(g); all.push(g); }
  assert.equal(await open(WS, '/host', '10.0.5.2'), null, 'the 33rd');
  assert.ok(await open(WS, '/host', '10.0.5.3'), 'another address');
  for (const g of all) g.ws.terminate(); h.ws.close();
});

test('the join page and its files, nothing else', async () => {
  const get = async p => { const r = await fetch(HTTP + p); return [r.status, (r.headers.get('content-type') || '').split(';')[0], await r.text()]; };
  assert.deepEqual((await get('/health')).slice(0, 3), [200, 'text/plain', 'ok\n']);
  const page = await get('/K7QP4M');
  assert.equal(page[0], 200); assert.equal(page[1], 'text/html'); assert.match(page[2], /Join the game/);
  assert.equal((await get('/app/table/table.js'))[1], 'text/javascript');
  assert.equal((await get('/pic?set=x&name=y'))[0], 200);
  for (const p of ['/app/shell.js', '/app/index.html', '/app/table/fixtures/index.json', '/app/data/x', '/api/game/status', '/r/K7QP4M/x', '/host', '/g/K7QP4M']) assert.ok((await get(p))[0] >= 400, p);
});

test('every page goes out as it is: Cloudflare may not write its visitor counter into it; the big files stay compressed', async () => {
  const cc = async p => { const r = await fetch(HTTP + p); await r.arrayBuffer(); return r.headers.get('cache-control') || ''; };
  for (const p of ['/', '/K7Q', '/K7QP4M', '/t/' + 'a'.repeat(16), '/app/join.html', '/app/seek.html', '/app/assets/brand/preview.html']) assert.match(await cc(p), /no-transform/, p);
  for (const p of ['/app/app.css', '/app/table/table.js']) assert.doesNotMatch(await cc(p), /no-transform/, p);
});

test('the files of a page ask for each other with this version behind their names, every one: a page from before an update never mixes old and new', async () => {
  const seen = new Set(), versions = new Set(), text = async p => { const r = await fetch(HTTP + p); assert.equal(r.status, 200, p); assert.doesNotMatch(p.endsWith('.html') ? '' : r.headers.get('cache-control') || '', /no-transform/, p); return r.text(); };
  const look = async p => {
    if (seen.has(p)) return;
    seen.add(p);
    for (const [, name, v] of (await text(p)).matchAll(/(?:\bfrom\s*|\bimport\s*\(\s*|\bimport\s+)['"]((?:\.{1,2}\/|\/app\/)[^'"?\n]+\.js)(?:\?v=([0-9a-f]{10}))?['"]/g)) { assert.ok(v, `${p} asks for ${name} without a version`); versions.add(v); const to = new URL(name, HTTP + p).pathname; if (!to.startsWith('/app/views/')) await look(to + '?v=' + v); }   // the app's own views aren't on the relay
  };
  for (const p of ['/app/join.html', '/app/seek.html', '/app/table/table.js']) await look(p);
  assert.equal(versions.size, 1); assert.ok(seen.size > 40, String(seen.size));
});

test('a link that was cut off, or no code at all: a page in plain words', async () => {
  const r = await fetch(HTTP + '/K7Q'), t = await r.text();
  assert.equal(r.status, 404); assert.match(t, /This link is not complete/); assert.doesNotMatch(t, /K7Q[^P]/);
  assert.match(await (await fetch(HTTP + '/')).text(), /<h1/);
});

test('addresses', () => {
  const at = ip => address(new Headers({ 'CF-Connecting-IP': ip }));
  assert.equal(at('203.0.113.7'), '203.0.113.7');
  assert.equal(at('2001:db8:0:12::1'), at('2001:0db8:0:12:ffff:1:2:3'));
  assert.notEqual(at('2001:db8:0:12::1'), at('2001:db8:0:13::1'));
  assert.equal(at('::ffff:1.2.3.4'), '::ffff:1.2.3.4');
  assert.equal(address(new Headers({ 'X-Forwarded-For': '6.6.6.6, 203.0.113.7', 'CF-Connecting-IP': '1.1.1.1' }), 'X-Forwarded-For'), '203.0.113.7');
});

test('who floods is cut and stays out for a while; the others play on', async () => {
  const h = await host(WS, 'FLD234', '10.0.20.1'), good = await open(WS, '/g/FLD234', '10.0.20.2'), bad = await open(WS, '/g/FLD234', '10.0.20.3');
  for (let i = 0; i < 1600; i++) bad.send('{}');
  assert.equal(await bad.closed(8000), 1008);
  assert.equal(await open(WS, '/g/FLD234', '10.0.20.3'), null, 'not at once again');
  const home = await host(WS, 'FLD236', '10.0.20.3'); assert.ok(home, 'somebody else of that household may still host'); home.ws.close(1000, 'closed');
  const h2 = await host(WS, 'FLD235', '10.0.20.4');          // a host with 45,000 tiny messages: over a room's pace, and over what may wait
  for (let i = 0; i < 45_000 && !h2.code; i++) { h2.send('P2'); if (i % 5000 === 0) await sleep(20); }
  assert.equal(await h2.closed(15000), 1013);
  assert.equal(await open(WS, '/host', '10.0.20.4'), null);
  good.send('still here'); for (let m; (m = await h.next()) !== 'M1:still here';) assert.ok(m, 'the good one is heard');
  h.ws.close(1000, 'closed');
});

test('the rooms take nobody (the requests of the day are used up): everybody reads that, and nobody that the code is wrong', async () => {
  assert.equal((await fetch(HTTP + '/health?rooms')).status, 200);
  await fetch(HTTP + '/test/full');
  const r = await fetch(HTTP + '/health?rooms');
  assert.deepEqual([r.status, r.headers.get('access-control-allow-origin'), await r.text()], [503, '*', 'The online rooms are too busy right now\n']);
  const l = new Link(WS + '/host', '10.0.21.1'); assert.equal(await l.ready, null); assert.equal(l.status, 503);
  const page = await fetch(HTTP + '/talk/ABC234'); assert.equal(page.status, 503); assert.match(await page.text(), /<h1.*too busy.*home network/s);
  assert.equal((await fetch(HTTP + '/health')).status, 200);
  await fetch(HTTP + '/test/full');
  assert.equal((await fetch(HTTP + '/health?rooms')).status, 200);
});
