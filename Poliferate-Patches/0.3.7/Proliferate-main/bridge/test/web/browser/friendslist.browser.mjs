// Play with friends > Friends, Find a game and what the host sees when somebody asks to join, against a made-up server: every click does what it says, and it fits every screen.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/friendslist.browser.mjs [case ...]      WEB=<another copy's bridge/web>; SHOTS=<folder> keeps pictures
// exit code 0 = every case passed. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, seatChange, sleep, go, toasts, press, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), only = process.argv.slice(2), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const ROOM = 'K7QP4M', RELAY = ORIGIN.replace('http', 'ws'), id = c => c.repeat(22), code = c => c.repeat(12), DECK = 'Goblins at home.txt';
const person = (c, name, state, more) => ({ id: id(c), code: code(c), name, ...(state ? { state } : {}), ...more });
const EMPTY = () => ({ ok: true, status: 'ready', code: 'K7QP4MXAW2TB', name: 'Hana', friends: [], asks: [], wants: [], blocked: [], invites: [], tables: [], knocks: [] });
const FULL = () => ({ ...EMPTY(), friends: [person('A', 'Ben', 'online'), person('B', 'Olga the Unyielding', 'online', { invited: 'sent' }), person('C', 'Cat', 'game'), person('D', 'Dan', 'offline'), person('E', 'Bartholomew the Great', 'offline')],
  asks: [person('F', 'Kim')], wants: [{ id: '', code: code('G'), name: '' }], blocked: [person('H', 'Loud Guy')], invites: [person('A', 'Ben', '', { code: 'W3XZ9T', free: 1, format: 'commander', at: 1 })] });
const TABLES = [{ id: 'table-aaaa', name: 'Pal', format: 'commander', power: 1, people: 4, free: 2, friend: true }, { id: 'table-bbbb', name: 'Bartholomew the Great', format: 'constructed', power: 2, people: 2, free: 1 }, { id: 'table-cccc', name: 'Zoe', format: 'commander', power: 0, people: 3, free: 1 }, { id: 'table-dddd', name: 'Max Power', format: 'commander', power: 3, people: 2, free: 1 }];

/** The app with a friends list. s.F = what the list says, s.sent = every request [what, body], s.room = the open room. */
async function app(b, { F = FULL(), room = null, phone = false, w = 1920, h = 1080, state = {}, relay = RELAY, hash = '#/online' } = {}) {
  const s = fakeServer({ decks: { [DECK]: 'Commander\n1 Krenko, Mob Boss\n\nDeck\n99 Mountain' } }), orig = s.answer;
  Object.assign(s, { F, room, sent: [], people: null, door: [], open: false, online: 'ready', more: {} });
  const view = () => { if (!s.room) return { ok: true, hosting: false }; const r = s.room, seats = [{ seat: 1, kind: 'host', name: 'Hana', deck: 'Goblins at home', commander: 'Krenko, Mob Boss', ready: true, friend: s.F.code }];
    r.seats.forEach((x, i) => { x.sid ??= 's' + i; seats.push({ seat: i + 2, sid: x.sid, ...(x.kind === 'ai' ? { kind: 'ai', name: ['Aria', 'Bram', 'Cyra', 'Dorn', 'Esme'][i], deck: x.deck?.precon || 'Random precon', spec: x.deck || { random: true }, ...(x.style ? { style: x.style } : {}) } : (s.guests || [])[i] ? { kind: 'friend', connected: true, via: 'online', ...s.guests[i] } : { kind: 'open', ...(s.gone || [])[i] }) }); });
    return { ok: true, hosting: true, code: ROOM, format: r.format, open: !!r.open, power: r.power || 0, free: seats.filter(x => x.kind === 'open').length, ...(r.open ? { quick: true } : {}), seats, chat: [], started: false, door: s.door, lan: { enabled: false }, online: { enabled: true, status: s.online, relay: 'wss://relay.example' }, internet: { enabled: false }, ...s.more }; };
  s.answer = r => { const u = new URL(r.request().url()).pathname, body = () => JSON.parse(r.request().postData() || '{}'), f = /^\/api\/online\/friends(?:\/(\w+))?$/.exec(u);
    if (f) { const what = f[1]; if (!what) return r.fulfill({ json: s.F }); const x = body(); if (what === 'proof') return r.fulfill({ json: { ok: true, proof: 'PROOF.' + x.room } });
      s.sent.push([what, x]); const no = s.on?.(what, x); return r.fulfill({ json: no ? { ...s.F, ok: false, error: no } : s.F }); }
    if (u === '/api/online/seat') { const q = body(); s.sent.push(['SEAT', q]); const no = s.onSeat?.(q); if (no) return r.fulfill({ json: { ok: false, error: no } }); seatChange(s.room, q); return r.fulfill({ json: view() }); }
    if (u === '/api/online/host') { const x = body(); s.sent.push(['HOST', structuredClone(x)]); s.room = { ...x, seats: x.seats || s.room.seats }; return r.fulfill({ json: view() }); }
    if (u === '/api/online/stop') { s.room = null; s.sent.push(['STOP', {}]); return r.fulfill({ json: { ok: true } }); }
    if (u === '/api/online/lobby') return r.fulfill({ json: view() });
    const j = { '/api/status': { ready: true, status: 'idle', done: 0, total: 0, platform: 'desktop', os: 'windows', online: true, ...(s.people ? { people: s.people } : {}) }, '/api/online/info': { ok: true, ready: true, hosting: !!s.room, relayDefault: relay, lanPort: 7780, addresses: [], graceSeconds: 180, appVersion: '0.3.6' }, '/api/online/discover': { ok: true, games: [] } }[u];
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
/** A tab, also from the first page, where the row of tabs is not shown (its three ways in go to the same pages). */
const to = (p, tab) => p.evaluate(t => document.querySelector(`[data-tab="${t}"]`).click(), tab);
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
cases['friends: every button'] = async b => {
  const { s, p, did, clear, close } = await app(b);
  eq('the friends are the first tab', await p.locator('[data-tab][aria-selected="true"]').textContent(), 'Friends2');
  eq('opened with my name', did('open')[0]?.[1], { name: 'Hana', relay: RELAY, here: true });
  eq('who is there', await p.locator('.fr-list').first().locator('.ol-who').allTextContents(), ['Ben', 'Olga the Unyielding', 'Cat', 'Dan', 'Bartholomew the Great']);
  eq('what they do', await p.locator('.fr-list').first().locator('.ol-main .dim').allTextContents(), ['Online', 'Invited, waiting for an answer', 'In a game', 'Not online', 'Not online']);
  eq('only who is there can be invited', await p.locator('.fr-list').first().locator('[data-act="invite"]').count(), 2);
  await unfold(p, '#frAddBox'); eq('my code, readable', await p.locator('#frCode').textContent(), 'K7QP-4MXA-W2TB');
  clear(); await act(p, 'accept').click(); await act(p, 'refuse').click(); await act(p, 'no').click(); await act(p, 'forget').click(); await sleep(200);
  eq('accept, no thanks, not now, take it back', did('accept', 'refuse', 'answer', 'forget').map(x => [x[0], x[1].id || x[1].code, x[1].ok]), [['accept', id('F'), undefined], ['refuse', id('F'), undefined], ['answer', id('A'), false], ['forget', code('G'), undefined]]);
  clear(); await act(p, 'more').click(); await p.locator('.fr-under [data-act="remove"]').click(); await press(p, 'Remove'); await p.locator('.fr-under [data-act="block"]').click(); await press(p, 'Block');
  eq('remove and block ask first', did('remove', 'block').map(x => [x[0], x[1].id]), [['remove', id('A')], ['block', id('A')]]);
  await p.locator('.fr-blocked summary').click(); await act(p, 'unblock').click(); await sleep(150); eq('unblock', did('unblock')[0]?.[1].code, code('H'));
  clear(); await p.fill('#frAddCode', 'g7qp-4mxa-w2tb'); await p.keyboard.press('Enter'); await sleep(200); eq('add by code', [did('add')[0]?.[1], await p.inputValue('#frAddCode')], [{ code: 'g7qp-4mxa-w2tb' }, '']);
  s.on = w => w === 'add' && 'A friend code has 12 letters and numbers.'; await p.fill('#frAddCode', 'nonsense'); await p.keyboard.press('Enter'); await sleep(200);
  eq('a wrong code: the reason, and it stays to be corrected', [(await toasts(p)).at(-1), await p.inputValue('#frAddCode')], ['A friend code has 12 letters and numbers.', 'nonsense']); s.on = null;
  await p.fill('#frName', ''); await p.keyboard.press('Tab'); clear(); await p.keyboard.press('Shift+Tab'); await p.locator('#frAdd button').click(); await sleep(200); eq('without a name nothing goes out', did('add').length, 0);
  s.F = { ...s.F, friends: s.F.friends.map(f => ({ ...f, state: 'offline', invited: undefined })), invites: [], asks: [] }; await sleep(news);
  eq('they went away: seen without a click', [await p.locator('[data-act="invite"]').count(), await p.locator('.panel-title .dim').first().textContent(), await p.locator('[data-tab="friends"]').textContent()], [0, 'Nobody online right now', 'Friends']);
  await close();
};
cases['invite with one click'] = async b => {
  const { s, p, did, clear, close } = await app(b); s.online = 'connecting'; clear();
  await act(p, 'invite').click(); await sleep(500);
  eq('the table opens for friends only, 1 against 1, with my deck', did('HOST').map(x => [x[1].open, x[1].seats, x[1].deck, x[1].online, x[1].format]), [[false, [{ kind: 'friend' }], { file: DECK }, true, 'commander']]);
  eq('and shows the room', await p.locator('#olCode').textContent(), ROOM);
  eq('no invite before the link is there', did('invite').length, 0);
  s.online = 'ready'; await sleep(900); eq('then it goes out', did('invite').map(x => x[1].id), [id('A')]);
  s.F.friends[0].invited = 'sent'; await sleep(news); eq('the room says so', await p.locator('#olInvite .ol-row').first().textContent(), 'BenInvited, waiting for an answerInvited');
  await to(p, 'friends'); eq('the list is there beside the room', await p.locator('.fr-start .notice').textContent().then(t => /Your table is open/.test(t)), true);
  clear(); await act(p, 'invite').click(); await sleep(700); eq('the next invite needs no new table', [did('HOST').length, did('invite').length], [0, 1]);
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
cases['find a game'] = async b => {
  const x = await app(b, { F: { ...FULL(), invites: [], asks: [], tables: TABLES } }), { s, p, got, did } = x; await to(p, 'find'); await sleep(300);
  eq('looks while the page is open', did('look').at(-1)[1], { on: true });
  eq('the tables', await p.locator('.fr-table').allTextContents().then(l => l.map(t => t.replace(/\s+/g, ' ').trim())), ['Pal Friend2 seats free Commander4 peopleCasual decks Ask to join', 'Bartholomew the Great1 seat free Constructed1 against 1Strong decks Ask to join', 'Zoe1 seat free Commander3 peopleAny strength Ask to join', 'Max Power1 seat free Commander1 against 1No limits Ask to join']);
  await act(p, 'knock', 1).click(); await sleep(200); eq('asks at that table', did('knock')[0][1], { table: 'table-bbbb' });
  s.F = { ...s.F, knock: { table: 'table-bbbb', state: 'waiting', name: 'Bartholomew the Great' } }; await sleep(news);
  eq('says that it waits; no second table meanwhile', [/Asking Bartholomew the Great/.test(await p.locator('.fr-knock').textContent()), await p.locator('[data-act="knock"]:not([disabled])').count()], [true, 0]);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'asking 1920x1080.png') });
  for (const [st, words] of [['no', /said no/], ['full', /full/], ['gone', /closed/], ['late', /didn't answer/], ['slow', /Wait a minute/], ['busy', /Too many people/]]) { s.F = { ...s.F, knock: { ...s.F.knock, state: st } }; await sleep(news); eq('words for ' + st, words.test(await p.locator('.fr-knock').textContent()), true); }
  x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(x.lobby({}, { quick: true }))); });
  s.F = { ...s.F, knock: { table: 'table-bbbb', name: 'Bartholomew the Great', state: 'in', code: ROOM, pass: 'PASS'.repeat(6), host: code('Z') } }; await p.waitForSelector('#olGList .ol-row', { timeout: 6000 });
  const hi = got.find(m => m.type === 'hello'); eq('let in: goes in by itself, once, with the pass', [hi.room, hi.pass, got.filter(m => m.type === 'hello').length], [ROOM, 'PASS'.repeat(6), 1]);
  eq('only the ready phrases there', [await p.locator('#olGChat form').isVisible(), await p.locator('.ol-quick-note').isVisible()], [false, true]);
  await sleep(news); eq('still once', got.filter(m => m.type === 'hello').length, 1);
  x.clear(); await p.click('#olGLeave'); await press(p, 'Leave'); await sleep(news); eq('left: the seat is given back, and not taken again', [did('unknock').length, got.filter(m => m.type === 'hello').length], [1, 1]);
  await to(p, 'host'); await sleep(200); eq('away from the page: looks no more', s.sent.filter(y => y[0] === 'look').every(y => y[1].on === false) , true);
  await x.close();
  const e = await app(b, { F: EMPTY() }); await to(e.p, 'find'); await sleep(300); e.clear();
  await e.p.click('[data-people="4"]'); await e.p.click('[data-power="2"]'); await act(e.p, 'open').click(); await sleep(400);
  eq('nobody there: my own table for anyone', e.did('HOST').map(y => [y[1].open, y[1].power, y[1].seats.length]), [[true, 2, 3]]); await e.close();
};
cases['the door of my table'] = async b => {
  const room = { open: true, power: 1, format: 'commander', seats: [{ kind: 'friend' }, { kind: 'friend' }, { kind: 'ai' }] };
  const x = await app(b, { room, F: { ...FULL(), knocks: [person('K', 'Kim')], tableSays: 'listed' }, state: { 'app.online': JSON.stringify({ name: 'Hana', deck: 'file:' + DECK, seats: ['friend', 'friend', 'ai'], format: 'commander', online: true }) } }), { s, p, did } = x;
  s.door = [{ id: 'link-123456789012', name: 'Web Guy' }]; s.guests = [{ id: 'g1', name: 'Nice Stranger', stranger: true, friend: code('N'), deck: 'Own deck', ready: false }]; await sleep(news);
  eq('who asks', await p.locator('#olDoor .ol-who').allTextContents(), ['Kim', 'Web Guy']);
  eq('somebody from a browser can only be let in or not', await p.locator('#olDoor .ol-row').nth(1).locator('button').allTextContents().then(l => l.map(t => t.trim())), ['Let in', 'No']);
  eq('the list has it', await p.locator('#olWhoNote').textContent(), 'On the open list · Casual decks');
  if (SHOTS) for (const [w, h] of [[2560, 1440], [1920, 1080], [1280, 720]]) { await p.setViewportSize({ width: w, height: h }); await sleep(250); eq(`${w}x${h}: the door fits`, await misfits(p), []); await p.screenshot({ path: path.join(SHOTS, `door ${w}x${h}.png`) }); }
  x.clear(); await act(p, 'letIn').click(); await sleep(150); await act(p, 'letNo', 1).click(); await sleep(150); eq('let in, no', did('let').map(y => y[1]), [{ id: id('K'), ok: true }, { id: 'link-123456789012', ok: false }]);
  await unfold(p, '.ol-rowmore, #olTableOpts'); await p.locator('#olList [data-act="addFriend"]').click(); await sleep(150); eq('add friend at the table', did('add')[0]?.[1], { code: code('N'), name: 'Nice Stranger' });
  await p.locator('#olList [data-act="block"]').click(); await press(p, 'Block'); eq('block at the table names the seat', did('block')[0]?.[1], { guest: 'g1' });
  await p.click('[data-wopen="0"]'); await sleep(300); eq('friends only again: the same table', did('HOST').map(y => [y[1].open, y[1].power, 'seats' in y[1]]), [[false, 1, false]]);   // (the seats stay as they are)
  eq('and the free chat is back', await p.locator('#olChat form').isVisible(), true);
  await x.close();
};
cases['a seat more'] = async b => {
  const x = await app(b, { F: EMPTY() }), { p, s, did } = x;
  await p.click('[data-people="3"]'); await act(p, 'openMine').click(); await p.waitForSelector('#olList .ol-row');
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
  s.online = 'connecting'; await p.click('[data-people="3"]'); await act(p, 'openMine').click(); await p.waitForSelector('#olList .ol-row'); eq('no link yet', [await step(), await gold()], ['Making your link…', []]);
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
  eq('three ways in, no tabs, no codes, no empty list', [await p.locator('.fr-ways h2').allTextContents(), await p.locator('.ol-tabs').isVisible(), await p.locator('#frCode').isVisible(), await p.locator('#frMain .ol-row').count(), await p.locator('#olSettings').isVisible()], [['Play with a friend', 'Find players', 'I have a link or a code'], false, false, 0, false]);
  eq('one gold button, my deck is there', [await gold(), await p.locator('#frDeck').inputValue()], [['Make a link for a friend'], 'file:' + DECK]);
  await act(p, 'openMine').click(); await sleep(200); eq('no name: says what to do', [did('HOST').length, (await toasts(p)).at(-1)], [0, 'Type your name first, so the others know who you are.']);
  await p.fill('#frName', 'Pia'); await p.fill('#frLink', 'not a link'); await p.click('[data-act="useLink"]'); await sleep(300); eq('a wrong code: the reason, on the page that joins', [await p.locator('#olJCode').inputValue(), (await p.locator('#olJoinErr').textContent()).trim().length > 10], ['not a link', true]);
  const hints = q => q.locator('.fr-ways p.small').evaluateAll(l => l.filter(e => e.checkVisibility()).length), y = await app(b, { F: EMPTY(), state: { 'app.online': '{"name":"Pia","did":{"link":1,"find":1}}' } });
  await to(p, 'friends'); eq('what was done once is explained no more', [await hints(p), await hints(y.p)], [2, 0]); await y.close();
  await p.context().grantPermissions(['clipboard-read', 'clipboard-write']); const paste = async t => { await p.evaluate(t => navigator.clipboard.writeText(t), t); await p.focus('#frLink'); await p.keyboard.press('Control+V'); };
  x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(x.lobby())); if (m.type === 'deck') { ws.send(JSON.stringify({ type: 'deckOk', name: m.name, cards: 100 })); ws.send(JSON.stringify(x.lobby({ deck: m.name }))); } });
  await paste(ROOM.slice(0, 3)); await sleep(300); eq('half a code waits', await p.locator('#frLink').inputValue(), ROOM.slice(0, 3)); await p.fill('#frLink', '');
  await paste('https://relay.example/' + ROOM); await p.waitForSelector('#olGList .ol-row'); await sleep(400); eq('with a link: in, with the deck, only "I\'m ready" is left', [x.got.find(m => m.type === 'deck')?.name, await gold(), await p.locator('#olGWhy').textContent()], ['Goblins at home', ["I'm ready"], "Press I'm ready when you like this deck."]);
  await x.close();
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
  await p.click('[data-people="4"]'); await act(p, 'openMine').click(); await p.waitForSelector('#olList .ol-row'); await sleep(news); x.clear(); await fits('open');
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
  await p.click('[data-open="1"]'); await p.click('[data-hpower="3"]'); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'host setup anyone 1920x1080.png') });
  eq('fits', await misfits(p), []); await p.click('#olOpen'); await sleep(300); eq('opened for anyone', did('HOST').map(y => [y[1].open, y[1].power, y[1].seats, y[1].online]), [[true, 3, [{ kind: 'friend' }], true]]);
  await x.close();
};
cases['look for players'] = async b => {
  const on = { where: 'looking-for-players', talk: true }, x = await app(b, { F: { ...EMPTY(), tableSays: 'listed' } }), { s, p, did } = x;
  await to(p, 'host'); await p.click('[data-open="1"]'); await sleep(news); eq('a relay without a channel: nothing of it', await p.locator('#olSeekSet').isVisible(), false);
  s.F = { ...s.F, seek: { ...on, on: false } }; await sleep(news);
  eq('offered, never by itself, and said what and where', [await p.locator('[data-seekon]').isChecked(), /your name, the free seats and a link.*#looking-for-players on the Proliferate Discord/.test(await p.locator('#olSeekSet').textContent()), await p.locator('[data-min]').count()], [false, true, 0]);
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
  eq('Find a game, and what is it with this link', [await p.locator('[data-tab][aria-selected="true"]').textContent(), did('peek')[0][1], did('knock').length], ['Find a game', { table: T }, 0]);
  s.F = { ...s.F, link: { table: T, known: true, open: true, name: 'Zoe <b>', format: 'commander', power: 1, people: 4, free: 2, talk: true } }; await sleep(news);
  eq('who is looking', (await p.locator('.fr-link > div').textContent()).trim(), 'Zoe <b> is looking for playersCommander · 4 people · Casual decks · 2 of 4 seats open · they talk on Discord'); eq('fits', await misfits(p), []); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'link in the app.png') });
  await p.locator('.fr-link [data-act="knock"]').click(); await sleep(150); eq('asks when the person says so', did('knock')[0][1], { table: T });
  s.F = { ...s.F, link: { table: T, known: true, open: false } }; await sleep(news); eq('too late: said', /not looking for players any more/.test(await p.locator('.fr-link').textContent()), true);
  await to(p, 'join'); await p.fill('#olJCode', 'https://relay.example.org/t/' + T); x.clear(); await p.click('#olJoin'); await sleep(300); eq('pasted under Join: the same', did('peek')[0]?.[1], { table: T });
  await x.close();
};
cases['when the line is not there'] = async b => {
  for (const [st, words] of [['old', /not switched on/], ['full', /Too many people/], ['error', /can't be reached/], ['elsewhere', /another Proliferate/], ['connecting', /Connecting/]]) {
    const x = await app(b, { F: { ...EMPTY(), status: st } }); await unfold(x.p, '#frAddBox'); eq(`${st}: words, and it fits`, [words.test(await x.p.locator('#frMain').textContent() + await x.p.locator('#frLine').textContent()), await misfits(x.p)], [true, []]);
    if (st === 'elsewhere') { x.clear(); await act(x.p, 'here').click(); await sleep(150); eq('use it here', x.did('open')[0]?.[1].here, true); } await x.close();
  }
  const x = await app(b, { relay: '' }); eq('no online rooms: Host first, the friends tab says why', await x.p.locator('[data-tab][aria-selected="true"]').textContent(), 'Host a game');
  await to(x.p, 'friends'); eq('why', /needs the online rooms/.test(await x.p.locator('#olBody').textContent()), true); eq('nothing asked', x.did('open', 'look').length, 0); await x.close();
};
cases['on the other pages'] = async b => {
  const x = await app(b, { hash: '' }), { s, p, did } = x; s.people = { playing: false, invites: [{ id: id('A'), name: 'Ben', code: 'W3XZ9T', free: 1, format: 'commander', at: 5 }], asks: [], knocks: [] }; await sleep(5600);
  eq('an invite is said once, with a button, and stands at the menu', [(await toasts(p)).filter(t => /invites you/.test(t)), await p.locator('.nav-item[data-route="online"] .fr-badge').textContent()], [['Ben invites you to a game'], '1']);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'invite on Home 1920x1080.png') });
  x.answers((ws, m) => { if (m.type === 'hello') ws.send(JSON.stringify(x.lobby())); }); await p.locator('.toast button', { hasText: 'Join' }).click(); await p.waitForSelector('#olGList .ol-row', { timeout: 8000 });
  eq('Join goes straight to the table', x.got.find(m => m.type === 'hello').room, 'W3XZ9T');
  s.people = { playing: false, invites: [], asks: [], knocks: [] }; await sleep(5200); eq('nothing new: no number', await p.locator('.nav-item .fr-badge').count(), 0); await x.close();
};
cases['the browser page at an open table'] = async b => {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone: true }); let ws0;
  await ctx.route(/\/r\/[A-Z0-9]{6}$/, r => r.fulfill({ body: fs.readFileSync(path.join(WEB, 'app/join.html')), contentType: 'text/html' }));
  await ctx.routeWebSocket(/\/r\/[A-Z0-9]{6}$/, ws => { ws0 = ws; ws.onMessage(t => { if (JSON.parse(t).type === 'hello') ws.send('{"type":"waiting","text":"The host is asked whether you may join."}'); }); });
  await p.goto(`${ORIGIN}/r/${ROOM}`); await p.fill('#name', 'Gus'); await p.click('#go'); await p.waitForSelector('#door:not([hidden])'); await sleep(200);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'browser waits phone.png') });
  eq('waits, with words', [await p.locator('#lobby').isVisible(), /host is asked/.test(await p.locator('#door').textContent())], [false, true]);
  ws0.send('{"type":"waiting","text":"Every seat is taken right now."}'); await sleep(150); eq('somebody else got the seat: said', await p.locator('#doorWhat').textContent(), 'Every seat is taken right now.');
  ws0.send(JSON.stringify({ type: 'lobby', room: ROOM, format: 'commander', host: 'Hana', name: 'Gus', key: 'KEY', protocol: 1, app: '0.3.6', chat: [], quick: true, seats: [{ seat: 1, kind: 'host', name: 'Hana' }, { seat: 2, kind: 'friend', name: 'Gus', you: true }] })); await p.waitForSelector('#seats .ol-row');
  eq('let in', [await p.locator('#door').isVisible(), await p.locator('#lobby').isVisible()], [false, true]); await close();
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

const b = await browser();
for (const [name, run] of Object.entries(cases)) if (!only.length || only.some(o => name.startsWith(o))) try { await run(b); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${String(e.message || e).slice(0, 500)}`); }
eq('no page error', b.errors, []);
await b.close();
console.log(`${passed} passed, ${failed} failed`);
process.exit(failed || !passed ? 1 : 0);
