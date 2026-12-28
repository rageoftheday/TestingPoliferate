// My Collection on the real page files with a made-up server (browser/fake.mjs): the first step, the question of an import, Undo, a deck
// marked as owned, 40,000 cards in the list, a phone's Back.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/collection.browser.mjs [case ...]      exit code 0 = every case passed. Not part of run.mjs: it needs Playwright.
import { browser, fakeServer, sleep, go, dialogs, press, toasts } from './fake.mjs';

const only = process.argv.slice(2), cases = {};
const DECK = { id: 7, name: 'Krenko', file: '', how: 'ask', size: 100, inListCards: 60, ofCards: 80, sameVersion: 40, locked: true, commanders: [], missing: 0, text: 't', question: { likely: 'in' } };
/** fake.mjs plus /api/collection: c = what is owned. */
function server(c = {}) {
  const s = fakeServer({ decks: { 'Krenko.txt': 'Commander\n1 Krenko, Mob Boss\nDeck\n99 Mountain' } }), base = s.answer;
  s.c = { owned: 0, names: 0, decks: [], calls: [], ...c };
  const say = o => ({ ok: true, ...o }), sum = () => ({ owned: s.c.owned, free: s.c.owned, inDecks: 0, names: s.c.names, ownedDecks: s.c.decks.length, notRecognised: 0, tokens: 0, binders: [], imports: [], undoImport: { ok: false }, undoLast: { ok: s.c.owned > 0, what: 'x' } });
  const API = {
    '': sum, decks: () => ({ decks: s.c.decks }), names: () => ({ names: [{ name: 'Sol Ring', owned: 0 }] }),
    preview: b => ({ cards: 100, imported: 100, notRecognised: 0, leftOut: 0, tokens: 0, bulk: 100, before: 0, owned: b.answers.Krenko === 'out' ? 200 : 140, files: [{ name: 'list.csv' }], lists: [], sameDecks: [], folderDecks: [], notes: [], problems: [], decks: b.answers.Krenko ? [] : [DECK] }),
    import: b => { s.c.owned = b.answers.Krenko === 'out' ? 200 : 140; s.c.names = 3; return { owned: s.c.owned }; },
    add: b => { s.c.owned += b.count; s.c.names = s.c.names || 1; return { text: 'You own 1.' }; },
    undo: () => { s.c.owned = 0; s.c.names = 0; return { text: 'Undone: x.' }; },
    'deck/own': b => { const d = { ...DECK, file: b.file }; s.c.decks = [d]; s.c.owned = 100; return d; },
    'deck/answer': b => { s.c.decks[0] = { ...s.c.decks[0], how: b.answer }; return s.c.decks[0]; },
    card: (b, q) => ({ name: q.get('name'), owned: 1, free: 1, places: [{ count: 1, binder: '', set: '' }], missingIn: [] }),
    have: () => ({ any: s.c.owned > 0, decks: { 'Krenko.txt': { of: 100, have: 85, free: 80, value: 97.79 } } }),
    about: (b, q) => ({ name: 'Krenko', of: 100, have: 85, free: 80, value: 97.79, any: true, file: 'Krenko.txt', commanders: ['Krenko, Mob Boss'], colors: 'R', bracket: { bracket: 3, name: 'Clash', gc: 0, applies: true, rules: 'x' }, plays: { plan: 'Goblin tribal', about: 'Many creatures of one type.', strong: ['ramp', 'removal'], low: ['card draw'] }, ...(q.get('deck') ? { deck: 7 } : { places: [{ binder: 'Trade', count: 80, cards: ['Sol Ring'] }, { missing: true, count: 15, cards: ['Goblin King'] }] }) }),
    deck: () => ({ ...s.c.decks[0], missingCards: [{ name: 'Goblin King', count: 1, free: 0, alsoIn: [] }], list: '1 Sol Ring' }),
    group: b => ({ text: 'Put 2 cards in "Trade".' }),
    cards: (b, q) => { if (s.c.find) return s.c.find(q);  const at = +q.get('offset'), n = Math.max(0, Math.min(+q.get('limit'), s.c.names - at)); return { names: s.c.names, copies: s.c.owned, cards: Array.from({ length: n }, (_, i) => ({ name: 'Card ' + (at + i), owned: 1, free: 1, decks: [] })) }; },
  };
  s.answer = async r => {
    const u = new URL(r.request().url()), m = /^\/api\/collection\/?(.*)$/.exec(u.pathname);
    if (!m) return base(r);
    const b = r.request().postData() ? JSON.parse(r.request().postData()) : {};
    s.c.calls.push([m[1], b]);
    return r.fulfill({ json: API[m[1]] ? say(API[m[1]](b, u.searchParams)) : { ok: false, error: 'not found' } }).catch(() => {});
  };
  return s;
}
const last = (s, route) => (s.c.calls.filter(c => c[0] === route).pop() || [])[1];
const h1 = p => p.evaluate(() => document.querySelector('.view h1').textContent);

cases.first = async (b, eq) => {
  const s = server(), { page: p, close } = await b.open(s, { hash: '#/home' });
  await p.locator('.nav [data-route="collection"]').click(); await sleep(700);
  eq('one gold button on an empty page', await p.locator('.view .btn.primary').allInnerTexts(), ['Choose a file']);
  await p.locator('.view input[type=file]').setInputFiles({ name: 'list.csv', mimeType: 'text/csv', buffer: Buffer.from('Quantity,Name\n1,Sol Ring') }); await sleep(900);
  eq('the likely answer is chosen and in the numbers', [await p.locator('.col-opt[aria-pressed="true"]').allInnerTexts(), last(s, 'preview').answers, /\b140\b/.test(await p.locator('.col-facts').innerText())], [['Yes, count them once'], { Krenko: 'in' }, true]);
  await p.locator('.col-opt').nth(1).click(); await sleep(500);
  eq('the other answer changes the numbers, the question stays', [/\b200\b/.test(await p.locator('.col-facts').innerText()), await p.locator('.col-q').count()], [true, 1]);
  await p.locator('[data-go]').click(); await sleep(900);
  eq('the file went out as it is, with the answer', [Buffer.from(last(s, 'import').files[0].base64, 'base64').toString(), last(s, 'import').answers, await h1(p)], ['Quantity,Name\n1,Sol Ring', { Krenko: 'out' }, '200 cards']);
  await p.locator('.toast-action').click(); await sleep(900);
  eq('Undo in the notice', [last(s, 'undo'), await p.locator('.col-first').count()], [{ confirm: true, last: true }, 1]);
  await close();
};
cases.staleundo = async (b, eq) => {
  const s = server({ owned: 5, names: 5 }), { page: p, close } = await b.open(s, { hash: '#/collection' });
  await p.locator('[data-plus]').click(); await sleep(600);
  await p.locator('[data-add]').click(); await p.keyboard.type('sol'); await sleep(400); await p.keyboard.press('Enter'); await sleep(900);
  eq('a notice whose Undo would take back something else is gone', [(await toasts(p)).length, last(s, 'add').name], [0, 'Sol Ring']);
  await close();
};
cases.tile = async (b, eq) => {
  const s = server(), { page: p, close } = await b.open(s, { hash: '#/decks' });
  await p.locator('.dtile').first().click({ button: 'right' }); await p.locator('[data-m="own"]').click(); await sleep(500);
  eq('the one question', await dialogs(p), ['Are the cards of “Krenko” already in your list?']);
  await press(p, 'Yes, count them once'); await sleep(700);
  eq('answered, and in words on the tile', [last(s, 'deck/answer'), await p.locator('.dbadge.own').allInnerTexts()], [{ deck: 7, answer: 'in' }, ['Owned']]);
  await p.locator('.dtile').first().click({ button: 'right' });
  eq('its menu', (await p.locator('.dmenu button').allInnerTexts()).filter(x => /Lock|Unlock|own|paper/.test(x)).map(x => x.trim()), ['Unlock: may be taken apart', 'Not a paper deck any more…']);
  await close();
};
cases.big = async (b, eq) => {
  const s = server({ owned: 40000, names: 40000 }), { page: p, close } = await b.open(s, { hash: '#/collection' });
  await p.evaluate(() => { document.querySelector('.col-scroll').scrollTop = 46 * 25000; }); await sleep(600);
  const r = await p.evaluate(() => ({ rows: document.querySelectorAll('.col-row').length, has: !!document.querySelector('[data-name="Card 25003"]') }));
  eq('40,000 cards: the place asked for, few rows on the page', [r.has, r.rows < 60, s.c.calls.filter(c => c[0] === 'cards').length < 6], [true, true, true]);
  eq('nothing beside the list scrolls', await p.evaluate(() => { const m = document.querySelector('#main'); return [m.scrollHeight - m.clientHeight, m.scrollWidth - m.clientWidth]; }), [0, 0]);
  await close();
};
const ASK = q => ({ f: JSON.parse(q.get('f') || '{}'), place: q.get('place'), sort: q.get('sort'), group: q.get('group') || '', q: q.get('q') });
/** Six cards; asks = every question for the first page. White: 2 cards, Red: 4. */
function finder(asks) {
  const names = ['Angel', 'Bishop', 'Cobra', 'Dragon', 'Elder', 'Fox'];
  return q => {
    if (q.get('only')) return { all: names };
    asks.push(ASK(q));
    const f = asks[asks.length - 1].f, l = f.lead ? ['Dragon', 'Elder'] : f.subs ? ['Dragon'] : names;
    return { names: l.length, rows: l.length, copies: 9, value: 1234.5, prices: true, cards: l.map(n => ({ name: n, count: 1, owned: 1, free: 1, colors: 'R', type: 'Creature', mv: 3, usd: 2, decks: [] })),
      ...(q.get('group') ? { groups: l.length === 6 ? [{ key: '0', label: 'White', names: 2, copies: 3, value: 5 }, { key: '3', label: 'Red', names: 4, copies: 6, value: 7 }] : [{ key: '3', label: 'Red', names: l.length, copies: l.length }] } : {}),
      facets: { lead: [['yes', 2]], types: [['Creature', 5], ['Land', 1]], subs: [['Dragon', 1], ['Angel', 1]], sets: [['CMR', 3, 'Commander Legends']], roles: [['ramp', 1]], rarity: [['R', 6]], mv: [['3', 6]], copies: [['2', 1]], foil: [], place: [] } };
  };
}
const list = p => p.locator('.col-row .nm').allInnerTexts(), chipsOf = p => p.locator('.col-chip').allInnerTexts();
cases.filters = async (b, eq) => {
  const asks = [], s = server({ owned: 9, names: 6, find: finder(asks) }), { page: p, close } = await b.open(s, { hash: '#/collection' });
  eq('for a newcomer: a search, one button, three lists, the rest behind "More filters"', [await p.locator('.col-filters').isVisible(), await p.locator('.col-bar > .btn').allInnerTexts(), await p.locator('.col-bar select').count(), await p.locator('.col-chip').count()], [false, ['Commanders', 'More filters'], 3, 0]);
  await p.locator('[data-lead]').click(); await sleep(400);
  eq('one click: commanders', [await list(p), asks[asks.length - 1].f, await chipsOf(p)], [['Dragon', 'Elder'], { lead: true }, ['Commanders']]);
  await p.locator('[data-filters]').click(); await sleep(400);
  eq('counts beside the values, none for what would leave nothing', (await p.locator('[data-k="types"]').evaluateAll(l => l.map(x => x.closest('label').innerText.replace(/\s+/g, ' ').trim()))), ['Creature 5', 'Land 1']);
  await p.locator('[data-k="types"][value="Creature"]').check(); await p.locator('[data-c="R"]').click(); await p.locator('[data-price="from"]').fill('5'); await p.keyboard.press('Tab'); await sleep(400);
  eq('all of them together', [asks[asks.length - 1].f, await chipsOf(p)], [{ lead: true, types: ['Creature'], colors: 'R', from: 5 }, ['Commanders', 'Fits in Red', 'Creature', '$5 or more']]);
  await p.locator('[data-pick="subs"]').click(); await p.keyboard.type('dra'); await sleep(200);
  eq('a long list is searched', await p.locator('.cf-many label span').allInnerTexts(), ['Dragon']);
  await p.locator('.cf-many input').check(); await press(p, 'Show these'); await sleep(400);
  await p.locator('.col-chip', { hasText: 'Creature' }).first().click(); await sleep(300);
  eq('a chip takes its filter off', asks[asks.length - 1].f, { lead: true, colors: 'R', from: 5, subs: ['Dragon'] });
  await p.locator('[data-sort]').selectOption('price'); await p.locator('.search input').first().fill('dra'); await sleep(500);
  await p.reload(); await sleep(1500);
  eq('the next visit: the same view, without the search', [asks[asks.length - 1], await p.locator('.col-filters').isVisible()], [{ f: { subs: ['Dragon'], colors: 'R', lead: true, from: 5 }, place: '', sort: 'price', group: '', q: '' }, true]);
  await p.locator('.col-chips .btn').click(); await sleep(400);
  eq('Clear all', [asks[asks.length - 1].f, await p.locator('.col-chip').count()], [{}, 0]);
  await close();
};
cases.groups = async (b, eq) => {
  const asks = [], s = server({ owned: 9, names: 6, find: finder(asks) }), { page: p, close } = await b.open(s, { hash: '#/collection' });
  await p.locator('[data-group]').selectOption('color'); await sleep(400);
  const heads = () => p.locator('.col-ghead').evaluateAll(l => l.map(x => x.innerText.replace(/\s+/g, ' ').trim() + (x.getAttribute('aria-expanded') === 'true' ? ' open' : ' closed')));
  eq('headers with count and value', [await heads(), await list(p)], [['White 3 cards, 2 different $5.00 open', 'Red 6 cards, 4 different $7.00 open'], ['Angel', 'Bishop', 'Cobra', 'Dragon', 'Elder', 'Fox']]);
  await p.locator('.col-ghead').first().click(); await sleep(200);
  eq('one closed', [(await heads())[0], await list(p)], ['White 3 cards, 2 different $5.00 closed', ['Cobra', 'Dragon', 'Elder', 'Fox']]);
  await p.locator('[data-choose]').click(); await p.locator('.col-row', { hasText: 'Dragon' }).click(); await p.locator('.col-row', { hasText: 'Fox' }).click(); await sleep(200);
  eq('chosen', [await p.locator('.col-chosen b').innerText(), await p.locator('.col-row.sel').count()], ['2 chosen', 2]);
  await p.locator('[data-put]').click(); await sleep(300); await p.locator('[name=to]').fill('Trade'); await press(p, 'Put them in'); await sleep(600);
  eq('both go in one call', last(s, 'group'), { to: 'Trade', each: '', parts: [{ names: ['Dragon', 'Fox'], place: '', f: {} }] });
  await p.locator('[data-all]').click(); await sleep(300);
  eq('all of the list, not only the ones on the screen', await p.locator('.col-chosen b').innerText(), '6 chosen');
  await close();
};
cases.decks = async (b, eq) => {
  const D = { ...DECK, how: 'out', match: 'Krenko.txt', missing: 15, value: 97.79 }, s = server({ owned: 100, names: 3, decks: [D] }), { page: p, close } = await b.open(s, { hash: '#/decks' });
  await sleep(600);
  const tile = root => p.evaluate(r => { const t = document.querySelector(r + ' .dtile'); return [t.dataset.key, t.querySelector('.dtile-name').textContent, [...t.querySelectorAll('.dbadge')].map(x => x.textContent), t.querySelector('.dtile-own').innerText.replace(/\s+/g, ' ')]; }, root);
  const lib = await tile('#grid');
  eq('the library\'s tile: owned, how many cards, value', lib, ['file:Krenko.txt', 'Krenko', ['Owned'], '85 of 100 owned $97.79']);
  await p.locator('.dtile').first().click({ button: 'right' }); await p.locator('[data-m="about"]').click(); await sleep(500);
  const facts = () => p.locator('.dinfo').first().evaluate(x => x.innerText.replace(/\s+/g, ' ').trim());
  const there = await facts();
  await press(p, 'Close');
  await p.evaluate(() => { location.hash = '#/collection'; }); await sleep(700); await p.locator('[data-tab="decks"]').first().click(); await sleep(700);
  eq('the same tile in My Collection, once', [await tile('.col-decks'), await p.locator('.col-decks .dtile').count()], [lib, 1]);
  eq('and the same details', await facts(), there);
  eq('in words', ['3 · Clash, stronger than a precon (estimated)', '85 of 100, 15 missing', '$97.79', 'Goblin tribal. Many creatures of one type.', 'Strong on ramp and removal', 'Low on card draw'].filter(x => !there.includes(x)), []);
  eq('what My Collection adds', [await p.locator('.col-detail .col-lines').innerText(), await p.locator('.col-detail [data-lock]').innerText()], ['Goblin King\nYou have no copy.', 'Locked']);
  s.c.decks = []; await p.evaluate(() => window.dispatchEvent(new Event('collection-changed'))); await sleep(900);
  await p.locator('.col-decks .dtile-main').click(); await sleep(500);
  eq('not on paper: where its cards are', [await p.locator('.col-h2').innerText(), (await p.locator('.dinfo-where summary').allInnerTexts()).map(x => x.replace(/\s+/g, ' ').trim())], ['Decks only in the app', ['80 Free, in Trade', "15 You don't have"]]);
  await close();
};
cases.everywhere = async (b, eq) => {   // the bracket a tile shows stands beside the deck's name on the screens that only list names, too
  const s = server({ owned: 100, names: 3 }), base = s.answer, brief = { bracket: 3, name: 'Clash', gc: 0, applies: true, rules: 'x' };
  s.answer = r => {
    const p = new URL(r.request().url()).pathname, t = { games: 6, wins: 4, losses: 2, draws: 0, lastAt: Date.now() };
    const o = { '/api/bracket/decks': { ready: true, decks: { 'Krenko.txt': brief } }, '/api/bracket/precons': { ready: true, precons: { 'Mutant Menace': { ...brief, bracket: 2 } } },
      '/api/records/numbers': { ...t, ever: 6, fair: 25, houseRules: 0, streak: { result: 'win', n: 1 }, bestStreak: 2, form: [{ result: 'win', deck: 'Krenko', at: 1 }], won: [], lost: [], rivals: [], decks: [{ ...t, key: 'file:Krenko.txt', file: 'Krenko.txt', name: 'Krenko', streak: { result: 'win', n: 1 } }] } }[p];
    return o ? r.fulfill({ json: { ok: true, ...o } }).catch(() => {}) : base(r);
  };
  const { page: p, close } = await b.open(s, { hash: '#/numbers' });
  await sleep(700);
  eq('Your numbers', await p.locator('.nb-deck .nb-br').evaluateAll(l => l.map(x => [x.textContent, x.title])), [['B3', 'Bracket 3 · Clash, stronger than a precon (estimated)']]);
  await p.evaluate(() => { location.hash = '#/play'; }); await sleep(1200);
  await p.locator('.opp [data-m="mine"], [data-m="mine"]').first().click(); await sleep(400);
  eq('a rival\'s deck of mine', await p.locator('.opp-mine .list button').first().evaluate(x => x.innerText.replace(/\s+/g, ' ').trim()), 'Krenko B3');
  await p.locator('[data-m="precon"]').first().click(); await sleep(400);
  eq('a rival\'s precon', (await p.locator('[data-o="precon"] .list button').evaluateAll(l => l.map(x => x.innerText.replace(/\s+/g, ' ').trim()))).filter(x => /B2$/.test(x)).length, 3);   // one in each of the three seats' lists
  await close();
};
cases.phoneback = async (b, eq) => {
  const s = server({ owned: 5, names: 5 }), { page: p, close } = await b.open(s, { phone: true, hash: '#/collection' });
  await p.locator('.col-row').nth(1).tap(); await sleep(500);
  eq('a card covers the screen', await p.locator('.col-detail h2').innerText(), 'Card 1');
  await p.evaluate(() => window.proliferateBack()); await sleep(400);
  eq('Back closes it and stays here', [await p.locator('.col-detail').isVisible(), await p.evaluate(() => location.hash)], [false, '#/collection']);
  await p.locator('#navMore').tap(); await sleep(400);
  eq('it is in the More sheet', await p.locator('.more-links [data-route="collection"]').isVisible(), true);
  await close();
};

let passed = 0, failed = 0;
const b = await browser();
for (const [name, run] of Object.entries(cases)) {
  if (only.length && !only.includes(name)) continue;
  const p0 = passed, f0 = failed;
  const eq = (what, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}: ${what}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
  try { await run(b, eq); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${String(e && e.stack || e).slice(0, 700)}`); }
  console.log(`${name.padEnd(16)} ${passed - p0} passed, ${failed - f0} failed`);
}
if (b.errors.length) { failed++; console.log('FAIL errors on the page:\n' + b.errors.join('\n')); }
await b.close();
console.log(failed ? `${failed} BROWSER CHECKS FAILED` : `ALL ${passed} BROWSER CHECKS PASSED`);
process.exit(failed || !passed ? 1 : 0);
