// A friend's page (join.html) and Play with friends in the app, against a made-up host: it fits every screen, and every way it can go wrong has words.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/friends.browser.mjs [case ...]      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> keeps pictures
// exit code 0 = every case passed. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, seatChange, sleep, go, read, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), only = process.argv.slice(2), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const CODE = 'K7QP4M', URL_ = `${ORIGIN.replace('http', 'ws')}/r/${CODE}`;

/** The host: answers the lobby messages of one friend. h.say(m) sends, h.lobby({...}) sends the room. */
function hostOf(ctx, { room = CODE, onHello } = {}) {
  const h = { got: [], ready: false, deck: null, started: false, open: true, muted: null, sockets: [], room };
  h.lobby = more => h.say({ type: 'lobby', room: h.room, format: 'commander', host: 'Hana', you: 'g1', name: 'Gus', key: 'KEY', started: h.started, protocol: 1, app: '0.3.6', chat: [{ type: 'chat', from: 'Olga', text: 'Good luck, have fun', at: 1 }],
    seats: [{ seat: 1, kind: 'host', name: 'Hana', deck: 'Mutant Menace', commander: 'The Wise Mothman', ready: true }, { seat: 2, kind: 'friend', name: 'Gus', you: true, connected: true, via: 'home', ready: h.ready, ...(h.deck ? { deck: h.deck, commander: 'Lathril, Blade of the Elves' } : {}) },
      { seat: 3, kind: 'friend', name: 'Bartholomew the Great', deck: 'A deck with a rather long name', commander: 'Asmoranomardicadaistinaculdacar', ready: true, connected: true, via: 'online' }, { seat: 4, kind: 'open' }], ...more });
  h.say = m => h.sockets.at(-1)?.send(JSON.stringify(m));
  return ctx.routeWebSocket(/\/(r|g)\/[A-Z0-9]{6}$/, ws => {
    if (!h.open) { ws.close({ code: 1011 }); return; }
    h.sockets.push(ws);
    ws.onMessage(t => {
      const m = JSON.parse(t); h.got.push(m);
      if (m.type === 'hello') { if (onHello) onHello(h, m); else h.lobby(); }
      if (m.type === 'deck') { h.deck = m.random ? 'Elven Empire' : m.name; h.say({ type: 'deckOk', name: h.deck, commander: 'Lathril, Blade of the Elves', cards: 100 }); h.lobby(); }
      if (m.type === 'ready') { h.ready = m.ready; h.lobby(); }
    });
  }).then(() => h);
}
/** What is wider than the screen, cut off or too small for a finger. */
const misfits = (p, touch) => p.evaluate(touch => {
  const bad = [], W = innerWidth, wide = document.scrollingElement.scrollWidth;
  if (wide > W) bad.push(`scrolls sideways: ${wide} > ${W}`);
  for (const e of document.querySelectorAll('button, a.btn, input, textarea, h1, h2, h3, p, .ol-row, .ol-who, .ol-badges, .notice')) {
    const r = (e.type === 'checkbox' && e.closest('label') || e).getBoundingClientRect(); if (!r.width || !r.height) continue;   // (a box is tapped with its words)
    const n = (e.textContent || e.placeholder || '').trim().slice(0, 30);
    if (r.right > W + 1 || r.left < -1) bad.push('outside: ' + n);
    if (e.scrollWidth > e.clientWidth + 1 && !/TEXTAREA|INPUT/.test(e.tagName)) bad.push('cut off: ' + n);
    if (touch && /BUTTON|^A$|INPUT/.test(e.tagName) && r.height < 40) bad.push(`small: ${n} ${Math.round(r.height)}`);
  }
  return [...new Set(bad)];
}, touch);
async function joinPage(b, { phone = false, w = 1440, h = 900 } = {}, o) {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone });
  await ctx.addInitScript(() => localStorage.setItem('join.way', 'browser'));   // (they chose the browser before: common/ownapp.js)
  await ctx.route(/\/r\/[A-Z0-9]{6}$/, r => r.fulfill({ body: fs.readFileSync(path.join(WEB, 'app/join.html')), contentType: 'text/html' }));
  const host = await hostOf(ctx, o);
  await p.setViewportSize({ width: w, height: h });
  const open = async () => { await p.goto(`${ORIGIN}/r/${CODE}`); await sleep(300); };
  await open();
  return { p, host, open, ctx, close };
}
const join = async p => { await p.fill('#name', 'Gus'); await p.click('#go'); };
const err = p => p.waitForFunction(() => document.querySelector('#err').textContent.trim() && document.querySelector('#lobby').hidden && document.querySelector('#err').textContent.trim(), null, { timeout: 15000 }).then(x => x.jsonValue(), () => '');

const cases = {};
/* 0.3.8: a browser that keeps nothing for a site (all cookies blocked, some apps' own browsers): the page's script ended at its first look, and Join did nothing */
cases['a browser that keeps nothing'] = async b => {
  const { p, host, ctx, open, close } = await joinPage(b); await ctx.addInitScript(() => { for (const k of ['localStorage', 'sessionStorage']) Object.defineProperty(window, k, { get() { throw new DOMException('Access is denied for this document.', 'SecurityError'); } }); });
  await open(); const way = p.locator('#ownApp button, .ownapp button, [data-way="browser"]').filter({ hasText: /browser/i }).first(); if (await way.isVisible().catch(() => false)) await way.click();
  await join(p); eq('Join gets in', await p.waitForSelector('#seats .ol-row', { timeout: 6000 }).then(() => true, () => false), true);
  eq('the host heard the name', host.got.filter(m => m.type === 'hello').map(m => m.name), ['Gus']); await close();
};
/* 0.3.8: "Go back as Gus" into a room that was closed meanwhile said "The room doesn't answer yet. Trying again…" for ten minutes and nothing else */
cases['back to a room that is gone'] = async b => {
  const { p, host, open, close } = await joinPage(b); await join(p); await p.waitForSelector('#seats .ol-row'); await p.evaluate(() => sessionStorage.clear()); host.open = false; await open();
  const says = await p.waitForFunction(() => /new link/.test(document.querySelector('#finding').textContent) && document.querySelector('#finding').innerText.replace(/\s+/g, ' ').trim(), null, { timeout: 15000 }).then(x => x.jsonValue(), () => p.locator('#finding').innerText());
  eq('what may have happened and what to do', says.replace(/\d+ s/, 'N s'), "Your host's PC doesn't answer. If it only sleeps, your seat is kept. If Proliferate was closed there, ask your host for a new link. Reconnecting in N s… Stop"); await close();
};
/* 0.3.8: the browser was closed in the middle of the game, the link is opened again, and the name typed as before: that seat, not "ask your host for a return code" */
cases['Join with the old name while the game runs'] = async b => {
  const { p, host, open, close } = await joinPage(b, {}, { onHello: (h, m) => m.key === 'KEY' ? h.lobby({ started: true }) : h.closed ? h.say({ type: 'refused', back: true, text: 'The game is already running. If you were in it, ask your host for a return code and type it here. If not, press Join again when it is over.' }) : h.lobby() });
  await join(p); await p.waitForSelector('#seats .ol-row'); host.closed = true; await p.evaluate(() => sessionStorage.clear()); await open();
  await join(p).catch(() => {}); const inside = await p.waitForSelector('#seats .ol-row', { timeout: 6000 }).then(() => true, () => false);
  eq('Join goes back to it', [inside, host.got.filter(m => m.type === 'hello').at(-1).key], [true, 'KEY']);
  await p.evaluate(() => { sessionStorage.clear(); localStorage.removeItem('online.rooms'); }); await open(); await p.fill('#name', 'Zed'); await p.click('#go'); eq('somebody else reads why not', /already running/.test(await err(p)), true);
  await close();
};
/* 0.3.8: "everything should just automatically work": the link opened again after the browser was closed: no button, no name, no code */
cases['closed and opened again: back by itself'] = async b => {
  const { p, host, open, ctx, close } = await joinPage(b, {}, { onHello: (h, m) => m.key === 'KEY' || !h.closed ? h.lobby({ started: !!h.closed }) : h.say({ type: 'refused', back: true, text: 'The game is already running. If you were in it, ask your host for a return code and type it here. If not, press Join again when it is over.' }) });
  await join(p); await p.waitForSelector('#seats .ol-row'); host.closed = true;
  const second = await ctx.newPage(); await second.goto(`${ORIGIN}/r/${CODE}`); await sleep(1200);
  eq('the seat is in use in another tab: this one asks, and takes nothing', [await second.locator('[data-back]').allTextContents(), await second.locator('#lobby').isVisible(), host.got.filter(m => m.type === 'hello').length], [['Go back as Gus'], false, 1]); await second.close();
  await p.evaluate(() => sessionStorage.clear()); await open(); const inside = await p.waitForSelector('#seats .ol-row', { timeout: 5000 }).then(() => true, () => false);
  eq('back without a click', [inside, host.got.filter(m => m.type === 'hello').map(m => m.key)], [true, ['', 'KEY']]);
  await p.click('#leave'); await p.click('#leave'); await open(); await sleep(900); eq('who left for good is not brought back', [await p.locator('#lobby').isVisible(), await p.locator('#go').isVisible()], [false, true]);
  await close();
};
/* 0.3.8: "Every seat is taken ... then press Join again": the host adds a seat, and the friend sat before the page without knowing */
cases['room full: in as soon as there is a seat'] = async b => {
  for (const phone of [false, true]) {
    const full = { type: 'refused', text: 'Every seat for a friend is taken. Ask your host for one more (they see your name and a button for it), then press Join again.' };
    const { p, host, close } = await joinPage(b, phone ? { phone, w: 390, h: 844 } : { w: 1920, h: 1080 }, { onHello: (h, m) => m.key === 'KEY' || h.seat ? h.lobby() : h.say(full) });
    await join(p); eq('what happens now', await err(p), 'Every seat is taken. Your host sees your name and can add a seat for you. Keep this page open: you go in by yourself.'); eq('it fits', await misfits(p, phone), []);
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `full ${phone ? 'phone' : 'pc'}.png`) });
    host.seat = true; eq('a seat: in without a click', await p.waitForSelector('#seats .ol-row', { timeout: 12000 }).then(() => true, () => false), true); await sleep(300);
    eq('and a deck comes as ever, no error left', [host.got.filter(m => m.type === 'deck').length, await p.locator('#err').textContent()], [1, '']); await close();
  }
};
/* Android's keyboard offers the copied list and puts it in without a "paste"; and a list that was never sent is still the deck they mean */
cases['own list on a phone'] = async b => {
  const LIST = 'Commander\n1 Krenko, Mob Boss\nDeck\n99 Mountain', decks = h => h.got.filter(m => m.type === 'deck' && !m.random).map(m => m.text);
  const { p, host, close } = await joinPage(b, { phone: true, w: 393, h: 420 });   // (the keyboard is open)
  await join(p); await p.waitForSelector('#seats .ol-row'); await sleep(300); await p.click('#ownDeck'); await p.focus('#deckText');
  await p.evaluate(t => document.execCommand('insertText', false, t), LIST); await sleep(300);
  eq('a list the keyboard put in goes to the host by itself, once', decks(host), [LIST]);
  await p.click('#ownDeck'); await p.evaluate(() => { document.querySelector('#deckText').value = 'Commander\n1 Purphoros, God of the Forge\nDeck\n99 Mountain'; });
  await p.click('#ready'); await sleep(200);
  eq('"I\'m ready" beside a list that was not sent: the list goes first', [decks(host).length, host.got.some(m => m.type === 'ready')], [2, false]);
  await p.click('#ready'); await sleep(200); eq('... then ready', host.got.some(m => m.type === 'ready'), true);
  await close();
};
/* the page as the light screens are measured: 44 px, 12 px, nothing off the screen, upright and on its side */
cases['every phone'] = async b => {
  const { audit, SIZES } = await import('./phoneaudit.mjs'), { p, open, close } = await joinPage(b, { phone: true });
  for (const s of SIZES) { const [w, h] = s.split('x').map(Number); await p.evaluate(() => { sessionStorage.clear(); localStorage.clear(); }); await p.setViewportSize({ width: w, height: h }); await open(); await sleep(200);
    eq(`${s}: the way in`, await p.evaluate(audit, {}), []); await join(p); await p.waitForSelector('#seats .ol-row'); await sleep(300); eq(`${s}: the room`, await p.evaluate(audit, {}), []);
    await p.click('#ownDeck'); await sleep(200); eq(`${s}: an own list`, await p.evaluate(audit, {}), []); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `join ${s}.png`) });
    eq(`${s}: letters you type are 16 px (an iPhone zooms in on smaller ones)`, await p.evaluate(() => [...document.querySelectorAll('#page :is(input, textarea, select)')].filter(e => parseFloat(getComputedStyle(e).fontSize) < 16).map(e => e.id)), []); }
  await close();
};
for (const [name, w, h, phone] of [['360x740', 360, 740, true], ['390x844', 390, 844, true], ['768x1024', 768, 1024, true], ['1440x900', 1440, 900, false]]) cases[name] = async b => {
  const { p, host, close } = await joinPage(b, { phone, w, h }), at = async what => { eq(`${name}, ${what}: everything fits and can be tapped`, await misfits(p, phone), []); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `${name} ${what}.png`) }); };
  await at('join');
  await join(p); await p.waitForSelector('#seats .ol-row'); await at('room');
  eq(`${name}: a ready-made deck came by itself, once`, [await p.locator('#ready').isDisabled(), host.got.filter(m => m.type === 'deck')], [false, [{ type: 'deck', random: true }]]);
  await p.click('#ownDeck'); await at('own list'); await p.click('#ownDeck');
  await p.click('#randomDeck'); await p.waitForSelector('#deckNote .notice.good'); await p.click('#ready'); await sleep(200); await at('ready');
  if (h < 1000) eq(`${name}: "I'm ready" is on the screen without scrolling`, await p.evaluate(() => { scrollTo(0, 0); const r = document.querySelector('#ready').getBoundingClientRect(); return r.bottom <= innerHeight; }), true);
  const mute = p.locator('[data-mute="Bartholomew the Great"]'); await mute.click(); eq(`${name}: muted`, await mute.textContent(), 'Muted');
  host.say({ type: 'chat', from: 'Bartholomew the Great', text: 'hey', at: 2 }); host.say({ type: 'chat', from: 'Hana', text: 'One sec', at: 3 }); await sleep(150);
  eq(`${name}: his words stay away, hers come`, await p.locator('#chat').textContent(), 'Olga Good luck, have funHana One sec');
  await close();
};
/* fb-0322: with a pasted list the page is taller than a laptop's window, and it couldn't be scrolled: "I'm ready" was out of reach (Playwright's own click hides that, so this one turns the wheel). */
for (const [w, h] of [[1280, 600], [1440, 900], [390, 844]]) cases[`scroll ${w}x${h}`] = async b => {
  const { p, close } = await joinPage(b, { w, h, phone: w < 500 }), seen = sel => p.evaluate(sel => { const r = document.querySelector(sel).getBoundingClientRect(); return r.top >= 0 && r.bottom <= innerHeight; }, sel);
  await join(p); await p.waitForSelector('#seats .ol-row'); await p.click('#ownDeck');
  await p.evaluate(() => { document.querySelector('#deckText').value = 'Commander\n1 Lathril, Blade of the Elves\n\nDeck\n' + '1 Llanowar Elves\n'.repeat(99); scrollTo(0, 0); });
  await p.mouse.move(w / 2, 40);
  for (let i = 0; i < 12; i++) { await p.mouse.wheel(0, 300); await sleep(30); }
  await sleep(200); eq(`${w}x${h}: the wheel reaches the end of the page`, await seen('#quick'), true);
  for (let i = 0; i < 40 && !await seen('#ready'); i++) { await p.mouse.wheel(0, -60); await sleep(30); }
  eq(`${w}x${h}: the wheel brings "I'm ready" on the screen`, await seen('#ready'), true);
  await close();
};
cases['a deck, step by step'] = async b => {
  const { p, host, close } = await joinPage(b, { phone: true, w: 390, h: 844 }), gold = () => p.evaluate(() => [...document.querySelectorAll('#lobby .btn.primary')].filter(e => e.offsetParent).map(e => e.id)), sent = t => host.got.filter(m => m.type === t);
  await join(p); await p.waitForSelector('#seats .ol-row');
  eq('one gold button, with the deck that came by itself', [await gold(), await p.locator('#preconF').isVisible(), sent('precons').length], [['ready'], false, 0]);   // (an older host has no list, and is not asked)
  host.lobby({ precons: true }); await sleep(150); host.lobby({ precons: true }); host.say({ type: 'precons', names: ['Elven Empire [KHC] [2021]', 'Mutant Menace [PIP] [2024]'] }); await sleep(150);
  eq('asked once; the ready-made decks by name', [sent('precons').length, await p.locator('#precon option').allTextContents()], [1, ['Choose…', 'Elven Empire (KHC, 2021)', 'Mutant Menace (PIP, 2024)']]);
  eq('it fits', await misfits(p, true), []);
  await p.click('#ownDeck'); await p.fill('#deckText', '1 Krenko, Mob Boss\n1 Purphoros, God of the Forge\n98 Mountain'); await p.click('#sendDeck'); await p.waitForSelector('#deckNote .notice.good');
  eq('with a deck the next step is gold', await gold(), ['ready']);
  host.say({ type: 'deckError', text: "Which card is your commander? The list doesn't say.", commanders: ['Krenko, Mob Boss', 'Purphoros, God of the Forge'] }); await p.click('[data-cmd="Krenko, Mob Boss"]'); await sleep(150);
  eq('one click names the commander, the list goes again', sent('deck').at(-1), { type: 'deck', name: 'My deck', text: '1 Krenko, Mob Boss\n1 Purphoros, God of the Forge\n98 Mountain', commanders: ['Krenko, Mob Boss'] });
  host.say({ type: 'deckError', text: 'unknown card: "a<b>" - not a card.; unknown card: "c" - not a card.; no commander: put it there' }); await sleep(150);
  eq('every problem on its own line, as text', await p.locator('#deckNote').innerText(), 'unknown card: "a\u2039b>" - not a card\nunknown card: "c" - not a card\nno commander: put it there');
  await p.selectOption('#precon', 'Mutant Menace [PIP] [2024]'); await sleep(150); eq('by name', sent('deck').at(-1), { type: 'deck', precon: 'Mutant Menace [PIP] [2024]' });
  await close();
};
cases['voice'] = async b => {
  const { p, host, ctx, close } = await joinPage(b, { phone: true, w: 360, h: 740 }), opened = [];
  await ctx.route(/\/talk\/[A-Z0-9]{6}$/, r => { opened.push(r.request().url()); r.fulfill({ body: 'voice', contentType: 'text/plain' }); });
  await join(p); await p.waitForSelector('#seats .ol-row');
  eq('a home game has no Discord button', await p.locator('#talk').isVisible(), false);
  host.lobby({ talk: `${ORIGIN}/talk/${CODE}` }); await p.waitForSelector('#talk:not([hidden])');
  eq('voice, 360x740: everything fits and can be tapped', await misfits(p, true), []);
  await p.click('#talk'); await sleep(400);
  eq('Talk on Discord opens the room of this table, in a new tab', [opened, ctx.pages().length], [[`${ORIGIN}/talk/${CODE}`], 2]);
  await close();
};
cases['lost answer'] = async b => {
  let n = 0;
  const { p, host, close } = await joinPage(b, {}, { onHello: (h, m) => { if (++n === 1) h.sockets.at(-1).close({ code: 1011 }); else h.lobby(); } });
  await join(p); await p.waitForSelector('#seats .ol-row');
  const hellos = host.got.filter(m => m.type === 'hello');
  eq('the second try is the same join', [hellos.length, hellos[0].ask === hellos[1].ask, hellos[0].ask?.length >= 32], [2, true, true]);
  await close();
};
cases['what went wrong'] = async b => {
  const said = async (o, first = () => {}) => { const x = await joinPage(b, { phone: true, w: 390, h: 844 }, o); await first(x); await join(x.p); const t = await err(x.p); const fits = await misfits(x.p, true); await x.close(); return [t, fits]; };
  const t = {
    'room full': await said({ onHello: h => h.say({ type: 'refused', text: 'Every seat for a friend is taken. Ask your host for one more (they see your name and a button for it), then press Join again.' }) }),
    'wrong code': await said({}, x => { x.host.open = false; }),
    'host closed': await said({ onHello: h => h.say({ type: 'closed', text: 'The host closed Proliferate.' }) }),
    offline: await said({}, async x => { x.host.open = false; await x.p.evaluate(() => Object.defineProperty(navigator, 'onLine', { get: () => false })); }),
    'other version': await said({ onHello: h => h.lobby({ protocol: 2, app: '0.9' }) }),
  };
  for (const [k, [text, fits]] of Object.entries(t)) eq(`${k}: words that say what to do, and they fit`, [/\b(ask|check|update|keep this page open)\b/i.test(text) ? '' : text, fits], ['', []]);
  eq('no two are the same', new Set(Object.values(t).map(x => x[0])).size, 5);
  const x = await joinPage(b, {}, { onHello: h => { h.say({ type: 'refused', back: true, text: 'The game is already running.' }); h.sockets.at(-1).close(); } });
  await join(x.p); await err(x.p); await sleep(300); eq('after a no it isn\'t "Connecting" any more', await x.p.locator('#status').textContent(), ''); eq('the game is running: a place for the return code', await x.p.locator('#codeRow').isVisible(), true); await x.close();
};
cases['new code'] = async b => {
  const { p, host, open, close } = await joinPage(b);
  await join(p); await p.waitForSelector('#seats .ol-row');
  host.room = 'W3XZ9T'; host.lobby(); await sleep(150);
  eq('the page shows the new code', await p.locator('#code').textContent(), 'W3XZ9T');
  await open(); await p.waitForSelector('#seats .ol-row');
  eq('a reload goes back with the key, by the address it has', [host.got.at(-1).key, host.got.at(-1).room], ['KEY', CODE]);
  await close();
};
/** In the app: the table of a friend closes when the host goes back to the room (it stayed at the result, and the next game never opened). */
cases['app: back to the room'] = async b => {
  const s = fakeServer(), orig = s.answer;
  s.answer = r => { const at = new URL(r.request().url()).pathname, j = { '/api/status': { ready: true, status: 'idle', done: 0, total: 0, platform: 'desktop', os: 'windows', online: true }, '/api/online/info': { ok: true, relayDefault: '', lanPort: 7780, addresses: [], ready: true, hosting: false, appVersion: '0.3.6' }, '/api/online/discover': { ok: true, games: [] } }[at]; return j ? r.fulfill({ json: j }) : orig(r); };
  const { ctx, page: p, close } = await b.open(s, { web: WEB }), host = await hostOf(ctx);
  await go(p, '#/online'); await p.evaluate(() => { document.querySelector('#frMore') || document.querySelector('#olUp').click(); document.querySelector('[data-tab="join"]').click(); }); await p.fill('#olJName', 'Gus'); await p.fill('#olJCode', URL_.replace('ws://', '').replace('/r/', '/')); await p.click('#olJoin');
  await p.waitForSelector('#olGList .ol-row');
  const lobby = host.sockets.at(-1), tell = m => lobby.send(JSON.stringify(m)), play = async () => { host.sockets.push(lobby); host.started = true; host.lobby(); tell({ type: 'start', seat: 2, name: 'Gus', token: 'T1' }); await p.waitForSelector('.tw-table', { timeout: 10000 }); await sleep(400); };
  await play();
  eq('the table is up', await p.locator('#tableLayer').isVisible(), true);
  // 0.3.6: the host's line broke for a moment and is back: the table goes on there at once, without a word
  const seat = host.sockets.find(x => x !== lobby && host.sockets.indexOf(x) > 0), hi = { type: 'welcome', name: 'Gus', seat: 2, token: 'T1' }, words = () => p.evaluate(() => [document.querySelector('.tw-table').classList.contains('tw-offline'), /Connection lost|Reconnected/.test(document.body.innerText)]);
  seat.send(JSON.stringify(hi)); await sleep(5600);
  let n = host.sockets.length; const joins = () => host.got.filter(m => m.type === 'join').length, had = joins();
  await seat.close({ code: 1012, reason: 'host is back' }); await sleep(100); const during = await words(); await sleep(700);
  eq('the host is back: joined again at once, nothing said', [host.sockets.length - n, joins() - had, during, await words()], [1, 1, [false, false], [false, false]]);
  host.sockets.at(-1).send(JSON.stringify({ ...hi, rejoined: true })); await sleep(300); eq('nor when it is through', await words(), [false, false]);
  await host.sockets.at(-1).close({ code: 1012, reason: 'host reconnecting' }); await sleep(300); eq('a host that stays away: the table says so', await words(), [true, true]);
  host.sockets.push(lobby); host.started = false; host.lobby(); await sleep(500);
  eq('the host went back: so does this window, with the deck choice', [await p.locator('#tableLayer').isVisible(), await p.locator('#olGDeck').isVisible(), await p.evaluate(() => location.hash)], [false, true, '#/online']);
  await play(); eq('and the next game opens', await p.locator('#tableLayer').isVisible(), true);
  await close();
};

/** 0.3.8: the host's program fell over in a home-network game: while nobody answers the page keeps trying; started again without the game, it says that it is over. */
for (const app of [false, true]) cases[app ? 'app: the game is gone' : 'the game is gone'] = async b => {
  const at = app ? 'app: ' : 'browser: ', HI = { type: 'welcome', name: 'Gus', seat: 2, token: 'T1' }, away = p => p.evaluate(() => document.querySelector('.tw-hostaway')?.textContent || '');
  let p, host, ctx, close;
  if (app) {
    const s = fakeServer(), orig = s.answer;
    s.answer = r => { const u = new URL(r.request().url()).pathname, j = { '/api/status': { ready: true, status: 'idle', done: 0, total: 0, platform: 'desktop', os: 'windows', online: true }, '/api/online/info': { ok: true, relayDefault: '', lanPort: 7780, addresses: [], graceSeconds: 180, appVersion: '0.3.8', protocol: 1 } }[u]; return j ? r.fulfill({ json: j }) : orig(r); };
    ({ ctx, page: p, close } = await b.open(s, { web: WEB })); host = await hostOf(ctx);
    await go(p, '#/online?tab=join'); await p.waitForSelector('#olJoin'); await p.fill('#olJName', 'Gus'); await p.fill('#olJCode', URL_.replace('ws://', '').replace('/r/', '/')); await p.click('#olJoin'); await p.waitForSelector('#olGList .ol-row');
  } else { ({ p, host, ctx, close } = await joinPage(b, { w: 1366, h: 768 })); await join(p); await p.waitForSelector('#seats .ol-row'); }
  let back = false; await ctx.route(/\/r\/[A-Z0-9]{6}$/, r => back ? r.fulfill({ status: 404, contentType: 'text/html', headers: { 'Access-Control-Allow-Origin': '*' }, body: '<h1>No room here</h1>' }) : r.abort());
  host.started = true; host.lobby(); host.say({ type: 'start', seat: 2, name: 'Gus', token: 'T1' }); await p.waitForSelector('.tw-table'); await p.waitForFunction(() => document.querySelector('.tw-table')); await sleep(1200);
  host.sockets.at(-1).send(JSON.stringify(HI)); await sleep(500);
  host.open = false; for (const x of host.sockets) await x.close({ code: 1011 }).catch(() => {});
  await p.waitForSelector('.tw-hostaway', { timeout: 15000 }); await sleep(3000);
  eq(at + 'nobody answers: it keeps trying, and promises nothing it cannot know', [/this page keeps trying/.test(await away(p)), /If Proliferate was closed there, this game is over/.test(await away(p)), /Your seat is kept/.test(await away(p)), await p.locator('.tw-ended').isVisible()], [true, true, false, false]);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `gone ${app ? 'app' : 'browser'} away.png`) });
  back = true; await p.waitForSelector('.tw-ended', { timeout: 20000 }).catch(() => {});
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `gone ${app ? 'app' : 'browser'} over.png`) });
  const said = await p.locator('.tw-ended').innerText({ timeout: 1000 }).catch(() => '');
  eq(at + 'the host is back without the game: over, and what now', [/This game has ended/.test(said), /this game is no longer there\. If you want to play on, ask your host to open a new room and send you its link\./.test(said), await away(p), /Reconnecting/.test(await p.locator('.tw-turn-who').textContent())], [true, true, '', false]);
  if (said) await p.locator('.tw-over-exit').click(); await sleep(900);
  eq(at + 'the way back', app ? [await p.evaluate(() => location.hash), await p.locator('#olJCode').isVisible()] : [await p.locator('#tableLayer').isVisible(), await p.locator('#name').isVisible(), /no longer there/.test(await p.locator('#err').textContent())], app ? ['#/online?tab=join', true] : [false, true, true]);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `gone ${app ? 'app' : 'browser'} back.png`) });
  const n = host.got.length; await sleep(2500); eq(at + 'and it stops trying', host.got.length - n, 0);
  await close();
};

/** 0.3.8 host switching: the host is silent and a friend's app can go on: the panel says the same as the notice, without a button; with nobody to go on, or when it took too long, the way to ask again is there. */
for (const phone of [false, true]) cases[phone ? 'phone: waiting for a friend\'s app' : 'waiting for a friend\'s app'] = async b => {
  const names = JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/bigboard.json'), 'utf8')), first = [].concat(names)[0].state, me = first.players[0].name, other = first.players[1].name;
  const state = JSON.parse(JSON.stringify(first).replaceAll(`"${me}"`, '"Gus"').replaceAll(`"${other}"`, '"Hana"')); Object.assign(state, { stack: [], phase: 'MAIN1', activePlayer: 'Hana', priorityPlayer: 'Hana' });
  for (const [what, talk] of [['ready', { heirs: ['Ben'] }], ['catching up', { heirs: [], coming: ['Ben'] }], ['nobody', { heirs: [] }]]) {
    const at = `${phone ? 'phone' : 'PC'}, ${what}: `, { p, host, ctx, close } = await joinPage(b, phone ? { phone, w: 390, h: 844 } : { w: 1366, h: 768 }); await ctx.route(/\/r\/[A-Z0-9]{6}$/, r => r.abort());
    await p.evaluate(() => { const st = window.setTimeout.bind(window), now = Date.now.bind(Date); window.__plus = 0; window.setTimeout = (f, ms, ...a) => st(f, ms === 240000 ? 9000 : ms, ...a); Date.now = () => now() + window.__plus; });   // (four minutes in nine seconds)
    await join(p); await p.waitForSelector('#seats .ol-row'); host.started = true; host.lobby(); host.say({ type: 'start', seat: 2, name: 'Gus', token: 'T1' }); await p.waitForSelector('.tw-table'); await sleep(1200);
    await p.mouse.move(1, 1); const say = m => host.sockets.at(-1).send(JSON.stringify(m)); say({ type: 'welcome', name: 'Gus', seat: 2, token: 'T1', people: [{ name: 'Hana', seat: 1 }, { name: 'Ben', seat: 3 }], talk: { free: true, said: [], ...talk } }); say({ type: 'update', event: 'TurnBegan', turn: 3, log: [], state }); await sleep(900);
    host.open = false; for (const x of host.sockets) await x.close({ code: 1011 }).catch(() => {}); await p.evaluate(() => { window.__plus = 30000; });
    const look = () => p.evaluate(() => ({ panel: document.querySelector('.tw-prompt').innerText.replace(/\s+/g, ' ').trim(), again: [...document.querySelectorAll('.tw-actions button')].some(x => x.offsetParent && /Reconnect/.test(x.textContent)), notice: (document.querySelector('.tw-hostaway')?.textContent || '').replace(/.*(Ben's Proliferate|keeps trying).*/, '$1') }));
    await p.waitForSelector('.tw-hostaway', { timeout: 15000 }); await sleep(2500); const now = await look(); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `heir ${phone ? 'phone' : 'pc'} ${what}.png`) });
    if (what === 'nobody') eq(at + 'the old words and the button', [/Still waiting/.test(now.panel), now.again, now.notice], [true, true, 'keeps trying']);
    else {
      eq(at + 'one calm line, no button', [/Still waiting|ask the server/.test(now.panel), now.again, now.notice, phone || now.panel], [false, false, "Ben's Proliferate", phone || 'Waiting for the host. Nothing to do here.']);
      if (what === 'ready') { await sleep(9500); const late = await look(); eq(at + 'nobody went on in time: the way to ask again', [/Still waiting/.test(late.panel), late.again], [true, true]); }
      else { // the host is there again: the panel says what the game does
        const n = host.got.filter(m => m.type === 'join').length; host.open = true; for (let i = 0; i < 40 && host.got.filter(m => m.type === 'join').length === n; i++) await sleep(500);
        say({ type: 'welcome', name: 'Gus', seat: 2, token: 'T1', rejoined: true, talk: { free: true, said: [], ...talk } }); say({ type: 'update', event: 'TurnBegan', turn: 3, log: [], state }); await sleep(900); const then = await look(); eq(at + 'the host is back', [then.panel, then.again, then.notice], ['Hana is thinking…', false, '']);
      }
    }
    await close();
  }
};

/** The host's side: which deck each AI plays, before and in the room, also one a friend offers; and the volume with friends. */
for (const phone of [false, true]) cases[phone ? 'phone: AI decks' : 'AI decks'] = async b => {
  const s = fakeServer({ decks: { 'Goblins at home.txt': 'Commander\n1 Krenko, Mob Boss\n\nDeck\n99 Mountain' } }), orig = s.answer, sent = [], at = phone ? 'phone: ' : '';
  let room = null;
  const view = () => { const seats = [{ seat: 1, kind: 'host', name: 'Hana', deck: 'Goblins at home', ready: true }]; room.seats.forEach((x, i) => seats.push(x.kind === 'ai' ? { seat: i + 2, sid: x.sid, spec: x.deck, kind: 'ai', name: 'Aria', deck: x.deck.offered ? 'Olivia for the AI' : x.deck.file ? 'Goblins at home' : 'Random precon' } : { seat: i + 2, kind: 'friend', id: 'g9', name: 'Gus', connected: true, ready: true, deck: 'Elven Empire', offers: 'Olivia for the AI', via: 'online' }));
    return { ok: true, hosting: true, code: CODE, format: 'commander', seats, chat: [], started: false, lan: { enabled: false }, online: { enabled: true, status: 'ready', relay: 'wss://relay.example' }, internet: { enabled: false } }; };
  s.answer = r => { const u = new URL(r.request().url()).pathname, body = () => JSON.parse(r.request().postData() || '{}');
    if (u === '/api/online/host') { room = body(); room.seats.forEach((x, i) => { x.sid = 's' + i; }); sent.push(room.seats.map(({ sid, ...x }) => x)); return r.fulfill({ json: view() }); }
    if (u === '/api/online/seat') { const q = body(); seatChange(room, q); sent.push([q]); return r.fulfill({ json: view() }); }
    if (u === '/api/online/lobby') return r.fulfill({ json: room ? view() : { ok: true, hosting: false } });
    const j = { '/api/status': { ready: true, status: 'idle', done: 0, total: 0, platform: 'desktop', os: 'windows', online: true }, '/api/online/info': { ok: true, ready: true, relayDefault: 'wss://relay.example', lanPort: 7780, addresses: [], graceSeconds: 180, appVersion: '0.3.6' } }[u];
    return j ? r.fulfill({ json: j }) : orig(r); };
  const { page: p, close } = await b.open(s, { web: WEB, phone }), vol = () => p.evaluate(async () => { const a = (await import('/app/common/audio.js')).getAudio(); return [a.master, a.withFriends]; });
  await go(p, '#/online'); await p.evaluate(() => document.querySelector('[data-tab="host"]').click()); await p.waitForSelector('#olSeats .ol-row');
  eq(at + 'before a room: the usual volume', await vol(), [0.5, false]);
  await p.selectOption('#olDeck', 'file:Goblins at home.txt'); await p.locator('#olSeats [data-do="ai"]').last().click(); await p.selectOption('#olSeats .ol-aideck', 'file:Goblins at home.txt');
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `ai decks setup${phone ? ' phone' : ''}.png`), fullPage: true });
  if (phone) eq(at + 'setup fits', (await misfits(p, false)).filter(x => /sideways|outside/.test(x)), []);
  await p.click('#olOpen'); await p.waitForSelector('#olList .ol-aideck');
  eq(at + 'the room opens with my deck for the AI', sent.at(-1).map(x => x.deck || x.kind), ['friend', 'friend', { file: 'Goblins at home.txt' }]);
  eq(at + 'in the room: quiet, so the friends can be heard', await vol(), [0.05, true]);
  eq(at + 'what a friend offers can be chosen', await p.locator('#olList .ol-aideck option[value="offer:g9"]').first().textContent(), 'Olivia for the AI (Gus)');
  await p.selectOption('#olList .ol-aideck', 'offer:g9'); await sleep(300);
  eq(at + 'and goes to the server', sent.at(-1), [{ sid: 's2', deck: { offered: 'g9' } }]);
  eq(at + 'the menu keeps it', await p.locator('#olList .ol-aideck').inputValue(), 'offer:g9');
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `ai decks room${phone ? ' phone' : ''}.png`), fullPage: true });
  if (phone) eq(at + 'the room fits', (await misfits(p, false)).filter(x => /sideways|outside/.test(x)), []);
  await p.selectOption('#olList .ol-aideck', ''); await sleep(300); eq(at + 'back to a random precon', sent.at(-1), [{ sid: 's2', deck: { random: true } }]);
  await close();
};
/** At the table: the speaker, only with friends; its slider is the volume with friends, the other one stays. */
for (const phone of [false, true]) cases[phone ? 'phone: volume' : 'volume'] = async b => {
  const at = phone ? 'phone: ' : '', { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone });
  const base = JSON.parse(fs.readFileSync(path.join(WEB, 'app/table/fixtures/qa3-reveal.json'), 'utf8')), q = base.find(m => m.type === 'decision');
  const show = async people => { await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [{ type: 'welcome', name: 'You', seat: 1, token: 'T', people }, q] })); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&n=${people.length}`); await p.waitForSelector('.tw-table'); await sleep(900); };
  const vol = () => p.evaluate(async () => { const a = (await import('/app/common/audio.js')).getAudio(); return [a.master, a.withFriends]; });
  await show([]);
  eq(at + 'against the AI: no speaker, the usual volume', [await p.locator('.tw-b-sound').count(), await vol()], [0, [0.5, false]]);
  await show([{ name: 'You', seat: 1 }, { name: 'Gus', seat: 2 }]);
  eq(at + 'with a friend: 5%', await vol(), [0.05, true]);
  if (phone) await p.click('.tw-b-more');
  await p.click('.tw-b-sound'); await p.waitForSelector('.tw-soundbox');
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `volume${phone ? ' phone' : ''}.png`) });
  eq(at + 'it is on the screen', await p.evaluate(() => { const r = document.querySelector('.tw-soundbox').getBoundingClientRect(); return r.left >= 0 && r.top >= 0 && r.right <= innerWidth && r.bottom <= innerHeight; }), true);
  await p.locator('.tw-soundbox input').fill('20'); 
  eq(at + 'the slider', [await vol(), await p.locator('.tw-soundbox output').textContent(), await read(p, 'app.audio')], [[0.2, true], '20%', { friendsMaster: 0.2, vol2: 1 }]);
  await p.click('.tw-soundbox .tw-fr-say'); eq(at + 'mute', await p.evaluate(async () => (await import('/app/common/audio.js')).getAudio().muted), true);
  await close();
};

/** The host's result screen: "Back to the room" is there whenever somebody else was a person, also when nobody ever had to be waited for ("waitingFor" comes seconds late, on purpose). */
cases['back to the room'] = async b => {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB }), list = f => [].concat(JSON.parse(fs.readFileSync(path.join(WEB, 'app/table/fixtures', f), 'utf8')));
  const q = list('qa3-reveal.json').find(m => m.type === 'decision'), over = list('gameOver.json').find(m => m.type === 'gameOver');
  const show = async (n, people) => { await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [{ type: 'welcome', name: 'You', seat: 1, token: 'T', ...(people && { people }) }, q, over] })); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&n=${n}`); await p.waitForSelector('.tw-over-again', { timeout: 15000 }); await sleep(300); return p.locator('.tw-over-room').count(); };
  eq('with a friend at the table', await show(1, [{ name: 'You', seat: 1 }, { name: 'Gus', seat: 2 }]), 1);
  eq('against AIs only: not there', await show(2), 0);
  eq('a room where only AIs sat down: not there', await show(3, [{ name: 'You', seat: 1 }]), 0);
  await close();
};

/* fb-0392: "send the rest the same way" at a friend's own table (the question as the engine sent it to Ann, seat 2 of 4). Yes is for all of them and for
   this combat only: no second "for all", nothing to keep (a kept Yes sent the tokens of the next game to whoever got the last one) */
cases['rest of the tokens'] = async b => {
  const d = JSON.parse(fs.readFileSync(path.join(root, 'bridge/test/web/browser/restattack.json'), 'utf8'));
  for (const [name, w, h, phone] of [['PC', 1366, 768, false], ['phone', 390, 844, true], ['phone on its side', 844, 390, true]]) {
    const { p, host, close } = await joinPage(b, { phone, w, h }); await join(p); await p.waitForSelector('#seats .ol-row');
    const lobby = host.sockets.at(-1); host.started = true; host.lobby(); lobby.send(JSON.stringify({ type: 'start', seat: 2, name: 'Ann', token: 'T1' })); await p.waitForSelector('.tw-table', { timeout: 10000 }); await sleep(500);
    const say = m => host.sockets.at(-1).send(JSON.stringify(m)), said = () => host.got.filter(m => Array.isArray(m.choose)).map(m => m.choose);
    say({ type: 'welcome', name: 'Ann', seat: 2, token: 'T1' }); await sleep(300); say(d); await p.waitForSelector('.tw-modal .tw-dlg'); await sleep(phone ? 1200 : 700);
    const seen = await p.evaluate(() => { const m = document.querySelector('.tw-modal .tw-dlg'), on = e => { const r = e.getBoundingClientRect(); return r.width > 0 && r.left >= 0 && r.top >= 0 && r.right <= innerWidth && r.bottom <= innerHeight; };
      return { words: m.innerText.includes('Send the rest of these tokens at B too?'), answers: [...m.querySelectorAll('footer button')].filter(e => /^(yes|no)\b/i.test(e.innerText.trim())).map(e => [e.innerText.replace(/\s+[YN]$/, '').trim(), on(e)]), all: document.querySelectorAll('.tw-same-all').length, always: /Always give this answer/.test(m.innerText), wide: document.scrollingElement.scrollWidth > innerWidth }; });
    eq(`${name}: the question, Yes and No on the screen, no "all 3", nothing to keep`, seen, { words: true, answers: [['No, I\'ll choose for each one', true], ['Yes', true]], all: 0, always: false, wide: false });
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `rest of the tokens ${name}.png`) });
    await p.locator('.tw-modal footer button', { hasText: /^\s*Yes/ }).click(); await sleep(300);
    eq(`${name}: one Yes goes to the host`, said(), [[0]]);
    await close();
  }
};

const b = await browser();
for (const [name, run] of Object.entries(cases)) if (!only.length || only.includes(name)) try { await run(b); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${String(e.message || e).slice(0, 400)}`); }
eq('no page error', b.errors, []);
await b.close();
console.log(`${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
