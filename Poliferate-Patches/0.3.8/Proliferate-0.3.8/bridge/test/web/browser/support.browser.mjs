// The quiet support line on the result screen and under a deck test, and the Support page: no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/support.browser.mjs      WEB=<another copy's bridge/web>   SHOTS=<folder> keeps the pictures   ONLY=<part of a name>
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS, ONLY = process.env.ONLY || '', TAG = process.env.TAG || '';
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) passed++; else { failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); } };
const b = await browser(), shot = (p, n) => SHOTS && p.screenshot({ path: path.join(SHOTS, TAG + n + '.png') });
const SIZES = [['1920', 1920, 1080], ['1366', 1366, 768], ['phone', 390, 844, true]];
const READY = { games: 7, tests: 3, evenings: 2, lastEvening: 'x', v: 2 }, WON = { winner: 'You', draw: false };   // (the whole of a won game: life chart and lists)
const kept = p => p.evaluate(() => JSON.parse(localStorage.getItem('stackwise.supportNudge')));
/** The result screen of a finished game on the real table page. */
async function result({ phone, w, h, fixture = {}, nudge = READY, state = {} }) {
  const { page: p, ctx, close } = await b.open(fakeServer(), { web: WEB, phone: !!phone, state: { 'stackwise.supportNudge': JSON.stringify(nudge), ...state } });
  await p.setViewportSize({ width: w, height: h });
  await ctx.route('**/fixtures/r10-gameover.json*', r => { const f = JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/r10-gameover.json'), 'utf8')); for (const m of [].concat(f)) if (m.type === 'gameOver') Object.assign(m, WON, fixture); return r.fulfill({ json: f }); });
  await ctx.route('https://ko-fi.com/**', r => r.fulfill({ contentType: 'text/html', body: 'ko-fi' }));
  const go = async () => { await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=r10-gameover`); await p.addStyleTag({ url: '/app/app.css' }); await p.waitForSelector('.tw-over:not([hidden]) .tw-over-box', { timeout: 20000 }); await sleep(700); };
  await go();
  return { p, ctx, close, go };
}
for (const [name, w, h, phone] of SIZES) if (`result ${name}`.includes(ONLY)) {
  for (const [key, says] of [['no', "All good. You won't see this again. Have fun!"], ['already', "Thank you so much! You won't see this again."], ['yes', "Thank you! Ko-fi opens in your browser. You won't see this again."]]) {
    const { p, ctx, close, go } = await result({ w, h, phone });
    if (key === 'no') {
      eq(`${name}: the line, whole and readable, Rematch free and not lower than the window`, await p.evaluate(() => {
        const n = document.querySelector('.support-note'), box = document.querySelector('.tw-over-box'); if (!n) return 'no line';
        const r = n.getBoundingClientRect(), a = document.querySelector('.tw-over-again').getBoundingClientRect(), B = box.getBoundingClientRect(), btns = document.querySelector('.tw-over-btns').getBoundingClientRect();
        const top = document.elementFromPoint(a.x + a.width / 2, a.y + a.height / 2);
        return { inside: r.left >= B.left && r.right <= B.right && n.scrollWidth <= n.clientWidth, seen: r.top >= 0 && r.bottom <= innerHeight, apart: r.bottom <= btns.top || r.top >= btns.bottom, rematch: !!top.closest('.tw-over-again') && a.bottom <= innerHeight,
          links: n.querySelectorAll('a').length, buttons: n.querySelectorAll('button').length, errs: window.__errs || [] };
      }), { inside: true, seen: true, apart: true, rematch: true, links: 1, buttons: 2, errs: [] });
      await shot(p, `result-${name}-1-line`);
    }
    const opened = key === 'yes' ? ctx.waitForEvent('page', { timeout: 5000 }).then(async x => { await x.waitForURL(/ko-fi/, { timeout: 4000 }).catch(() => {}); return x.url(); }, () => 'nothing') : '';
    await p.locator(`.support-note [data-support=${key}]`).click({ timeout: 4000 }).catch(() => {}); await sleep(250);
    if (key === 'yes') eq(`${name}: the link opens Ko-fi`, await opened, 'https://ko-fi.com/smiles7888');
    eq(`${name}: after "${key}"`, [await p.locator('.support-note').innerText({ timeout: 2000 }).catch(() => 'no line'), await p.locator('.support-note :is(a, button)').count(), (await kept(p)).ended], [says, 0, true]);
    if (key !== 'already') await shot(p, `result-${name}-${key === 'yes' ? '2-after-yes' : '3-after-no'}`);
    await go(); eq(`${name}: gone from then on`, await p.locator('.support-note').count(), 0);
    await close();
  }
}
for (const [name, o] of [['a loss', { fixture: { winner: 'Ashling' } }], ['a draw', { fixture: { winner: '', draw: true } }], ['a game that got stuck', { fixture: { winner: '', draw: true, stuck: true } }], ['practice', { fixture: { practiceGame: true } }], ['a newcomer', { nudge: { games: 2, evenings: 2, v: 2 } }],
  ['a bug report yesterday', { nudge: { ...READY, troubleAt: Date.now() - 86400000 } }], ['switched off in Settings', { state: { 'app.settings': '{"showSupportBanner":false}' } }], ['closed the line of an older version', { nudge: { games: 30, dismissals: 1, migrated: true } }]]) if (`not after ${name}`.includes(ONLY)) {
  const { p, close } = await result({ w: 1366, h: 768, ...o }); eq(`not after ${name}`, await p.locator('.support-note, .tw-over-support').count(), 0); await close();
}
// a deck test that just finished
const SUMMARY = { yourDeck: 'Krenko, Mob Boss', games: 100, gamesPlanned: 100, errors: 0, players: 4, fairShare: 25, yourWins: 38, yourWinRate: 38, yourWinRange: [29.1, 47.8], gamesAtCap: 3, maxRounds: 40, maxMinutes: 5, seed: 1, seconds: 412, gamesPerMinute: 14.6, folder: 'run-1', concessions: 0, gamesEndedEarly: 12, opponents: ['x'], decks: [{ deck: 'Krenko, Mob Boss', wins: 38, losses: 59, draws: 3, avgWinTurn: 9.4, medianWinTurn: 9 }] };
for (const [name, w, h, phone] of SIZES) if (`test ${name}`.includes(ONLY)) {
  const s = fakeServer(), old = s.answer;
  s.answer = r => new URL(r.request().url()).pathname === '/api/status' ? r.fulfill({ json: { ready: true, platform: 'desktop', os: 'windows', online: true, flavour: 'public', status: 'done', done: 100, total: 100, startedMs: Date.now() - 412000, summary: SUMMARY } }) : old(r);
  const { page: p, close } = await b.open(s, { web: WEB, phone: !!phone, hash: '#/lab?tab=test&pick=1', state: { 'stackwise.supportNudge': JSON.stringify(READY), 'stackwise.labDraft': JSON.stringify({ name: 'Krenko, Mob Boss', text: 'Commander\n1 Krenko, Mob Boss\nDeck\n99 Mountain' }) } });
  await p.setViewportSize({ width: w, height: h }); await p.waitForSelector('#results > *', { timeout: 8000 }).catch(() => {}); await sleep(500);
  const n = p.locator('#results .support-note');
  eq(`${name}: under the win rate of a finished test`, await n.count() ? (await n.innerText()).slice(0, 20) : 'no line', 'Your numbers are in.');
  if (await n.count()) { await n.scrollIntoViewIfNeeded(); await sleep(200); await shot(p, `test-${name}`); await n.locator('[data-support=no]').click(); await sleep(200); eq(`${name}: No thanks ends it`, (await kept(p)).ended, true); }
  await close();
}
for (const [name, w, h, phone] of SIZES) if (`page ${name}`.includes(ONLY)) {
  const { page: p, ctx, close } = await b.open(fakeServer(), { web: WEB, phone: !!phone, hash: '#/support', state: { 'stackwise.supportNudge': JSON.stringify(READY) } });
  await ctx.grantPermissions(['clipboard-read', 'clipboard-write'], { origin: ORIGIN });
  await p.setViewportSize({ width: w, height: h }); await sleep(500); await shot(p, `page-${name}`);
  eq(`${name}: the Support page: both ways on the first screen, nothing wider than the window`, await p.evaluate(() => { const f = document.querySelector('[data-friend]'), k = document.querySelector('[data-kofi]'); return f && k ? [f, k].map(e => { const r = e.getBoundingClientRect(); return r.height > 30 && r.bottom < innerHeight && r.right <= innerWidth; }).concat(document.documentElement.scrollWidth <= innerWidth) : 'missing'; }), [true, true, true]);
  if (!phone && await p.locator('[data-friend]').count()) { await p.locator('[data-friend]').click(); await sleep(200); eq(`${name}: the link for a friend is copied`, await p.evaluate(() => navigator.clipboard.readText()), 'https://proliferatemtg.com'); }
  await close();
  const home = await b.open(fakeServer(), { web: WEB, phone: !!phone, state: { 'stackwise.sessions': '40', 'stackwise.supportNudge': JSON.stringify(READY) } });
  eq(`${name}: nothing on Home any more`, await home.page.locator('.support-banner, .support-note').count(), 0); await home.close();
}
eq('no page errors', b.errors, []);
await b.close();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
