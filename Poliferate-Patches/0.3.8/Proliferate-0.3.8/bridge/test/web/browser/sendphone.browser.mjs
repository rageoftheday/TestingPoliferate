// "Send to phone" in the Deck Library and the phone's side of it: hidden until it is switched on, the window with the code, and what the
// phone shows before it takes anything. No Java, no network.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/sendphone.browser.mjs      SHOTS=<folder> keeps pictures
import path from 'node:path';
import { browser, fakeServer, sleep, press, dialogs, toasts, ORIGIN } from './fake.mjs';
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const shot = (p, n) => process.env.SHOTS && p.screenshot({ path: path.join(process.env.SHOTS, n + '.png') });
const DECKS = { 'Elves.txt': 'Commander\n1 Ezuri, Renegade Leader\nDeck\n99 Forest', 'Goblins.txt': 'Commander\n1 Krenko, Mob Boss\nDeck\n99 Mountain' };
/** The made-up server with the phone routes; on = release.properties phone=on. */
function pc(on, phone = {}) {
  const s = fakeServer({ decks: DECKS }), was = s.answer; s.log = []; s.open = false; s.taken = 0;
  s.answer = async r => {
    const u = new URL(r.request().url()), post = r.request().method() === 'POST', b = post ? JSON.parse(r.request().postData() || '{}') : null;
    if (on && u.pathname === '/api/status') return r.fulfill({ json: { ready: true, status: 'idle', done: 0, total: 0, platform: 'desktop', os: 'windows', online: true, flavour: 'public', sendToPhone: true } });
    if (!u.pathname.startsWith('/api/phone/')) return was(r);
    s.log.push([post ? 'POST' : 'GET', u.pathname.slice(11), ...(b && Object.keys(b).length ? [b] : [])]);
    if (u.pathname === '/api/phone/get') return r.fulfill({ json: b.take ? { ok: true, saved: ['Elves.txt', 'Goblins.txt'], same: [], changed: [] } : phone });
    if (/stop$/.test(u.pathname)) s.open = false; else if (post) s.open = true;
    return r.fulfill({ json: { ok: true, open: s.open, decks: 2, taken: s.taken, ...(s.open ? { code: 'K7QP4M', secondsLeft: 899, link: 'http://192.168.1.20:7782/d/K7QP4M' } : {}) } });
  };
  return s;
}
const b = await browser(), at = async (s, w, h, o = {}) => { const t = await b.open(s, { hash: '#/decks', ...o }); await t.page.setViewportSize({ width: w, height: h }); await sleep(600); return t; };
{
  const s = pc(false), { page: p, close } = await at(s, 1366, 768);
  eq('switched off: no button, nothing asked, not a word', [await p.locator('#toPhone').count(), s.log, /phone/i.test(await p.locator('#main').innerText())], [0, [], false]); await close();
}
for (const [w, h] of [[1920, 1080], [1440, 900], [1366, 768], [1280, 720]]) {
  const { page: p, close } = await at(pc(true), w, h);
  const box = await p.evaluate(() => { const q = s => document.querySelector(s).getBoundingClientRect(), a = q('.page-head .actions'), t = q('.page-head h1'), tops = new Set([...document.querySelectorAll('.page-head .actions .btn')].map(e => Math.round(e.getBoundingClientRect().top))); return [a.left > t.right, tops.size, a.right <= innerWidth, document.scrollingElement.scrollWidth <= innerWidth]; });
  eq(`${w}: four buttons on one line beside the title`, box, [true, 1, true, true]); await shot(p, 'library-' + w); await close();
}
{
  const s = pc(true), t = await at(s, 1366, 768), { page: p, close } = t;
  await p.click('#toPhone'); await sleep(400); eq('which decks', await dialogs(p), ['Send to phone']);
  await press(p, 'Next'); eq('the picture and the code', [await dialogs(p), await p.locator('.sp-qr svg').count(), await p.locator('.sp-code').innerText(), await p.locator('.sp-help').isVisible()], [['Send to phone: 2 decks'], 1, 'K7QP4M', false]);
  await sleep(4500); eq('the window asks every 2 s', s.log.filter(l => l[0] === 'GET').length >= 2, true); await shot(p, 'code');
  await p.evaluate(() => { const now = Date.now; Date.now = () => now() + 31000; }); await sleep(2300);
  eq('nothing for half a minute: what is usually in the way', [await p.locator('.sp-help').isVisible(), /OpenJDK Platform binary/.test(await p.locator('.sp-help').innerText())], [true, true]); await shot(p, 'help');
  s.taken = 1; await sleep(2300); eq('the phone has them', [await p.locator('.sp-state').innerText(), await p.locator('.sp-help').isVisible()], ['Done: your phone has them.', false]);
  await press(p, 'Close'); await sleep(200); eq('Close stops it', [s.open, s.log.at(-1)], [false, ['POST', 'send/stop']]);
  // (what a page sends while it goes never reaches the made-up server here: noted by the page itself, in what the next page can read)
  await t.ctx.addInitScript(() => { navigator.sendBeacon = u => { localStorage.setItem('test.sent', (localStorage.getItem('test.sent') || '') + u + ' '); return true; }; });
  await p.reload(); await sleep(800);
  const sent = async f => { await p.evaluate(() => localStorage.removeItem('test.sent')); await f(); await p.reload(); await sleep(700); return (await p.evaluate(() => localStorage.getItem('test.sent') || '')).split(' ').filter(u => /phone/.test(u)); };
  eq('the page goes while the window is open: it says stop', await sent(async () => { await p.click('#toPhone'); await sleep(300); await press(p, 'Next'); }), ['/api/phone/send/stop']);
  eq('... and nothing without the window', await sent(async () => {}), []); await close();
}
{
  const s = pc(true, { ok: true, pc: 'KING-PC <b>', decks: ['Elves.txt', 'Goblins.txt'] }), t = await b.open(s, { phone: true, hash: '?lite=1#/getdecks' }), p = t.page;
  const type = async () => { await p.fill('.lt-code input', 'k7q p4m'); await p.locator('.lt-code .btn').click(); await sleep(500); };
  await type(); eq('the phone shows whose decks and which', [await dialogs(p), await p.locator('.sp-pc').innerText(), await p.locator('.sp-names li').allInnerTexts()], [['Take these 2 decks?'], 'KING-PC <b>', ['Elves', 'Goblins']]); await shot(p, 'phone');
  await press(p, 'Cancel'); eq('no: nothing is taken, the page is ready again', [s.log, await p.locator('.lt-code .btn').isEnabled()], [[['POST', 'get', { code: 'K7QP4M' }]], true]);
  await type(); await press(p, 'Take them'); await sleep(400); eq('yes: taken', [s.log.at(-1), (await toasts(p)).at(-1)], [['POST', 'get', { take: true }], '2 decks are on this phone now.']); await t.close();
}
eq('no page error', b.errors, []);
await b.close(); console.log(`sendphone  ${passed} passed, ${failed} failed`); process.exit(failed ? 1 : 0);
