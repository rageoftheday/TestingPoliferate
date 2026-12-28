// "Open in Proliferate" on a friend's page, the join screen it opens in the app, and its switch in Settings.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/joinlink.browser.mjs [case ...]      SHOTS=<folder> keeps pictures
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = path.join(root, 'bridge/web'), only = process.argv.slice(2), SHOTS = process.env.SHOTS, CODE = 'K7QP4M';
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const shot = (p, n) => SHOTS && p.screenshot({ path: path.join(SHOTS, n + '.png') });
const cases = {};

const asMac = () => Object.defineProperty(navigator, 'userAgent', { get: () => 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36' });
/** The friend's page: at = '/CODE' (from the relay) or '/r/CODE' (from the host's PC). */
async function page(b, at, { phone = false, w = 1280, h = 860, mac = false } = {}) {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone }), joins = [];
  if (mac) await ctx.addInitScript(asMac);
  await ctx.route(/:\d+(\/r)?\/[A-Za-z0-9<>%"']{6,}$/, r => r.fulfill({ body: fs.readFileSync(path.join(WEB, 'app/join.html')), contentType: 'text/html' }));
  await ctx.routeWebSocket(/\/(r|g)\/[A-Z0-9]{6}$/, ws => { joins.push(ws.url()); ws.onMessage(() => ws.send(JSON.stringify({ type: 'lobby', room: CODE, host: 'Hana', you: 'g1', name: 'Gus', key: 'KEY', protocol: 1, app: '', chat: [], seats: [{ seat: 1, kind: 'host', name: 'Hana', ready: true }, { seat: 2, kind: 'friend', name: 'Gus', you: true, connected: true }] }))); });
  await p.setViewportSize({ width: w, height: h });
  await p.goto(ORIGIN + at); await sleep(300);
  return { p, joins, close, sees: s => p.locator(s).isVisible() };
}
const wide = p => p.evaluate(() => document.scrollingElement.scrollWidth > innerWidth);

cases['a phone: one calm line, and the link for a computer'] = async b => {
  for (const at of ['/' + CODE, '/r/' + CODE]) {
    const { p, joins, close, sees } = await page(b, at, { phone: true, w: 390, h: 844 });
    eq(at + ': the line stands before the name', await p.evaluate(() => { const n = document.querySelector('.ol-phone-note'), r = document.querySelector('#nameRow'); return [n.querySelector('span').textContent, n.nextElementSibling === r, scrollY]; }), ["Best on a computer for now. On a phone it works, but it's still a bit rough.", true, 0]);
    eq('no page wider than the phone', await wide(p), false); await shot(p, 'phone-note' + (at.length > 8 ? '-home' : ''));
    await p.evaluate(() => { window.shared = []; navigator.share = async x => { window.shared.push(x.url); }; }); await p.click('.ol-phone-note .btn'); eq('shares the link', await p.evaluate(() => window.shared), [ORIGIN + at]);
    await p.evaluate(() => { navigator.share = undefined; Object.defineProperty(navigator, 'clipboard', { value: { writeText: async t => { window.shared.push(t); } } }); }); await p.click('.ol-phone-note .btn'); await sleep(100);
    eq('or copies it, and says so', [await p.evaluate(() => window.shared[1]), await p.locator('.ol-phone-note span').textContent()], [ORIGIN + at, 'Link copied. Send it to yourself and open it on your computer.']);
    await p.fill('#name', 'Gus'); await p.click('#go'); await sleep(400); eq('joining goes on as ever, and the line is gone in the room', [joins.length, await sees('.ol-phone-note')], [1, false]); await close();
  }
  for (const phone of [true, false]) {   // the page of a link on Discord
    const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone }); await ctx.route(/\/t\/[A-Z0-9]+(\/info)?$/, r => /info$/.test(r.request().url()) ? r.fulfill({ json: { open: true, name: 'Hana', format: 'commander', people: 4, free: 2, power: 1 } }) : r.fulfill({ body: fs.readFileSync(path.join(WEB, 'app/seek.html')), contentType: 'text/html' }));
    await p.goto(ORIGIN + '/t/ABCDEFGH23'); await sleep(400); eq('ask to join' + (phone ? ', a phone: the line before the name' : ', a computer: nothing'), await p.evaluate(() => { const n = document.querySelector('.ol-phone-note'); return n ? n.nextElementSibling.id : ''; }), phone ? 'nameRow' : ''); eq('not too wide', await wide(p), false); await shot(p, 'phone-note-ask' + (phone ? '' : '-pc')); await close();
  }
  for (const [w, h, phone, what] of [[1280, 800, true, 'a tablet'], [800, 1280, true, 'a tablet upright'], [500, 800, false, 'a narrow window on a computer'], [1280, 860, false, 'a computer']]) { const { p, close } = await page(b, '/' + CODE, { phone, w, h }); eq(what + ': nothing', await p.locator('.ol-phone-note').count(), 0); await close(); }
};

const WAY = p => p.evaluate(() => [...document.querySelectorAll('#way button')].map(b => (b.querySelector('b') || b).textContent)), said = p => p.locator('#way').innerText().then(t => t.replace(/\s+/g, ' ').trim()), kept = p => p.evaluate(() => localStorage.getItem('join.way'));
const clip = p => p.evaluate(() => Object.defineProperty(navigator, 'clipboard', { value: { writeText: async t => { window.copied = t; } } }));
cases['the choice'] = async b => {
  for (const [w, h] of [[1366, 768], [390, 844]]) {
    const { p, joins, close, sees } = await page(b, '/' + CODE.toLowerCase(), { w, h });
    eq('two ways, and nothing else to press', [await WAY(p), await sees('#go'), await sees('#tell label')], [['Open in Proliferate', 'Play in this browser'], false, false]);
    const [x, y] = await p.evaluate(() => [...document.querySelectorAll('.ol-way-b')].map(e => { const r = e.getBoundingClientRect(), s = getComputedStyle(e); return { x: Math.round(r.x), y: Math.round(r.y), w: Math.round(r.width), h: Math.round(r.height), c: s.backgroundColor + s.borderColor }; }));
    eq('of the same weight, ' + (w > 560 ? 'side by side' : 'one below the other'), [x.w === y.w, x.h === y.h, x.c === y.c, w > 560 ? x.y === y.y : x.x === y.x, await wide(p)], [true, true, true, true, false]); await shot(p, `link-choice-${w}`);
    const at = p.url();
    await p.click('[data-way="app"]');
    eq('only the code goes to the app, and the browser is beside it at once', [await p.locator('#ownAppFrame').getAttribute('src'), await WAY(p)], ['proliferate://join/' + CODE, ['Play in this browser instead']]); await shot(p, `link-opening-${w}`);
    await sleep(3300);
    eq('nobody there: said plainly, with the browser and the link', [p.url(), /^Proliferate did not open/.test(await said(p)), await WAY(p), await kept(p), await wide(p)], [at, true, ['Play in this browser', 'Copy this link', 'Try again'], null, false]); await shot(p, `link-nothing-opened-${w}`);
    await p.evaluate(() => document.querySelector('[data-way="app"]').click()); eq('again: the same frame', await p.locator('iframe').count(), 1);
    eq('nothing joined by itself', joins, []);
    await p.evaluate(() => document.querySelector('#way [data-way="browser"]').click()); eq('the browser: the name field, the cursor in it', [await sees('#go'), await p.evaluate(() => document.activeElement.id), await kept(p)], [true, 'name', 'browser']);
    await p.fill('#name', 'Gus'); await p.evaluate(() => document.querySelector('#go').click()); await p.waitForSelector('#seats .ol-row');
    eq('the app is not offered to somebody who sits here', [joins.length, await sees('#way')], [1, false]);
    await p.evaluate(() => sessionStorage.clear()); await p.goto(ORIGIN + '/ABCDEF'); await sleep(300);
    eq('the next link: straight to the name, with a small way back', [await sees('#go'), await WAY(p)], [true, ['Open in Proliferate instead']]); await shot(p, `link-browser-again-${w}`);
    await close();
  }
};
cases['the app came'] = async b => {
  const { p, joins, close, sees } = await page(b, '/' + CODE);
  await p.click('[data-way="app"]'); await p.evaluate(() => dispatchEvent(new Event('blur'))); await sleep(3300);
  eq('go on there', [/^Go on in Proliferate/.test(await said(p)), await WAY(p), await kept(p), await sees('#go')], [true, ['Open it again', 'Play in this browser instead', 'Copy this link'], 'app', false]); await shot(p, 'link-opened');
  await p.goto(ORIGIN + '/ABCDEF'); await sleep(300);
  eq('the next link opens it at once, the browser beside it', [await p.locator('#ownAppFrame').getAttribute('src'), await WAY(p), joins], ['proliferate://join/ABCDEF', ['Play in this browser instead'], []]);
  await p.evaluate(() => { document.hasFocus = () => true; }); await sleep(3300); eq('and when nothing opens: the choice again next time', await kept(p), '');
  await close();
};
cases['where the link does not reach it'] = async b => {
  for (const [what, at, mac] of [['a Mac', '/' + CODE, true], ['a home game', '/r/' + CODE, false]]) {
    const { p, close, sees } = await page(b, at, { mac }); await clip(p);
    eq(what + ': the same two ways', await WAY(p), ['Play in Proliferate', 'Play in this browser']); await shot(p, 'link-' + what.replace(/ /g, '-'));
    await p.click('[data-way="app"]'); await sleep(100);
    eq('its button copies the link and says where to paste it', [await p.evaluate(() => window.copied), /^Link copied\. In Proliferate, open Play with friends/.test(await said(p)), await p.locator('#ownAppFrame').count(), await WAY(p)], [ORIGIN + at, true, 0, ['Copy it again', 'Play in this browser instead']]); await shot(p, 'link-copied-' + what.replace(/ /g, '-'));
    await p.reload(); await sleep(300); eq('nothing is copied without a click', await WAY(p), ['Play in Proliferate', 'Play in this browser']);
    await p.click('[data-way="browser"]'); eq('or here', await sees('#go'), true); await close();
  }
  for (const phone of [true, false]) {   // the page of an open table
    const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone });
    await ctx.route(/\/t\/[A-Z0-9]+(\/info)?$/, r => /info$/.test(r.request().url()) ? r.fulfill({ json: { open: true, name: 'Hana', format: 'commander', people: 4, free: 2, power: 1 } }) : r.fulfill({ body: fs.readFileSync(path.join(WEB, 'app/seek.html')), contentType: 'text/html' }));
    await p.goto(ORIGIN + '/t/ABCDEFGH23'); await sleep(400);
    eq('an open table' + (phone ? ', a phone: the browser at once' : ': the two ways'), [await WAY(p), await p.locator('#go').isVisible(), await wide(p)], [phone ? [] : ['Open in Proliferate', 'Play in this browser'], phone, false]); await shot(p, 'table-link' + (phone ? '-phone' : ''));
    if (!phone) { await p.click('[data-way="app"]'); eq('its address', await p.locator('#ownAppFrame').getAttribute('src'), 'proliferate://table/ABCDEFGH23'); await p.evaluate(() => document.querySelector('#way [data-way="browser"]').click()); eq('ask here', await p.locator('#go').isVisible(), true); }
    await close();
  }
  const x = await page(b, '/K7QP4M%3Cb%3E'); eq('an address without a code: no question', await WAY(x.p), []); await x.close();
};

/** The friend's page with a room we speak for: say(message) goes to the friend, heard = what the friend sent. */
async function room(b, { w = 1280, h = 860, answers = true } = {}) {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB }), r = { p, close, heard: [], ws: null };
  await ctx.addInitScript(() => localStorage.setItem('join.way', 'browser'));   // (they chose the browser before: common/ownapp.js)
  await ctx.route(/:\d+(\/r)?\/[A-Za-z0-9]{6,}$/, x => x.fulfill({ body: fs.readFileSync(path.join(WEB, 'app/join.html')), contentType: 'text/html' }));
  r.say = m => r.ws.send(JSON.stringify(m));
  r.lobby = (me = {}, more = {}) => r.say({ type: 'lobby', room: CODE, host: 'Hana', you: 'g1', name: 'Gus', key: 'KEY', protocol: 1, app: '', chat: [], seats: [{ seat: 1, kind: 'host', name: 'Hana', ready: true }, { seat: 2, kind: 'friend', name: 'Gus', you: true, connected: true, ...me }], ...more });
  await ctx.routeWebSocket(/\/(r|g)\/[A-Z0-9]{6}$/, ws => { r.ws = ws; if (answers) ws.onMessage(m => r.heard.push(JSON.parse(m))); else ws.close({ code: 4404, reason: '' }); });
  await p.setViewportSize({ width: w, height: h }); await p.goto(ORIGIN + '/' + CODE); await sleep(300);
  r.join = async () => { await p.fill('#name', 'Gus'); await p.click('#go'); await sleep(400); };
  r.text = s => p.locator(s).innerText().then(t => t.replace(/\s+/g, ' ').trim());
  return r;
}
cases['a refused deck is not played'] = async b => {
  for (const [w, h] of [[1366, 700], [1920, 1080], [390, 844]]) {
    const r = await room(b, { w, h }), { p } = r; await r.join();
    eq('no room on the screen before it answers', [await p.locator('#lobby').isVisible(), await p.locator('#finding').isVisible()], [false, true]);
    r.lobby({ deck: 'Random deck', commander: 'Krenko, Mob Boss' }); await sleep(200);
    eq('a deck: ready can be pressed', await p.locator('#ready').isEnabled(), true);
    r.say({ type: 'deckError', text: 'Your deck has 1 banned card: Golos, Tireless Pilgrim. This table plays without it.' }); await sleep(200);
    eq('refused: ready waits, even before the room says so', [await p.locator('#ready').isEnabled(), await r.text('#readyNote'), await r.text('#randomDeck'), await p.locator('#randomDeck').getAttribute('class').then(c => /primary/.test(c))], [false, 'You have no deck for this game yet.', 'Play a ready-made deck instead', true]);
    r.lobby(); await sleep(200); await shot(p, 'refused-' + w); eq('and after it', [await p.locator('#ready').isEnabled(), await wide(p)], [false, false]);
    await p.click('#randomDeck'); eq('asks for one', r.heard.filter(m => m.type === 'deck').pop(), { type: 'deck', random: true });
    r.lobby({ deck: 'Random deck' }); r.say({ type: 'deckOk', name: 'Random deck', cards: 100 }); await sleep(200); eq('then it can be pressed', await p.locator('#ready').isEnabled(), true);
    r.say({ type: 'deckError', keeps: true, text: 'One deck at a time, please; try again in a few seconds.' }); await sleep(200); eq('too fast: the deck stays', await p.locator('#ready').isEnabled(), true);
    r.lobby({ deck: 'Random deck' }, { started: true }); await sleep(200);
    eq('a game without them: said on top', await p.evaluate(() => { const e = document.querySelector('#gameOn'); return [/^The game started without you/.test(e.textContent.trim()), e.getBoundingClientRect().bottom < innerHeight, e.getBoundingClientRect().top < document.querySelector('#ready').getBoundingClientRect().top]; }), [true, true, true]); await shot(p, 'missed-' + w); await r.close();
  }
};
cases['left the table: the way back'] = async b => {
  for (const [w, h] of [[1366, 768], [390, 844]]) {
    const r = await room(b, { w, h }), { p } = r; await r.join(); const line = r.ws; r.lobby({ deck: 'Elves', ready: true }); await sleep(150);
    r.say({ type: 'start', token: 'T1', seat: 2 }); await sleep(900); r.ws = line; r.lobby({ deck: 'Elves', ready: true, inGame: true }, { started: true }); await sleep(200);
    eq('the table is up', await p.locator('#tableLayer').isVisible(), true);
    await p.evaluate(() => document.querySelector('#tableLayer .tw-b-exit').click()); await sleep(500);
    eq('away: one thing to press, nothing about decks', [await p.locator('#tableLayer').isVisible(), await p.locator('#lobby .btn.primary').evaluateAll(l => l.filter(e => e.checkVisibility()).map(e => e.textContent)), await p.locator('#randomDeck').isVisible(), await wide(p)], [false, ['Back to the game'], false, false]); await shot(p, `left-table-${w}`);
    await p.locator('#gameOn button').click(); await sleep(900); eq('back at the table', await p.locator('#tableLayer').isVisible(), true);
    await p.evaluate(() => document.querySelector('#tableLayer .tw-b-exit').click()); r.ws = line; r.lobby({ deck: 'Elves' }); await sleep(300);
    eq('the game is over: the decks again', [await p.locator('#gameOn button').count(), await p.locator('#randomDeck').isVisible()], [0, true]); await r.close();
  }
};
cases['a wrong code never looks like a room'] = async b => {
  const r = await room(b, { answers: false }), { p } = r; await r.join();
  eq('no room', [await p.locator('#lobby').isVisible(), await p.locator('#seats .ol-row').count()], [false, 0]); await shot(p, 'wrong code'); await r.close();
};

/** A server with online play (settings = what /api/online/link says). */
function appServer(link = { ok: true, state: 'here' }) {
  const s = fakeServer(), orig = s.answer; s.link = link; s.asked = [];
  s.answer = r => {
    const at = new URL(r.request().url()).pathname, body = r.request().postData();
    if (at === '/api/online/link') { if (body) { s.asked.push(JSON.parse(body).on); s.link = s.turn ? s.turn(JSON.parse(body).on) : { ok: true, state: JSON.parse(body).on ? 'here' : 'none' }; } return r.fulfill({ json: s.link }); }
    const j = { '/api/status': { ready: true, status: 'idle', done: 0, total: 0, platform: 'desktop', os: 'windows', online: true }, '/api/online/info': { ok: true, relayDefault: 'wss://relay.example.org', relayConfigured: true, lanPort: 7780, addresses: [], ready: true, hosting: !!s.hosting, appVersion: '0.3.6' }, '/api/online/discover': { ok: true, games: [] } }[at];
    return j ? r.fulfill({ json: j }) : orig(r);
  };
  return s;
}
cases['the app: join screen'] = async b => {
  const { ctx, page: p, close } = await b.open(appServer(), { web: WEB, hash: '#/online?join=' + CODE }), joins = [];
  await ctx.routeWebSocket(/\/g\//, ws => { joins.push(ws.url()); });
  await p.waitForSelector('#olJCode');
  eq('Join is open with the code in it', await p.locator('#olJCode').inputValue(), CODE);
  await shot(p, 'app join screen');
  await sleep(1200); eq('and waits for the person', joins, []);
  await p.click('#olJoin'); await sleep(500);
  eq('Join: that room, at our relay', [joins, await p.evaluate(() => location.hash)], [['wss://relay.example.org/g/' + CODE], '#/online']);
  await close();
};
cases['the app: odd codes'] = async b => {
  for (const odd of ['"><img src=x onerror=window.hit=1>', '<script>window.hit=1</script>', 'x'.repeat(5000)]) {
    const { page: p, close } = await b.open(appServer(), { web: WEB, hash: '#/online?join=' + encodeURIComponent(odd) });
    await p.waitForSelector('#olJCode'); eq('text in a box, no more', [await p.locator('#olJCode').inputValue() === odd.slice(0, 200), await p.evaluate(() => !!window.hit)], [true, false]);
    await close();
  }
};
cases['the app: Settings'] = async b => {
  const s = appServer(), { page: p, close } = await b.open(s, { web: WEB, hash: '#/settings?show=data' }), on = () => p.locator('#joinLinksOn').isChecked();
  await p.waitForSelector('#joinLinksOn', { state: 'attached' }); await p.locator('#joinLinks').scrollIntoViewIfNeeded(); await shot(p, 'app settings');
  eq('on', await on(), true);
  await p.locator('#joinLinks .switch').click(); await sleep(300); eq('off', [await on(), s.asked], [false, [false]]);
  await p.locator('#joinLinks .switch').click(); await sleep(300); eq('on again', [await on(), s.asked], [true, [false, true]]);
  s.turn = () => ({ ok: true, state: 'here' }); await p.locator('#joinLinks .switch').click(); await sleep(300); eq('Windows refused: it shows what is true', await on(), true);
  await close();
  for (const [state, sees, able] of [['copy', true, true], ['other', true, false], ['', false, false]]) {
    const x = await b.open(appServer({ ok: true, state }), { web: WEB, hash: '#/settings?show=data' }); await sleep(300);
    eq(`state "${state}"`, [await x.page.locator('#joinLinks').isVisible(), sees && await x.page.locator('#joinLinksOn').isEnabled()], [sees, able]); await x.close();
  }
};

const b = await browser();
for (const [name, run] of Object.entries(cases)) if (!only.length || only.includes(name)) try { await run(b); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${String(e.message || e).slice(0, 400)}`); }
eq('no page error', b.errors, []);
await b.close();
console.log(`${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
