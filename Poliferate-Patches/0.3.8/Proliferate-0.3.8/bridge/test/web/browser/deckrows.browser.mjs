// The Deck Lab's card rows on a PC (common/deckeditor.js touchRows): search and add, plus, minus, remove with Undo, and the text box for whoever wants it.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/deckrows.browser.mjs [case ...]      exit code 0 = every case passed. Not part of run.mjs: it needs Playwright.
import { browser, fakeServer, sleep, go, toasts } from './fake.mjs';

const only = process.argv.slice(2), cases = {}, WEB = process.env.WEB || undefined;
const KRENKO = 'Commander\n1 Krenko, Mob Boss\nDeck\n1 Sol Ring\n1 Skullclamp\n97 Mountain';
const NAMES = ['Goblin King', 'Goblin Matron', 'Goblin Recruiter', 'Sol Ring', 'Skullclamp'];
/** fake.mjs plus the server's card names; slowNames = how long it takes to answer. */
function server(slowNames = 0) {
  const s = fakeServer({ decks: { 'Krenko.txt': KRENKO } }), base = s.answer;
  s.answer = async r => {
    const u = new URL(r.request().url());
    if (u.pathname === '/api/check') return base({ request: () => r.request(), fulfill: o => { for (const l of o.json.lines) { Object.assign(l, { set: 'FDN', number: String(l.line), art: 1 }); if (/^(Mountain|Relentless Rats)$/.test(l.name)) l.many = true; } return r.fulfill(o); } });
    if (u.pathname !== '/api/practice/cards') return base(r);
    const t = u.searchParams.get('q').toLowerCase();
    if (slowNames) await sleep(slowNames);
    return r.fulfill({ json: { ok: true, names: NAMES.filter(n => n.toLowerCase().includes(t)) } }).catch(() => {});
  };
  return s;
}
const FRESH = { 'stackwise.labRows': 'null' };   // nobody chose yet
const open = async (b, s, o = {}) => { const r = await b.open(s, { web: WEB, hash: '#/decks', state: FRESH, ...o }); await r.page.locator('.dtile-main').first().click(); await r.page.waitForSelector('#editor .status .chip'); await sleep(500); return r; };
const text = p => p.evaluate(() => document.querySelector('#editor textarea.list').value);
const rows = p => p.locator('.m-ed-row').evaluateAll(l => l.filter(x => x.offsetHeight).map(x => x.querySelector('.m-ed-n').textContent + ' ' + x.querySelector('.card-name').textContent));
const row = (p, name, act) => p.locator('.m-ed-row', { hasText: name }).locator(`[data-act="${act}"]`);
const box = p => p.locator('#editor textarea.list').isVisible();

cases.rows = async (b, eq) => {
  const s = server(), { page: p, close } = await open(b, s);
  eq('a saved deck opens as card rows, the text box is away', [await rows(p), await box(p)], [['1 Krenko, Mob Boss', '1 Sol Ring', '1 Skullclamp', '97 Mountain'], false]);
  await row(p, 'Mountain', 'dec').click();
  eq('one less', await text(p), KRENKO.replace('97 M', '96 M'));
  eq('the keyboard stays on that button', await p.evaluate(() => document.activeElement.getAttribute('aria-label')), 'One less Mountain');
  await p.locator('.m-ed-search input').fill('skull'); await sleep(500); await p.keyboard.press('Enter'); await sleep(200); eq('one more', (await rows(p))[2], '2 Skullclamp');
  await row(p, 'Sol Ring', 'rm').click(); await sleep(200);
  eq('removed', [await rows(p), (await toasts(p)).pop()], [['1 Krenko, Mob Boss', '2 Skullclamp', '96 Mountain'], 'Removed Sol Ring']);
  await p.locator('.toast-action').click(); await sleep(200);
  eq('Undo puts it back where it was', await rows(p), ['1 Krenko, Mob Boss', '1 Sol Ring', '2 Skullclamp', '96 Mountain']);
  await sleep(900); eq('checked by itself', await p.locator('#editor .status .chip').first().innerText(), '100 cards');
  await go(p, '#/decks', 700); await go(p, '#/lab', 1000);
  eq('and kept when you leave the Lab', await rows(p), ['1 Krenko, Mob Boss', '1 Sol Ring', '2 Skullclamp', '96 Mountain']);
  await close();
};
cases.calm = async (b, eq) => {   // plus and minus only where they make sense
  const s = server(); s.decks['Krenko.txt'] = KRENKO.replace('97 Mountain', '95 Mountain\n1 Relentless Rats\n1 Island');
  const { page: p, close } = await open(b, s), acts = () => p.locator('.m-ed-row').evaluateAll(l => l.map(x => x.querySelector('.card-name').textContent + ' ' + [...x.querySelectorAll('.m-ed-b')].map(y => y.dataset.act).join(' ')));
  const calm = ['Krenko, Mob Boss rm', 'Sol Ring rm', 'Skullclamp rm', 'Mountain dec inc rm', 'Relentless Rats dec inc rm', 'Island rm'];   // (the made-up server knows no Island)
  eq('one of each: only what may be there more than once', await acts(), calm);
  await row(p, 'Mountain', 'dec').click(); eq('between an edit and its check nothing jumps', await acts(), calm);
  const seen = () => p.locator('.m-ed-row', { hasText: 'Sol Ring' }).locator('.m-ed-pr').evaluate(x => +getComputedStyle(x).opacity);
  await p.mouse.move(5, 5); const away = await seen(); await p.locator('.m-ed-row', { hasText: 'Sol Ring' }).hover(); const over = await seen(); await p.mouse.move(5, 5);
  await p.evaluate(() => document.activeElement.blur()); await row(p, 'Sol Ring', 'print').focus();
  eq('the set is quiet until the mouse or the keyboard is on its row', [away < .6, over, await seen()], [true, 1, 1]);
  await p.keyboard.press('Tab'); eq('Tab goes on to its remove button', await p.evaluate(() => document.activeElement.getAttribute('aria-label')), 'Remove Sol Ring');
  await p.keyboard.press('Tab'); eq('and to the next row', await p.evaluate(() => document.activeElement.getAttribute('aria-label')), 'Change art of Skullclamp');
  await p.locator('[data-format="constructed"]').click(); await sleep(900);
  eq('Constructed: every row', (await acts()).every(x => / dec inc rm$/.test(x)), true);
  await p.locator('[data-format="brawl"]').click(); await sleep(900);
  eq('Brawl: as Commander', await acts(), calm);
  await close();
};
cases.add = async (b, eq) => {
  const s = server(), { page: p, close } = await open(b, s), q = p.locator('.m-ed-search input');
  await q.click(); await p.keyboard.type('goblin'); await sleep(500);
  eq('names to choose from', await p.locator('.m-ed-s').allInnerTexts().then(l => l.map(x => x.trim())), ['Goblin King', 'Goblin Matron', 'Goblin Recruiter']);
  await p.keyboard.press('ArrowDown'); await p.keyboard.press('ArrowDown'); await p.keyboard.press('Enter'); await sleep(300);
  eq('the arrow keys choose', [(await rows(p)).pop(), await q.inputValue(), await p.locator('.m-ed-sug').isVisible()], ['1 Goblin Matron', '', false]);
  await p.keyboard.type('sol'); await sleep(500); await p.keyboard.press('Enter'); await sleep(300);
  eq('a card that is there: one more of it', await rows(p), ['1 Krenko, Mob Boss', '2 Sol Ring', '1 Skullclamp', '97 Mountain', '1 Goblin Matron']);
  await p.keyboard.type('sku'); await sleep(500); await p.locator('.m-ed-s').first().click(); await sleep(300);
  eq('a click chooses too', (await rows(p))[2], '2 Skullclamp');
  await p.keyboard.type('gob'); await sleep(500); await p.locator('#tabBody').click({ position: { x: 5, y: 5 } }); await sleep(400);
  eq('a click beside it closes the names', await p.locator('.m-ed-sug').isVisible(), false);
  await close();
};
cases.fast = async (b, eq) => {   // Enter before the answer: it took the first name of the letters typed before
  const s = server(400), { page: p, close } = await open(b, s);
  await p.locator('.m-ed-search input').click(); await p.keyboard.type('sk'); await sleep(800); await p.keyboard.type('ull'); await p.keyboard.press('Backspace'); await p.keyboard.press('Backspace'); await p.keyboard.press('Backspace');
  await p.keyboard.press('Backspace'); await p.keyboard.press('Backspace'); await p.keyboard.type('matron'); await p.keyboard.press('Enter'); await sleep(1200);
  eq('typed fast, then Enter', await rows(p), ['1 Krenko, Mob Boss', '1 Sol Ring', '1 Skullclamp', '97 Mountain', '1 Goblin Matron']);
  await close();
};
cases.text = async (b, eq) => {
  const s = server(), { page: p, close } = await open(b, s), mode = p.locator('.m-ed-mode');
  await mode.click();
  eq('the text box, with the search still above it', [await box(p), await rows(p), await p.locator('.m-ed-search').isVisible(), await mode.innerText()], [true, [], true, 'Card rows']);
  await p.locator('.m-ed-search input').click(); await p.keyboard.type('king'); await sleep(500); await p.keyboard.press('Enter'); await sleep(300);
  eq('adding works there too', (await text(p)).split('\n').pop(), '1 Goblin King');
  await go(p, '#/decks', 700); await go(p, '#/lab', 1000);
  eq('the choice is remembered', [await box(p), await mode.innerText()], [true, 'Card rows']);
  await mode.click(); await go(p, '#/decks', 700); await go(p, '#/lab', 1000);
  eq('and so is the way back', [await box(p), (await rows(p)).length], [false, 5]);
  await close();
};
cases.empty = async (b, eq) => {
  const s = server(), { page: p, close } = await b.open(s, { web: WEB, hash: '#/lab', state: FRESH });
  eq('an empty list is the box to paste into', await box(p), true);
  await close();
};
cases.fits = async (b, eq) => {   // no second scroll bar: the rows scroll inside the panel, which ends in the window
  const s = server(); s.decks['Krenko.txt'] = 'Commander\n1 Krenko, Mob Boss\nDeck\n' + Array.from({ length: 99 }, (_, i) => `1 Quest for the Goblin Lord`).join('\n');
  const { page: p, close } = await open(b, s);
  for (const [w, h] of [[1920, 1080], [1366, 768]]) {
    await p.setViewportSize({ width: w, height: h }); await sleep(400);
    eq(`${w} x ${h}`, await p.evaluate(() => { const l = document.querySelector('.lab .left').getBoundingClientRect(), r = document.querySelector('.m-ed-rows'), b = r.getBoundingClientRect(); return [l.bottom <= innerHeight, b.bottom <= l.bottom, r.scrollHeight > r.clientHeight, r.scrollWidth <= r.clientWidth, b.height > 230, [...document.querySelectorAll('.m-ed-row .card-name')].slice(1, 9).filter(x => x.scrollWidth > x.clientWidth).length]; }), [true, true, true, true, true, 0]);
  }
  await close();
};

let passed = 0, failed = 0;
const b = await browser();
for (const [name, run] of Object.entries(cases)) {
  if (only.length && !only.includes(name)) continue;
  const p0 = passed, f0 = failed;
  const eq = (what, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}: ${what}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
  try { await run(b, eq); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${String(e && e.stack || e).slice(0, 500)}`); }
  console.log(`${name.padEnd(16)} ${passed - p0} passed, ${failed - f0} failed`);
}
if (b.errors.length) { failed++; console.log('FAIL errors on the page:\n' + b.errors.join('\n')); }
await b.close();
console.log(failed ? `${failed} BROWSER CHECKS FAILED` : `ALL ${passed} BROWSER CHECKS PASSED`);
process.exit(failed || !passed ? 1 : 0);
