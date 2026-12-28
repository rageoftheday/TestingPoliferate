// "Look for players on Discord" (src/seek.js) against a small Discord on this computer (discord.mjs). A "minute" is 0.8 seconds here.
// Run: npm test. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, test } from 'node:test';
import { message, plain } from '../src/seek.js';
import { apps } from './app.mjs';
import { host, KEY, sleep } from './client.mjs';
import { discord } from './discord.mjs';
import { ready, start } from './serve.mjs';

const PORT = 27911, HOST = '127.0.0.1:' + PORT, HTTP = 'http://' + HOST, WS = 'ws://' + HOST, state = mkdtempSync(join(tmpdir(), 'seek-'));
const MINUTE = 800;
let mf, d;
const up = async (more = {}) => { mf = start({ port: PORT, header: 'X-Forwarded-For', probe: true, state, talk: 'voice1,voice2', more: { DISCORD_TABLES_WEBHOOK: d.hook, SEEK_MINUTE_MS: String(MINUTE), SEEK_AWAY_MS: '1500', SEEK_REST_MS: '300', ...more } }); await ready(mf, PORT); };
before(async () => { d = await discord(); await up(); });
after(async () => { await mf.dispose(); await d.down(); rmSync(state, { recursive: true, force: true, maxRetries: 5 }); });

const App = apps(HOST, '10.7.');
const until = async (what, f, ms = 6000) => { for (const end = Date.now() + ms; Date.now() < end; await sleep(25)) if (await f()) return; assert.fail('never: ' + what); };
let n = 0;
const code = () => 'SEEK' + 'ABCDEFGHJKLMNPQRSTUVWXYZ'[n / 24 | 0] + 'ABCDEFGHJKLMNPQRSTUVWXYZ'[n++ % 24];
/** A host with an open table; t(more) says the table again. */
async function hosting(name = 'Hana', more = {}) {
  const a = await new App(name).on({}); a.room = code();
  assert.deepEqual(await a.get('seek'), { t: 'seek', on: false });
  a.host = await host(WS, a.room, a.ip);
  a.t = async m => { a.say({ t: 'table', open: true, code: a.room, key: KEY, format: 'commander', power: 2, people: 4, free: 2, ...m }); assert.equal((await a.get('table')).ok, true); };
  await a.t(more);
  return a;
}
async function seek(a, minutes = 20, more = {}) {
  a.say({ t: 'seek', on: true, minutes, ...more });
  assert.deepEqual([await a.get('seek')].map(x => [x.on, x.up])[0], [true, false]);
  const m = await a.get('seek'); assert.equal(m.up, true); return m;
}
const link = text => (/\]\((http[^)]*\/t\/[A-Z2-9]{16})\)/.exec(text) || [])[1];
const info = async l => (await fetch(l + '/info')).json();
const clean = async () => { d.next = []; d.delay = 0; await until('the channel is empty', () => !d.messages.size, 25000); d.log = []; };

test('how it reads; a name is only a name', () => {
  const t = { format: 'commander', power: 1, people: 4, free: 2 }, m = message({ name: 'Smiles', t, until: 1_800_000_000_000, link: 'https://r/t/X', talk: 'https://r/t/X/talk' });
  assert.equal(m.embeds[0].description, ['### Smiles is hosting a Commander game', 'Commander · Casual decks · **2 of 4 seats open**', 'They talk on Discord: [go to their voice room](https://r/t/X/talk)', '',
    '**[Ask to join](https://r/t/X)** · in your web browser or in Proliferate. The host says yes to each player.', 'This message goes away <t:1800000000:R>.'].join('\n'));
  assert.deepEqual(m.allowed_mentions, { parse: [] }); assert.equal(m.content, undefined);
  assert.equal(plain('**a** [b](c) _d_ :e: #f ~g~'), '\\*\\*a\\*\\* \\[b\\]\\(c\\) \\_d\\_ \\:e\\: \\#f \\~g\\~');
  assert.equal(plain('Zoë 王 9'), 'Zoë 王 9');
});

test('one message: seats follow, no code in it; time is up: it goes, and the link says so', async () => {
  const a = await hosting('**Hana** [x](y)');
  const m = await seek(a, 10); assert.ok(m.left > 6000 && m.left <= 8000);
  assert.equal(d.messages.size, 1);
  const [text] = d.texts, l = link(text), post = d.log[0];
  assert.match(text, /^### \\\*\\\*Hana\\\*\\\* \\\[x\\\]\\\(y\\\) is hosting a Commander game\n.*2 of 4 seats open/); assert.doesNotMatch(text, /voice/);
  assert.deepEqual(post.body.allowed_mentions, { parse: [] }); assert.ok(post.url.endsWith('?wait=true'));
  assert.ok(!JSON.stringify(post.body).includes(a.room) && !JSON.stringify(post.body).includes(KEY));
  assert.deepEqual(await info(l), { open: true, name: '**Hana** [x](y)', format: 'commander', power: 2, people: 4, free: 2, talk: false });
  assert.equal((await fetch(l + '/talk', { redirect: 'manual' })).status, 404);
  await a.t({ free: 1 }); await until('one seat', () => /1 of 4 seats open/.test(d.texts[0]));
  await a.t({ free: 0, hold: 1 }); await until('promised', () => /the last seat is being taken/.test(d.texts[0]));
  assert.equal(d.log.filter(x => x.what === 'POST').length, 1);
  await a.t({ free: 1 });
  const over = await a.get('seek', 9000); assert.deepEqual([over.on, over.why], [false, 'time']);
  await until('gone', () => !d.messages.size); assert.deepEqual(await info(l), { open: false });
  assert.match(await (await fetch(l + '/talk')).text(), /not looking for players any more/);
});

test('the role: once for a table, a pause between two tables, never for a change; without a number nobody', async () => {
  const ROLE = '123456789012345678', posts = () => d.log.filter(x => x.what === 'POST').map(x => [x.body.content, x.body.allowed_mentions]), quiet = [undefined, { parse: [] }], loud = [`<@&${ROLE}>`, { parse: [], roles: [ROLE] }];
  await clean(); await mf.dispose(); await up({ TABLES_ROLE: ROLE, PING_PAUSE_MIN: '5' });   // (4 seconds here)
  const a = await hosting(), b = await hosting('Bo'), t = Date.now(); await seek(a); assert.deepEqual(posts(), [loud]);
  await a.t({ free: 1 }); await until('the change', () => d.log.some(x => x.what === 'PATCH')); assert.deepEqual(d.log.find(x => x.what === 'PATCH').body.allowed_mentions, loud[1], 'the role stays readable; Discord pings only for a new message');
  await seek(b); assert.deepEqual(posts()[1], quiet, 'the pause');
  for (const x of [a, b]) { x.say({ t: 'seek', on: false }); await x.get('seek'); }
  await sleep(Math.max(350, t + 4100 - Date.now()));
  await seek(a); assert.deepEqual(posts()[2], quiet, 'the same table again: no second ping'); await seek(b); assert.deepEqual(posts()[3], loud, 'this one had none yet');
  for (const x of [a, b]) x.say({ t: 'seek', on: false });
  for (const role of ['', 'everyone', '@here', '<@&1>']) { await clean(); await mf.dispose(); await up({ TABLES_ROLE: role }); const c = await hosting('Cy'); await seek(c); assert.deepEqual(posts(), [quiet]); c.say({ t: 'seek', on: false }); }
  await clean(); await mf.dispose(); await up();
});

test('a table with a bracket: on the list, in the message on Discord and in what the link says; not without Commander', async () => {
  await clean();
  const a = await hosting('Hana', { bracket: 2, power: 1, people: 4, free: 3, v: 1 }); await seek(a);
  assert.match(d.texts[0], /^### Hana is hosting a Bracket 2 game\nCommander · like a precon · \*\*3 of 4 seats open/); assert.equal((await info(link(d.texts[0]))).bracket, 2);
  const b = await new App('Bo').on({}); await b.get('seek'); b.say({ t: 'find', on: true }); const { id, ...row } = (await b.get('tables')).list.find(x => x.name === 'Hana');
  assert.deepEqual(row, { name: 'Hana', format: 'commander', power: 1, bracket: 2, people: 4, free: 3, v: 1 });
  await a.t({ format: 'constructed', bracket: 2, power: 0 }); assert.equal('bracket' in (await b.get('tables')).list[0], false);
  await until('the message too', () => /Hana is hosting a Constructed game\nConstructed · \*\*/.test(d.texts[0]), 9000);
  a.say({ t: 'seek', on: false }); await until('gone', () => d.messages.size === 0, 9000);
});

test('two strangers with the link: one in, one not; only the yes brings the code; full: it goes', async () => {
  await clean();
  const a = await hosting('Hana', { people: 3, free: 2 }); await seek(a);
  const ticket = link(d.texts[0]).slice(-16), b = await new App('Ben').on(), c = await new App('Web').on({ web: true });
  await b.get('seek'); await c.get('seek');
  b.say({ t: 'peek', table: ticket }); assert.deepEqual([await b.get('peek')].map(x => [x.open, x.name, x.free])[0], [true, 'Hana', 2]);
  b.say({ t: 'knock', table: ticket }); assert.deepEqual(await a.get('knock'), { t: 'knock', from: b.id, code: b.code, name: 'Ben' });
  c.say({ t: 'knock', table: ticket }); assert.deepEqual(await a.get('knock'), { t: 'knock', from: c.id, code: c.code, name: 'Web', web: true });
  await b.nothing(100); await c.nothing(100);
  a.say({ t: 'let', to: c.id, ok: false }); assert.deepEqual(await c.get('let'), { t: 'let', ok: false, why: 'no' });
  a.say({ t: 'let', to: b.id, ok: true, pass: 'P'.repeat(24) }); assert.deepEqual(await b.get('let'), { t: 'let', ok: true, code: a.room, host: a.code, pass: 'P'.repeat(24) });
  await a.t({ people: 3, free: 0 }); assert.equal((await a.get('seek')).why, 'full');
  await until('gone', () => !d.messages.size);
  c.say({ t: 'knock', table: ticket }); assert.equal((await c.get('let')).why, 'over');
  c.say({ t: 'knock', table: 'A'.repeat(16) }); assert.equal((await c.get('let')).why, 'over');
});

test('stop, close and start take it away; again only after a moment; voice', async () => {
  await clean();
  const a = await hosting(); await seek(a, 20, { talk: true });
  const l = link(d.texts[0]); assert.match(d.texts[0], /They talk on Discord: \[go to their voice room\]\(http.*\/talk\)/);
  const v = await fetch(l + '/talk', { redirect: 'manual' }); assert.match(v.headers.get('location'), /^https:\/\/discord\.gg\/voice[12]$/);
  assert.equal((await fetch(`${HTTP}/talk/${a.room}`, { redirect: 'manual' })).headers.get('location'), v.headers.get('location'), 'the same room as for the table');
  a.say({ t: 'seek', on: true, minutes: 5 }); assert.equal((await a.get('seek')).on, true); assert.equal(d.messages.size, 1, 'one for each table');
  a.say({ t: 'seek', on: false }); assert.equal((await a.get('seek')).why, 'stopped'); await until('gone', () => !d.messages.size);
  a.say({ t: 'seek', on: true, minutes: 5 }); const no = await a.get('seek'); assert.equal(no.why, 'wait'); assert.ok(no.wait > 0 && no.wait <= 300);
  await sleep(350); await seek(a);
  a.say({ t: 'table', open: false }); assert.equal((await a.get('seek')).why, 'closed'); await until('gone', () => !d.messages.size);
  a.say({ t: 'seek', on: true }); assert.ok(['wait', 'table'].includes((await a.get('seek')).why)); await sleep(350);
  a.say({ t: 'seek', on: true }); assert.equal((await a.get('seek')).why, 'table');
});

test('the host crashes: it goes; back in time: it stays', async () => {
  await clean();
  const a = await hosting(), b = await hosting('Bo'); await seek(a); await seek(b);
  a.link.ws.terminate(); a.host.ws.terminate(); b.link.ws.terminate(); b.host.ws.terminate();
  await sleep(500); await b.on(); assert.equal((await b.get('seek')).on, true, 'his search is still on'); b.host = await host(WS, b.room, b.ip); await b.t({});
  await until('the one who is gone', () => d.messages.size === 1, 5000); assert.match(d.texts[0], /Bo is/);
  await sleep(1800); assert.equal(d.messages.size, 1); b.say({ t: 'seek', on: false }); await until('gone', () => !d.messages.size);
});

test('the relay starts again: with the host the message goes on, without him it goes', async () => {
  await clean();
  const a = await hosting(), b = await hosting('Bo'); await seek(a); await seek(b);
  await mf.dispose(); assert.equal(d.messages.size, 2); await up();
  await b.on(); assert.equal((await b.get('seek')).on, true); b.host = await host(WS, b.room, b.ip); await b.t({ free: 1 });
  await until('only his', () => d.messages.size === 1 && /Bo is hosting a/.test(d.texts[0]), 9000);
  await fetch(HTTP + '/test/abort').catch(() => {}); await sleep(300);   // (moved by Cloudflare; nobody comes back, nothing wakes it but its alarm)
  await until('gone by the alarm alone, at the latest when its time is up', () => !d.messages.size, 20000);
});

test('Discord is busy, down, slow, or the message is gone already', async () => {
  await clean();
  const a = await hosting();
  d.next = [{ status: 429, json: { retry_after: 0.6 } }]; const t = Date.now(); await seek(a); assert.ok(Date.now() - t >= 600, 'waited as told');
  d.next = [{ status: 429, json: {}, head: { 'Retry-After': '1' } }, { status: 503 }];
  a.say({ t: 'seek', on: false }); await a.get('seek'); await until('gone after three tries', () => !d.messages.size, 9000);
  assert.equal(d.log.filter(x => x.what === 'DELETE').length, 3);
  // down while it is up
  await sleep(350); await seek(a); await d.down(); a.say({ t: 'seek', on: false }); await a.get('seek'); await sleep(1500); assert.equal(d.messages.size, 1); await d.up(); await until('gone when Discord is back', () => !d.messages.size, 12000);
  // down when it should go up: told, no message later
  await sleep(350); await d.down(); a.say({ t: 'seek', on: true, minutes: 5 }); assert.equal((await a.get('seek')).up, false); assert.equal((await a.get('seek', 9000)).why, 'discord'); await d.up(); await sleep(1500); assert.equal(d.messages.size, 0);
  // slow: stopped before Discord answered
  d.log = []; d.next = [{ delay: 1200 }]; a.say({ t: 'seek', on: true, minutes: 20 }); await a.get('seek'); await sleep(200); a.say({ t: 'seek', on: false }); assert.equal((await a.get('seek')).why, 'stopped');
  await until('gone', () => d.log.length === 2 && !d.messages.size, 6000);
  // somebody deleted it by hand
  await sleep(350); await seek(a); d.messages.clear(); await a.t({ free: 1 }); assert.equal((await a.get('seek')).why, 'removed');
  await sleep(350); await seek(a); d.messages.clear(); a.say({ t: 'seek', on: false }); assert.equal((await a.get('seek')).why, 'stopped'); await sleep(500);
  const deletes = d.log.length; await sleep(1500); assert.equal(d.log.length, deletes, '404 = gone, no more tries');
});

test('limits: three at a time and ten an hour for one address', async () => {
  await clean();
  const all = []; for (let i = 0; i < 3; i++) all.push(await hosting('Host ' + i));
  // one house: the same address
  const home = '10.99.0.1'; for (const a of all) { a.link.ws.terminate(); a.host.ws.terminate(); }
  await sleep(1700);
  for (const a of all) { a.ip = home; await a.on(); await a.get('seek'); a.host = await host(WS, a.room, home); await a.t({}); }
  for (let round = 0; round < 3; round++) { for (const a of all) await seek(a); for (const a of all) { a.say({ t: 'seek', on: false }); await a.get('seek'); } await sleep(350); }
  await seek(all[0]); all[1].say({ t: 'seek', on: true }); assert.equal((await all[1].get('seek')).why, 'many');
  all[0].say({ t: 'seek', on: false });
});

test('many at once: no more than Discord takes in a minute, the others a moment later', async () => {
  await clean(); await mf.dispose(); await up({ SEEK_MINUTE_MS: '4000' });
  const all = []; for (let i = 0; i < 18; i++) all.push(await hosting('Host ' + i));
  const t = Date.now(); for (const a of all) a.say({ t: 'seek', on: true, minutes: 20 });
  await until('fifteen', () => d.messages.size === 15, 3000); await sleep(1000); assert.equal(d.messages.size, 15);
  await until('and the rest', () => d.messages.size === 18, 6000); assert.ok(Date.now() - t >= 3900);
  for (const a of all) a.say({ t: 'seek', on: false });
  await clean(); await mf.dispose(); await up();
});

test('an address that is not good, or none: the app is not told that it exists', async () => {
  await clean();
  const a = await hosting(); d.next = [{ status: 404, json: { code: 10015 } }]; a.say({ t: 'seek', on: true }); await a.get('seek'); assert.equal((await a.get('seek')).why, 'discord');
  await sleep(350); a.say({ t: 'seek', on: true }); assert.equal((await a.get('seek')).why, 'off');
  for (const hook of ['', 'https://evil.example/api/webhooks/1/x', 'nonsense']) {
    await mf.dispose(); await up({ DISCORD_TABLES_WEBHOOK: hook });
    const b = await new App('Bo').keys(), nonce = await b.line();
    const { b64 } = await import('./app.mjs'); b.say({ t: 'hi', v: 1, key: b64(b.pub), sig: await b.sign(nonce), name: 'Bo', ...b.lists });
    assert.equal((await b.get('ready')).seek, undefined); await b.nothing(150);
    b.say({ t: 'seek', on: true }); assert.deepEqual(await b.get('seek'), { t: 'seek', on: false, why: 'off' });
  }
});
