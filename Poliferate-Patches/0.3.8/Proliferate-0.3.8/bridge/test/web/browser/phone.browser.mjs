// The table on a phone's browser: holding a card, tapping, the rows upright, turning the phone. No Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/phone.browser.mjs [hold tap rows turn smooth why]      WEB=<another copy's bridge/web> runs it on that copy
// Owner, in a game from an Android phone's browser: "If I hold a card down to see what it looks like, it flashes for a second and
// then goes away." Android sends a contextmenu ~0.5 s into a hold, to whatever is under the finger by then: hold() does the same.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), only = process.argv.slice(2), want = n => !only.length || only.includes(n);
let passed = 0, failed = 0;
const eq = (name, got, exp) => { if (JSON.stringify(got) === JSON.stringify(exp)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(exp)}`); };
const fixture = f => [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures', f + '.json'), 'utf8')));
const b = await browser();

const DOT = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64');
async function open(f, w = 390, h = 700, big) {   // big = card pictures too (a grey dot each); the large ones wait for this promise
  const msgs = typeof f === 'string' ? fixture(f) : f, { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone: true });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: msgs })); if (big) await ctx.route(/scryfall/, async r => { if (/large/.test(r.request().url())) await big; await r.fulfill({ ...(/^https:..api/.test(r.request().url()) ? { json: { lang: 'en', image_uris: { normal: 'https://cards.scryfall.io/normal/front/a.jpg' } } } : { contentType: 'image/png', body: DOT }), headers: { 'access-control-allow-origin': '*' } }).catch(() => {}); });
  await p.setViewportSize({ width: w, height: h });
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-table'); await sleep(1200);
  for (let was = '', same = 0, i = 0; i < 40; i++) { const now = await p.evaluate(() => [...document.querySelectorAll('.tw-card')].map(e => Math.round(e.getBoundingClientRect().top)).join()); same = now && now === was ? same + 1 : 0; if (same > 3) break; was = now; await sleep(150); }   // (a busy PC: until the table lies still)
  const cdp = await ctx.newCDPSession(p), q = msgs.find(m => m.type === 'decision') || msgs.find(m => m.state);
  const touch = (type, x, y) => cdp.send('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' ? [] : [{ x, y, id: 1 }] });
  const emit = m => p.evaluate(m => window.__sock.emit(m), m);
  let n = 0;
  const update = () => { const s = structuredClone(q.state); s.players[0].life = 100 + ++n; return emit({ type: 'update', event: 'PlayerLivesChanged', state: s, log: [] }); };
  const hold = async (x, y, ms = 900, { late = 500, wobble = 0, during } = {}) => {
    await touch('touchStart', x, y); const t0 = Date.now(); let sent = false, did = false;
    while (Date.now() - t0 < ms) {
      if (wobble) await touch('touchMove', x + Math.random() * wobble, y + Math.random() * wobble);
      if (during && !did && Date.now() - t0 > 250) { did = true; await during(); }
      if (late && !sent && Date.now() - t0 >= late) { sent = true; await p.evaluate(([x, y]) => document.elementFromPoint(x, y)?.dispatchEvent(new PointerEvent('contextmenu', { bubbles: true, cancelable: true, clientX: x, clientY: y, pointerType: 'touch' })), [x, y]); }
      await sleep(16);
    }
    await touch('touchEnd'); await sleep(350);
  };
  const tap = async (x, y, ms = 50) => { await touch('touchStart', x, y); await sleep(ms); await touch('touchEnd'); await sleep(300); };
  /** A free point of the first such card on the screen. */
  const at = sel => p.evaluate(sel => { for (const e of document.querySelectorAll(sel)) { const r = e.getBoundingClientRect(); for (const fy of [.5, .3, .7]) for (const fx of [.5, .25, .75]) { const x = r.left + r.width * fx, y = r.top + r.height * fy, u = r.width && document.elementFromPoint(x, y); if (u && e.contains(u) && (!e.matches('.tw-card') || u.closest('.tw-card') === e)) return { x, y, id: Number(e.dataset.cid) || null }; } } return null; }, sel);
  const look = () => p.evaluate(() => { const s = q => { const e = document.querySelector(q); return !!e && !e.hidden; }; return { details: s('.tw-pin'), lifted: s('.tw-lift'), answers: (window.__replies || []).length, aiming: document.querySelector('.tw-table').classList.contains('tw-aiming'), picked: document.querySelectorAll('.tw-field .tw-chosen, .tw-field .tw-attacking, .tw-dlg .tw-sel').length }; });
  return { p, q, cdp, hold, tap, at, look, touch, emit, update, close };
}

const PLACES = [['a card in hand', 'priority', '.tw-hand > .tw-card'], ['my creature', 'qa6-board4', '.tw-myfield [data-row=cre] > .tw-card'], ['my tapped creature', 'target', '.tw-myfield [data-row=cre] > .tw-card.tw-tapped'], ['my folded lands', 'qa6-board4', '.tw-myfield [data-row=land] > .tw-card'],
  ['their creature', 'qa6-board4', '.tw-opp:not([hidden]) [data-row=cre] > .tw-card'], ['the stack in the top strip', 'qa6-board4', '.tw-stack'], ['my commander', 'qa6-board4', '.tw-me-cmd .tw-card'], ['a card in a question', 'select', '.tw-dlg .tw-card'],
  ['a target', 'target', '.tw-opp:not([hidden]) [data-row=cre] > .tw-card'], ['an attacker', 'attack', '.tw-myfield [data-row=cre] > .tw-card'], ['a blocker', 'block', '.tw-myfield [data-row=cre] > .tw-card'], ['a card while paying', 'payMana', '.tw-hand > .tw-card']];
if (want('hold')) await Promise.all([0, 1, 2].map(async k => { for (const [i, [what, f, sel]] of PLACES.entries()) if (i % 3 === k) {
  const o = await open(f); let c = await o.at(sel); const was = await o.look();
  if (!c) { eq(`${what}: is on the screen`, c, 'a place'); await o.close(); continue; }
  for (const [how, ms, more] of [['half a second', 560, {}], ['a second', 1000, {}], ['three seconds, the finger not quite still', 3000, { wobble: 5 }], ['a phone set to a short hold', 800, { late: 380 }], ['a phone that sends nothing', 800, { late: 0 }], ['the game goes on meanwhile', 900, { during: o.update }]]) {
    c = await o.at(sel) || c; await o.hold(c.x, c.y, ms, more);   // (a busy PC: where it is now)
    const now = await o.look();
    eq(`${what}, held ${how}: its details stay, nothing else happens`, now, { ...was, details: true });
    await o.update(); await sleep(150);
    eq(`${what}, held ${how}: ... also as the game goes on`, (await o.look()).details, true);
    const pic = await o.at('.tw-pin-img'); if (pic && now.details) await o.tap(pic.x, pic.y); else await o.p.evaluate(() => window.__table?.ctx?.inspect?.closePin?.());
    eq(`${what}, held ${how}: a tap on the picture puts it away, and does nothing more`, await o.look(), was);
    if (!now.details) { await o.p.keyboard.press('Escape'); break; }   // (an older copy: one line each is enough)
  }
  await o.close();
} }));

if (want('tap')) {
  { // the finger moves on: that is a swipe, not a hold; a tap still lifts
    const many = fixture('priority'), me = many[0].state.players.find(x => x.name === many[0].state.you); me.hand = Array.from({ length: 24 }, (_, i) => ({ ...me.hand[i % me.hand.length], id: 9000 + i })); many[0].options = many[0].options.filter(x => x.button).concat(me.hand.map((c, i) => ({ id: 100 + i, card: c, kindOf: 'land', label: 'Play ' + c.name, affordable: true })));
    const o = await open(many), c = await o.at('.tw-hand > .tw-card:nth-child(3)');
    await o.touch('touchStart', c.x, c.y); for (let i = 1; i <= 12; i++) { await o.touch('touchMove', c.x - 12 - i * 12, c.y); await sleep(8); } await sleep(500); await o.touch('touchEnd'); await sleep(300);
    const s = await o.look(); eq('a swipe over the hand opens and lifts nothing', [s.details, s.lifted, s.answers], [false, false, 0]);
    eq('... and scrolls it', await o.p.evaluate(() => document.querySelector('.tw-hand').scrollLeft > 40), true);
    const d = await o.at('.tw-hand > .tw-card:nth-child(5)'); await o.tap(d.x, d.y); eq('a tap lifts a card', (await o.look()).lifted, true);
    // a slow tap on the main button puts the card back and does not press the button
    const btn = await o.at('.tw-actions .tw-primary-btn'); await o.tap(btn.x, btn.y, 900);
    const e = await o.look(); eq('a slow tap beside a lifted card only puts it back', [e.lifted, e.answers], [false, 0]);
    await o.tap(btn.x, btn.y); eq('the next tap on the button works at once', (await o.look()).answers, 1);
    await o.close();
  }
  { // the panel beside the board (a tablet): a tap next to it closes it, and picks nothing
    const o = await open('target', 1100, 800), c = await o.at('.tw-opp:not([hidden]) [data-row=cre] > .tw-card');
    await o.hold(c.x, c.y, 900); eq('a tablet: the details stay', (await o.look()).details, true);
    await o.tap(c.x, c.y); const s = await o.look(); eq('a tap beside them closes them and chooses no target', [s.details, s.answers], [false, 0]);
    await o.tap(c.x, c.y); eq('the next tap chooses it', (await o.look()).answers, 1);
    await o.close();
  }
  for (const [what, down, details] of [['a second', 1000, true], ['a tap', 60, false]]) {   // a slow phone: the page hears of the press only when the finger is almost, or long, gone
    const o = await open('priority'), c = await o.at('.tw-hand > .tw-card');
    const busy = o.p.evaluate(() => { const t = performance.now(); while (performance.now() - t < 1300); }); await sleep(80);
    const sent = [o.touch('touchStart', c.x, c.y)]; await sleep(down); sent.push(o.touch('touchEnd')); await Promise.all([busy, ...sent]); await sleep(150);
    if (details) await o.p.evaluate(([x, y]) => document.elementFromPoint(x, y)?.dispatchEvent(new PointerEvent('contextmenu', { bubbles: true, cancelable: true, clientX: x, clientY: y, pointerType: 'touch' })), [c.x, c.y]); await sleep(300);
    const s = await o.look(); eq(`a busy page, held ${what}: ${details ? 'the details open' : 'lifts the card'}, nothing is played`, [s.details, s.lifted, s.answers], [details, !details, 0]); await o.close();
  }
  { // a target on the phone itself: one tap, one answer, also when the table is drawn anew under the finger
    const o = await open('target'), c = await o.at('.tw-opp:not([hidden]) .tw-choosable.tw-card');
    if (!c) eq('a target is on the screen', c, 'a place'); else { await o.touch('touchStart', c.x, c.y); await sleep(60); await o.update(); await sleep(60); await o.touch('touchEnd'); await sleep(350); const s = await o.look(); eq('one tap on a target chooses it, once', [s.details, s.answers], [false, 1]); }
    await o.close();
  }
  { // a slow line: the details show the picture the table has already until the big one is there
    let go; const o = await open('priority', 390, 700, new Promise(r => { go = r; })), c = await o.at('.tw-hand > .tw-card'); await o.hold(c.x, c.y);
    const pic = () => o.p.evaluate(() => { const i = document.querySelector('.tw-pin-img img'); return i && [/large/.test(i.src), i.complete && i.naturalWidth > 0]; });
    eq('a slow line: the small picture is there at once', await pic(), [false, true]); go(); await sleep(500); eq('... then the big one', await pic(), [true, true]); await o.close();
  }
  { // the open details keep their picture and buttons while messages come in
    const o = await open('priority'), c = await o.at('.tw-hand > .tw-card'); await o.hold(c.x, c.y);
    await o.p.evaluate(() => { window.__was = [document.querySelector('.tw-pin-img'), document.querySelector('.tw-pin .tw-x')]; });
    await o.emit({ ...o.q, seq: (o.q.seq || 0) + 1 }); await sleep(250);
    eq('nothing new about the card: the panel is not built anew', await o.p.evaluate(() => [document.querySelector('.tw-pin-img') === window.__was[0], document.querySelector('.tw-pin .tw-x') === window.__was[1]]), [true, true]);
    const x = await o.at('.tw-pin .tw-x'); if (x) await o.tap(x.x, x.y); eq('its X closes it', (await o.look()).details, false);
    await o.close();
  }
}

/** How far the rows of the boards lie over each other, in px (the pile badges and P/T boxes hang over by design). */
const overlap = p => p.evaluate(() => {
  // a card in a row that scrolls: only the part in sight
  const seen = c => { const q = (c.querySelector('.tw-face') || c).getBoundingClientRect(), w = c.parentElement, R = w.classList.contains('tw-p2-rscroll') ? w.getBoundingClientRect() : { left: -1e4, right: 1e4 }; const l = Math.max(q.left, R.left), r = Math.min(q.right, R.right); return { left: l, right: r, top: q.top, bottom: q.bottom, width: Math.max(0, r - l) }; };
  const rows = [...document.querySelectorAll('.tw-opp:not([hidden]) .tw-oppfield .tw-row, .tw-myfield .tw-row')].filter(r => r.children.length).map(r => {
    const k = [...r.children].filter(c => c.matches('.tw-card') && c.offsetWidth).map(seen).filter(q => q.width);
    return k.length && { t: Math.min(...k.map(q => q.top)), b: Math.max(...k.map(q => q.bottom)), l: Math.min(...k.map(q => q.left)), r: Math.max(...k.map(q => q.right)) }; }).filter(Boolean);
  let worst = 0;
  if (document.querySelector('.tw-pf')) {   // phones: square tiles in lines, a group goes on in the next line: card against card
    const k = [...document.querySelectorAll('.tw-opp:not([hidden]) .tw-oppfield .tw-row > .tw-card, .tw-myfield .tw-row > .tw-card')].filter(c => c.offsetWidth && !c.closest('.tw-p2-lstack')).map(c => c.querySelector('.tw-face').getBoundingClientRect());
    rows.length = 0; for (const a of k) for (const c of k) if (a !== c) worst = Math.max(worst, Math.round(Math.min(a.right - c.left, c.right - a.left, a.bottom - c.top, c.bottom - a.top)));
  }
  for (const a of rows) for (const c of rows) if (a !== c && a.t < c.t && a.l < c.r - 4 && c.l < a.r - 4) worst = Math.max(worst, Math.round(a.b - c.t));
  const act = document.querySelector('.tw-actions'), q = [...act.querySelectorAll('.tw-prompt, .tw-btn')].map(e => e.getBoundingClientRect()).filter(r => r.width), my = [...document.querySelectorAll('.tw-myfield .tw-row > .tw-card')].map(seen).filter(q => q.width);
  let under = 0; for (const c of my) for (const r of q) if (c.right > r.left + 3 && c.left < r.right - 3 && c.bottom > r.top + 4 && c.top < r.bottom - 4) under = Math.max(under, Math.round(Math.min(c.bottom, r.bottom) - Math.max(c.top, r.top)));
  return { worst, under, wide: document.documentElement.scrollWidth - innerWidth };
});
if (want('rows')) {
  const jobs = []; for (const f of ['r26-anytarget4', 'target', 'attack', 'qa6-board4', 'bigboard']) for (const [w, h] of [[360, 640], [390, 700], [412, 800], [640, 360], [740, 340], [844, 390]]) jobs.push([f, w, h]);
  await Promise.all([0, 1, 2].map(async k => { for (const [i, [f, w, h]] of jobs.entries()) if (i % 3 === k) {
    const o = await open(f, w, h); let m = await overlap(o.p); if (m.worst > 6) { await sleep(1200); m = await overlap(o.p); }   // (cards may still be gliding to their places)
    const small = w === 360 || h === 360;   // the smallest phones: a few px where 30 permanents or the attack buttons need the room
    if (process.env.SAY) console.log(f, w, h, JSON.stringify(m));
    eq(`${f} ${w}x${h}: the rows don't lie over each other (${m.worst} px), nothing under the question (${m.under} px)`, [m.worst <= (small ? 16 : 6), m.under <= (h === 360 ? 40 : 6), m.wide <= 0], [true, true, true]);
    await o.close();
  } }));
  // a spell goes on the stack: your board stays where it is
  const o = await open('qa6-board4'), top = () => o.p.evaluate(() => Math.round(document.querySelector('.tw-myfield').getBoundingClientRect().top)), full = await top();
  const s = structuredClone(o.q.state); s.stack = []; await o.emit({ ...o.q, seq: (o.q.seq || 0) + 1, state: s }); await sleep(700);
  eq('your board does not move when the stack fills or empties', await top(), full);
  await o.close();
}

if (want('turn')) for (const f of ['qa6-board4', 'target']) {
  const o = await open(f), fits = () => o.p.evaluate(() => { const bad = []; for (const s of ['.tw-hand', '.tw-actions', '.tw-top', '.tw-pin:not([hidden])', '.tw-lift:not([hidden])', '.tw-actions .tw-primary-btn']) { const e = document.querySelector(s), r = e?.getBoundingClientRect(); if (r?.width && (r.left < -2 || r.top < -2 || r.right > innerWidth + 2 || r.bottom > innerHeight + 2)) bad.push(s); } return bad; });
  const c = await o.at('.tw-myfield [data-row=cre] > .tw-card'); await o.hold(c.x, c.y);
  for (const [w, h] of [[740, 340], [390, 700], [390, 756], [844, 390], [390, 700]]) {
    await o.p.setViewportSize({ width: w, height: h }); await sleep(900);
    eq(`${f}: turned to ${w}x${h}: everything on the screen, the details still open`, [await fits(), (await o.look()).details, await o.p.evaluate(() => document.querySelector('.tw-table').classList.contains(innerWidth > innerHeight ? 'tw-m-land' : 'tw-m-port'))], [[], true, true]);
  }
  const x = await o.at('.tw-pin .tw-x'); if (x) await o.tap(x.x, x.y); await sleep(300);
  const m = await overlap(o.p); eq(`${f}: upright again: the rows are as before`, [m.worst <= 6, m.wide <= 0], [true, true]);
  await o.close();
}
// 0.3.6: why a card can't be played, over the first and the last card of the hand: the whole label is on the screen (it was cut off)
if (want('why')) for (const [w, h] of [[390, 844], [360, 640], [844, 390]]) {
  const o = await open('qa6-board4', w, h), n = await o.p.locator('.tw-hand > .tw-card').count();
  for (const i of [0, n - 1]) {
    const c = o.p.locator('.tw-hand > .tw-card').nth(i); const at = await c.boundingBox(); await o.tap(at.x + 12, at.y + at.height * .7); await sleep(300);
    await c.evaluate(e => { e.dataset.why = 'Not enough mana (needs 6 more; no untapped source for white)'; });
    const [l, r] = await c.evaluate(e => { if (e.closest('.tw-pf') && getComputedStyle(e, '::after').content === 'none') return [0, document.querySelector('.tw-lift-why')?.textContent || e.matches('.tw-playable') ? 0 : 1e4];   /* (a phone: the sheet says it, and has nothing to say of a card you can play) */ const b = e.getBoundingClientRect(), s = getComputedStyle(e, '::after'), half = parseFloat(s.width) / 2, tr = s.translate.startsWith('calc') ? s.translate.slice(0, s.translate.indexOf(')') + 1) : s.translate.split(' ')[0], x = b.left + b.width / 2 + half + (/%/.test(tr) ? parseFloat(tr.match(/(-?[\d.]+)%/)[1]) / 50 * half + parseFloat(tr.match(/([+-] ?[\d.]+(?:e-?\d+)?)px/)?.[1].replace(' ', '') || 0) : parseFloat(tr)); return [Math.round(x - half), Math.round(x + half)]; });
    eq(`${w}x${h}: why card ${i + 1} of ${n} can't be played: all of it on the screen (${l} to ${r})`, [n > 1, l >= 0, r <= w], [true, true, true]);
  }
  await o.close();
}
if (want('smooth')) for (const f of ['attack', 'bigboard', 'target']) {   // one question: how often the style of the whole table is worked out anew (0.3.5: about 20 times)
  const o = await open(f); let ev = []; o.cdp.on('Tracing.dataCollected', e => ev.push(...e.value));
  await o.cdp.send('Tracing.start', { categories: 'devtools.timeline', transferMode: 'ReportEvents' });
  await o.emit({ ...o.q, seq: (o.q.seq || 0) + 1 }); await sleep(1200);
  const done = new Promise(r => o.cdp.once('Tracing.tracingComplete', r)); await o.cdp.send('Tracing.end'); await done;
  const shown = await o.p.evaluate(() => [...document.querySelectorAll('.tw-table *')].filter(e => e.checkVisibility()).length);
  const times = ev.filter(e => e.name === 'UpdateLayoutTree').reduce((n, e) => n + (e.args.elementCount || 0), 0) / shown; if (process.env.SAY) console.log(f, times.toFixed(1), shown);
  eq(`${f}: a question arrives: styles worked out for the whole table at most 9 times over (${times.toFixed(1)})`, times > 0 && times <= 9, true); await o.close();
}
eq('no errors in the page', b.errors.slice(0, 3), []);
await b.close();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
