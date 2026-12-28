// The deck side's smaller doors: the tournament button, "Cards I own first" in Optimize, "Empty my collection" and the tour's steps.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/workshop.browser.mjs [case ...]      exit code 0 = every case passed. Not part of run.mjs: it needs Playwright.
import { browser, fakeServer, sleep, press, toasts, dialogs } from './fake.mjs';

const only = process.argv.slice(2), cases = {}, WEB = process.env.WEB || undefined;
const KRENKO = 'Commander\n1 Krenko, Mob Boss\nDeck\n1 Sol Ring\n1 Skullclamp\n97 Mountain';
const RINGS = ['draw', 'ramp', 'lands', 'interaction', 'wipes', 'protection', 'curve', 'synergy'].map(id => ({ id, label: id, score: 60, word: 'OK', count: 5, detail: id, cards: [], also: [] }));
const add = (name, o = {}) => ({ name, action: 'add', why: 'you have 4 draw sources', role: 'draw', effective: 2, ring: 'draw', ringLabel: 'Card draw', gain: 3, price: 2.5, buy: {}, ...o }), cut = name => ({ name, action: 'cut', why: 'makes room', role: 'proactive', effective: 3, ring: null, price: 1 });
/** fake.mjs plus Optimize and My Collection; owned = cards in the collection. */
function server(owned = 0) {
  const s = fakeServer({ decks: { 'Krenko.txt': KRENKO } }), base = s.answer, b = { bracket: 2, name: 'Core', gameChangers: 0 };
  Object.assign(s, { owned, decks2: owned ? 2 : 0, plans: [], calls: [] });
  const totals = () => ({ owned: s.owned, free: s.owned, inDecks: 0, names: s.owned ? 3 : 0, ownedDecks: s.decks2, notRecognised: 0, tokens: 0, binders: [], imports: [], undoImport: { ok: false }, undoLast: s.calls.length ? { ok: true, what: 'Emptied the collection' } : { ok: false } });
  const API = {
    '/api/collection': totals,
    '/api/collection/decks': () => ({ decks: [] }), '/api/collection/have': () => ({ any: s.owned > 0, decks: {} }),
    '/api/collection/cards': () => ({ names: 0, rows: 0, copies: 0, cards: [], facets: {} }),
    '/api/collection/empty': q => { s.calls.push(['empty', q]); s.was = s.owned; s.owned = 0; s.decks2 = 0; return { text: 'Your collection is empty. 2431 cards removed.' }; },
    '/api/collection/undo': q => { s.calls.push(['undo', q]); s.owned = s.was; s.decks2 = 2; return { text: 'Undone: Emptied the collection.' }; },
    '/api/curve/optimize/styles': () => ({ styles: [] }),
    '/api/curve/optimize': () => ({ rings: RINGS, intro: { commanders: ['Krenko, Mob Boss'] }, bracket: b, style: { label: 'Go wide', mode: 'auto', bands: 'x' }, styles: [], needs: [], leftOut: [] }),
    '/api/curve/optimize/plan': q => {
      s.plans.push(q);
      const adds = q.mine ? [add('Goblin Matron', { owned: true }), add('Impact Tremors', { alsoOwn: 'Explore' })] : [add('Goblin Recruiter'), add('Impact Tremors')];
      return { style: { label: 'Go wide' }, goal: { style: 'tokens', bracket: 2, budget: null, ...(q.mine ? { mine: true } : {}) }, data: {}, adds, cuts: [cut('Skullclamp'), cut('Sol Ring')], ladder: [], cards: 100, text: 'x',
        cost: { total: q.mine ? 2.5 : 5, unknown: 0, ...(q.mine ? { owned: 1 } : {}) }, prices: { loaded: true }, before: { rings: RINGS, bracket: b }, after: { rings: RINGS, bracket: b } };
    },
  };
  s.answer = async r => {
    const f = API[new URL(r.request().url()).pathname];
    return f ? r.fulfill({ json: { ok: true, ...f(r.request().postData() ? JSON.parse(r.request().postData()) : {}) } }).catch(() => {}) : base(r);
  };
  return s;
}
const lab = async (b, s, tab) => { const r = await b.open(s, { web: WEB, hash: '#/decks' }); await r.page.locator('.dtile-main').first().click(); await r.page.waitForSelector('#editor .status .chip'); await r.page.locator(`[data-tab="${tab}"]`).click(); await sleep(900); return r; };

cases.tournament = async (b, eq) => {
  const { page: p, close } = await lab(b, server(), 'test');
  const at = await p.evaluate(() => ['#watchGame', '#tourLink'].map(q => { const e = document.querySelector(q), r = e.getBoundingClientRect(), c = getComputedStyle(e); return [e.className, Math.round(r.height), Math.round(r.top), c.backgroundColor, c.color]; }));
  eq('a button beside "Watch AI play it", the same as it', at[1], at[0]);
  await p.locator('#tourLink').click(); await sleep(700);
  eq('it opens the tournament', await p.locator('.view h1').innerText(), 'Simulate a tournament');
  await close();
};
cases.owned = async (b, eq) => {
  const none = server(), a = await lab(b, none, 'optimize');
  eq('nobody without a collection sees the switch', [await a.page.locator('#opLands').count(), await a.page.locator('#opMine').count(), none.plans.pop().mine], [1, 0, undefined]);
  await a.close();
  const s = server(2431), { page: p, close } = await lab(b, s, 'optimize'), side = () => p.locator('.op-col.in .op-card summary').evaluateAll(l => l.map(x => x.querySelector('.nm').textContent.replace(/\s+/g, ' ').trim() + ': ' + x.querySelector('.pr').textContent.trim()));
  eq('off to begin with', [await p.locator('#opMine').isChecked(), s.plans.pop().mine, await side()], [false, undefined, ['Goblin Recruiter: about $2.50 Buy', 'Impact Tremors: about $2.50 Buy']]);
  await p.locator('label:has(#opMine)').click(); await sleep(700);
  eq('on: asked for, and the owned card has no price and no shop', [s.plans.pop().mine, await side()], [true, ['Goblin Matron: You own it', 'Impact Tremors you own Explore for this: about $2.50 Buy']]);
  eq('the cost says so', (await p.locator('.op-proj .big').locator('xpath=..').innerText()).trim(), '$2.50 for the new cards, you own 1 of them');
  await p.reload(); await sleep(900); await p.locator('[data-tab="optimize"]').click(); await sleep(900);
  eq('remembered', [await p.locator('#opMine').isChecked(), s.plans.pop().mine], [true, true]);
  await close();
};
cases.empty = async (b, eq) => {
  const s = server(2431), { page: p, close } = await b.open(s, { web: WEB, hash: '#/collection' });
  const ask = async () => { await p.locator('[data-more]').click(); await p.locator('.col-menu button', { hasText: 'Empty my collection' }).click(); await sleep(300); };
  await ask();
  eq('asked first, in plain words', [await dialogs(p), await p.locator('dialog[open] p').first().innerText()], [['Empty my collection?'], '2,431 cards go from this list, and 2 decks are no longer marked as owned. Your deck lists in My Decks stay. You can undo this.']);
  await press(p, 'Cancel'); await sleep(300); eq('Cancel leaves it', s.calls, []);
  await ask(); await press(p, 'Empty it'); await sleep(900);
  eq('gone, with the first step on the screen', [s.calls, await p.locator('.col-first').count()], [[['empty', { confirm: true }]], 1]);
  eq('the notice has Undo', [(await toasts(p)).length, await p.locator('.toast-action').innerText()], [1, 'Undo']);
  await p.reload(); await sleep(1200);
  await p.locator('.page-head [data-undo]').click(); await sleep(900);
  eq('and so has the page, when the notice is long gone', [s.calls[1], await p.locator('.view h1').innerText()], [['undo', { confirm: true, last: true }], '2,431 cards']);
  await close();
};
cases.compare = async (b, eq) => {
  const s = server(), base = s.answer, asked = [];
  Object.assign(s.decks, { 'Krenko 2.txt': KRENKO.replace('Skullclamp', 'Goblin King'), 'Atraxa.txt': KRENKO });
  s.answer = r => {
    if (new URL(r.request().url()).pathname !== '/api/deck/compare') return base(r);
    const q = JSON.parse(r.request().postData()); asked.push(q);
    const same = q.text === KRENKO, c = n => [{ name: n, count: 1 }];
    return r.fulfill({ json: { ok: true, file: q.file, format: 'commander', before: 100, after: 100, commandersBefore: ['Krenko, Mob Boss'], commandersAfter: ['Krenko, Mob Boss'], added: same ? [] : c('Goblin King'), removed: same ? [] : c('Skullclamp') } });
  };
  const { page: p, close } = await b.open(s, { web: WEB, hash: '#/decks' });
  await p.locator('.dtile[data-key="file:Krenko.txt"]').click({ button: 'right' }); await p.locator('[data-m="compare"]').click(); await sleep(600);
  eq('the other version of it is offered first', [await dialogs(p), await p.locator('[data-with]').inputValue()], [['Compare “Krenko”'], 'Krenko 2.txt']);
  eq('what only one of them has', (await p.locator('.pl-cols').innerText()).split('\n').filter(Boolean), ['1 card only in “Krenko”', '1 Skullclamp', '1 card only in “Krenko 2”', '1 Goblin King']);
  await p.locator('[data-with]').selectOption('Atraxa.txt'); await sleep(500);
  eq('the same cards', [await p.locator('.pl-diff').innerText(), asked.every(q => q.file === 'Krenko.txt')], ['Both decks have the same cards.', true]);
  await close();
};
cases.tour = async (b, eq) => {
  const { page: p, close } = await b.open(server(), { web: WEB, hash: '#/settings' });
  await p.locator('.main [data-tour-replay]').first().click();
  const seen = [], long = [];
  for (let i = 0; i < 20; i++) {
    await p.waitForFunction(() => document.querySelector('.tour-card') && !document.querySelector('.tour-wait'), null, { timeout: 20000 }); await sleep(250);
    const [title, n, rings, over] = await p.evaluate(() => {
      const c = document.querySelector('.tour-card').getBoundingClientRect(), l = [...document.querySelectorAll('.tour-rings > *')].map(x => x.getBoundingClientRect());
      return [document.querySelector('#tourTitle').textContent, document.querySelector('#tourCount').textContent, l.length, l.some(r => r.left < c.right && c.left < r.right && r.top < c.bottom && c.top < r.bottom)];
    });
    seen.push(title); const say = await p.locator('#tourText').innerText(); if (say.length > 150 || (say.match(/[.!?](\s|$)/g) || []).length > 2) long.push(say);
    if (!rings || over) eq(`${n} ${title}: something is ringed, and the card is not over it`, [rings > 0, over], [true, false]);
    if (/^(\d+) of \1$/.test(n)) break;
    await p.locator('[data-tour-next]').click();
  }
  eq('the steps', seen, ['Home', 'Bring in your decks', 'My Collection', 'Deck Builder', 'Deck Lab', 'Optimize', 'Tests and tournaments', 'Play', 'Play with friends', 'Settings']);
  eq('never more than two short sentences', long, []);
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
