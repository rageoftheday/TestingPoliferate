// Talking at the table: the box behind the friends button, its dot, where it lies, and that writing never plays the game. No Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/tablechat.browser.mjs [size ...]      SHOTS=<folder> keeps pictures; BEFORE=<another copy's bridge/web> takes the same pictures there; REAL=1 real card pictures
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), { SHOTS, BEFORE, REAL } = process.env, only = process.argv.slice(2);
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const fixture = f => [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures', f + '.json'), 'utf8'))).filter(m => m.type === 'decision').pop();
const PLAY = fixture('bigboard'), AIM = fixture('qa2-target1'), NUMBER = fixture('qa2-x'), FRIENDS = PLAY.state.players.map(p => p.name).filter(n => n !== 'You'), [A, B, C] = FRIENDS;
const PEOPLE = [{ seat: 1, name: 'You' }, ...FRIENDS.map((name, i) => ({ seat: i + 2, name }))];
let at = 1000;
const line = (from, text) => ({ type: 'chat', from, text, at: ++at });
const TALK = [line(A, 'hey, first time with this deck'), line('You', 'same here, go easy on me'), line(B, 'one sec, getting a drink'), line(A, 'do we play with house rules or just normal?'), line('You', 'just normal'), line(C, 'ok good, have fun everybody')];

/** A friend's table: a made-up host answers it. t.say(m) = the host's game says it; t.got = what the page sent. */
async function table(b, { web = WEB, w, h, phone = false, talk = { free: true, said: TALK }, open = PLAY, hash = '' }) {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web, phone }), t = { p, ctx, close, got: [], socks: [] };
  if (REAL && !phone) await ctx.route(/scryfall\.(com|io)/, r => r.continue());
  await p.setViewportSize({ width: w, height: h });
  t.say = m => t.socks.at(-1).send(JSON.stringify(m));
  t.hello = (more = {}) => t.say({ type: 'welcome', name: 'You', seat: 1, token: 'T', people: PEOPLE, ...(talk ? { talk } : {}), ...more });
  await p.routeWebSocket(/\/r\/K7QP4M$/, ws => { t.socks.push(ws); ws.onMessage(x => { const m = JSON.parse(x); if (m.type === 'join') { t.hello(); setTimeout(() => t.say(open), 50); } else t.got.push(m); }); });
  await p.goto(`${ORIGIN}/app/table/standalone.html?ws=${encodeURIComponent(ORIGIN.replace('http', 'ws') + '/r/K7QP4M')}${hash}`); await p.waitForSelector('.tw-hand > .tw-card'); await sleep(REAL && !phone ? 7000 : 1300);
  t.answers = () => t.got.filter(m => m.type == null || !['chat', 'settings', 'lookup', 'resend', 'join'].includes(m.type)).length;
  t.said = () => t.got.filter(m => m.type === 'chat').map(m => m.text);
  t.box = async () => { if (await p.locator('.tw-b-more').isVisible()) { await p.click('.tw-b-more'); await sleep(350); } await p.click('.tw-b-friends'); await p.waitForSelector('.tw-friends'); await sleep(300); };
  /** What the box, or the line that shows for a moment, lies on. */
  t.over = (what, ...on) => p.evaluate(([what, on]) => {
    const r = document.querySelector(what)?.getBoundingClientRect(); if (!r) return 'not there';
    const hit = on.filter(q => [...document.querySelectorAll(q)].some(e => { const x = e.getBoundingClientRect(); return x.height && x.left < r.right - 1 && x.right > r.left + 1 && x.top < r.bottom - 1 && x.bottom > r.top + 1; }));
    return [...hit, ...(r.left < 0 || r.top < 0 || r.right > innerWidth || r.bottom > innerHeight ? ['off the screen'] : [])];
  }, [what, on]);
  t.rect = q => p.evaluate(q => { const r = document.querySelector(q)?.getBoundingClientRect(); return r && [r.left, r.top, r.right, r.bottom].map(Math.round); }, q);
  t.dot = () => p.evaluate(() => ['.tw-b-friends', '.tw-b-more'].filter(q => { const e = document.querySelector(q); return e && ['::before', '::after'].some(s => { const c = getComputedStyle(e, s); return c.content === '""' && c.width === '9px'; }); }));
  t.shot = n => SHOTS && p.screenshot({ path: path.join(SHOTS, n + '.png') });
  return t;
}
const SIZES = { '1920x1080': [1920, 1080], '1366x700': [1366, 700], phone: [393, 852, true], 'phone on its side': [852, 393, true] };
const b = await browser();
const run = async (name, f) => { try { await f(); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${String(e.message || e).slice(0, 500)}`); } };

for (const [size, [w, h, phone]] of Object.entries(SIZES)) if (!only.length || only.includes(size)) await run(size, async () => {
  if (BEFORE && SHOTS) {
    const t = await table(b, { web: BEFORE, w, h, phone }); await t.shot(`before ${size} 1 closed`);
    t.say(line(A, 'anybody want to trade a card?')); await sleep(500); await t.shot(`before ${size} 2 a line comes`); await sleep(3000);
    await t.box(); await t.shot(`before ${size} 3 open`); await t.close();
  }
  const t = await table(b, { w, h, phone }), { p } = t, n = size + ': ';
  await t.shot(`after ${size} 1 closed`); eq(n + 'nothing new: no dot', await t.dot(), []);
  t.say(line(A, 'click the "Rhystic Study" <b>twice</b>, please')); await sleep(500);
  eq(n + 'a line comes: it shows, as it was written', await p.locator('.tw-said').textContent(), `${A}: click the "Rhystic Study" ‹b>twice‹/b>, please`);
  eq(n + 'and a dot on the button', await t.dot(), phone ? ['.tw-b-friends', '.tw-b-more'] : ['.tw-b-friends']); await t.shot(`after ${size} 2 new message`);
  if (phone) { await p.click('.tw-b-more'); await sleep(450); await t.shot(`after ${size} 2 new message, menu`); await p.keyboard.press('Escape'); await sleep(200); }
  await sleep(2600);
  await t.box(); await t.shot(`after ${size} 3 open`);
  eq(n + 'open: the last lines, nothing as HTML', await p.evaluate(() => [document.querySelectorAll('.tw-fr-log > div').length, document.querySelectorAll('.tw-fr-log span b').length, document.querySelector('.tw-fr-log').lastElementChild.textContent]), [7, 0, `${A}click the "Rhystic Study" ‹b>twice‹/b>, please`]);
  eq(n + 'the dot is gone', await t.dot(), []);
  console.log(`     ${size}: box ${await t.rect('.tw-talk')}, stack ${await t.rect('.tw-stack')}, hand from ${(await t.rect('.tw-hand > .tw-card'))[1]}`);
  if (!phone) eq(n + 'the box covers no hand, stack or question', await t.over('.tw-talk', '.tw-hand > .tw-card', '.tw-stack', '.tw-actions', '.tw-top'), []);
  else eq(n + 'the box is on the screen', await t.over('.tw-talk'), []);
  eq(n + 'nothing in it is cut off', await p.evaluate(() => { const x = document.querySelector('.tw-talk'); return x.scrollHeight <= x.clientHeight + 1 && x.scrollWidth <= x.clientWidth + 1; }), true);
  // writing plays nothing
  const was = t.answers(), look = () => p.evaluate(() => [document.querySelector('.tw-log').hidden, document.querySelector('.tw-settings').hidden, document.querySelector('.tw-metrics')?.hidden, !!document.querySelector('.tw-table .tw-help:not([hidden])')]), before = await look();
  if (phone) await p.click('.tw-fr-in'); else eq(n + 'the text field has the keys', await p.evaluate(() => document.activeElement.className), 'tw-fr-in');
  await p.keyboard.type('hold the elves. ship w m z v p n b? 1 2 3'); await p.keyboard.press('Enter'); await sleep(200);
  eq(n + 'Enter sends it, the field is empty and stays', [t.said(), await p.inputValue('.tw-fr-in'), await p.evaluate(() => document.activeElement.className)], [['hold the elves. ship w m z v p n b? 1 2 3'], '', 'tw-fr-in']);
  t.say(line('You', 'hold the elves. ship w m z v p n b? 1 2 3')); await sleep(200);
  eq(n + 'no key reached the game or opened anything', [t.answers() - was, await look(), await p.locator('.tw-toast').count()], [0, before, 0]);
  await p.keyboard.press('Enter'); await p.keyboard.type('   '); await p.keyboard.press('Enter'); await sleep(150); eq(n + 'nothing written: nothing sent', t.said().length, 1); await p.fill('.tw-fr-in', '');
  await p.evaluate(() => { document.querySelector('.tw-fr-in').value = ''; }); await p.keyboard.type('x'.repeat(230)); eq(n + '200 letters at most', (await p.inputValue('.tw-fr-in')).length, 200); await p.fill('.tw-fr-in', 'half a sen');
  // a question that wants a number comes up while you write
  t.say({ ...NUMBER, seq: 5001 }); await p.waitForSelector('.tw-modal:not([hidden]) .tw-dlg'); await sleep(700);
  eq(n + 'a question comes up: the keys stay in the text', await p.evaluate(() => document.activeElement.className), 'tw-fr-in'); await t.shot(`after ${size} 4 a question while writing`);
  if (w < 800 || !phone) eq(n + 'the field covers nothing of the question', await t.over('.tw-talk', '.tw-modal .tw-dlg'), []);
  await p.keyboard.type('tence'); await p.keyboard.press('Enter'); await sleep(250); eq(n + 'written to the end and sent; the question is still open', [t.said().at(-1), t.answers() - was, await p.locator('.tw-modal .tw-dlg').isVisible()], ['half a sentence', 0, true]);
  await p.keyboard.press('Escape'); await sleep(200); eq(n + 'Esc closes the box only', [await p.locator('.tw-friends').count(), await p.locator('.tw-modal .tw-dlg').isVisible(), t.answers() - was], [0, true, 0]);
  // a long line while cards are chosen: over no question, no card
  const LONG = 'I can only stop one of them, so please do not attack me this turn and I will deal with the big one next turn, promise. '.repeat(2).slice(0, 200);
  t.say(line(B, LONG)); await sleep(500); eq(n + 'a long line over an open question: beside it', await t.over('.tw-said', '.tw-modal .tw-dlg'), []); await t.shot(`after ${size} 5 a long line at a question`);
  t.say({ ...AIM, seq: 5002 }); await sleep(900); t.say(line(B, LONG)); await sleep(500);
  eq(n + 'a long line while a target is chosen: on no card', await t.over('.tw-said', '.tw-field .tw-card', '.tw-hand .tw-card', '.tw-actions', '.tw-b-friends', ...(w > 800 && phone ? [] : ['.tw-opptabs'])), []); await t.shot(`after ${size} 6 a long line while choosing`);
  // Mute
  t.say({ ...PLAY, seq: 5003 }); await sleep(500); await t.box(); const mute = i => p.locator('.tw-fr-row').nth(i).locator('.tw-fr-b').first();
  const m = await p.locator('.tw-fr-row').nth(1).locator('.tw-fr-name').textContent(); await mute(1).click(); await sleep(150);
  eq(n + 'muted: gone from the box', (await p.locator('.tw-fr-log b').allTextContents()).includes(m), false);
  await p.keyboard.press('Escape'); await sleep(8000); t.say(line(m, 'zxqv')); await sleep(300); eq(n + 'nothing of them, no dot, not in the log', [await t.dot(), await p.evaluate(() => document.querySelector('.tw-table').textContent.includes('zxqv'))], [[], false]);
  await t.box(); await mute(1).click(); eq(n + 'and back', (await p.locator('.tw-fr-log b').allTextContents()).includes(m), true);
  // the line broke for a moment, and somebody said something meanwhile
  await p.keyboard.press('Escape'); t.hello({ rejoined: true, talk: { free: true, said: [...TALK, line(C, 'are you still there?')] } }); await sleep(200); eq(n + 'said while the line was down: the dot', (await t.dot())[0], '.tw-b-friends');
  await t.box(); eq(n + 'and the line', await p.locator('.tw-fr-log > div').last().textContent(), C + 'are you still there?');
  if (phone) {   // the keyboard takes the lower half: Android makes the page smaller
    await p.click('.tw-fr-in'); await p.setViewportSize({ width: w, height: w < h ? 480 : 190 }); await sleep(600);
    eq(n + 'the keyboard is open: the field is in sight', await t.over('.tw-fr-in'), []); await t.shot(`after ${size} 7 keyboard`); await p.setViewportSize({ width: w, height: h }); await sleep(400);
    // an iPhone leaves the page as it is and only shows less of it
    await p.evaluate(H => { const v = visualViewport; Object.defineProperty(v, 'height', { configurable: true, get: () => H }); v.dispatchEvent(new Event('resize')); }, w < h ? 480 : 190); await sleep(300);
    eq(n + 'an iPhone\'s keyboard: the field is above it', (await t.rect('.tw-fr-in'))[3] <= (w < h ? 480 : 190), true);
  }
  // somebody from the open list sits down
  t.say({ type: 'talk', free: false }); await sleep(250); eq(n + 'among strangers: only the ready phrases', [await p.locator('.tw-fr-in').count(), await p.locator('.tw-fr-words .tw-fr-say').count()], [0, 6]);
  await t.close();
});

if (!only.length || only.includes('others')) await run('others', async () => {
  const w = 1366, h = 700;
  let t = await table(b, { w, h, talk: { free: false, said: [] } }); await t.box(); eq('a table on the open list: the phrases, no field, no empty list', [await t.p.locator('.tw-fr-in').count(), await t.p.locator('.tw-fr-log').isVisible()], [0, false]); await t.shot('after open list table'); await t.p.click('.tw-fr-words .tw-fr-say >> nth=0'); await sleep(200); eq('a phrase goes out and the box closes, as ever', [t.said(), await t.p.locator('.tw-friends').count()], [['Good game'], 0]); await t.close();
  t = await table(b, { w, h, talk: null }); await t.box(); eq('an older host, and the room said nothing: only the phrases', await t.p.locator('.tw-fr-in').count(), 0); await t.p.keyboard.press('Escape');
  await t.p.evaluate(() => { sessionStorage.setItem('online.talk.free', '1'); sessionStorage.setItem('online.talk', 'https://relay.example/talk/K7QP4M'); }); t.hello(); await t.box(); eq('an older host whose room let you type: the table does too', [await t.p.locator('.tw-fr-in').count(), await t.p.locator('.tw-fr-talk').textContent()], [1, 'Talk on Discord']); await t.shot('after voice room');
  t.say({ type: 'gameOver', ...JSON.parse(JSON.stringify([].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/gameOver.json'), 'utf8'))).find(m => m.type === 'gameOver'))) }); await t.close();
  // the host's own table: through this computer's app
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB }), posted = []; let up = true;
  await p.setViewportSize({ width: w, height: h });
  await ctx.route('**/api/online/chat', r => { const { text } = JSON.parse(r.request().postData()); if (!up) return r.fulfill({ json: { ok: false, error: 'You are not hosting a room.' } }); posted.push(text); return r.fulfill({ json: { ok: true } }); });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [{ type: 'welcome', name: 'You', seat: 1, token: 'T', people: PEOPLE, talk: { free: true, said: TALK } }, PLAY] }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-hand > .tw-card'); await sleep(1000);
  await p.click('.tw-b-friends'); await sleep(200); if (SHOTS) await p.screenshot({ path: path.join(SHOTS, 'after host 1366x700 open.png') });
  await p.keyboard.type('hello from the host'); await p.keyboard.press('Enter'); await sleep(200); eq('the host types too', posted, ['hello from the host']);
  await p.evaluate(m => window.__sock.emit(m), line(A, 'a <b>big</b> <img src=x onerror=boom()> one')); await sleep(150); eq('at the host: text is text', await p.evaluate(() => [document.querySelector('.tw-fr-log').lastElementChild.lastElementChild.textContent, document.querySelectorAll('.tw-fr-log img').length]), ['a <b>big</b> <img src=x onerror=boom()> one', 0]);
  up = false; await p.keyboard.type('lost?'); await p.keyboard.press('Enter'); await sleep(300); eq('what did not go out is still in the field', await p.inputValue('.tw-fr-in'), 'lost?');
  await p.mouse.click(700, 300); await sleep(150); eq('a click on the table closes the box', await p.locator('.tw-friends').count(), 0); await p.click('.tw-b-friends'); await sleep(150); eq('what you had written is still there', await p.inputValue('.tw-fr-in'), 'lost?');
  await close();
});
eq('no page error', b.errors, []);
await b.close();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
