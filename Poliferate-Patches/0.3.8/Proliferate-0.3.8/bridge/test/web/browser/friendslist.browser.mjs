// Play with friends > Friends, Find a game and what the host sees when somebody asks to join, against a made-up server: every click does what it says, and it fits every screen.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/friendslist.browser.mjs [case ...]      WEB=<another copy's bridge/web>; SHOTS=<folder> keeps pictures
//   ... --parts 4      four browsers at the same time, each takes the next case nobody has (one browser for all of them crashes after minutes). About 3 minutes; --parts 8: half of it. TIMES=1 says how long each case takes
// exit code 0 = every case passed. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import os from 'node:os'; import path from 'node:path'; import { spawn } from 'node:child_process';
import { browser, fakeServer, seatChange, sleep, go, toasts, press, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), args = process.argv.slice(2), at = args.indexOf('--parts'), PARTS = at < 0 ? 0 : +args.splice(at, 2)[1] || 4, only = args, TAKEN = process.env.PROLIFERATE_CASES_TAKEN, SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const ROOM = 'K7QP4M', RELAY = ORIGIN.replace('http', 'ws'), id = c => c.repeat(22), code = c => c.repeat(12), DECK = 'Goblins at home.txt';
const person = (c, name, state, more) => ({ id: id(c), code: code(c), name, ...(state ? { state } : {}), ...more });
const EMPTY = () => ({ ok: true, status: 'ready', code: 'K7QP4MXAW2TB', name: 'Hana', friends: [], asks: [], wants: [], blocked: [], invites: [], tables: [], knocks: [] });
const FULL = () => ({ ...EMPTY(), friends: [person('A', 'Ben', 'online'), person('B', 'Olga the Unyielding', 'online', { invited: 'sent' }), person('C', 'Cat', 'game'), person('D', 'Dan', 'offline'), person('E', 'Bartholomew the Great', 'offline')],
  asks: [person('F', 'Kim')], wants: [{ id: '', code: code('G'), name: '' }], blocked: [person('H', 'Loud Guy')], invites: [person('A', 'Ben', '', { code: 'W3XZ9T', free: 1, format: 'commander', at: 1 })] });
const TABLES = [{ id: 'table-aaaa', name: 'Pal', format: 'commander', power: 1, people: 4, free: 2, friend: true }, { id: 'table-bbbb', name: 'Bartholomew the Great', format: 'constructed', power: 2, people: 2, free: 1 }, { id: 'table-cccc', name: 'Zoe', format: 'commander', power: 0, people: 3, free: 1 }, { id: 'table-dddd', name: 'Max Power', format: 'commander', power: 3, people: 2, free: 1 }];

/** The app with a friends list. s.F = what the list says, s.sent = every request [what, body], s.room = the open room. */
const LIST = 'Commander\n1 Krenko, Mob Boss\n\nDeck\n99 Mountain', br = n => ({ bracket: n, name: 'x', gc: 0, applies: true, rules: '2026-12-14' });
async function app(b, { F = FULL(), room = null, phone = false, w = 1920, h = 1080, state = {}, relay = RELAY, hash = '#/online', brackets = {} } = {}) {
  const s = fakeServer({ decks: { [DECK]: 'Commander\n1 Krenko, Mob Boss\n\nDeck\n99 Mountain', ...Object.fromEntries(Object.keys(brackets).filter(n => n !== DECK).map(n => [n, LIST])) } }), orig = s.answer;
  Object.assign(s, { F, room, sent: [], people: null, door: [], open: false, online: 'ready', more: {} });
  const view = () => { if (!s.room) return { ok: true, hosting: false }; const r = s.room, seats = [{ seat: 1, kind: 'host', name: 'Hana', deck: 'Goblins at home', commander: 'Krenko, Mob Boss', ready: true, friend: s.F.code }];
    r.seats.forEach((x, i) => { x.sid ??= 's' + i; seats.push({ seat: i + 2, sid: x.sid, ...(x.kind === 'ai' ? { kind: 'ai', name: ['Aria', 'Bram', 'Cyra', 'Dorn', 'Esme'][i], deck: x.deck?.precon || 'Random precon', spec: x.deck || { random: true }, ...(x.style ? { style: x.style } : {}) } : (s.guests || [])[i] ? { kind: 'friend', connected: true, via: 'online', ...s.guests[i] } : { kind: 'open', ...(s.gone || [])[i] }) }); });
    return { ok: true, hosting: true, code: ROOM, format: r.format, open: !!r.open, bracket: r.bracket || 0, free: seats.filter(x => x.kind === 'open').length, ...(r.open ? { quick: true } : {}), seats, chat: [], started: false, door: s.door, lan: { enabled: false }, online: { enabled: true, status: s.online, relay: 'wss://relay.example' }, internet: { enabled: false }, ...s.more }; };
  s.answer = r => { const u = new URL(r.request().url()).pathname, body = () => JSON.parse(r.request().postData() || '{}'), f = /^\/api\/online\/friends(?:\/(\w+))?$/.exec(u);
    if (f) { const what = f[1]; if (!what) return r.fulfill({ json: s.F }); const x = body(); if (what === 'proof') return r.fulfill({ json: { ok: true, proof: 'PROOF.' + x.room } });
      s.sent.push([what, x]); const no = s.on?.(what, x); return r.fulfill({ json: no ? { ...s.F, ok: false, error: no } : s.F }); }
    if (u === '/api/bracket/decks') return r.fulfill({ json: { ok: true, ready: true, decks: Object.fromEntries(Object.entries(brackets).map(([n, x]) => [n, br(x)])) } });
    if (u === '/api/bracket/precons') return r.fulfill({ json: { ok: true, ready: true, precons: { 'Mutant Menace': br(2), 'Gold Rush': br(3) } } });
    if (u === '/api/bracket') { const q = body(), n = q.file ? brackets[q.file] : { 'Mutant Menace': 2, 'Gold Rush': 3 }[q.precon]; return r.fulfill({ json: n ? { ok: true, ...br(n), reasons: n > 3 ? ['5 Game Changers', '2 two-card combos'] : ['No Game Changers'] } : { ok: false, error: 'x' } }); }
    if (u === '/api/online/seat') { const q = body(); s.sent.push(['SEAT', q]); const no = s.onSeat?.(q); if (no) return r.fulfill({ json: { ok: false, error: no } }); seatChange(s.room, q); return r.fulfill({ json: view() }); }
    if (u === '/api/online/host') { const x = body(); s.sent.push(['HOST', structuredClone(x)]); s.room = { ...x, seats: x.seats || s.room.seats }; return r.fulfill({ json: view() }); }
    if (u === '/api/online/stop') { s.room = null; s.sent.push(['STOP', {}]); return r.fulfill({ json: { ok: true } }); }
    if (u === '/api/online/lobby') return r.fulfill({ json: view() });
    const j = { '/api/status': { ready: true, status: 'idle', done: 0, total: 0, platform: 'desktop', os: 'windows', online: true, ...(s.people ? { people: s.people } : {}) }, '/api/online/info': { ok: true, ready: true, hosting: !!s.room, relayDefault: relay, lanPort: 7780, addresses: [], graceSeconds: 180, protocol: 1, appVersion: '0.3.6' }, '/api/online/discover': { ok: true, games: [] } }[u];
    return j ? r.fulfill({ json: j }) : orig(r); };
  const x = await b.open(s, { web: WEB, phone, state: { 'app.online': JSON.stringify({ name: 'Hana', deck: 'file:' + DECK, people: 2 }), 'app.backHint': '9', ...state } });
  await x.page.setViewportSize({ width: w, height: h }); if (hash) await go(x.page, hash);
  // the host of a room we join
  const got = [], socks = []; let answer = (ws, m) => {};
  await x.ctx.routeWebSocket(/\/g\/[A-Z0-9]{6}$/, ws => { socks.push(ws); ws.onMessage(t => { const m = JSON.parse(t); got.push(m); answer(ws, m); }); });
  const lobby = (you = {}, more) => ({ type: 'lobby', room: ROOM, format: 'commander', host: 'Ben', name: 'Hana', key: 'KEY', started: false, protocol: 1, app: '0.3.6', chat: [], seats: [{ seat: 1, kind: 'host', name: 'Ben', deck: 'Mutant Menace', commander: 'The Wise Mothman', ready: true, friend: code('A') }, { seat: 2, kind: 'friend', name: 'Hana', you: true, connected: true, via: 'online', ready: false, friend: s.F.code, ...you }], ...more });
  return { s, p: x.page, ctx: x.ctx, got, socks, lobby, answers: f => { answer = f; }, close: x.close, did: (...what) => s.sent.filter(y => what.includes(y[0])), clear: () => { s.sent.length = 0; } };
}
const news = 1900;   // (the page looks every 1.5 s)
const act = (p, a, i = 0) => p.locator(`#olBody [data-act="${a}"]`).nth(i);
/** One of the pages behind "More options" ('friends' = back to the first page). */
const to = (p, tab) => p.evaluate(t => { const at = q => document.querySelector(q), it = `#frMore [data-tab="${t}"]`; if (t === 'friends' || !at(it)) at('#olUp').click(); if (t !== 'friends') at(it).click(); }, tab);
/** How many people my next table has. */
const people = async (p, n) => { await p.evaluate(n => { const o = JSON.parse(localStorage.getItem('app.online')); localStorage.setItem('app.online', JSON.stringify({ ...o, people: n })); }, n); await go(p, '#/home'); await go(p, '#/online'); };
/** Opens what is folded away. */
const unfold = (p, sel) => p.evaluate(q => { for (const d of document.querySelectorAll(q)) d.open = true; }, sel);
/** What is wider than the screen, cut off, or lies on a panel's corner ornament. */
const misfits = p => p.evaluate(() => {
  const bad = [], W = innerWidth, main = document.querySelector('#main'); if (main.scrollWidth > main.clientWidth + 1) bad.push(`scrolls sideways: ${main.scrollWidth} > ${main.clientWidth}`);
  for (const e of document.querySelectorAll('#main button, #main input, #main select, #main h1, #main h2, #main h3, #main p, #main .ol-row, #main .ol-who, #main .chip, #main .notice, #main code')) {
    const r = e.getBoundingClientRect(); if (!r.width || !r.height) continue; const n = (e.textContent || e.placeholder || '').trim().slice(0, 30);
    if (r.right > W + 1 || r.left < -1) bad.push('outside: ' + n);
    if (e.scrollWidth > e.clientWidth + 1 && !/INPUT|SELECT|CODE/.test(e.tagName)) bad.push('cut off: ' + n);
    const q = e.closest('.panel')?.getBoundingClientRect(); if (q && /BUTTON|INPUT|H2|SELECT/.test(e.tagName)) if (W > 700) for (const [x, y] of [[q.left, q.top], [q.right - 25, q.top], [q.left, q.bottom - 25], [q.right - 25, q.bottom - 25]]) if (r.left < x + 25 && r.right > x && r.top < y + 25 && r.bottom > y && r.left < x + 18 && r.right > x + 7 && r.top < y + 18 && r.bottom > y + 7) bad.push('on a corner: ' + n);
  }
  return [...new Set(bad)];
});

const cases = {};
/* 0.3.8: Proliferate was closed in the middle of a friend's game: the first page has the way back (it was only under More options, Codes and Wi-Fi) */
cases['a seat from before the app was closed'] = async b => {
  const seat = JSON.stringify({ x: { url: RELAY + '/g/' + ROOM, code: ROOM, name: 'Hana', key: 'KEY', at: Date.now() } }), x = await app(b, { state: { 'online.rooms': seat } }), { p } = x;
  x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(m.key === 'KEY' ? x.lobby({ inGame: true }, { started: true }) : { type: 'refused', back: true, text: 'The game is already running.' })); });
  eq('the first page says so', [(await p.locator('.fr-goback').textContent()).replace(/\s+/g, ' '), await misfits(p)], [`You have a seat in room ${ROOM}.Go back as HanaForget it`, []]); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'seat kept.png') });
  await act(p, 'goBack').click(); await p.waitForSelector('#olGList .ol-row'); eq('one click', x.got.filter(m => m.type === 'hello').map(m => m.key), ['KEY']); await x.close();
  const l = await app(b, { state: { 'online.rooms': seat }, hash: '#/online?join=' + ROOM }); l.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(l.lobby({ inGame: true }, { started: true }))); });
  eq('the link of that room opens the app: back without a click', [await l.p.waitForSelector('#olGList .ol-row', { timeout: 5000 }).then(() => true, () => false), l.got.filter(m => m.type === 'hello').map(m => m.key)], [true, ['KEY']]); await l.close();
  for (const on of [true, false]) {
    const h = await app(b, { state: { 'online.rooms': seat }, hash: '' }); h.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(h.lobby({ inGame: on }, { started: on }))); }); await h.p.reload(); await sleep(2500);
    eq('Home, the game ' + (on ? 'runs: one notice' : 'is over: nothing'), (await toasts(h.p)).filter(t => /still on/.test(t)), on ? ['Your game with Ben is still on.'] : []);
    if (on) { if (SHOTS) await h.p.screenshot({ path: path.join(SHOTS, 'still on.png') }); await h.p.locator('.toast-action').click(); eq('one click back', await h.p.waitForSelector('#olGList .ol-row', { timeout: 5000 }).then(() => true, () => false), true); } await h.close(); }
  const y = await app(b, { state: { 'online.rooms': seat } }); y.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(m.key === 'KEY' ? y.lobby({ inGame: true }, { started: true }) : { type: 'refused', back: true, text: 'The game is already running.' })); });
  await y.p.fill('#frLink', RELAY.replace('wss', 'https') + '/' + ROOM); await y.p.locator('[data-act="useLink"]').click(); await y.p.waitForSelector('#olGList .ol-row', { timeout: 6000 }).catch(() => {}); eq('the link pasted again leads there too', y.got.filter(m => m.type === 'hello').map(m => m.key), ['', 'KEY']); await y.close();
  const z = await app(b, { state: { 'online.rooms': seat } }); await act(z.p, 'forgetSeat').click(); eq('Forget it', [await z.p.locator('.fr-goback').count(), await z.p.evaluate(() => localStorage.getItem('online.rooms'))], [0, '{}']); await z.close();
};
/* 0.3.8: a friend who went to Home ("I'll be right back") found nothing there about the table */
cases['Home: back to the friend\'s table'] = async b => {
  for (const o of [{}, { phone: true, w: 390, h: 844 }]) {
    const x = await app(b, { ...o, hash: '' }), { p } = x, back = p.locator('#main .resume'); x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(x.lobby())); });
    eq('no seat, no button', await back.count(), 0);
    await p.evaluate(s => { sessionStorage.setItem('online.guest', s); }, JSON.stringify({ url: RELAY + '/g/' + ROOM, code: ROOM, name: 'Hana', key: 'KEY' })); await go(p, '#/decks'); await go(p, '#/home');
    eq('one button, and it fits', [await back.allInnerTexts().then(l => l.map(t => t.trim())), await misfits(p)], [["Back to your friend's table"], []]); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `home back ${o.phone ? 'phone' : 'pc'}.png`) });
    if (await back.count()) await back.click(); eq('one click, with the kept key', [await p.waitForSelector('#olGList .ol-row', { timeout: 5000 }).then(() => true, () => false), x.got.filter(m => m.type === 'hello').map(m => m.key)], [true, ['KEY']]);
    await x.close();
  }
};
cases['friends: every button'] = async b => {
  const { s, p, did, clear, close } = await app(b), top = p.locator('#frMain');
  eq('news stand on the first page, with who is there to play', [await top.locator('.ol-who').allTextContents(), await p.locator('.fr-mate').allTextContents()], [['Ben invites you', 'Kim'], ['BenOnlineInvite', 'Olga the UnyieldingOnlineInvited', 'CatIn a game', 'DanNot online']]);
  eq('all of them and a new one: one click', [await p.locator('.fr-mlinks button').allTextContents()], [['Add a friend', 'All friends (5)']]); await act(p, 'addGo').click(); eq('the box is ready to type in', await p.evaluate(() => document.activeElement.id), 'frAddCode'); await to(p, 'friends');
  await to(p, 'people'); eq('the way back has the number of news', (await p.locator('.back-btn').textContent()).trim(), '← Back2');
  eq('opened with my name', did('open')[0]?.[1], { name: 'Hana', relay: RELAY, here: true });
  eq('who is there', await p.locator('.fr-list').first().locator('.ol-who').allTextContents(), ['Ben', 'Olga the Unyielding', 'Cat', 'Dan', 'Bartholomew the Great']);
  eq('what they do', await p.locator('.fr-list').first().locator('.ol-main .dim').allTextContents(), ['Online', 'Invited, waiting for an answer', 'In a game', 'Not online', 'Not online']);
  eq('only who is there can be invited', await p.locator('.fr-list').first().locator('[data-act="invite"]').count(), 2);
  eq('my code, readable', await p.locator('#frCode').textContent(), 'K7QP-4MXA-W2TB');
  clear(); await act(p, 'accept').click(); await act(p, 'refuse').click(); await act(p, 'no').click(); await act(p, 'forget').click(); await sleep(200);
  eq('accept, no thanks, not now, take it back', did('accept', 'refuse', 'answer', 'forget').map(x => [x[0], x[1].id || x[1].code, x[1].ok]), [['accept', id('F'), undefined], ['refuse', id('F'), undefined], ['answer', id('A'), false], ['forget', code('G'), undefined]]);
  clear(); await act(p, 'more').click(); await p.locator('.fr-under [data-act="remove"]').click(); await press(p, 'Remove'); await p.locator('.fr-under [data-act="block"]').click(); await press(p, 'Block');
  eq('remove and block ask first', did('remove', 'block').map(x => [x[0], x[1].id]), [['remove', id('A')], ['block', id('A')]]);
  await p.locator('.fr-blocked summary').click(); await act(p, 'unblock').click(); await sleep(150); eq('unblock', did('unblock')[0]?.[1].code, code('H'));
  clear(); await p.fill('#frAddCode', 'g7qp-4mxa-w2tb'); await p.keyboard.press('Enter'); await sleep(200); eq('add by code', [did('add')[0]?.[1], await p.inputValue('#frAddCode')], [{ code: 'g7qp-4mxa-w2tb' }, '']);
  s.on = w => w === 'add' && 'A friend code has 12 letters and numbers.'; await p.fill('#frAddCode', 'nonsense'); await p.keyboard.press('Enter'); await sleep(200);
  eq('a wrong code: the reason, and it stays to be corrected', [(await toasts(p)).at(-1), await p.inputValue('#frAddCode')], ['A friend code has 12 letters and numbers.', 'nonsense']); s.on = null;
  await to(p, 'friends'); await p.fill('#frName', ''); await p.keyboard.press('Tab'); await to(p, 'people'); clear(); await p.locator('#frAdd button').click(); await sleep(200); eq('without a name nothing goes out', did('add').length, 0);
  await to(p, 'friends'); await p.fill('#frName', 'Hana'); await p.keyboard.press('Tab'); await to(p, 'people');
  s.F = { ...s.F, friends: s.F.friends.map(f => ({ ...f, state: 'offline', invited: undefined })), invites: [], asks: [] }; await sleep(news);
  eq('they went away: seen without a click', [await p.locator('[data-act="invite"]').count(), await p.locator('.panel-title .dim').first().textContent(), (await p.locator('.back-btn').textContent()).trim()], [0, 'Nobody online right now', '← Back']);
  await close();
};
cases['invite with one click'] = async b => {
  const { s, p, did, clear, close } = await app(b); s.online = 'connecting'; clear();
  await act(p, 'invite').click(); await sleep(500);
  eq('the table opens for friends only, 1 against 1, with my deck', did('HOST').map(x => [x[1].open, x[1].seats, x[1].deck, x[1].online, x[1].format]), [[false, [{ kind: 'friend' }], { file: DECK }, true, 'commander']]);
  eq('and shows the room', await p.locator('#olCode').textContent(), ROOM);
  eq('no invite before the link is there', did('invite').length, 0);
  s.online = 'ready'; await sleep(900); eq('then it goes out', did('invite').map(x => x[1].id), [id('A')]);
  s.F.friends[0].invited = 'sent'; await sleep(news); eq('the room says so', await p.locator('#olInvite .fr-mate').first().textContent(), 'BenInvitedTake it back');
  await to(p, 'friends'); eq('the first page beside the room', await p.locator('#frStage .notice').textContent().then(t => /Your table is open/.test(t)), true);
  await to(p, 'people'); clear(); await act(p, 'invite').click(); await sleep(700); eq('the next invite needs no new table', [did('HOST').length, did('invite').length], [0, 1]);
  await close();
  const n = await app(b, { state: { 'app.online': '{"name":"Hana"}' } }); n.clear(); await act(n.p, 'invite').click(); await sleep(300);
  eq('no deck chosen yet: the newest one of mine', n.did('HOST').map(y => y[1].deck), [{ file: DECK }]); await n.close();
};
cases['join at an invite'] = async b => {
  const x = await app(b), { p, got } = x; x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(x.lobby())); if (m.type === 'deck') { ws.send(JSON.stringify({ type: 'deckOk', name: m.name, cards: 100 })); ws.send(JSON.stringify(x.lobby({ deck: m.name }))); } });
  await act(p, 'join').click(); await p.waitForSelector('#olGList .ol-row'); await sleep(400);
  const hi = got.find(m => m.type === 'hello');
  eq('in with the room of the invite, proven', [hi.room, hi.friend, hi.name, hi.ask.length >= 32], ['W3XZ9T', 'PROOF.W3XZ9T', 'Hana', true]);
  eq('the invite is answered', x.did('answer')[0]?.[1], { id: id('A'), ok: true });
  eq('the deck of the drop-down goes in by itself: only "I\'m ready" is left', [got.find(m => m.type === 'deck')?.name, await p.locator('#olGReady').isDisabled()], ['Goblins at home', false]);
  eq('a friend has no "Add friend", but Block', [await p.locator('#olGList [data-act="addFriend"]').count(), await p.locator('#olGList [data-act="block"]').count()], [0, 1]);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'guest room 1920x1080.png') });
  x.clear(); await unfold(p, '.ol-rowmore'); await p.locator('#olGList [data-act="block"]').click(); await press(p, 'Block'); await sleep(500);
  eq('blocking the host: out of the room', [x.did('block')[0]?.[1].code, got.at(-1).type, await p.locator('#olGList').count()], [code('A'), 'leave', 0]);
  await x.close();
};
cases['the host is gone before the game, and invites again'] = async b => {
  const x = await app(b, { w: 1366, h: 768 }), { s, p, did } = x, L = (...a) => { const l = x.lobby(...a), me = l.seats.find(y => y.you); if (me) Object.assign(me, { deck: 'Goblins at home', ready: true }); return l; };
  x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(L())); }); await act(p, 'join').click(); await p.waitForSelector('#olGList .ol-row'); await sleep(300); const step = () => p.locator('#olGWhy').innerText();
  eq('ready: the host starts', await step(), 'You are ready. Ben starts the game.'); x.answers(ws => ws.close()); x.socks.at(-1).close(); await sleep(400);
  eq('the line to the host is gone: nobody "starts the game"', await step(), 'Connecting to Ben again…'); await sleep(7500);
  eq('... the title beside the long reason stays on one line', await p.evaluate(() => { const h = document.querySelector('#h-olg'); return h.getBoundingClientRect().height < 1.6 * parseFloat(getComputedStyle(h).fontSize); }), true);
  s.people = { playing: false, invites: [{ id: id('A'), name: 'Ben', code: 'W3XZ9U', free: 1, format: 'commander', at: 9 }], asks: [], knocks: [] }; s.F = { ...s.F, invites: s.people.invites }; const join = p.locator('#toasts .toast button', { hasText: 'Join' }); await join.waitFor({ timeout: 8000 }).catch(() => {});
  eq('Ben opens a new table and invites again: said here too', await join.count(), 1); x.clear(); x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(L())); }); await join.click({ timeout: 2000 }); await sleep(1500);
  eq('one click, no question, and in', [await p.locator('dialog[open]').count(), did('answer').length, x.got.filter(m => m.type === 'hello').at(-1).room], [0, 1, 'W3XZ9U']); await x.close();
};
cases['all open tables, and let in'] = async b => {
  const x = await app(b, { F: { ...FULL(), invites: [], asks: [], tables: TABLES, looked: true } }), { s, p, got, did } = x; await to(p, 'find'); await sleep(300);
  eq('looks while the page is open', did('look').at(-1)[1], { on: true });
  eq('the tables, a friend first, another format last; an older app has its own words', await p.locator('.fr-t').allTextContents().then(l => l.map(t => t.replace(/\s+/g, ' ').trim())), ['Pal FriendCasual decks4 players, 2 seats free Ask to join', 'ZoeAny deck3 players, 1 seat free Ask to join', 'Max PowerNo limits2 players, 1 seat free Ask to join', 'Bartholomew the GreatConstructed2 players, 1 seat free Ask to join']);
  await act(p, 'knock', 3).click(); await sleep(300); eq('asks at that table, back on the first page', [did('knock')[0][1], await p.locator('#frStage').count()], [{ table: 'table-bbbb' }, 1]);
  s.F = { ...s.F, knock: { table: 'table-bbbb', state: 'waiting', name: 'Bartholomew the Great', format: 'constructed', people: 2, free: 1 } }; await sleep(news);
  eq('says that it waits; no second table meanwhile', [/Asking Bartholomew the Great/.test(await p.locator('#frStage').textContent()), await p.locator('[data-act="knock"]').count()], [true, 0]);
  for (const [st, words] of [['no', /said no/], ['full', /full/], ['gone', /closed/], ['late', /didn't answer/], ['slow', /Wait a minute/], ['busy', /Too many people/]]) { s.F = { ...s.F, knock: { ...s.F.knock, state: st } }; await sleep(news); eq('words for ' + st, [words.test(await p.locator('.fr-knock').textContent()), await p.locator('.fr-t').count()], [true, 4]); }
  x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(x.lobby({}, { quick: true }))); });
  s.F = { ...s.F, knock: { table: 'table-bbbb', name: 'Bartholomew the Great', state: 'in', code: ROOM, pass: 'PASS'.repeat(6), host: code('Z') } }; await p.waitForSelector('#olGList .ol-row', { timeout: 6000 });
  const hi = got.find(m => m.type === 'hello'); eq('let in: goes in by itself, once, with the pass', [hi.room, hi.pass, got.filter(m => m.type === 'hello').length], [ROOM, 'PASS'.repeat(6), 1]);
  eq('only the ready phrases there', [await p.locator('#olGChat form').isVisible(), await p.locator('.ol-quick-note').isVisible()], [false, true]);
  await sleep(news); eq('still once', got.filter(m => m.type === 'hello').length, 1);
  x.clear(); await p.click('#olGLeave'); await press(p, 'Leave'); await sleep(news); eq('left: the seat is given back, and not taken again', [did('unknock').length, got.filter(m => m.type === 'hello').length], [1, 1]);
  await to(p, 'friends'); await to(p, 'host'); await sleep(200); eq('away from the page: looks no more', did('look').at(-1)[1].on, false);
  await x.close();
};
cases['the door of my table'] = async b => {
  const room = { open: true, bracket: 2, format: 'commander', seats: [{ kind: 'friend' }, { kind: 'friend' }, { kind: 'ai' }] };
  const x = await app(b, { room, F: { ...FULL(), knocks: [person('K', 'Kim')], tableSays: 'listed' }, state: { 'app.online': JSON.stringify({ name: 'Hana', deck: 'file:' + DECK, seats: ['friend', 'friend', 'ai'], format: 'commander', online: true }) } }), { s, p, did } = x;
  s.door = [{ id: 'link-123456789012', name: 'Web Guy' }]; s.guests = [{ id: 'g1', name: 'Nice Stranger', stranger: true, friend: code('N'), deck: 'Own deck', ready: false }]; await sleep(news);
  eq('who asks', await p.locator('#olDoor .ol-who').allTextContents(), ['Kim', 'Web Guy']);
  eq('somebody from a browser can only be let in or not', await p.locator('#olDoor .ol-row').nth(1).locator('button').allTextContents().then(l => l.map(t => t.trim())), ['Let in', 'No']);
  eq('the list has it', await p.locator('#olWhoNote').textContent(), 'On the open list · Bracket 2, like a precon');
  if (SHOTS) for (const [w, h] of [[2560, 1440], [1920, 1080], [1280, 720]]) { await p.setViewportSize({ width: w, height: h }); await sleep(250); eq(`${w}x${h}: the door fits`, await misfits(p), []); await p.screenshot({ path: path.join(SHOTS, `door ${w}x${h}.png`) }); }
  x.clear(); await act(p, 'letIn').click(); await sleep(150); await act(p, 'letNo', 1).click(); await sleep(150); eq('let in, no', did('let').map(y => y[1]), [{ id: id('K'), ok: true }, { id: 'link-123456789012', ok: false }]);
  await unfold(p, '.ol-rowmore, #olTableOpts'); await p.locator('#olList [data-act="addFriend"]').click(); await sleep(150); eq('add friend at the table', did('add')[0]?.[1], { code: code('N'), name: 'Nice Stranger' });
  await p.locator('#olList [data-act="block"]').click(); await press(p, 'Block'); eq('block at the table names the seat', did('block')[0]?.[1], { guest: 'g1' });
  await p.click('[data-wopen="0"]'); await sleep(300); eq('friends only again: the same table', did('HOST').map(y => [y[1].open, y[1].bracket, 'seats' in y[1]]), [[false, 2, false]]);   // (the seats stay as they are)
  eq('and the free chat is back', await p.locator('#olChat form').isVisible(), true);
  await x.close();
};
cases['a seat more'] = async b => {
  const x = await app(b, { F: EMPTY() }), { p, s, did } = x;
  await people(p, 3); await act(p, 'openMine').click(); await p.waitForSelector('#olList .ol-row');
  eq('a seat more, quietly', [await p.locator('#olMoreBtn').textContent().then(t => t.trim()), await p.locator('#olMoreBtn').getAttribute('class'), await p.locator('#olAway2').textContent()], ['Add a seat', 'btn sm', '']);
  s.guests = [{ id: 'g1', name: 'Ben' }, { id: 'g2', name: 'Cat' }]; s.more = { turnedAway: 'Xen' }; await sleep(news + 1200);
  eq('full, and somebody stands outside', [await p.locator('#olMoreBtn').textContent().then(t => t.trim()), await p.locator('#olMoreBtn').getAttribute('class'), await p.locator('#olAway2').textContent()], ['A seat for Xen', 'btn sm primary', 'Xen wants to come in, but every seat is taken.']);
  eq('fits', await misfits(p), []); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'one more seat.png') });
  x.clear(); s.more = {}; await p.click('#olMoreBtn'); await sleep(400);
  eq('one click: the same table with one seat more', [did('HOST', 'SEAT').map(y => y[1]), await p.locator('#olList .ol-row').count(), await p.locator('#olMoreBtn').textContent().then(t => t.trim())], [[{ add: true, kind: 'friend' }], 4, 'Add a seat']);
  await x.close();
};
cases['one line says what is next, one button is gold'] = async b => {
  const x = await app(b, { F: EMPTY() }), { p, s } = x; await p.context().grantPermissions(['clipboard-read', 'clipboard-write']);
  const step = () => p.locator('#olStep').textContent(), gold = () => p.evaluate(() => [...document.querySelectorAll('#olBody .btn.primary')].filter(e => e.checkVisibility()).map(e => e.textContent.trim())), start = () => p.locator('#olStart').textContent().then(t => t.trim());
  s.online = 'connecting'; await people(p, 3); await act(p, 'openMine').click(); await p.waitForSelector('#olList .ol-row'); eq('no link yet', [await step(), await gold()], ['Making your link…', []]);
  s.online = 'ready'; await sleep(news); eq('the link is copied by itself, and it says so', [await step(), await gold(), await p.evaluate(() => navigator.clipboard.readText())], ['Link copied. Send it to your friends.', ['Copy again'], 'https://relay.example/' + ROOM]);
  eq('an empty seat: an AI, in words', [await start(), await p.locator('#olStartNote').textContent()], ['Start: 2 AIs', 'AIs take the 2 free seats.']);
  eq('nobody there: no chat, the rest is folded', [await p.locator('#olChatBox').isVisible(), await p.locator('#olCode').isVisible(), await p.locator('#olHouseLive').isVisible()], [false, false, false]);
  s.guests = [{ id: 'g1', name: 'Pia' }]; await sleep(news); eq('somebody comes', [await step(), await gold()], ['Pia is here and choosing a deck.', []]);
  s.guests = [{ id: 'g1', name: 'Pia', deck: 'Elves' }, { id: 'g2', name: 'Ben', deck: 'Goblins' }]; await sleep(news); eq('two with a deck', [await step(), await start()], ['Pia and Ben have a deck. Waiting for "I\'m ready".', 'Start: 2 friends']);
  s.guests = [{ id: 'g1', name: 'Pia', deck: 'Elves', ready: true }]; await sleep(news); eq('ready, and a seat is free', [await step(), await gold(), await start()], ['Pia is ready. Start, or wait for one more.', ['Start: 1 friend, 1 AI'], 'Start: 1 friend, 1 AI']);
  s.guests = [{ id: 'g1', name: 'Pia', deck: 'Elves', ready: true, friend: code('N') }, { id: 'g2', name: 'Ben', deck: 'Goblins', ready: true }]; await sleep(news); eq('all ready', [await step(), await gold(), await p.locator('#olLink .btn').count()], ['Everybody is ready. Start the game.', ['Start: 2 friends'], 0]);
  eq('no line about friends before a game', await p.locator('.fr-add').count(), 0);
  s.more = { started: true }; await sleep(news); eq('the game is on', [await step(), await gold()], ['The game is on.', ['Back to the game']]);
  s.more = {}; await sleep(news); eq('after it: one line for who is new', await p.locator('#olAdd').textContent().then(t => t.trim()), 'Add Pia as a friend');
  x.clear(); await p.locator('#olAdd .btn').click(); await sleep(150); eq('one click', x.did('add')[0]?.[1], { code: code('N'), name: 'Pia' });
  await x.close();
};
cases['the link when copying or the online rooms fail'] = async b => {
  const x = await app(b, { F: EMPTY() }), { p, s } = x; await p.evaluate(() => { Object.defineProperty(navigator, 'clipboard', { value: { writeText: () => Promise.reject(new Error('no')) } }); });
  await act(p, 'openMine').click(); await p.waitForSelector('#olLink .btn'); await sleep(300); eq('the button is right there', [await p.locator('#olStep').textContent(), await p.locator('#olLink .btn').first().textContent()], ['Copy this link and send it to your friend.', 'Copy the link']);
  await p.locator('#olLink .btn').first().click(); await sleep(200); eq('no way to copy: the link is marked', [await p.evaluate(() => String(getSelection())), /Press (Ctrl|Cmd)\+C/.test((await toasts(p)).at(-1))], ['https://relay.example/' + ROOM, true]);
  s.online = 'error'; s.more = { lan: { enabled: true, invite: '192.168.1.20:7780/' + ROOM, link: 'http://192.168.1.20:7780/r/' + ROOM, addresses: [] } }; await sleep(news);
  eq('no online rooms: the way that works opens by itself', [await p.locator('#olStep').textContent(), await p.locator('#olWhere code').first().isVisible(), await p.locator('#olLink .btn').count()], ["The online rooms can't be reached right now. A friend on the same Wi-Fi can join with the address below.", true, 0]); eq('fits', await misfits(p), []); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'room without online.png') });
  s.online = 'ready'; await sleep(news); eq('they are back: folded again', [await p.locator('#olCode').isVisible(), await p.locator('#olLink .btn').first().isVisible()], [false, true]);
  await x.close();
};
cases['the first page'] = async b => {
  const x = await app(b, { F: EMPTY(), state: { 'app.online': '{}' } }), { p, did } = x, gold = () => p.evaluate(() => [...document.querySelectorAll('#olBody .btn.primary')].filter(e => e.checkVisibility()).map(e => e.textContent.trim()));
  eq('two choices and a box; no tabs, no codes, no empty list, no Discord', [await p.locator('#frStage h2').allTextContents(), await p.locator('.fr-paste label').textContent(), await p.locator('#frCode').isVisible(), await p.locator('#frMain').textContent(), await p.locator('#olSettings').isVisible(), /Discord/.test(await p.locator('#olBody').innerText())], [['Play with friends', 'Host a game', 'Join a game'], 'Got a link?', false, '', false, false]);
  eq('two gold buttons, my deck is there', [await gold(), await p.locator('#frDeck').inputValue()], [['Make a link', 'Host a game'], 'file:' + DECK]);
  await unfold(p, '#frMore'); eq('everything else behind one line', [await p.locator('#frMore b').allTextContents(), await misfits(p)], [['Friends list', 'All open tables', 'Set up a table', 'Codes and Wi-Fi'], []]);
  await act(p, 'openMine').click(); await sleep(200); eq('no name: says what to do, right there', [did('HOST').length, (await p.locator('#frErr').textContent()).trim(), await p.evaluate(() => document.activeElement.id)], [0, 'Type your name first, so the others know who you are.', 'frName']);
  await p.fill('#frName', 'Pia'); await p.fill('#frLink', 'not a link'); await p.click('[data-act="useLink"]'); await sleep(300); eq('no link and no code: the reason, beside the box', [await p.locator('#frLink').inputValue(), /This is not a link or a room code/.test(await p.locator('#frLinkErr').textContent())], ['not a link', true]);
  await p.context().grantPermissions(['clipboard-read', 'clipboard-write']); const paste = async t => { await p.evaluate(t => navigator.clipboard.writeText(t), t); await p.focus('#frLink'); await p.keyboard.press('Control+V'); };
  x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(x.lobby())); if (m.type === 'deck') { ws.send(JSON.stringify({ type: 'deckOk', name: m.name, cards: 100 })); ws.send(JSON.stringify(x.lobby({ deck: m.name }))); } });
  await p.fill('#frLink', ''); await paste(ROOM.slice(0, 3)); await sleep(300); eq('half a code waits', await p.locator('#frLink').inputValue(), ROOM.slice(0, 3)); await p.fill('#frLink', '');
  await paste('https://relay.example/' + ROOM); await p.waitForSelector('#olGList .ol-row'); await sleep(400); eq('with a link: in, with the deck, only "I\'m ready" is left', [x.got.find(m => m.type === 'deck')?.name, await gold(), await p.locator('#olGWhy').textContent()], ['Goblins at home', ["I'm ready"], "Press I'm ready when you like this deck."]);
  await x.close();
};
cases['the last deck is deleted by now'] = async b => {
  const x = await app(b, { F: EMPTY(), state: { 'app.online': '{"name":"Pia","deck":"file:Gone.txt","guestDeck":"file:Gone.txt"}' } }), { p, got } = x; x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(x.lobby())); });
  await to(p, 'join'); await p.fill('#olJCode', ROOM); await p.click('#olJoin'); await p.waitForSelector('#olGList .ol-row'); await sleep(700);
  eq('an own deck goes in, no ready-made one', got.filter(m => m.type === 'deck').map(m => m.name || m.precon), ['Goblins at home']); await x.close();
};
cases['choosing a deck is enough'] = async b => {
  const x = await app(b, { F: EMPTY() }), { p, got } = x; x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(x.lobby())); if (m.type === 'deck') { ws.send(JSON.stringify({ type: 'deckOk', name: 'Goblins at home', cards: 100 })); ws.send(JSON.stringify(x.lobby({ deck: 'Goblins at home' }))); } });
  await to(p, 'join'); await p.fill('#olJCode', ROOM); await p.click('#olJoin'); await p.waitForSelector('#olGList .ol-row');
  await sleep(500); eq('the deck is in by itself', [got.filter(m => m.type === 'deck').map(m => m.name), await p.locator('#olGReady').isDisabled(), await p.locator('#olGSend').isVisible()], [['Goblins at home'], false, false]); got.length = 0;
  await p.selectOption('#olGDeck', 'precon:Gold Rush'); await sleep(900);
  eq('chosen = sent, once', [got.filter(m => m.type === 'deck').map(m => m.precon), await p.locator('#olGReady').isDisabled()], [['Gold Rush'], false]);
  await p.click('#olGLeave'); await press(p, 'Leave'); await p.waitForSelector('#olJCode'); got.length = 0; await p.fill('#olJCode', ROOM); await p.click('#olJoin'); await p.waitForSelector('#olGList .ol-row'); await sleep(700);
  eq('the next time it goes in by itself', got.filter(m => m.type === 'deck').map(m => m.precon), ['Gold Rush']);
  await x.close();
};
cases['a deck from pictures, or a pasted list'] = async b => {
  for (const [w, h] of [[1366, 768], [390, 844]]) {
    const x = await app(b, { F: EMPTY() }), { p, got } = x, shot = n => process.env.SHOTS && p.screenshot({ path: path.join(process.env.SHOTS, `${n}-${w}.png`) }), decks = () => got.filter(m => m.type === 'deck');
    let ask = true;
    x.answers((ws, m) => {
      if (m.type === 'hello') ws.send(JSON.stringify(x.lobby()));
      if (m.type !== 'deck') return;
      if (m.text && /Ask me/.test(m.text) && !m.commanders?.length) { ws.send(JSON.stringify({ type: 'deckError', text: 'no commander', commanders: ['Krenko, Mob Boss', 'Ask me'] })); return; }
      const n = m.precon || m.name; ws.send(JSON.stringify({ type: 'deckOk', name: n, cards: 100 })); ws.send(JSON.stringify(x.lobby({ deck: n })));
    });
    await p.setViewportSize({ width: w, height: h });
    await to(p, 'join'); await p.fill('#olJCode', ROOM); await shot('app-join'); await p.click('#olJoin'); await p.waitForSelector('#olGList .ol-row'); await sleep(500); await shot('app-deck'); got.length = 0;
    await p.click('#olGPics'); await sleep(500);
    eq('my decks as cards, the chosen one marked', [await p.locator('.dk-grid .dtile').count() > 0, await p.locator('.dk-grid .dtile.sel').count(), await p.locator('[data-k="mine"]').getAttribute('aria-pressed')], [true, 1, 'true']); await shot('app-deck-pictures');
    await p.click('[data-k="pre"]'); await p.fill('.dk-dlg input', 'gold'); eq('the ready-made ones, with a search', await p.locator('.dk-grid .dtile-name').allInnerTexts(), ['Gold Rush']);
    await p.locator('.dk-grid .dtile-main').click(); await sleep(500); eq('one click: sent, and the line above says it', [decks().map(m => m.precon), await p.locator('#olGDeck').inputValue(), await p.locator('.dk-dlg').count()], [['Gold Rush'], 'precon:Gold Rush', 0]); got.length = 0;
    await p.click('#olGPaste'); await p.click('[data-use]'); eq('nothing pasted: said', await p.locator('.dk-dlg [data-say]').innerText(), 'Paste a deck list first.');
    await p.fill('.dk-dlg textarea', 'https://moxfield.com/decks/abc'); await p.click('[data-use]'); eq('a link is no list', /^That is a link/.test(await p.locator('.dk-dlg [data-say]').innerText()), true);
    await p.fill('.dk-dlg textarea', '1 Krenko, Mob Boss\n99 Ask me'); await shot('app-deck-paste'); await p.click('[data-use]'); await sleep(300);
    eq('the box says what is played', await p.locator('#olGDeck option:checked').innerText(), 'The list you pasted');
    eq('no commander named: asked', [decks().length, await p.locator('#olGDeckNote [data-cmd]').allInnerTexts(), await p.locator('#olGWhy').innerText()], [1, ['Krenko, Mob Boss', 'Ask me'], 'Which card is your commander?']);
    await p.locator('#olGDeckNote [data-cmd]').first().click(); await sleep(300); eq('and sent with it', [decks()[1].commanders, decks()[1].text === decks()[0].text, await p.locator('#olGReady').isEnabled()], [['Krenko, Mob Boss'], true, true]);
    eq('fits', await p.evaluate(() => document.scrollingElement.scrollWidth > innerWidth), false);
    await x.close();
  }
};
cases['a link while I host'] = async b => {
  const x = await app(b, { F: EMPTY() }), { p, did } = x; await act(p, 'openMine').click(); await p.waitForSelector('#olList .ol-row'); x.clear();
  await go(p, '#/home'); await go(p, '#/online?join=W3XZ9T'); await sleep(500);
  eq('asked, not left standing', /close your own table to join the other game/i.test(await p.locator('dialog[open]').textContent()), true);
  await press(p, 'Close it and go'); await p.waitForSelector('#olJCode'); eq('the code is there', [did('STOP').length, await p.locator('#olJCode').inputValue()], [1, 'W3XZ9T']);
  await x.close();
};
cases['the seats, before there is a room'] = async b => {
  const x = await app(b, { F: EMPTY(), state: { 'app.online': JSON.stringify({ name: 'Hana', deck: 'file:' + DECK, seats: ['friend', 'ai'], aiDecks: ['', 'file:deleted.txt'] }) } }), { p, did } = x, row = i => p.locator('#olSeats .ol-row').nth(i), note = () => p.locator('#olSeatNote').textContent();
  await to(p, 'host'); await p.waitForSelector('#olSeats .ol-row'); eq('as the last time; a deck that is gone: a random one', [await note(), await row(2).locator('.ol-aideck').inputValue()], ['3 players: 1 friend, 1 AI', '']);
  await p.click('[data-size="4"]'); eq('4: one free seat more, the AI stays', [await note(), await row(2).locator('.ol-aideck').count()], ['4 players: 2 friends, 1 AI', 1]);
  await row(1).locator('[data-do="ai"]').click(); await row(1).locator('.ol-aideck').selectOption('precon:Gold Rush'); await row(1).locator('.ol-style').selectOption('Reckless');
  eq('two AIs have two names', await Promise.all([1, 2].map(i => row(i).locator('.ol-who').textContent())), ['Bram · AI', 'Aria · AI']); eq('a word anybody knows', await row(1).locator('.ol-style option:checked').textContent(), 'Aggressive');
  await p.click('#olAddSeat'); await p.click('#olAddSeat'); eq('six at most', [await p.locator('#olSeats .ol-row').count(), await p.locator('#olAddSeat').isDisabled()], [6, true]); await row(5).locator('[data-do="remove"]').click(); await row(4).locator('[data-do="remove"]').click();
  await p.click('#olOpen'); await p.waitForSelector('#olList .ol-row'); eq('that is what opens', did('HOST')[0][1].seats, [{ kind: 'ai', deck: { precon: 'Gold Rush' }, style: 'Reckless' }, { kind: 'ai', deck: { random: true }, style: '' }, { kind: 'friend' }]);
  eq('the same table in the room', [await p.locator('#olCount').textContent(), await p.locator('#olList .ol-aideck').first().inputValue(), await p.locator('#olList .ol-style').first().inputValue()], ['4 players: 2 AIs, 1 free', 'precon:Gold Rush', 'Reckless']);
  await x.close(); const y = await app(b, { F: EMPTY() }); await to(y.p, 'host'); await y.p.click('[data-size="2"]'); await y.p.locator('#olSeats [data-do="ai"]').click(); await y.p.click('#olOpen'); await sleep(200); eq('only AIs: says where that is', [/use Play/.test(await y.p.locator('#olHostErr').textContent()), y.did('HOST').length], [true, 0]); await y.close();
};
for (const phone of [false, true]) cases[(phone ? 'phone: ' : '') + 'the seats of the open room'] = async b => {
  const x = await app(b, { F: EMPTY(), phone, ...(phone ? { w: 390, h: 844 } : { w: 1366, h: 700 }) }), { p, s, did } = x, row = i => p.locator('#olList .ol-row').nth(i), seat = i => s.room.seats[i].sid, sent = () => { const l = did('SEAT').map(y => y[1]); x.clear(); return l; }, at = phone ? 'phone: ' : '';
  const step = () => p.locator('#olStep').textContent(), fits = async what => { eq(at + what + ': fits', await misfits(p), []); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `seats ${what}${phone ? ' phone' : ''}.png`) }); if (!phone) eq(what + ': no scrolling at 1366x700', await p.evaluate(() => { const m = document.querySelector('#main'); return m.scrollHeight - m.clientHeight <= 2; }), true); };
  await people(p, 4); await act(p, 'openMine').click(); await p.waitForSelector('#olList .ol-row'); await sleep(news); x.clear(); await fits('open');
  await row(3).locator('[data-do="ai"]').click(); await sleep(300); eq(at + 'an open seat to an AI: one click, the menu is next', [sent(), await p.evaluate(() => document.activeElement.className)], [[{ sid: seat(2), kind: 'ai' }], 'ol-pick ol-aideck']);
  await row(3).locator('.ol-aideck').selectOption('precon:Gold Rush'); await sleep(200); await row(3).locator('.ol-style').selectOption('Cautious'); await sleep(200); eq(at + 'its deck and how it plays', sent(), [{ sid: seat(2), deck: { precon: 'Gold Rush' } }, { sid: seat(2), style: 'Cautious' }]);
  s.guests = [{ id: 'g1', name: 'Sam', deck: 'Elves', ready: true }, { id: 'g2', name: 'Pia', phone: true, deck: 'Goblins with a rather long name', commander: 'Asmoranomardicadaistinaculdacar', ready: true }]; await sleep(news); eq(at + 'all here', [await p.locator('#olCount').textContent(), await p.locator('#olStart').textContent().then(t => t.trim().replace(/\s+/g, ' '))], ['4 players: 2 friends, 1 AI', 'Start: 2 friends, 1 AI']); eq(at + 'the host sees who is on a phone', await Promise.all([1, 2].map(i => row(i).getByText('On a phone').count())), [0, 1]); await fits('everybody ready');
  await row(1).locator('[data-do="ai"]').click(); eq(at + 'a seat somebody sits in: asks first', [/Let an AI play instead of Sam/.test(await p.locator('dialog[open]').textContent()), sent()], [true, []]); await press(p, 'Cancel'); await sleep(200); eq(at + 'no: nothing', sent(), []);
  await row(1).locator('[data-do="ai"]').click(); await press(p, 'Let an AI play'); await sleep(200); eq(at + 'yes: it says who', sent()[0], { sid: seat(0), kind: 'ai', instead: 'g1' });
  seatChange(s.room, { sid: seat(0), kind: 'friend' }); s.guests = [null, s.guests[1]]; s.gone = [{ left: 'Sam', how: 'left' }]; await sleep(news);
  eq(at + 'he left: the same words in the row and on top, two choices', [await row(1).locator('.ol-who').textContent(), await step(), await row(1).locator('button').allTextContents()], ['Sam left', 'Sam left. Choose what happens to the seat.', ['Let an AI play', 'Keep the seat open']]); await fits('left');
  await row(1).locator('[data-do="keep"]').click(); await sleep(200); eq(at + 'keep it', sent(), [{ sid: seat(0), keep: true, gone: true }]);
  s.gone = [{ left: 'Sam', how: 'removed' }]; await sleep(news); eq(at + 'removed by me', [await row(1).locator('.ol-who').textContent(), await step()], ['You removed Sam', 'You removed Sam. Choose what happens to the seat.']);
  s.gone = null; s.guests = [{ id: 'g1', name: 'Sam', deck: 'Elves', connected: false, away: 9 }, s.guests[1]]; await sleep(news);
  eq(at + 'closed the page: counts as free', [await row(1).locator('.ol-who').textContent(), await step(), await p.locator('#olCount').textContent()], ['Sam is gone', 'Sam is gone. Choose what happens to the seat.', '4 players: 1 friend, 1 AI, 1 free']); await fits('gone');
  s.onSeat = q => q.gone ? 'Sam is back already.' : ''; await row(1).locator('[data-do="ai"]').click(); await sleep(200); eq(at + 'back in the same moment: he stays, and it is said', [sent(), (await toasts(p)).at(-1)], [[{ sid: seat(0), kind: 'ai', instead: 'g1', gone: true }], 'Sam is back already.']);
  s.onSeat = null; await row(1).locator('[data-do="ai"]').click(); await sleep(200); s.guests = [null, s.guests[1]]; s.door = [{ id: 'link-1', name: 'Sam', seat: seat(0) }]; await sleep(news);
  eq(at + 'he comes back, an AI has the seat: asked in that row, not at the door', [await row(1).locator('.ol-again').textContent(), await p.locator('#olDoor .ol-row').count(), await step()], ['Sam is back and asks for this seat.Give it backLet the AI play on', 0, 'Sam is back. An AI has the seat.']); await fits('back');
  x.clear(); await row(1).locator('[data-do="back"]').click(); await sleep(200); eq(at + 'one click gives it back', did('let').map(y => y[1]), [{ id: 'link-1', ok: true }]); await sleep(300); await row(1).locator('[data-do="noback"]').click(); await sleep(200); eq(at + 'or not', did('let').at(-1)[1], { id: 'link-1', ok: false });
  s.door = []; s.room.seats[2].deck = { offered: 'gone' }; await sleep(news); eq(at + 'a deck a friend offered stays in the menu when he has gone', await row(3).locator('.ol-aideck').inputValue(), 'offer:gone');
  x.clear(); await row(3).locator('[data-do="remove"]').click(); await sleep(200); eq(at + 'a seat less', [sent(), await p.locator('#olList .ol-row').count()], [[{ sid: 's2', remove: true, gone: true }], 3]);
  await unfold(p, '#olTableOpts'); await p.click('#olAiHard [data-ai="strong"]'); await sleep(200); eq(at + 'how good the AI is, for all of them; the seats are not sent', did('HOST').map(y => [y[1].strongAi, 'seats' in y[1]]), [[true, false]]);
  await x.close();
};
cases['host setup'] = async b => {
  const x = await app(b, { F: EMPTY() }), { p, did } = x; await to(p, 'host'); await p.waitForSelector('#olSeats .ol-row');
  eq('friends only, to begin with', [await p.locator('[data-open][aria-pressed="true"]').textContent(), await p.locator('#olAnyone').isVisible()], ['Friends only', false]);
  await p.click('[data-size="2"]'); eq('1 against 1', await p.locator('#olSeats .ol-row').count(), 2);
  await p.click('[data-open="1"]'); await p.click('[data-hbr="4"]'); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'host setup anyone 1920x1080.png') });
  eq('fits', await misfits(p), []); await p.click('#olOpen'); await sleep(300); eq('opened for anyone', did('HOST').map(y => [y[1].open, y[1].bracket, y[1].seats, y[1].online]), [[true, 4, [{ kind: 'friend' }], true]]);
  await x.close();
};
cases['look for players'] = async b => {
  const on = { where: 'find-a-game', talk: true }, x = await app(b, { F: { ...EMPTY(), tableSays: 'listed' } }), { s, p, did } = x;
  await to(p, 'host'); await p.click('[data-open="1"]'); await sleep(news); eq('a relay without a channel: nothing of it', await p.locator('#olSeekSet').isVisible(), false);
  s.F = { ...s.F, seek: { ...on, on: false } }; await sleep(news);
  eq('offered, never by itself, and said what and where', [await p.locator('[data-seekon]').isChecked(), /your name, the free seats and a link.*#find-a-game on the Proliferate Discord/.test(await p.locator('#olSeekSet').textContent()), await p.locator('[data-min]').count()], [false, true, 0]);
  await p.check('[data-seekon]'); eq('ten minutes, no voice', [await p.locator('[data-min][aria-pressed="true"]').textContent(), await p.locator('[data-seektalk]').isChecked()], ['10 minutes', false]);
  await p.click('[data-min="5"]'); await p.check('[data-seektalk]'); await p.click('[data-size="2"]'); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'seek setup.png') });
  eq('fits', await misfits(p), []); await p.click('#olOpen'); await sleep(300); eq('goes out with the table', did('HOST')[0][1].seek, { on: true, minutes: 5, talk: true });
  s.F = { ...s.F, seek: { ...on, on: true, up: false, left: 300000 } }; await sleep(news); eq('on its way', /Putting your message on Discord/.test(await p.locator('#olSeek').textContent()), true);
  s.F = { ...s.F, seek: { ...on, on: true, up: true, left: 299000 } }; await sleep(news); eq('for how long', /5 minutes left/.test(await p.locator('#olSeek').textContent()), true); eq('fits', await misfits(p), []);
  x.clear(); await act(p, 'seekStop').click(); await sleep(150); eq('stop', did('seek')[0][1], { on: false });
  for (const [why, words] of [['time', /Time is up/], ['removed', /taken away on Discord/], ['discord', /doesn't answer/], ['many', /internet address/], ['gone', /connection was away/]]) { s.F = { ...s.F, seek: { ...on, on: false, why, wait: 0 } }; await sleep(news); eq('words for ' + why, words.test(await p.locator('#olSeek').textContent()), true); }
  x.clear(); await act(p, 'seek').click(); await sleep(150); eq('look again, with the last choice', did('seek')[0][1], { on: true, minutes: 5, talk: true });
  await unfold(p, '#olTableOpts'); await p.click('[data-wopen="0"]'); await sleep(400); eq('a table for friends: nothing of it', await p.locator('#olSeek').isVisible(), false); await x.close();
};
cases['a link from Discord in the app'] = async b => {
  const T = 'ABCDEFGHJKLM2345', x = await app(b, { F: EMPTY(), hash: '#/online?table=' + T }), { s, p, did } = x; await sleep(300);
  eq('the first page, and what is it with this link', [await p.locator('#frStage h2').count(), did('peek')[0][1], did('knock').length], [3, { table: T }, 0]);
  s.F = { ...s.F, link: { table: T, known: true, open: true, name: 'Zoe <b>', format: 'commander', power: 1, people: 4, free: 2, talk: true } }; await sleep(news);
  eq('who is looking', (await p.locator('.fr-link > div').textContent()).trim(), 'Zoe <b> is hosting a gameCasual decks · 4 people · 2 of 4 seats open · they talk on Discord'); eq('fits', await misfits(p), []); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'link in the app.png') });
  await p.locator('.fr-link [data-act="knock"]').click(); await sleep(150); eq('asks when the person says so', did('knock')[0][1], { table: T, deck: { file: DECK } });
  s.F = { ...s.F, link: { table: T, known: true, open: false } }; await sleep(news); eq('too late: said', /not looking for players any more/.test(await p.locator('.fr-link').textContent()), true);
  await to(p, 'join'); await p.fill('#olJCode', 'https://relay.example.org/t/' + T); x.clear(); await p.click('#olJoin'); await sleep(300); eq('pasted under Join: the same', did('peek')[0]?.[1], { table: T });
  await p.fill('#frLink', 'https://relay.example.org/t/' + T); x.clear(); await act(p, 'useLink').click(); await sleep(300); eq('and in the box of the first page', did('peek')[0]?.[1], { table: T });
  await x.close();
};
cases['when the line is not there'] = async b => {
  for (const [st, words] of [['old', /not switched on/], ['full', /Too many people/], ['error', /can't be reached/], ['elsewhere', /another Proliferate/], ['connecting', /Connecting/]]) {
    const x = await app(b, { F: { ...EMPTY(), status: st } }); const first = await x.p.locator('#frMain').textContent(); await to(x.p, 'people'); eq(`${st}: words, and it fits`, [words.test(await x.p.locator('#frMain').textContent()), st === 'connecting' || words.test(first), await misfits(x.p)], [true, true, []]);
    if (st === 'elsewhere') { x.clear(); await act(x.p, 'here').click(); await sleep(150); eq('use it here', x.did('open')[0]?.[1].here, true); } await x.close();
  }
  const x = await app(b, { relay: '' }); eq('no online rooms: Set up a table first, the first page says why', await x.p.locator('#olSeats').count(), 1);
  await to(x.p, 'friends'); eq('why', /needs the online rooms/.test(await x.p.locator('#olBody').textContent()), true); eq('nothing asked', x.did('open', 'look').length, 0); await x.close();
};
cases['the menu leads to the first page'] = async b => {
  const x = await app(b), { p } = x; await to(p, 'people'); await p.waitForSelector('#frCode'); await p.click('.nav-item[data-route="online"]'); await sleep(300);
  eq('Friends list, then Play with friends in the menu: its first page', [await p.locator('#frStage').count(), await p.locator('.ol-head-back').count()], [1, 0]);
  await p.click('.nav-item[data-route="online"]'); await sleep(300); eq('... and there it stays', await p.locator('#frStage').count(), 1); await go(p, '#/home'); await p.click('.nav-item[data-route="online"]'); await p.waitForSelector('#frStage'); await x.close();
};
cases['on the other pages'] = async b => {
  const x = await app(b, { hash: '' }), { s, p, did } = x; s.people = { playing: false, invites: [{ id: id('A'), name: 'Ben', code: 'W3XZ9T', free: 1, format: 'commander', at: 5 }], asks: [], knocks: [] }; await sleep(5600);
  eq('an invite is said once, with a button, and stands at the menu', [(await toasts(p)).filter(t => /invites you/.test(t)), await p.locator('.nav-item[data-route="online"] .fr-badge').textContent()], [['Ben invites you: Commander, 1 seat free'], '1']);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'invite on Home 1920x1080.png') });
  s.people.invites.push({ id: id('B'), name: 'Olga', code: 'W3XZ9U', free: 2, format: 'commander', bracket: 3, at: 6 }); await p.locator('.toast', { hasText: 'Olga invites you: Bracket 3, 2 seats free' }).locator('button', { hasText: 'No thanks' }).click({ timeout: 8000 }); await sleep(500); eq('or no thanks, from there', did('answer').map(y => y[1]), [{ id: id('B'), ok: false }]); s.people.invites.pop();
  x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(x.lobby())); }); await p.locator('.toast button', { hasText: 'Join' }).click(); await p.waitForSelector('#olGList .ol-row', { timeout: 8000 });
  eq('Join goes straight to the table', x.got.find(m => m.type === 'hello').room, 'W3XZ9T');
  s.people = { playing: false, invites: [], asks: [], knocks: [] }; await sleep(5200); eq('nothing new: no number', await p.locator('.nav-item .fr-badge').count(), 0); await x.close();
};
cases['an invite while another window is in front'] = async b => {
  // the app is open behind another window: an invite is heard once and stands in the window's title; a friend request only there; nobody misses the message, however long they are away
  const y = await app(b, { hash: '' }), q = y.p, away = on => q.evaluate(on => { window.__away = on; Object.defineProperty(document, 'hidden', { configurable: true, get: () => window.__away }); document.dispatchEvent(new Event('visibilitychange')); }, on), title = () => q.title(), inv = at => ({ playing: false, invites: [{ id: id('A'), name: 'Ben', code: 'W3XZ9T', free: 1, format: 'commander', at }], asks: [], knocks: [] });
  const heard = await q.evaluateHandle(async () => { const { parts } = await import('./common/awaynote.js'), h = []; parts.play = () => h.push(document.title); return h; }), sounds = () => heard.evaluate(h => h.length), clean = await title();
  y.s.people = { playing: false, invites: [], asks: [], knocks: [] }; await sleep(5200); await away(true); y.s.people = { ...y.s.people, asks: [{ id: id('F'), name: 'Kim' }] }; await sleep(5200); eq('away, a friend request: the title, no sound', [await title(), await sounds()], ['Kim wants to be your friend · Proliferate', 0]);
  y.s.people = inv(5); await sleep(5200); eq('away, an invite: the title and one sound', [await title(), await sounds()], ['Ben invites you to a game · Proliferate', 1]);
  y.s.people = { ...inv(5), invites: [] }; await sleep(5200); y.s.people = inv(6); await sleep(22000); eq('invited again right away: no second sound', await sounds(), 1);
  await away(false); await sleep(300); eq('back after a while: the title is its own again, and the invite is still there to press', [await title(), await q.locator('#toasts .toast button', { hasText: 'Join' }).count() > 0], [clean, true]); await y.close();
};
cases['the browser page at an open table'] = async b => {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone: true }); let ws0;
  await ctx.addInitScript(() => localStorage.setItem('join.way', 'browser'));   // (they chose the browser before: common/ownapp.js)
  await ctx.route(/\/r\/[A-Z0-9]{6}$/, r => r.fulfill({ body: fs.readFileSync(path.join(WEB, 'app/join.html')), contentType: 'text/html' }));
  await ctx.routeWebSocket(/\/r\/[A-Z0-9]{6}$/, ws => { ws0 = ws; ws.onMessage(t => { if (JSON.parse(t).type === 'hello') ws.send('{"type":"waiting","text":"The host is asked whether you may join."}'); }); });
  await p.goto(`${ORIGIN}/r/${ROOM}`); await p.fill('#name', 'Gus'); await p.click('#go'); await p.waitForSelector('#door:not([hidden])'); await sleep(200);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'browser waits phone.png') });
  eq('waits, with words', [await p.locator('#lobby').isVisible(), /host is asked/.test(await p.locator('#door').textContent())], [false, true]);
  ws0.send('{"type":"waiting","text":"Every seat is taken right now."}'); await sleep(150); eq('somebody else got the seat: said', await p.locator('#doorWhat').textContent(), 'Every seat is taken right now.');
  ws0.send(JSON.stringify({ type: 'lobby', room: ROOM, format: 'commander', host: 'Hana', name: 'Gus', key: 'KEY', protocol: 1, app: '0.3.6', chat: [], quick: true, seats: [{ seat: 1, kind: 'host', name: 'Hana' }, { seat: 2, kind: 'friend', name: 'Gus', you: true }] })); await p.waitForSelector('#seats .ol-row');
  eq('let in', [await p.locator('#door').isVisible(), await p.locator('#lobby').isVisible()], [false, true]);
  ws0.close(); await sleep(400); eq('the host is gone: nobody "starts the game"', await p.locator('#readyNote').innerText(), 'Connecting to Hana again…'); await close();
};
/** Another window in front (or this one again), a Notification that only writes down, and how often the soft sound was asked for (nothing is heard: --mute-audio). */
const watchAway = p => p.evaluate(() => {
  const w = window; w.__away = false; w.__notes = []; w.__asked = 0;
  Object.defineProperty(document, 'hidden', { get: () => w.__away, configurable: true }); Object.defineProperty(document, 'visibilityState', { get: () => w.__away ? 'hidden' : 'visible', configurable: true }); document.hasFocus = () => !w.__away;
  w.Notification = class { static permission = 'default'; static requestPermission() { w.__asked++; w.Notification.permission = 'granted'; return Promise.resolve('granted'); } constructor(t, o) { w.__notes.push([t, o.body]); } close() {} };
});
const away = (p, on) => p.evaluate(v => { window.__away = v; document.dispatchEvent(new Event('visibilitychange')); }, on);
const told = p => p.evaluate(() => ({ title: document.title, notes: window.__notes, sounds: window.__sfxLog.filter(x => x.bus === 'away' && !x.dropped).length, silent: window.__sfxLog.some(x => x.bus === 'away' && x.silent) }));
cases['a message of the computer for an invite'] = async b => {
  const x = await app(b, { hash: '' }), { s, p } = x; await watchAway(p); await go(p, '#/online'); await to(p, 'people'); await p.waitForSelector('#frCode'); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'friends list, the choice.png') });
  const box = p.locator('#olBody .ol-tell', { hasText: 'Tell me when a friend invites me' }).locator('input'); eq('Friends list has the choice, off', [await box.count(), await box.count() && await box.isChecked()], [1, false]);
  await box.check(); await sleep(200); eq('one click, and the browser is asked', await p.evaluate(() => [window.__asked, localStorage.getItem('app.joinNote')]), [1, '1']);
  s.people = { playing: false, invites: [], asks: [], knocks: [] }; await sleep(5200); await away(p, true); s.people = { ...s.people, invites: [{ id: id('A'), name: 'Ben', code: 'W3XZ9T', free: 1, format: 'commander', at: 5 }] }; await sleep(5400);
  eq('an invite is a message of the computer', (await told(p)).notes, [['Ben invites you to a game', 'Ben invites you: Commander, 1 seat free']]); await x.close();
};
cases['another window is in front'] = async b => {
  const T = { title: 'Play with friends · Proliferate', notes: [], sounds: 0, silent: false };
  const { s, p, socks, answers, lobby, close } = await app(b, { w: 1366, h: 768, F: { ...EMPTY(), tables: TABLES }, room: { format: 'commander', open: true, seats: [{ kind: 'friend' }, { kind: 'friend' }] } });
  await watchAway(p); const title0 = await p.title(); T.title = title0;
  await to(p, 'friends'); await to(p, 'host'); await sleep(300);
  eq('the choice is there, off, and nobody was asked', [await p.locator('#olTell [data-tell]').isChecked(), await p.evaluate(() => window.__asked)], [false, 0]);
  await p.click('#olTell label'); await sleep(200); eq('a click asks the browser, once', [await p.locator('#olTell [data-tell]').isChecked(), await p.evaluate(() => window.__asked)], [true, 1]);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'tell me host 1366.png') });
  s.F = { ...s.F, knocks: [person('N', 'Ben')] }; await sleep(news); eq('in front: nothing extra', await told(p), T);
  s.F = { ...s.F, knocks: [] }; await sleep(news); await away(p, true);
  s.F = { ...s.F, knocks: [person('P', '<b>Olga</b>')] }; await sleep(2600); eq('behind: the page still asks the server; sound, title, message, a name without markup', await told(p), { title: 'Someone wants to join · Proliferate', notes: [['Someone wants to join', 'b Olga /b wants to join your table.']], sounds: 1, silent: false });
  s.F = { ...s.F, knocks: [person('P', 'Olga'), person('Q', 'Kim'), person('R', 'Dan')] }; await sleep(4500); eq('more of them: one sound', [(await told(p)).sounds, (await told(p)).notes.length], [1, 3]);
  await away(p, false); await sleep(news); eq('back: the title too', await p.title(), title0);
  s.room = null; s.F = { ...EMPTY(), tables: TABLES }; await sleep(news); await to(p, 'friends'); await sleep(300);
  // my own request: turned down, then let in (and in I go, also with the page behind)
  const knock = (state, more) => { s.F = { ...s.F, knock: { table: 'table-aaaa', name: 'Pal', state, ...more } }; };
  knock('waiting'); await sleep(news); eq('while I ask: the choice is kept', await p.locator('#olBody [data-tell]').isChecked(), true); await away(p, true); knock('waiting', { said: { n: 2 } }); await sleep(2600);
  eq('the host wrote', [(await told(p)).title, (await told(p)).notes.at(-1)], ['Pal wrote to you · Proliferate', ['Pal wrote to you', 'One minute, please.']]); await away(p, false); await sleep(news); await away(p, true); await p.evaluate(() => { window.__notes = []; }); knock('no'); await sleep(2600);
  eq('turned down', [(await told(p)).title, (await told(p)).notes, (await told(p)).sounds], ['The host said no · Proliferate', [['The host said no', 'The host said no this time. Try another table.']], 2]);
  await away(p, false); knock('waiting'); await sleep(news); await away(p, true);
  answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(lobby())); }); knock('in', { code: ROOM, pass: 'P'.repeat(24) }); await sleep(3000);
  eq('let in: said, and in', [(await told(p)).title, (await told(p)).notes.at(-1), socks.length, await p.locator('#olGList .ol-row').count() > 0], ['The host lets you in · Proliferate', ['The host lets you in', 'Pal lets you in. Come back to the table.'], 1, true]);
  await away(p, false); await sleep(200); eq('the choice in the room', await p.locator('#olBody [data-tell]').count(), 1);
  await close();
  // on another page of the app, without a yes to messages
  const y = await app(b, { F: EMPTY(), room: { format: 'commander', seats: [{ kind: 'friend' }] } }); await watchAway(y.p); await sleep(300); await go(y.p, '#/decks'); await away(y.p, true);
  y.s.room.seats[0].kind = 'ai'; y.s.F = { ...EMPTY(), knocks: [person('N', 'Ben')] }; await sleep(2700); eq('on another page: the title; not ticked, silent in the background: no sound', [await y.p.title(), (await told(y.p)).notes, (await told(y.p)).silent], ['Someone wants to join · Proliferate', [], true]);
  await away(y.p, false); await y.p.evaluate(async () => (await import('/app/common/audio.js')).setAudio({ muteInBackground: false })); const ring = async (chosen, bg) => y.p.evaluate(async ([c, b]) => { const a = await import('/app/common/audio.js'); a.setAudio({ muteInBackground: b }); return a.playAway(c); }, [chosen, bg]);
  await away(y.p, true); eq('the bell: silent in the background unless ticked; heard where the background may be heard', [await ring(false, true), await ring(true, true), await ring(false, false), await ring(true, false)], [false, true, true, true]);
  await away(y.p, false); await y.close();
  // muted: no sound at all; and a browser without messages has no choice to make
  const z = await app(b, { F: EMPTY(), phone: true, w: 390, h: 844, state: { 'app.audio': '{"muted":true,"vol2":1}' }, room: { format: 'commander', open: true, seats: [{ kind: 'friend' }] } }); await watchAway(z.p); await to(z.p, 'friends'); await to(z.p, 'host'); await sleep(300);
  eq('390 wide: it fits', await misfits(z.p), []); if (SHOTS) { await z.p.locator('#olTell').scrollIntoViewIfNeeded(); await z.p.screenshot({ path: path.join(SHOTS, 'tell me host 390.png') }); }
  await away(z.p, true); z.s.F = { ...EMPTY(), knocks: [person('N', 'Ben')] }; await sleep(2600); eq('muted stays muted', [(await told(z.p)).title, (await told(z.p)).silent], ['Someone wants to join · Proliferate', true]);
  await away(z.p, false); await z.p.evaluate(() => { delete window.Notification; window.Notification = undefined; }); await to(z.p, 'friends'); await to(z.p, 'host'); await sleep(300); eq('no messages in this browser: no choice, no error', await z.p.locator('[data-tell]').count(), 0);
  await z.close();
};
cases['the page of a link from Discord, another window in front'] = async b => {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB }), LINK = 'K7QP4MXAW2TBK7QP', html = n => r => r.fulfill({ body: fs.readFileSync(path.join(WEB, 'app', n)), contentType: 'text/html' }); let line, said = [];
  await ctx.addInitScript(() => localStorage.setItem('join.way', 'browser'));   // (they chose the browser before: common/ownapp.js)
  await ctx.route(/\/t\/[A-Z0-9]{16}$/, html('seek.html')); await ctx.route(/\/t\/[A-Z0-9]{16}\/info$/, r => r.fulfill({ json: { open: true, name: 'Hana', format: 'commander', people: 3, free: 2, power: 1 } })); await ctx.route(new RegExp(`/${ROOM}$`), html('join.html'));
  await ctx.routeWebSocket(/\/friends$/, ws => { line = ws; ws.onMessage(t => { if (t === 'P') return; const m = JSON.parse(t); said.push(m.t); if (m.t === 'hi') ws.send('{"t":"ready"}'); }); ws.send('{"t":"prove","n":"N"}'); });
  await ctx.routeWebSocket(new RegExp(`/g/${ROOM}$`), ws => ws.onMessage(t => { const m = JSON.parse(t); if (m.type !== 'hello') return; said.push('pass ' + m.pass); ws.send(JSON.stringify({ type: 'lobby', room: ROOM, format: 'commander', host: 'Hana', name: 'Gus', key: 'KEY', protocol: 1, app: '0.3.6', chat: [], seats: [{ seat: 1, kind: 'host', name: 'Hana' }, { seat: 2, kind: 'friend', name: 'Gus', you: true, deck: 'A deck' }] })); }));
  // (behind stays behind when the yes opens the room's page)
  await ctx.addInitScript(() => { const was = () => sessionStorage.getItem('t.away') === '1'; Object.defineProperty(document, 'hidden', { get: was, configurable: true }); Object.defineProperty(document, 'visibilityState', { get: () => was() ? 'hidden' : 'visible', configurable: true }); document.hasFocus = () => !was(); });
  const behind = on => p.evaluate(v => { sessionStorage.setItem('t.away', v ? '1' : '0'); document.dispatchEvent(new Event('visibilitychange')); }, on), title = t => p.waitForFunction(x => document.title === x, t, { timeout: 9000 }).then(() => true, async () => p.title());
  await p.goto(`${ORIGIN}/t/${LINK}`); await p.waitForSelector('#ask:not([hidden])'); await p.fill('#name', 'Gus'); const knock = async () => { said = []; await p.click('#go'); for (let i = 0; i < 40 && !said.includes('knock'); i++) await sleep(100); await sleep(300); };
  await knock(); eq('asks', said, ['hi', 'knock']); line.send('{"t":"said","n":99}'); line.send('{"t":"said","n":2,"text":"free words"}'); await sleep(200); eq('the host\'s ready sentence', await p.locator('#waitSays').textContent(), 'Hana: One minute, please.'); await behind(true); line.send('{"t":"let","ok":false,"why":"no"}'); eq('turned down', [await title('The host said no · Proliferate'), await p.evaluate(() => window.__sfxLog.filter(x => x.bus === 'away').map(x => !!x.silent))], [true, [true]]);
  await behind(false); await sleep(200); await knock(); await behind(true); await p.evaluate(() => { const r = Date.now; Date.now = () => r() + 190000; }); eq('ran out', await title("The host didn't answer · Proliferate"), true);
  await behind(false); await sleep(200); eq('back: the title too', /^(The host|No)/.test(await p.title()), false); await p.reload(); await p.waitForSelector('#ask:not([hidden])'); await knock(); await behind(true); line.send(JSON.stringify({ t: 'let', ok: true, code: ROOM, pass: 'PASS' }));
  eq('accepted: in, and said by the page of the room', [await title('The host lets you in · Proliferate'), said.at(-1), await p.locator('#lobby').isVisible()], [true, 'pass PASS', true]); await close();
};
cases['the browser page, another window in front'] = async b => {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone: true }); let ws0;
  await ctx.addInitScript(() => localStorage.setItem('join.way', 'browser'));   // (they chose the browser before: common/ownapp.js)
  await ctx.route(/\/r\/[A-Z0-9]{6}$/, r => r.fulfill({ body: fs.readFileSync(path.join(WEB, 'app/join.html')), contentType: 'text/html' }));
  await ctx.routeWebSocket(/\/r\/[A-Z0-9]{6}$/, ws => { ws0 = ws; ws.onMessage(t => { if (JSON.parse(t).type === 'hello') ws.send('{"type":"waiting","text":"The host is asked."}'); }); });
  const open = async () => { await p.goto(`${ORIGIN}/r/${ROOM}`); await watchAway(p); await p.evaluate(async () => { window.__sfxLog ||= []; document.querySelector('#tell').innerHTML = (await import('/app/common/awaynote.js')).tellChoice('Tell me when the host answers or starts the game'); }); await p.fill('#name', 'Gus'); await p.click('#go'); await p.waitForSelector('#door:not([hidden])'); await sleep(400); };
  await open(); eq('the choice stands under the wait', await p.locator('#tell label').isVisible(), true); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'tell me browser 390.png') });
  await away(p, true); ws0.send(JSON.stringify({ type: 'lobby', room: ROOM, format: 'commander', host: 'Hana', name: 'Gus', key: 'KEY', protocol: 1, app: '0.3.6', chat: [], seats: [{ seat: 1, kind: 'host', name: 'Hana' }, { seat: 2, kind: 'friend', name: 'Gus', you: true, deck: 'A deck' }] })); await sleep(500);
  eq('let in', [(await told(p)).title, (await told(p)).sounds], ['The host lets you in · Proliferate', 1]);
  ws0.send('{"type":"start","seat":2,"token":"T"}'); await sleep(900); const t = await told(p); eq('the game starts', [t.title, t.sounds], ['The game is starting · Proliferate', 2]);
  await p.evaluate(() => sessionStorage.clear()); await open(); await away(p, true); ws0.send('{"type":"closed","text":"The host said no this time."}'); await sleep(500); eq('turned down', (await told(p)).title, 'No seat at this table · Proliferate');
  await close();
};
for (const [name, w, h, phone] of [['2560x1440', 2560, 1440], ['1920x1080', 1920, 1080], ['1280x720', 1280, 720], ['phone', 390, 844, true]]) cases['screen ' + name] = async b => {
  const shot = (p, what) => SHOTS ? p.screenshot({ path: path.join(SHOTS, `${what} ${name}.png`) }) : null;
  const x = await app(b, { w, h, phone, F: { ...FULL(), tables: TABLES } }), { p } = x; await sleep(200);
  eq(name + ': friends fit', await misfits(p), []); await shot(p, 'friends');
  if (phone) { await p.evaluate(() => { document.querySelector('#main').scrollTop = 9999; }); await sleep(200); await shot(p, 'friends end'); }
  if (w >= 1920) eq(name + ': friends without scrolling', await p.evaluate(() => { const m = document.querySelector('#main'); return m.scrollHeight - m.clientHeight <= 2; }), true);
  await to(p, 'find'); await sleep(300); eq(name + ': find a game fits', await misfits(p), []); await shot(p, 'find a game');
  await x.close(); const e = await app(b, { w, h, phone, F: EMPTY() }); eq(name + ': the empty list fits', await misfits(e.p), []); await shot(e.p, 'friends empty');
  await to(e.p, 'find'); await sleep(300); await shot(e.p, 'find a game empty'); eq(name + ': no tables fits', await misfits(e.p), []);
  await to(e.p, 'host'); await sleep(300); await shot(e.p, 'host setup'); eq(name + ': host setup fits', await misfits(e.p), []); await e.close();
};

/** The app with a relay that answers: s.net = the open tables of the others; a knock waits until the case says how it ends (s.end(state)). */
const BR = { [DECK]: 2, 'Dimir Control.txt': 4, 'Elves of Llanowar.txt': 2, 'Big Dinosaurs.txt': 1 }, HIGH = JSON.stringify({ name: 'Hana', deck: 'file:Dimir Control.txt' });
async function finding(b, { tables = [], seek = null, high = false, ...more } = {}) {
  const x = await app(b, { brackets: BR, F: { ...EMPTY(), ...(seek ? { seek: { ...seek, on: false } } : {}) }, ...(high ? { state: { 'app.online': HIGH } } : {}), ...more }), { s } = x; s.net = structuredClone(tables);
  const set = o => { s.F = { ...s.F, ...o }; for (const k in o) if (o[k] === undefined) delete s.F[k]; }; s.set = set; s.looking = true;
  s.end = (state, o) => set({ knock: { ...s.F.knock, state, ...o } });
  const deckOf = d => d ? { bracket: d.file ? BR[d.file] : { 'Mutant Menace': 2, 'Gold Rush': 3 }[d.precon], commander: ['Krenko, Mob Boss'] } : undefined;
  s.show = () => set({ tables: s.looking ? s.net.map(t => ({ ...t })) : [], looked: s.looking || undefined, ...(s.room ? { tableSays: 'listed' } : { tableSays: undefined, ...(s.F.seek ? { seek: { ...seek, on: false } } : {}) }) });
  s.on = (w, q) => { if (w === 'look') s.looking = q.on; if (w === 'knock') { const { id, ...t } = s.net.find(t => t.id === q.table) || {}; set({ knock: { ...t, table: q.table, state: 'waiting', deck: deckOf(q.deck) } }); } if (w === 'deck') set({ knock: { ...s.F.knock, deck: deckOf(q.deck), changed: true } });
    if (w === 'say' && !q.id) set({ knock: { ...s.F.knock, answer: q.n } }); if (w === 'say' && q.id) set({ knocks: s.F.knocks.map(k => k.id === q.id ? { ...k, said: { n: q.n, t: s.room.bracket, d: k.deck?.bracket || 0 }, sent: (k.sent || 0) + 1 } : k) });
    if (w === 'unknock') set({ knock: undefined }); if (w === 'seek') set({ seek: { ...seek, on: q.on, ...(q.on ? { up: true, left: 599000 } : { why: 'stopped', wait: 60000 }) } }); s.show(); };
  const t = setInterval(s.show, 200), close = x.close; x.close = async () => { clearInterval(t); await close(); };
  return { ...x, text: q => x.p.locator(q || '#frStage').innerText().then(t => t.replace(/\s+/g, ' ')), step: async (what, ms = 9000) => { for (const end = Date.now() + ms; Date.now() < end; await sleep(60)) if (what.test(await x.p.locator('#frStage').innerText().catch(() => ''))) return true; return x.p.locator('#frStage').innerText(); } };
}
const OPEN = [{ id: 'table-aaaa', name: 'Smiles', format: 'commander', bracket: 2, power: 1, people: 4, free: 3, v: 1 }, { id: 'table-bbbb', name: 'Zoe', format: 'commander', bracket: 4, power: 2, people: 4, free: 1, v: 1 }, { id: 'table-cccc', name: 'Pal', format: 'commander', power: 1, people: 3, free: 2 }], SEEK = { where: 'find-a-game', talk: true };
/** Somebody who sits at my open table, with a long commander. */
const SAT = { id: 'g1', name: 'Test player', stranger: true, deck: 'Own deck', commander: 'Frodo, Adventurous Hobbit & Sam, Loyal Attendant', ready: true, bracket: 2, said: 2, why: 'No Game Changers.' };
const KIM = more => person('K', 'Kim', '', { words: true, deck: { bracket: 4, commander: ['Tymna the Weaver', 'Thrasios, Triton Hero'] }, ...more });
cases['join: the tables that fit my deck first'] = async b => {
  const x = await finding(b, { tables: OPEN }), { s, p, did } = x; await x.step(/Smiles/); const rows = () => p.locator('.fr-t').evaluateAll(l => l.map(e => [e.querySelector('.ol-who').textContent.trim(), e.querySelector('.fr-tw').textContent, e.querySelector('.btn').classList.contains('primary')]));
  eq('my deck is a 2', [await rows(), await p.locator('#frLooks').textContent()], [[['Pal', 'Casual decks', true], ['Smiles', 'Bracket 2, like a precon', true], ['Zoe', 'Bracket 4, high power', true]], 'looks like Bracket 2, like a precon']);
  await p.selectOption('#frDeck', 'file:Dimir Control.txt'); await sleep(300);
  eq('with a 4 the 4 is first, the others are not gold', [await rows(), await p.locator('#frLooks').textContent(), await p.locator('#frLooks').getAttribute('title')], [[['Zoe', 'Bracket 4, high power', true], ['Pal', 'Casual decks', false], ['Smiles', 'Bracket 2, like a precon', false]], 'looks like Bracket 4, high power', '5 Game Changers · 2 two-card combos']);
  s.net = Array.from({ length: 7 }, (_, i) => ({ ...OPEN[0], id: 'table-000' + i, name: 'H' + i })); await x.step(/All open tables \(7\)/); eq('four of seven, the rest one click away', await p.locator('.fr-t').count(), 4); await p.locator('.fr-all button').click(); await sleep(300); eq('all of them', await p.locator('.fr-t').count(), 7);
  eq('nothing was opened or asked by itself', did('HOST', 'knock').length, 0); await x.close();
};
cases['join: my deck is above the table'] = async b => {
  const x = await finding(b, { tables: OPEN, high: true }), { p, did } = x; await x.step(/Smiles/); await sleep(300); x.clear();
  await p.locator('[aria-label="Ask to join Smiles"]').click(); eq('a word first, nobody is asked', [await x.step(/This table is Bracket 2\. Your deck looks like a 4\./), did('knock').length, await p.locator('.fr-fit b').allTextContents()], [true, 0, ['Goblins at home', 'Elves of Llanowar', 'Big Dinosaurs']]);
  await act(p, 'askNot').click(); eq('back', await x.step(/Zoe/), true); await p.locator('[aria-label="Ask to join Pal"]').click(); eq('an older app\'s table too', await x.step(/This table is for casual decks\. Your deck looks like a 4\./), true);
  await act(p, 'askWith', 1).click(); eq('one click: the other deck, asked', [await x.step(/Asking Pal/), did('knock').map(y => y[1]), await p.inputValue('#frDeck')], [true, [{ table: 'table-cccc', deck: { file: 'Elves of Llanowar.txt' } }], 'file:Elves of Llanowar.txt']); await act(p, 'unknock').click(); await x.step(/Join a game/);
  await p.selectOption('#frDeck', 'file:Dimir Control.txt'); await p.locator('[aria-label="Ask to join Smiles"]').click(); await x.step(/Ask anyway/); x.clear(); await act(p, 'askAnyway').click(); await x.step(/Asking Smiles/); eq('asked anyway, with this deck', did('knock').map(y => y[1]), [{ table: 'table-aaaa', deck: { file: 'Dimir Control.txt' } }]); await act(p, 'unknock').click(); await x.step(/Join a game/);
  await p.selectOption('#frDeck', 'random:'); x.clear(); await p.locator('[aria-label="Ask to join Smiles"]').click(); await x.step(/Asking Smiles/); eq('"A ready-made deck" becomes one that fits', did('knock')[0][1].deck, { precon: 'Mutant Menace' }); await x.close();
  const y = await finding(b, { tables: OPEN, brackets: { [DECK]: 4 } }); await y.step(/Smiles/); await sleep(300); await y.p.locator('[aria-label="Ask to join Smiles"]').click(); await y.step(/Take one/); eq('no own one that fits: a ready-made', await y.p.locator('.fr-fit').allTextContents(), ['Mutant MenaceReady-made, Bracket 2']); await y.close();
};
cases['join: the host writes'] = async b => {
  const x = await finding(b, { tables: OPEN, high: true }), { s, p, did } = x; await x.step(/Smiles/); await sleep(300); await p.locator('[aria-label="Ask to join Smiles"]').click(); await act(p, 'askAnyway').click(); await x.step(/Asking Smiles/);
  s.end('waiting', { said: { n: 2 } }); eq('a short word: nothing to answer', [await x.step(/One minute, please\./), await act(p, 'keep').count(), await act(p, 'unknock').innerText()], [true, 0, 'Stop asking']);
  s.end('waiting', { said: { n: 1, t: 2, d: 4 } }); eq('about my deck', [await x.step(/We're playing Bracket 2\. Your deck looks like a 4\. Do you have a lower one\?/), await p.locator('.fr-said .btn').allTextContents()], [true, ['Pick another deck', 'Keep this one', 'Leave']]);
  x.clear(); await act(p, 'other').click(); eq('those that fit first, all others in the menu', [await p.locator('.fr-swap .fr-fit b').allTextContents(), await p.locator('#frSwap').count()], [['Goblins at home', 'Elves of Llanowar', 'Big Dinosaurs'], 1]);
  await act(p, 'swap').click(); eq('they see it at once', [await x.step(/Smiles sees your new deck now/), did('deck').map(y => y[1]), await act(p, 'other').count()], [true, [{ deck: { file: DECK } }], 0]);
  s.end('waiting', { said: { n: 1, t: 2, d: 4 }, changed: undefined }); await x.step(/Keep this one/); x.clear(); await act(p, 'keep').click(); eq('one answer', [await x.step(/You: I'd like to keep this one\./), did('say').map(y => y[1]), await act(p, 'keep').count()], [true, [{ n: 1 }], 0]);
  s.end('no'); eq('no: said, and the tables are there again', [await x.step(/Join a game/), /said no/.test(await p.locator('.fr-knock').textContent())], [true, true]); await x.close();
};
cases['host: a table of my own'] = async b => {
  const x = await finding(b, { seek: SEEK, high: true }), { s, p, did } = x; eq('nobody there: one line, a button, nothing by itself', [await x.step(/Nobody's hosting right now/), await act(p, 'hostIt').count(), did('HOST').length], [true, 1, 0]); await sleep(300);
  const on = () => p.locator('[data-fbr][aria-pressed="true"]').textContent(); eq('the bracket of my deck, in plain words', [await on(), (await p.locator('.fr-says').textContent())], ['4', 'High power']);
  await p.click('[data-fbr="2"]'); eq('picked by hand; my own deck is above it', [await on(), await p.locator('.fr-says').textContent()], ['2', 'Like a preconYour own deck looks like a 4.']);
  await p.selectOption('#frDeck', 'file:Big Dinosaurs.txt'); await sleep(300); eq('another deck: its bracket', await on(), '1'); await p.click('[data-fbr="2"]'); await p.click('[data-fpeople="3"]');
  x.clear(); await act(p, 'hostIt').first().click(); eq('open, and it says what for', await x.step(/Your table is open Bracket 2, like a precon\. Everybody/.source ? /Bracket 2, like a precon\. Everybody who looks for a game sees it/ : /./), true);
  eq('asked for', did('HOST').map(y => [y[1].open, y[1].bracket, y[1].seats.length, y[1].seek]), [[true, 2, 2, { on: true, minutes: 10, talk: false }]]);
  s.set({ knocks: [KIM()] }); eq('who asks: commander, bracket, a word', [await x.step(/Kim/), await x.text('.fr-ask'), await act(p, 'letIn').evaluate(e => e.classList.contains('primary'))], [true, 'Kim asks to join with Tymna the Weaver and Thrasios, Triton Hero Looks like Bracket 4, above your table Let in Message No Block', false]);
  await act(p, 'write').click(); eq('ready sentences, no field to type in', [await p.locator('.fr-write .btn').allTextContents(), await p.locator('.fr-search :is(input[type="text"], textarea)').count()], [["We're playing Bracket 2. Your deck looks like a 4. Do you have a lower one?", 'One minute, please.', "We're waiting for one more."], 0]);
  x.clear(); await act(p, 'say').click(); eq('one click sends its number', [await x.step(/You: We're playing Bracket 2\./), did('say').map(y => y[1]), await p.locator('.fr-write').count()], [true, [{ id: id('K'), n: 1 }], 0]);
  s.set({ knocks: [{ ...s.F.knocks[0], answer: 1 }] }); eq('their answer', await x.step(/Kim: I'd like to keep this one\./), true); s.set({ knocks: [KIM({ changed: true, deck: { bracket: 2, commander: ['Krenko, Mob Boss'] } })] }); eq('another deck: no warning any more', [await x.step(/has another deck now: Krenko, Mob Boss/), await p.locator('.fr-ask .ol-warn').count()], [true, 0]);
  s.set({ knocks: [KIM({ deck: undefined, words: undefined, web: true }), KIM({ id: id('L'), sent: 3 })] }); await sleep(news); eq('a browser: not known; no message to who can\'t read one, or had three', [/Bracket unknown/.test(await x.text('.fr-ask >> nth=0')), await act(p, 'write').count()], [true, 0]);
  await p.reload(); await sleep(1500); await go(p, '#/online'); eq('loaded again: my table waits on', await x.step(/Your table is open/), true);
  s.guests = [{ id: 'g1', name: 'Kim', stranger: true, deck: 'Own deck', ready: false, bracket: 4, over: true, said: 2, why: '5 Game Changers.' }]; await p.waitForSelector('#olList .ol-row'); await sleep(300); const chip = p.locator('#olList .chip.ol-warn'); eq('they sit down, and the deck is stronger than they said', [await chip.textContent(), await chip.getAttribute('title')], [' Bracket 4, above your table', 'They said Bracket 2. An estimate by the cards in the deck. 5 Game Changers.']); await x.close();
};
cases['host: close, start now, change, constructed, a problem'] = async b => {
  const x = await finding(b, { seek: SEEK }), { s, p, did } = x; await x.step(/Nobody/); await sleep(300); await p.uncheck('[data-findpost]'); x.clear(); await act(p, 'hostIt').first().click(); await x.step(/Your table is open/); eq('not on Discord when not ticked', ['seek' in did('HOST')[0][1], /Discord/.test(await x.text())], [false, false]);
  await act(p, 'ownStop').click(); await x.step(/Host a game/); eq('closed', did('STOP').length, 1); await act(p, 'hostIt').first().click(); await x.step(/Your table is open/); await act(p, 'ownRoom').click(); await p.waitForSelector('#olList .ol-row'); eq('the full page of the table', await p.locator('#olWhoNote').textContent(), 'On the open list · Bracket 2, like a precon');
  await p.evaluate(() => 0); await to(p, 'friends'); await sleep(300); eq('back on the first page: the way to my table', /Go to my table/.test(await x.text()), true); await act(p, 'room').click(); await p.click('#olClose'); await sleep(400); const y = p.locator('dialog[open] button.danger, dialog[open] .btn').last(); if (await y.count()) await y.click(); await sleep(500); await x.close();
  const c = await finding(b, {}); await c.step(/Nobody/); await act(c.p, 'findPick').click(); await c.p.click('[data-ffmt="constructed"]'); await sleep(200); eq('without Commander no bracket', [await c.p.locator('[data-fbr]').count(), await c.p.locator('#frLooks').textContent()], [0, '']); c.clear(); await act(c.p, 'hostIt').first().click(); await c.step(/Constructed\. Everybody/); eq('a table for two', c.did('HOST').map(y => [y[1].format, y[1].bracket, y[1].seats.length]), [['constructed', 0, 1]]); await c.close();
  for (const [st, words] of [['error', /can't be shown right now/], ['old', /can't be shown right now/]]) { const e = await finding(b, {}); e.s.set({ status: st }); eq('no line: ' + st, await e.step(words), true); await e.close(); }
};
const PALS = [person('A', 'Ben', 'online'), person('B', 'Olga the Unyielding', 'online'), person('C', 'Cat', 'game'), person('D', 'Dan', 'offline')], INVITE = more => person('A', 'Ben', '', { code: 'W3XZ9T', free: 2, format: 'commander', bracket: 2, people: 4, at: 1, ...more });
cases['invite: a friend to my open table'] = async b => {
  const x = await finding(b, { seek: SEEK }), { s, p, did } = x; await x.step(/Nobody/); eq('no friends yet: one line and a button', await p.locator('.fr-mates').innerText().then(t => t.replace(/\s+/g, ' ')), "Add a friend, and you see here when they're online. Add a friend");
  s.set({ friends: PALS }); await act(p, 'hostIt').first().click(); await x.step(/Olga/); eq('who is there', await p.locator('.fr-own-inv .fr-mn').allTextContents(), ['Ben', 'Olga the Unyielding', 'Cat']); x.clear();
  await act(p, 'invite').click(); await sleep(400); eq('one click', did('invite').map(y => y[1]), [{ id: id('A') }]);
  s.set({ friends: [{ ...PALS[0], invited: 'sent' }, ...PALS.slice(1)] }); s.more = { kept: ['Ben'], free: 2 }; eq('the seat is kept, and it says so', [await x.step(/1 of 4 seats taken, one kept for Ben/), await p.locator('.fr-seat.kept').count(), await p.locator('.fr-own-inv .fr-mate').first().innerText().then(t => t.replace(/\s+/g, ' '))], [true, 1, 'Ben Invited Take it back']);
  await act(p, 'uninvite').click(); eq('taken back', did('uninvite').map(y => y[1]), [{ id: id('A') }]); s.set({ friends: [{ ...PALS[0], invited: 'no' }, ...PALS.slice(1)] }); s.more = {}; await x.step(/Said no this time/);
  s.more = { kept: ['Ben', 'Cat', 'Olga the Unyielding'], free: 0 }; eq('every seat kept: it does not say that anybody can ask', await x.step(/Every free seat is kept for who you invited/), true);
  s.guests = [SAT]; s.more = { kept: ['Ben'], free: 1 }; s.set({ friends: [{ ...PALS[0], invited: 'sent' }, ...PALS.slice(1)] }); await p.waitForSelector('#olList .ol-row'); await sleep(news); eq('at the table: the seat says for whom', await p.locator('#olList .ol-open .ol-says').allTextContents(), ['Open: people can still ask to join', 'Kept for Ben, who is invited']); eq('and beside it who else is there', await p.locator('#olInvite .fr-mn').allTextContents(), ['Ben', 'Olga the Unyielding', 'Cat']);
  s.guests = [SAT, { ...SAT, id: 'g2' }]; s.more = { kept: ['Ben'], free: 0 }; await sleep(news); eq('the last one', [await p.locator('.ol-still b').textContent(), await p.locator('#olInvite [data-act="invite"]:not(:disabled)').count()], ['The last seat is kept for Ben.', 0]); await x.close();
};
cases['invite: to me'] = async b => {
  const x = await finding(b, { high: true }), { s, p, did } = x; await x.step(/Nobody/); s.set({ friends: PALS, invites: [INVITE()] }); await sleep(news); eq('what for', await p.locator('#frMain .fr-hot').innerText().then(t => t.replace(/\s+/g, ' ')), 'Ben invites you Bracket 2, like a precon · 2 seats free Join No thanks'); x.clear();
  await act(p, 'join').click(); eq('my deck is above it: a word before, with decks that fit', [await x.step(/This table is Bracket 2\. Your deck looks like a 4\./), await p.locator('.fr-fit b').allTextContents(), await act(p, 'askAnyway').textContent(), did('answer', 'knock').length], [true, ['Goblins at home', 'Elves of Llanowar', 'Big Dinosaurs'], 'Join anyway', 0]);
  await act(p, 'askWith').click(); await sleep(500); eq('yes, with that deck, nobody is asked', [did('answer').map(y => y[1]), did('knock').length, x.got.find(m => m.type === 'hello')?.room, JSON.parse(await p.evaluate(() => localStorage.getItem('app.online'))).guestDeck], [[{ id: id('A'), ok: true }], 0, 'W3XZ9T', 'file:' + DECK]); await x.close();
  const y = await finding(b, {}); await y.step(/Nobody/); y.s.set({ invites: [INVITE({ bracket: undefined })] }); await sleep(news); y.clear(); eq('an older app says no bracket', /Commander · 2 seats free/.test(await y.p.locator('#frMain .fr-hot').innerText()), true); await act(y.p, 'join').click(); await sleep(400); eq('and one click is enough', y.did('answer').map(z => z[1].ok), [true]); await y.close();
};
/** Whoever comes to a table that anybody can join is a player; friend is a word for the friends. */
cases['words: player or friend'] = async b => {
  const x = await finding(b, {}), { s, p } = x, says = () => p.locator('#olBody').innerText(); await to(p, 'host'); await p.waitForSelector('#olSeats .ol-row'); await unfold(p, '#olSetMore'); await p.click('[data-size="4"]');
  eq('setting up for friends', [await p.locator('#olSeats [data-do="friend"]').first().textContent(), /^4 players: .*friend/.test(await p.locator('#olSeatNote').textContent())], ['Friend', true]);
  await p.click('[data-open="1"]'); eq('for anyone: at once player', [await p.locator('#olSeats [data-do="friend"]').allTextContents().then(l => [...new Set(l)]), await p.locator('#olSeatNote').textContent(), (await says()).match(/.*friend.*/gi)], [['Player'], '4 seats: you, 2 players, 1 AI', ['Friends only']]);
  await p.click('[data-open="0"]'); eq('and back', await p.locator('#olSeats [data-do="friend"]').first().textContent(), 'Friend'); await x.close();
  for (const [open, count, start, word] of [[true, '4 seats: you, 1 player, 1 AI, 1 free', 'Start: 1 player, 2 AIs', 'Player'], [false, '4 players: 1 friend, 1 AI, 1 free', 'Start: 1 friend, 2 AIs', 'Friend']]) {
    const y = await finding(b, { room: { format: 'commander', open, bracket: open ? 2 : 0, seats: [{ kind: 'friend' }, { kind: 'friend' }, { kind: 'ai' }] } }); y.s.guests = [SAT]; await to(y.p, 'host'); await y.p.waitForSelector('#olList .ol-row'); await sleep(news);
    eq(`the table, ${word}`, [await y.p.locator('#olCount').textContent(), await y.p.locator('#olStart').innerText().then(t => t.trim()), await y.p.locator('#olList [data-do="friend"]').allTextContents().then(l => [...new Set(l)])], [count, start, [word]]);
    if (open) { eq('elsewhere only for the friends list', (await y.p.locator('#olBody').innerText()).match(/.*friend.*/gi).filter(t => !/^(Invite a friend|Add a friend|All friends.*|Add friend|Friends on your list are invited here with one click\.)$/.test(t.trim())), []);
      y.s.set({ friends: PALS }); await sleep(news); await y.p.click('#olInvite [data-tab="people"]'); eq('All friends: the list, and the table stays', [await y.p.locator('#olAddFriend, #frAddCode').first().isVisible(), y.s.room !== null], [true, true]); }
    if (open) { await to(y.p, 'host'); y.s.guests = [{ ...SAT, friend: code('A') }]; y.s.set({ friends: [PALS[0]] }); await y.p.waitForFunction(() => /Nobody else from your list/.test(document.querySelector('#olInvite')?.textContent || '')); eq('my only friend sits here: nobody else is online', await y.p.locator('#olInvite .fr-mate').count(), 0); }
    await y.close();
  }
  for (const [quick, word] of [[true, 'player'], [false, 'friend']]) { const g = await app(b); g.answers((ws, m) => { if (m.type === 'hello') { const l = g.lobby({}, quick ? { quick } : {}); l.seats.push({ seat: 9, kind: 'open' }); ws.send(JSON.stringify(l)); } }); await to(g.p, 'join'); await g.p.fill('#olJCode', ROOM); await g.p.press('#olJCode', 'Enter'); await g.p.waitForSelector('#olGList .ol-open'); eq('who joins reads', await g.p.locator('#olGList .ol-open .ol-says').first().textContent(), 'Waiting for a ' + word); await g.close(); }
};
/** On a small screen the chat and the ready phrases are seen without scrolling, whatever stands above them. */
cases['table: the chat is in sight'] = async b => {
  const ALL = [...PALS, person('E', 'Bartholomew the Great', 'online')], said = n => Array.from({ length: n }, (_, i) => ({ from: 'Test player', text: 'Nice play!', at: i + 1 }));
  for (const [w, h] of [[1366, 700], [1920, 1080]]) for (const open of [true, false]) {
    const x = await finding(b, { w, h, seek: SEEK, room: { format: 'commander', open, bracket: 2, seats: [{ kind: 'friend' }, { kind: 'friend' }, { kind: 'friend' }] } }), { s, p } = x; s.guests = [SAT]; await to(p, 'host'); await p.waitForSelector('#olList .ol-row');
    for (const [what, friends, more, seek = SEEK, guests = [SAT]] of [['no friends', []], ['3 friends', PALS.slice(0, 3)], ['5 friends', ALL], ['1 invited', [{ ...ALL[0], invited: 'sent' }, ...ALL.slice(1)], { kept: ['Ben'], free: 1 }], ['5 friends, 8 lines', ALL, { chat: said(8) }], ['5 friends, looking', ALL, { chat: said(8) }, { ...SEEK, on: true, up: true, left: 300000 }, [SAT, { ...SAT, id: 'g2', name: 'Test player 2' }]], ['5 friends, time is up', ALL, { chat: said(8) }, { ...SEEK, why: 'time' }]]) {
      s.guests = guests; s.set({ friends, seek }); s.more = more || {}; await sleep(news);
      const m = await p.evaluate(() => { const at = q => { const e = document.querySelector(q); return e && e.getClientRects().length ? Math.round(e.getBoundingClientRect().bottom) : 0; }; return { log: at('#olChat .ol-chat-log'), ready: at('#olChat .ol-quick'), type: at('#olChat form'), note: at('#olChat .ol-quick-note'), seek: at('#olSeek') }; });
      if (process.env.SHOW) console.log(w, open, what, JSON.stringify(m));
      eq(`${w} ${open ? 'open' : 'friends only'}, ${what}: the chat is in sight`, [m.log > 0 && m.log <= h, m.ready > 0 && m.ready <= h, m.type <= h], [true, true, true]); eq(`${w} ${what} fits`, await misfits(p), []);
      if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `chat, ${open ? 'open' : 'friends only'}, ${what} ${w}.png`) });
    }
    await x.close();
  }
};
/** The pictures for the owner, and nothing may be cut off or scroll. */
for (const [w, h, phone] of [[1920, 1080], [1366, 700], [390, 844, true]]) cases['pictures ' + w] = async b => {
  const shot = async (x, what, still = true) => { await sleep(250); eq(`${w}: ${what} fits`, await misfits(x.p), []); if (still && !phone) eq(`${w}: ${what} does not scroll`, await x.p.evaluate(() => { const m = document.querySelector('#main'); return Math.max(0, m.scrollHeight - m.clientHeight); }), 0); if (SHOTS) await x.p.screenshot({ path: path.join(SHOTS, `${what} ${w}.png`), fullPage: false }); if (SHOTS && phone && !still) { await x.p.evaluate(() => { document.querySelector('#main').scrollTop = 9999; }); await sleep(200); await x.p.screenshot({ path: path.join(SHOTS, `${what} ${w} end.png`) }); await x.p.evaluate(() => { document.querySelector('#main').scrollTop = 0; }); } };
  const x = await finding(b, { w, h, phone, tables: OPEN, seek: SEEK }), { s, p } = x; await x.step(/Smiles/); await sleep(300); await shot(x, '1 join, three tables', false);
  await p.selectOption('#frDeck', 'file:Dimir Control.txt'); await sleep(300); await p.locator('[aria-label="Ask to join Smiles"]').click(); await x.step(/This table is/); await shot(x, '3 my deck is above the table', false); await act(p, 'askAnyway').click(); await x.step(/Asking/); s.end('waiting', { said: { n: 1, t: 2, d: 4 } }); await x.step(/lower one/); await shot(x, '6 the host wrote'); await act(p, 'other').click(); await shot(x, '7 another deck', false); await x.close();
  const y = await finding(b, { w, h, phone, seek: SEEK }); await y.step(/Nobody/); await sleep(300); await shot(y, '2 nobody hosts', false); await act(y.p, 'hostIt').first().click(); await y.step(/Your table is open/); y.s.set({ knocks: [KIM()] }); await y.step(/Kim/); await shot(y, '4 somebody asks'); await act(y.p, 'write').click(); await shot(y, '5 the message', false); await y.close();
  const q = await finding(b, { w, h, phone, tables: OPEN, seek: SEEK }); await q.step(/Smiles/); q.s.set({ friends: PALS.slice(0, 3) }); await sleep(news); await shot(q, 'first page, three friends', false); q.s.set({ friends: [...PALS, person('E', 'Bartholomew the Great', 'offline')] }); await sleep(news); await shot(q, 'first page, five friends', false); if (w === 1366) eq('the first card is not what makes them high', await q.p.locator('.fr-card').first().evaluate(e => { const h = [...e.parentNode.children].map(x => { x.style.alignSelf = 'start'; const n = x.getBoundingClientRect().height; x.style.alignSelf = ''; return n; }); return h[0] <= Math.max(h[1], h[2]); }), true); q.s.set({ friends: [] }); await sleep(news); await shot(q, 'first page, no friends', false);
  q.s.set({ friends: PALS }); await act(q.p, 'hostIt').first().click(); await q.step(/Olga/); await shot(q, 'my table, invite a friend', false); await q.close();
  const v = await finding(b, { w, h, phone, hash: '#/home' }); v.s.people = { invites: [INVITE({ name: 'Smiles' })], asks: [], knocks: [] }; await v.p.waitForSelector('.toast .toast-action', { timeout: 20000 }); await shot(v, 'the invite on another page', false); await v.close();
  const z = await finding(b, { w, h, phone, room: { format: 'commander', open: true, bracket: 2, seats: [{ kind: 'friend' }, { kind: 'friend' }, { kind: 'friend' }] } }); z.s.guests = [SAT]; await to(z.p, 'host'); await z.p.waitForSelector('#olList .ol-row'); await sleep(news); await shot(z, 'table, still open', !phone);
  const seats = () => z.p.locator('#olList').boundingBox().then(r => Math.round(r.y)), was = await seats(); z.s.set({ knocks: [KIM({ name: 'Test player 2', deck: { bracket: 2, commander: ['Leonardo, the Balance', 'Michelangelo, the Heart'] } })] }); await z.p.waitForSelector('#olDoor .fr-ask'); await sleep(300);
  if (!phone) { eq(`${w}: who asks moves nothing`, await seats(), was); eq(`${w}: and is seen at once, with the seats and Start`, await z.p.evaluate(() => ['#olDoor .fr-ask', '#olList', '#olStart'].map(q => document.querySelector(q).getBoundingClientRect().bottom <= innerHeight)), [true, true, true]); }
  await shot(z, 'table, second player asks', !phone); z.s.set({ knocks: [] }); z.s.set({ friends: PALS }); await sleep(news); await shot(z, 'table, invite a friend', false); z.s.guests = [SAT, { ...SAT, id: 'g2', name: 'Test player 2', commander: 'Leonardo, the Balance & Michelangelo, the Heart' }, { ...SAT, id: 'g3', name: 'Kim', deck: 'Mutant Menace', commander: 'The Wise Mothman', bracket: 4, over: true, said: 2, why: '5 Game Changers.' }]; await sleep(news); await shot(z, 'table full', !phone); await z.close();
};

if (PARTS) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'friendslist-')), all = Object.keys(cases).filter(n => !only.length || only.some(o => n.startsWith(o))).length; let ran = 0, broken = 0;
  await Promise.all(Array.from({ length: PARTS }, () => new Promise(done => {
    let out = ''; const c = spawn(process.execPath, [process.argv[1], ...only], { env: { ...process.env, PROLIFERATE_CASES_TAKEN: dir }, stdio: ['ignore', 'pipe', 'inherit'] });
    c.stdout.on('data', d => { out += d; });
    c.on('close', code => { const r = /(\d+) passed, (\d+) failed, (\d+) cases/.exec(out); if (r) { passed += +r[1]; failed += +r[2]; ran += +r[3]; } if (!r || code) broken++; process.stdout.write(out.replace(/^\d+ passed, .*\r?\n/m, '')); done(); });
  })));
  fs.rmSync(dir, { recursive: true, force: true });
  if (ran !== all) { failed++; console.log(`FAIL only ${ran} of ${all} cases ran to their end`); }
  console.log(`${passed} passed, ${failed} failed, ${ran} cases in ${PARTS} parts`);
  process.exit(failed || broken || !passed ? 1 : 0);
}
/** Mine to run? In parts: whoever makes the folder first. */
const mine = i => { if (!TAKEN) return true; try { fs.mkdirSync(path.join(TAKEN, String(i))); return true; } catch { return false; } };
let ran = 0;
let b = await browser(), crashed = 0;
for (const [i, [name, run]] of Object.entries(cases).entries()) if ((!only.length || only.some(o => name.startsWith(o))) && mine(i) && ++ran) {
  const was = [passed, failed], t = Date.now();
  try { await run(b); } catch (e) {
    if (/crashed|has been closed/i.test(e.message) && ++crashed < 3) {   // (Chrome itself fell over, c0000005: this case once more, in a new browser)
      console.log(`(${name}: once more, the browser crashed)`); [passed, failed] = was; eq('no page error', b.errors, []); await b.close().catch(() => {}); b = await browser();
      try { await run(b); } catch (e2) { failed++; console.log(`FAIL ${name} stopped: ${String(e2.message || e2).slice(0, 500)}`); }
    } else { failed++; console.log(`FAIL ${name} stopped: ${String(e.message || e).slice(0, 500)}`); }
  }
  if (process.env.TIMES) console.log(`(${Math.round((Date.now() - t) / 1000)} s ${name})`);
}
eq('no page error', b.errors, []);
await b.close();
console.log(`${passed} passed, ${failed} failed${TAKEN ? `, ${ran} cases` : ''}`);
process.exit(failed || !passed && !TAKEN ? 1 : 0);
