// The totals of the day (src/count.js): what is counted, what never is, who may read them, and that they can't disturb a game. The times are short here.
// Run: npm test. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, beforeEach, test } from 'node:test';
import { Counts, KEYS, day } from '../src/count.js';
import { apps } from './app.mjs';
import { host as opens, KEY, open, sleep } from './client.mjs';
import { discord } from './discord.mjs';
import { ready, start } from './serve.mjs';

const PORT = 27923, HOST = '127.0.0.1:' + PORT, HTTP = 'http://' + HOST, WS = 'ws://' + HOST, SECRET = 'a-made-up-key-for-the-tests-0123456789', state = mkdtempSync(join(tmpdir(), 'count-'));
const WEB = { origin: HTTP }, APP = { origin: 'http://127.0.0.1:7654' };
let mf, d, was = {};
const up = async (more = {}) => { mf = start({ port: PORT, header: 'X-Forwarded-For', probe: true, state, talk: 'voice1,voice2', more: { DISCORD_TABLES_WEBHOOK: d.hook, NUMBERS_KEY: SECRET, COUNT_DAYS: '90', COUNT_STAY_MS: '100', COUNT_WAIT_MS: '1500', COUNT_SAVE_MS: '300', ...more } }); await ready(mf, PORT); };
const down = async () => { await mf.dispose(); };
before(async () => { d = await discord(); await up(); });
after(async () => { await mf.dispose(); await d.down(); rmSync(state, { recursive: true, force: true, maxRetries: 5 }); });

const ask = (key = SECRET) => fetch(HTTP + '/numbers', { headers: key ? { Authorization: 'Bearer ' + key } : {} });
const today = async () => (await (await ask()).json()).days[day(Date.now())] || {};
const storage = async () => (await fetch(HTTP + '/test/storage')).json();
beforeEach(async () => { was = mf ? await today().catch(() => ({})) : {}; });
/** What came since the test began. */
const plus = async () => { const now = await today(); return Object.fromEntries(Object.entries(now).map(([k, v]) => [k, v - (was[k] || 0)]).filter(([, v]) => v)); };
const over = async h => { h.ws.close(1000, 'closed'); await sleep(150); };

test('an evening: a room, friends in a browser and in the app, each with two links in the game', async () => {
  const h = await opens(WS, 'CNTA23', '10.9.1.1');
  const g = [];
  for (const [ip, from] of [['10.9.1.2', WEB], ['10.9.1.3', APP], ['10.9.1.4', WEB]]) for (let i = 0; i < 2; i++) g.push(await open(WS, '/g/CNTA23', ip, from));
  await sleep(150);
  const quick = await open(WS, '/g/CNTA23', '10.9.1.5', WEB); quick.ws.close(); await sleep(50);   // (looked in only: no friend)
  assert.deepEqual(await plus(), { rooms: 1, played: 1 });
  await over(h);
  assert.deepEqual(await plus(), { rooms: 1, played: 1, 'people.4': 1, 'friends.web': 2, 'friends.app': 1, 'time.0': 1, 'end.closed': 1 });
  const alone = await opens(WS, 'CNTB23', '10.9.1.1'); await over(alone);
  assert.equal((await plus())['alone.closed'], 1); assert.equal((await plus()).played, 1);
});

test('a friend is lost and comes back, one never does, one says goodbye; the host is lost and comes back', async () => {
  const h = await opens(WS, 'CNTC23', '10.9.2.1'), a = await open(WS, '/g/CNTC23', '10.9.2.2', WEB), a2 = await open(WS, '/g/CNTC23', '10.9.2.2', WEB), b = await open(WS, '/g/CNTC23', '10.9.2.3', APP), c = await open(WS, '/g/CNTC23', '10.9.2.4', APP);
  for (const x of [a, a2, b, c]) x.send('hello');
  await sleep(200);
  c.ws.close(1000); a2.ws.terminate(); await sleep(100);   // (one of two links: that friend is still here)
  a.ws.terminate(); await sleep(100);
  const again = await open(WS, '/g/CNTC23', '10.9.2.2', WEB), again2 = await open(WS, '/g/CNTC23', '10.9.2.2', WEB); again.send('x'); await sleep(50);
  let n = await plus(); assert.equal(n['friend.back'], 1); assert.equal(n['friend.gone'], undefined);
  h.send('C3:1001:no answer'); await sleep(1700);           // (b's PC sleeps: the host's app notices)
  const late = await open(WS, '/g/CNTC23', '10.9.2.3', APP); assert.ok(late); await sleep(50);
  n = await plus(); assert.equal(n['friend.back'], 1); assert.ok(!(n['friend.gone'] > 1));
  h.ws.terminate(); await sleep(300);
  const h2 = await opens(WS, 'CNTC23', '10.9.2.1'); await sleep(100);
  n = await plus(); assert.equal(n['host.back'], 1);
  await over(h2);
  n = await plus(); assert.equal(n['friend.gone'], 1); assert.equal(n['people.4'], 1); assert.equal(n['end.closed'], 1); assert.equal(n.rooms, 1);
  again2.ws.close();
});

test('tries that are refused: no such code, room over, full, by the host, a limit; a page that keeps trying is one', async () => {
  const h = await opens(WS, 'CNTD23', '10.9.3.1');
  for (let i = 0; i < 5; i++) assert.equal(await open(WS, '/g/NOPE23', '10.9.3.2'), null);
  const all = []; for (let i = 0; i < 24; i++) all.push(await open(WS, '/g/CNTD23', '10.9.3.3')); await sleep(150);   // (long enough to count as friends, also on a quick PC)
  assert.equal(await open(WS, '/g/CNTD23', '10.9.3.4'), null);
  all[23].send('x'); await sleep(50); h.send('C24:1008:refused'); assert.equal(await all[23].closed(), 1008);
  await over(h);
  assert.equal(await open(WS, '/g/CNTD23', '10.9.3.5'), null);
  const mine = []; for (const c of ['CNTE23', 'CNTF23', 'CNTG23']) mine.push(await opens(WS, c, '10.9.3.6'));
  const no = await open(WS, '/host', '10.9.3.6'); no.send('HCNTH23:' + KEY); assert.equal(await no.next(), 'Etoomany');
  for (const m of mine) await over(m);
  const n = await plus();
  assert.deepEqual([n['no.code'], n['no.full'], n['no.host'], n['no.over'], n['open.limit'], n.rooms, n['alone.closed']], [1, 1, 1, 1, 1, 4, 3]);
});

test('the voice room link, a search on Discord and who asks through it; and nothing of anybody is in the storage, the totals or the answer', async () => {
  const App = apps(HOST, '10.9.'), a = await new App('Wilhelmina').on({}); a.ip = '10.9.4.1'; await a.get('seek');
  const h = await opens(WS, 'CNTK23', a.ip);
  a.say({ t: 'table', open: true, code: 'CNTK23', key: KEY, format: 'commander', power: 2, people: 4, free: 2 }); await a.get('table');
  a.say({ t: 'seek', on: true, minutes: 20, talk: true }); await a.get('seek'); await a.get('seek');
  const ticket = /\/t\/([A-Z2-9]{16})\)/.exec(d.texts[0])[1];
  const b = await new App('Bartholomew').on({}); await b.get('seek');
  b.say({ t: 'knock', table: ticket }); await a.get('knock'); b.say({ t: 'knock', table: ticket }); await sleep(100);
  for (const p of ['/talk/CNTK23', '/t/' + ticket + '/talk']) assert.equal((await fetch(HTTP + p, { redirect: 'manual', headers: { 'X-Forwarded-For': '10.9.4.3' } })).status, 302);
  const g = await open(WS, '/g/CNTK23', '10.9.4.4', WEB); g.send('{"type":"hello","name":"Cornelius","deck":"Atraxa"}'); await sleep(200);
  g.ws.terminate(); await sleep(500);
  const n = await plus(); assert.deepEqual([n.talk, n.seek, n['seek.ask']], [2, 1, 1]);
  // while the room is open: its own row has a few small numbers, no person
  const row = (await storage()).find(([k]) => k === 'room:CNTK23')[1];
  assert.deepEqual(Object.keys(row.n).filter(k => !['m', 'w', 'a', 'z', 'away'].includes(k)), []);
  await over(h);
  a.say({ t: 'seek', on: false }); await sleep(400);
  const rows = (await storage()).filter(([k]) => k.startsWith('count:')), text = JSON.stringify(rows), said = await (await ask()).text();
  assert.deepEqual(rows.map(([k]) => k), ['count:' + day(Date.now())]);
  for (const [k, v] of Object.entries(rows[0][1])) { assert.ok(KEYS.includes(k), k); assert.ok(Number.isInteger(v) && v > 0 && v < 1000, k + ' is a small number: ' + v); }
  for (const secret of ['CNT', 'NOPE', ticket, KEY, SECRET, 'Wilhelmina', 'Bartholomew', 'Cornelius', 'Atraxa', a.id, a.code, b.id, b.code, '10.9.', '127.0.0.1', 'voice1']) for (const t of [text, said]) assert.ok(!t.includes(secret), secret);
  assert.doesNotMatch(said.replace(/"\d{4}-\d\d-\d\d"/g, ''), /\d{4,}/, 'no time and no number of anybody');
  assert.ok(!(await storage()).some(([k]) => k === 'room:CNTK23'), 'and the room\'s own numbers are gone with it');
  a.off(); b.off();
});

test('only with the key; without the secret it is a page that is not there', async () => {
  const page = async key => { const r = await ask(key); return [r.status, await r.text()]; };
  const none = await fetch(HTTP + '/numberz'), like = [none.status, await none.text()];
  assert.equal(like[0], 404);
  assert.deepEqual(await page(''), like); assert.deepEqual(await page('x'.repeat(39)), like); assert.deepEqual(await page(SECRET + 'x'), like);
  assert.equal((await fetch(HTTP + '/numbers?key=' + SECRET)).status, 404);
  assert.equal((await fetch(HTTP + '/numbers', { method: 'POST', headers: { Authorization: 'Bearer ' + SECRET } })).status, 405);
  const r = await ask(); assert.equal(r.status, 200); assert.equal(r.headers.get('cache-control'), 'no-store'); assert.equal(r.headers.get('access-control-allow-origin'), null);
  for (const NUMBERS_KEY of ['', 'short']) { await down(); await up({ NUMBERS_KEY }); assert.deepEqual(await page(NUMBERS_KEY), like); assert.deepEqual(await page(SECRET), like); }
  await down(); await up();
});

test('after sleep and after a restart it goes on; old days go; strange things in a row are never said', async () => {
  const h = await opens(WS, 'CNTM23', '10.9.5.1'), g = await open(WS, '/g/CNTM23', '10.9.5.2', APP); g.send('x'); await sleep(200);
  const g2 = await open(WS, '/g/CNTM23', '10.9.5.3', WEB); await sleep(150); g2.ws.close(1000); await sleep(400);
  const born = (await (await fetch(HTTP + '/test/state')).json()).born;
  await sleep(13_000);                                     // (nobody says anything: out of memory)
  assert.notEqual((await (await fetch(HTTP + '/test/state')).json()).born, born);
  await fetch(HTTP + '/test/abort').catch(() => {}); await h.closed(); await sleep(300);
  let n = await plus(); assert.deepEqual([n.rooms, n.played, n.restart], [1, 1, 1]);
  const h2 = await opens(WS, 'CNTM23', '10.9.5.1'); await over(h2);
  n = await plus(); assert.deepEqual([n.played, n['host.back'], n['people.3'], n['friends.web'], n['friends.app'], n['end.closed']], [1, 1, 1, 1, 1, 1]);
  const put = (k, v) => fetch(HTTP + '/test/put?' + encodeURIComponent(JSON.stringify([k, v]))), ago = x => day(Date.now() - x * 86400_000);
  await put('count:' + ago(91), { rooms: 1 }); await put('count:' + ago(89), { rooms: 2, name: 'Pia', played: 'x', talk: -4 }); await put('count:' + day(Date.now()), null);
  const h3 = await opens(WS, 'CNTN23', '10.9.5.1'); await over(h3);
  const days = (await (await ask()).json()).days;
  assert.deepEqual(Object.keys(days).sort(), [ago(89), day(Date.now())]); assert.deepEqual(days[ago(89)], { rooms: 2 });
});

test('counting is broken: the game does not notice', async () => {
  await fetch(HTTP + '/test/broken');
  const h = await opens(WS, 'CNTP23', '10.9.6.1'), g = await open(WS, '/g/CNTP23', '10.9.6.2', WEB); assert.equal(await h.next(), 'O1');
  g.send('hi'); assert.equal(await h.next(), 'M1:hi'); h.send('M1:yo'); assert.equal(await g.next(), 'yo'); await sleep(200);
  g.ws.terminate(); assert.equal(await h.next(), 'C1');
  assert.equal(await open(WS, '/g/NOPE23', '10.9.6.3'), null);
  assert.equal((await fetch(HTTP + '/talk/CNTP23', { redirect: 'manual', headers: { 'X-Forwarded-For': '10.9.6.4' } })).status, 302);
  const g2 = await open(WS, '/g/CNTP23', '10.9.6.2', WEB); assert.equal(await h.next(), 'O2'); g2.send('x'); await sleep(200);
  h.ws.close(1000, 'closed'); assert.equal(await g2.closed(), 1001);
  assert.equal((await ask()).status, 200);
});

test('switched off (as it comes): nothing is counted, and what was counted is deleted', async () => {
  await down(); await up({ COUNT_DAYS: '0' });
  const h = await opens(WS, 'CNTQ23', '10.9.7.1'), g = await open(WS, '/g/CNTQ23', '10.9.7.2', WEB); await sleep(200); g.ws.close(1000); await sleep(400);
  const all = await storage(); assert.ok(!all.some(([k]) => k.startsWith('count:'))); assert.equal(all.find(([k]) => k === 'room:CNTQ23')[1].n, undefined);
  await over(h); await sleep(400);
  assert.deepEqual(await (await ask()).json(), { days: {} });
});

test('how often it is written, how long a room was, whose day it is', async () => {
  const rows = new Map(); let puts = 0;
  const kv = { get: k => rows.get(k), put: (k, v) => { puts++; rows.set(k, v); }, delete: k => rows.delete(k), list: ({ prefix, end }) => [...rows].filter(([k]) => k.startsWith(prefix) && (!end || k < end)) };
  const c = new Counts(kv, { COUNT_DAYS: '90' }), r = (min, friends) => ({ created: 0, n: { m: friends, w: 0, a: 60_000, z: 60_000 + min * 60_000 } });
  for (const [min, step] of [[0, 0], [9.9, 0], [10, 10], [29, 10], [30, 30], [60, 60], [119, 60], [120, 120], [700, 120]]) { rows.clear(); c.over(r(min, 1), 'expired'); assert.deepEqual([...rows.values()][0], { 'people.2': 1, 'friends.app': 1, ['time.' + step]: 1, 'end.limit': 1 }); }
  rows.clear(); c.over(r(5, 9), 'idle'); assert.equal([...rows.values()][0]['people.6'], 1);
  puts = 0; for (let i = 0; i < 1000; i++) c.add('talk'); assert.equal(puts, 0, 'not each one'); c.save(); assert.equal(puts, 1); c.save(); assert.equal(puts, 1, 'nothing new, nothing written');
  c.add('talk'); assert.ok(c.timer._idleTimeout > 19_000, 'at most every 20 seconds: ' + c.timer._idleTimeout); clearTimeout(c.timer);
  assert.equal(day(Date.UTC(2026, 11, 26, 4, 59)), '2026-12-25'); assert.equal(day(Date.UTC(2026, 11, 26, 5)), '2026-12-26'); assert.equal(day(Date.UTC(2026, 6, 1, 4)), '2026-07-01');
});
