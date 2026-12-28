// "Rate Proliferate": in the menu of the Microsoft Store copy only, and one line after a finished game, once ever: no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/rate.browser.mjs      WEB=<another copy's bridge/web>   SHOTS=<folder> keeps the pictures
import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS, PAGE = 'https://apps.microsoft.com/detail/9PHPQQ023R9X';
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) passed++; else { failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); } };
const b = await browser(), shot = (p, n) => SHOTS && p.screenshot({ path: path.join(SHOTS, n + '.png') });
/** The usual made-up server; store: a Microsoft Store copy. It notes every link the page asks it to open. */
function server(store) {
  const s = fakeServer(), old = s.answer; s.opened = [];
  s.answer = r => {
    const at = new URL(r.request().url()).pathname;
    if (at === '/api/app/open-url') { s.opened.push(JSON.parse(r.request().postData()).url); return r.fulfill({ json: { ok: true } }); }
    return at === '/api/status' ? r.fulfill({ json: { ready: true, status: 'idle', done: 0, total: 0, platform: 'desktop', os: 'windows', online: true, flavour: 'public', ...(store ? { store: true } : {}) } }) : old(r);
  };
  return s;
}
const jobs = [];
for (const [w, h, phone] of [[1366, 768], [1920, 1080], [900, 620], [390, 844, true]]) for (const store of [true, false]) jobs.push(async () => {
  const s = server(store), { page: p, close } = await b.open(s, { web: WEB, phone: !!phone }), at = `${w}x${h} ${store ? 'Store copy' : 'other copy'}`;
  await p.setViewportSize({ width: w, height: h }); await sleep(900);
  const item = p.locator('.nav a', { hasText: 'Rate Proliferate' }), shown = store && !phone;
  eq(`${at}: in the menu`, await item.isVisible().catch(() => false), shown);
  await shot(p, `rate-menu-${w}-${store ? 'store' : 'zip'}`);
  if (shown) {
    eq(`${at}: whole, above the menu's foot`, await item.evaluate(e => { const r = e.getBoundingClientRect(), a = document.querySelector('.nav a[data-route=about]').getBoundingClientRect(), n = document.querySelector('.nav'); return [r.height > 20, r.right <= n.getBoundingClientRect().right, document.getElementById('serverDot').getBoundingClientRect().bottom <= innerHeight && a.bottom < innerHeight, Math.max(0, n.scrollHeight - n.clientHeight)]; }), [true, true, true, 0]);
    const pages = p.context().pages().length; await item.click(); await sleep(400);
    eq(`${at}: a click asks the app to open the Store, nothing else`, [s.opened, p.context().pages().length - pages, new URL(p.url()).hash], [[PAGE], 0, '#/home']);
  }
  await close();
});
/** A finished game on the real table page: `games` finished before it. Returns the line, whether it can be seen, and what is stored. */
const over = (name, { store = true, games = 5, more = {}, phone = false, ws = '', size = [1366, 768], times = 1 }, want) => jobs.push(async () => {
  const nudge = JSON.stringify({ v: 2, games, ...more.nudge });
  const { page: p, ctx, close } = await b.open(server(store), { web: WEB, phone, state: { 'stackwise.supportNudge': nudge, ...more.state } });
  await p.setViewportSize({ width: size[0], height: size[1] });
  await ctx.addInitScript(on => { if (on) document.addEventListener('DOMContentLoaded', () => document.documentElement.classList.add('store-copy')); }, store && !phone);
  if (more.fixture) await ctx.route('**/fixtures/gameOver.json*', async r => { const f = JSON.parse((await import('node:fs')).readFileSync(path.join(root, 'bridge/web/app/table/fixtures/gameOver.json'), 'utf8')); for (const m of [].concat(f)) if (m.type === 'gameOver') Object.assign(m, more.fixture); return r.fulfill({ json: f }); });
  let got;
  for (let i = 0; i < times; i++) {
    await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=gameOver`); await p.addStyleTag({ url: '/app/app.css' }); await p.waitForSelector('.tw-over:not([hidden]) .tw-over-box', { timeout: 20000 }); await sleep(600);
    got = await p.evaluate(() => { const e = document.querySelector('.tw-over-rate'), a = e?.querySelector('a'), r = e?.getBoundingClientRect(); return { rate: !!e, seen: !!r && r.height > 0 && getComputedStyle(a).color !== 'rgb(0, 0, 238)' && r.right <= innerWidth && a.target === '_blank', support: !!document.querySelector('.support-note'), errs: window.__errs }; });
    if (!i) await shot(p, `rate-over-${name.replace(/\W+/g, '-')}`);
  }
  eq(`after a game, ${name}`, got, { rate: want, seen: want, support: !!more.support, errs: [] });
  await close();
});
over('the third one', { games: 2 }, true);
over('the third one, a wide screen', { games: 2, size: [1920, 1080] }, true);
over('the second one', { games: 1 }, false);
over('the line was there once', { times: 2 }, false);
over('another copy', { store: false }, false);
over('a phone', { phone: true, size: [390, 844] }, false);
over('the support line is there', { more: { nudge: { evenings: 2 }, support: true, fixture: { winner: 'You', winners: undefined, draw: false } } }, false);
over('the support line was there this evening', { more: { nudge: { evenings: 2, shown: 1, lastShown: Date.now() } } }, false);
over('practice', { more: { fixture: { practiceGame: true } } }, false);
over('a game that got stuck', { more: { fixture: { stuck: true, draw: true } } }, false);
over('somebody who turned such lines off', { more: { state: { 'app.settings': JSON.stringify({ showSupportBanner: false }) } } }, false);
for (let i = 0; i < jobs.length; i += 6) await Promise.all(jobs.slice(i, i + 6).map(j => j()));
eq('no page errors', b.errors, []);
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
