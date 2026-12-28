// Phones: nothing leaves the screen or lies over what you tap, everything you tap is 44 px, letters are 12 px and up. Every kind of question,
// the light screens, turning the phone, large letters. No Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/phonelight.browser.mjs [table answer lite turn letters]     ENGINE=webkit: as an iPhone draws it
//   SIZES="360x640 844x390" and FIX="attack block" = fewer;  SHOTS=<folder> keeps a picture of each
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
import { audit, SIZES } from './phoneaudit.mjs';
const only = process.argv.slice(2), want = n => !only.length || only.includes(n);
const sizes = (process.env.SIZES || SIZES.join(' ')).split(' ').map(s => s.split('x').map(Number));
const FIX = (process.env.FIX || `attack block target payMana qa6-board4 r14b-attack25 r15p2-colors number-open number-opts order select mulligan mulliganBottom libraryTop libraryBottom qa3b-scry1 choose-modes confirm convoke
  divide assignDamage qa-select-big qa-bighand r14b-triggers30 r15p2-nameacard r15p2-unless-ward r18u-kicker r18u-delve qa3-gameover r10-gameover r26-holdup-warn r27-loopoffer r29-mill4 r29-lands r15-planechase r15-team
  r15-archenemy priority-playzone r10-status r10-piles qa3-stack-target qa-modes qa2-x r16p-charm sweep-04-chooseAbility sweep-73-inputInputSelectCardToRemoveCounter`).split(/\s+/);
let passed = 0, failed = 0;
const eq = (name, got, exp) => { if (JSON.stringify(got) === JSON.stringify(exp)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     ${[].concat(got).map(x => typeof x === 'object' ? JSON.stringify(x) : x).join('\n     ')}`); };
// a fresh Chrome for each job and each part: in one Chrome for everything its page fell over sooner or later (c0000005, a fault in Chrome), whatever the copy
let b = await browser(); const errors = [];
const fresh = async () => { errors.push(...b.errors); await b.close(); b = await browser(); };
const shot = (p, n) => process.env.SHOTS && p.screenshot({ path: path.join(process.env.SHOTS, n + '.png') });
/** Until the cards have stopped gliding. */
const still = async p => { for (let was = '', i = 0; i < 25; i++) { const now = await p.evaluate(() => [...document.querySelectorAll('.tw-card, .tw-modal, .tw-actions')].map(e => { const r = e.getBoundingClientRect(); return Math.round(r.left) + ',' + Math.round(r.top); }).join()); if (now === was) return; was = now; await sleep(150); } };
const table = async (p, f) => { await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=${f}`); await p.waitForSelector('.tw-table'); await sleep(900); await still(p); await p.evaluate(() => document.querySelectorAll('.tw-toast').forEach(e => e.remove())); };
const crew = async (jobs, work) => { const q = [...jobs]; await Promise.all([0, 1].map(async () => { for (let j; (j = q.shift());) { const b = await browser(); try { const o = await b.open(fakeServer({ decks: DECKS }), { phone: true, hash: '?lite=1#/home' }); await work(o, j); } catch (e) { eq(`${j.slice(0, 2).join('x')}: ran`, String(e.message).slice(0, 200), ''); } errors.push(...b.errors); await b.close(); } })); };
const PART = 8, parts = list => list.flatMap(([w, h]) => Array.from({ length: Math.ceil(FIX.length / PART) }, (_, i) => [w, h, FIX.slice(i * PART, (i + 1) * PART)]));
const DECKS = { 'Elves.txt': 'Commander\n1 Ezuri, Renegade Leader\nDeck\n99 Forest', 'A deck with quite a long name that goes on.txt': 'Commander\n1 Atraxa, Praetors\' Voice\nDeck\n99 Forest', 'No leader.txt': '100 Forest' };

if (want('table')) await crew(parts(sizes), async (o, [w, h, some]) => {
  await o.page.setViewportSize({ width: w, height: h });
  for (const f of some) {
    await table(o.page, f); await shot(o.page, `${f}-${w}x${h}`);
    let bad = await o.page.evaluate(audit, {}); if (bad.length) { await sleep(700); bad = await o.page.evaluate(audit, {}); }   // (a busy PC: still settling)
    eq(`${f} ${w}x${h}`, bad, []);
  }
});

// every kind of question can be answered with taps alone: whatever is lit or offered is tapped, then the main button, until an answer goes out
if (want('answer')) await crew(parts([[390, 844], [360, 640], [640, 360]].filter(s => sizes.some(z => z.join() === s.join()))), async (o, [w, h, some]) => {
  const p = o.page; await p.setViewportSize({ width: w, height: h });
  for (const f of some.filter(f => !/gameover|^priority-playzone|r10-status|r15-|qa6-board4/.test(f))) {
    await table(p, f);
    const did = [];
    for (let i = 0; i < 24; i++) {
      const at = await p.evaluate(i => {
        if ((window.__replies || []).length) return 'done';
        const seen = e => { const r = e.getBoundingClientRect(), x = r.left + Math.min(r.width / 2, 22), y = r.top + r.height / 2; if (r.width < 8 || x < 0 || y < 0 || x > innerWidth || y > innerHeight) return null; const a = document.elementFromPoint(x, y); return a && (e.contains(a) || a.contains(e)) ? { x, y, n: (e.getAttribute('aria-label') || e.textContent || e.className).trim().slice(0, 30) } : null; };
        const main = [...document.querySelectorAll('.tw-lift:not([hidden]) button.tw-primary-btn, .tw-lift:not([hidden]) .tw-btn-gold, .tw-modal .tw-primary, .tw-actions .tw-primary-btn')].filter(e => !e.disabled && !e.matches('.tw-off, [aria-disabled=true]')).map(seen).filter(Boolean);
        const picks = [...document.querySelectorAll('.tw-modal :is(.tw-tile:not(.tw-picked), .tw-optbtn, .tw-choice, [role=option], .tw-opt), .tw-modal button:not([disabled], .tw-primary, .tw-min, .tw-back, .tw-btn-concede), .tw-dyn .tw-btn:not([disabled]), .tw-optrow .tw-btn:not([disabled]), .tw-card.tw-legal, .tw-card.tw-can, .tw-card.tw-targetable, .tw-card.tw-choosable, .tw-otab.tw-hastgt, .tw-otab.tw-targetable, .tw-otab.tw-can, .tw-me-chip.tw-targetable')].filter(e => !/cancel|minimi|hide|^×$/i.test(e.textContent)).map(seen).filter(Boolean);
        return (i % 2 ? main[0] : null) || picks[i % Math.max(1, picks.length)] || main[0] || null;
      }, i);
      if (at === 'done') break;
      if (!at) { await sleep(200); continue; }
      did.push(at.n); await p.touchscreen.tap(at.x, at.y); await sleep(260);
    }
    eq(`${f} ${w}x${h}: answered by touch`, await p.evaluate(() => (window.__replies || []).length > 0) ? [] : ['no answer after: ' + did.join(' | ')], []);
  }
});

// six players: every opponent in sight without scrolling, attack buttons for all of them, and Clear beside the main button
// the result: who won at the very top in big letters, what comes next as the big button (never a dead one), the lists behind "Details"
if (want('over')) await crew(sizes, async (o, [w, h]) => {
  const p = o.page, n = `result ${w}x${h}`; await p.setViewportSize({ width: w, height: h });
  const list = more => o.ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [...[].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/qa3-gameover.json'), 'utf8'))).filter(m => m.type !== 'ended'), ...more] }));
  const look = () => p.evaluate(() => { const at = q => { const e = document.querySelector(q); if (!e) return null; const r = e.getBoundingClientRect(); return r.width && r.top >= 0 && r.bottom <= innerHeight + 1 ? Math.round(r.top) : 'out of sight'; };
    const box = document.querySelector('.tw-over-box'), b = document.querySelector('.tw-over-again'); return { top: box.scrollTop, title: at('.tw-over-box h2') < innerHeight * .25, big: parseFloat(getComputedStyle(document.querySelector('.tw-over-box h2')).fontSize) >= 30, next: typeof at('.tw-over-again') === 'number', says: b.textContent, works: !b.disabled, exit: typeof at('.tw-over-exit') === 'number', folded: document.querySelector('.tw-over-det')?.open }; });
  const good = { top: 0, title: true, big: true, next: true, works: true, exit: true, folded: false };
  await list([]); await table(p, 'made-up'); await shot(p, `over-${w}x${h}`); const a = await look(), said = a.says; delete a.says; eq(n, a, good); eq(`${n}: the next step`, said, 'Play again'); eq(`${n}: nothing covered`, await p.evaluate(audit, {}), []);
  await o.ctx.unroute('**/fixtures/made-up.json'); await list([{ type: 'ended', text: 'The game server closed this game.' }]); await table(p, 'made-up'); const c = await look(), then = c.says; delete c.says; eq(`${n}: the server closed it`, c, good); eq(`${n}: then`, then, 'New game');
  await o.ctx.unroute('**/fixtures/made-up.json');
});

// lands laid out open: "Fold" stands beside the last one, on the screen, whatever their number
if (want('fold')) await crew(sizes, async (o, [w, h]) => {
  const p = o.page; await p.setViewportSize({ width: w, height: h }); await table(p, 'r29-lands');
  for (const f of ['.tw-myfield', '.tw-oppfield']) {
    const q = await p.evaluate(f => { const e = document.querySelector(f + ' .tw-p2-lstack'); if (!e) return null; const r = e.getBoundingClientRect(); return [r.left + r.width / 2, r.top + r.height / 2]; }, f);
    if (!q) continue;
    await p.touchscreen.tap(...q); await sleep(500); await still(p); await shot(p, `fold-${f.slice(4)}-${w}x${h}`);
    eq(`lands open ${f} ${w}x${h}`, await p.evaluate(() => [document.querySelectorAll('.tw-p2-lopen').length, [...document.querySelectorAll('.tw-p2-lfold:not([hidden])')].every(b => { const r = b.getBoundingClientRect(); return r.left >= 0 && r.right <= innerWidth && r.top >= 0; })]), [1, true]);
    eq(`lands open ${f} ${w}x${h}: nothing covered`, await p.evaluate(audit, {}), []);
    await p.evaluate(() => document.querySelector('.tw-p2-lfold:not([hidden])')?.click()); await sleep(400);
  }
});

// Settings, Text size 130 %: still nothing cut or covered
if (want('text')) await crew(sizes, async (o, [w, h]) => {
  const p = o.page; await p.setViewportSize({ width: w, height: h });
  for (const f of ['priority', 'block', 'target', 'attack', 'mulligan', 'order']) {
    await table(p, f); await p.addStyleTag({ url: '/app/common/a11y.css' }); await p.evaluate(() => { document.documentElement.dataset.textSize = '130'; dispatchEvent(new Event('resize')); }); await sleep(700); await still(p);
    eq(`text 130 % ${f} ${w}x${h}`, await p.evaluate(audit, {}), []);
    if (f === 'mulligan' && h > w) eq(`text 130 % ${w}x${h}: the count of lands in sight`, await p.evaluate(() => { const r = document.querySelector('.tw-mull-sum').getBoundingClientRect(); return !!document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2)?.closest('.tw-mull-sum'); }), true);
  }
});

if (want('six')) await crew(sizes, async (o, [w, h]) => {
  const p = o.page, f = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/attack.json'), 'utf8'))), d = f[0], S = d.state.players;
  for (const name of ['Christopherus', 'Bartholomew']) { S.push({ ...structuredClone(S[1]), name }); for (const x of d.options.filter(x => x.defender === 'Player 2')) d.options.push({ ...x, id: 9000 + d.options.length, defender: name }); }
  await o.ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: f })); await p.setViewportSize({ width: w, height: h }); await table(p, 'made-up'); await shot(p, `six-${w}x${h}`);
  eq(`six players ${w}x${h}`, await p.evaluate(audit, {}), []);
  eq(`six players ${w}x${h}: five opponents in sight`, await p.evaluate(() => [...document.querySelectorAll('.tw-otab')].filter(e => { const r = e.getBoundingClientRect(), a = document.elementFromPoint(r.right - 5, r.top + 20); return r.right <= innerWidth && e.contains(a); }).length), 5);
  await p.locator('.tw-btn-atk').nth(4).tap(); await sleep(700); eq(`six players ${w}x${h}: all attack the fifth`, [await p.evaluate(audit, {}), await p.locator('.tw-btn-clear').count()], [[], 1]);
});

if (want('lite')) await crew(sizes, async (o, [w, h]) => {
  const p = o.page; await p.setViewportSize({ width: w, height: h });
  const look = async n => { await sleep(500); await shot(p, `lite-${n}-${w}x${h}`); eq(`light screen ${n} ${w}x${h}`, await p.evaluate(audit, {}), []); };
  await p.goto(`${ORIGIN}/app/?lite=1#/home`); await p.waitForSelector('.lt-menu'); await look('home');
  eq(`${w}x${h}: Home has its three ways and Settings, nothing else`, await p.evaluate(() => [...document.querySelectorAll('#app a, #app button')].filter(e => e.checkVisibility()).map(e => e.getAttribute('aria-label') || e.querySelector('b')?.textContent)), ['Settings', 'Play vs AI', 'Join friends', 'My decks']);
  eq(`${w}x${h}: Home needs no scrolling`, await p.evaluate(() => { const m = document.getElementById('main'); return m.scrollHeight - m.clientHeight <= 1; }), true);
  await p.evaluate(() => sessionStorage.clear()); await p.goto('about:blank'); await p.goto(`${ORIGIN}/app/?lite=1#/settings`); await p.waitForSelector('.m-back:not([hidden])'); await p.tap('.m-back'); await p.waitForSelector('.lt-menu'); eq(`${w}x${h}: Settings opened straight away lead Home`, await p.evaluate(() => location.hash), '#/home');
  await p.tap('.lt-go[href="#/play"]'); await p.waitForSelector('.lt-start:not(:disabled)'); await look('play');
  eq(`${w}x${h}: Start is in sight without scrolling`, await p.evaluate(() => document.querySelector('.lt-start').getBoundingClientRect().bottom <= innerHeight), true);
  await p.tap('.lt-mydeck .lt-deck'); await look('choose'); await p.fill('.lt-page input', 'gold'); await look('choose-search');
  eq(`${w}x${h}: the search leaves one deck`, await p.evaluate(() => [...document.querySelectorAll('.lt-page .lt-deck')].filter(e => e.offsetWidth).length), 1);
  await p.tap('.lt-page .lt-deck:not([hidden])'); await sleep(300);
  eq(`${w}x${h}: the chosen deck is yours`, await p.textContent('.lt-mydeck b'), 'Gold Rush');
  await p.evaluate(() => { location.hash = '#/decks'; }); await p.waitForSelector('.lt-ready .lt-deck'); await look('decks');
  await p.tap('.lt-mine .lt-deck'); await look('deck'); await p.tap('.lt-sheet [data-close]');
  for (const s of ['getdecks', 'online', 'settings']) { await p.evaluate(s => { location.hash = '#/' + s; }, s); await sleep(500); await look(s); }
  for (const s of ['builder', 'lab', 'collection', 'numbers']) { await p.evaluate(s => { location.hash = '#/' + s; }, s); await sleep(250); eq(`#/${s} is not in the light version`, await p.evaluate(() => !!document.querySelector('.lt-home')), true); }
});
if (want('lite')) {   // two taps from Home to a game; Back goes one step at a time
  const server = fakeServer({ decks: DECKS }), o = await b.open(server, { phone: true, hash: '?lite=1#/home' }), p = o.page;
  await p.tap('.lt-go[href="#/play"]'); await p.waitForSelector('.lt-start:not(:disabled)'); await p.tap('.lt-start'); await sleep(600);
  eq('two taps start a game against three AI players', [server.s?.started ?? server.started].map(x => x && [x.format, x.opponents.length, x.strongAi])[0], ['commander', 3, false]);
  const q = await o.add('?lite=1#/home'); await q.tap('.lt-go[href="#/decks"]'); await q.waitForSelector('.lt-ready .lt-deck'); await q.tap('.lt-ready .lt-deck'); await sleep(200);
  const back = async () => { const r = await q.evaluate(() => window.proliferateBack()); await sleep(500); return r; }, where = () => q.evaluate(() => [location.hash, !!document.querySelector('dialog[open]')]);
  await back(); eq('Back closes the deck', await where(), ['#/decks', false]); await back(); eq('Back goes Home', await where(), ['#/home', false]); eq('Back on Home is for the phone', await back(), false);
  await o.close();
}

// turned in the middle of a choice: what was picked stays picked, and all is in sight again
if (want('turn')) {
  await fresh();
  const o = await b.open(fakeServer(), { phone: true }), p = o.page;
  for (const [f, pick, count] of [['attack', '.tw-myfield .tw-card.tw-can, .tw-myfield .tw-card.tw-legal, .tw-myfield [data-row=cre] > .tw-card', '.tw-attacking, .tw-myfield .tw-sel, .tw-myfield .tw-on'], ['select', '.tw-modal .tw-tile', '.tw-picked, .tw-modal [aria-selected=true], .tw-modal .tw-sel']]) {
    await p.setViewportSize({ width: 390, height: 844 }); await table(p, f); await p.locator(pick).first().tap(); await sleep(400);
    const n = () => p.evaluate(s => document.querySelectorAll(s).length, count), was = await n();
    for (const [w, h] of [[844, 390], [390, 844], [640, 360], [360, 640]]) { await p.setViewportSize({ width: w, height: h }); await sleep(900); await still(p); eq(`${f}: turned to ${w}x${h}: the choice stays`, await n(), was); eq(`${f}: turned to ${w}x${h}`, await p.evaluate(audit, {}), []); }
  }
  await o.close();
}
// the phone set to large letters (Android scales all text of a page, here 1.3 times)
if (want('letters')) {
  await fresh();
  const o = await b.open(fakeServer({ decks: DECKS }), { phone: true, hash: '?lite=1#/home' }), p = o.page;
  const big = () => p.evaluate(() => { const l = [...document.querySelectorAll('body *')].filter(e => [...e.childNodes].some(n => n.nodeType === 3 && n.nodeValue.trim())).map(e => [e, parseFloat(getComputedStyle(e).fontSize)]); for (const [e, s] of l) e.style.setProperty('font-size', s * 1.3 + 'px', 'important'); });
  for (const [w, h] of [[360, 640], [390, 844]]) for (const s of ['home', 'play', 'decks', 'getdecks']) {
    await p.setViewportSize({ width: w, height: h }); await p.goto(`${ORIGIN}/app/?lite=1#/${s}`); await sleep(900); await big(); await sleep(200); await shot(p, `letters-${s}-${w}`);
    eq(`large letters: ${s} ${w}x${h}`, await p.evaluate(audit, {}), []);
  }
  for (const f of ['qa6-board4', 'attack', 'select', 'payMana', 'mulligan']) { await p.setViewportSize({ width: 360, height: 640 }); await table(p, f); await big(); await sleep(300); await shot(p, `letters-${f}`); eq(`large letters: ${f}`, (await p.evaluate(audit, {})).filter(x => /leaves the screen|page is/.test(x)), []); }
  await o.close();
}
eq('no page error', [...errors, ...b.errors].slice(0, 3), []);
await b.close();
console.log(`phonelight   ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
