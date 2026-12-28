// Players' small wishes for the table (0.3.6), on the real page with a made-up server: no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/wishes.browser.mjs [case ...]      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> keeps pictures
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), only = process.argv.slice(2), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const fixture = f => { const m = JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures', f + '.json'), 'utf8')); return Array.isArray(m) ? m : [m]; };
async function table(b, messages, [w, h], text = '100') {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: messages })); await p.setViewportSize({ width: w, height: h });
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); p.setDefaultTimeout(5000);
  await p.evaluate(s => { if (s !== '100') document.documentElement.dataset.textSize = s; }, text);
  if (!await p.evaluate(() => [...document.styleSheets].some(s => /a11y/.test(s.href || '')))) await p.addStyleTag({ url: '/app/common/a11y.css' });
  await p.waitForSelector('.tw-table'); await sleep(1200);
  return { p, close, shot: async n => { if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `${n}-${w}x${h}.png`) }); } };
}
const SIZES = [[1920, 950], [1366, 700]];
const inside = (p, s) => p.evaluate(s => { const e = document.querySelector(s); if (!e) return 'missing'; const r = e.getBoundingClientRect(); return r.width > 0 && r.x >= 0 && r.y >= 0 && r.right <= innerWidth && r.bottom <= innerHeight; }, s);
const board = change => { const m = structuredClone(fixture('r29-lands')); for (const x of m) if (x.state) change(x.state, x.state.players.find(p => p.name === x.state.you)); return m; };
const cases = {};

cases['lands and mana'] = async b => {   // fb-0214, fb-0218
  for (const size of SIZES) for (const [pool, name] of [[{}, 'mana'], [{ R: 3, G: 12 }, 'mana-floating']]) {
    const t = await table(b, board((s, me) => { me.manaReady = 11; me.manaPool = pool; }), size);
    if (name === 'mana-floating' && size[1] < 820) { eq(`${size}: floating mana has the room`, await t.p.evaluate(() => document.querySelector('.tw-landline').getClientRects().length), 0); await t.shot(name); await t.close(); continue; }
    eq(`${size} ${name}: the line`, await t.p.evaluate(() => document.querySelector('.tw-landline')?.innerText.replace(/\s+/g, ' ').trim()), '4/7 lands ready up to 11 mana');
    eq(`${size} ${name}: in the panel, nothing cut off`, await t.p.evaluate(() => { const r = document.querySelector('.tw-landline')?.getBoundingClientRect(), P = document.querySelector('.tw-me').getBoundingClientRect(), c = document.querySelector('.tw-me-cmd').getBoundingClientRect(); return !!r && r.bottom <= P.bottom && r.right <= c.x + 1; }), true);
    await t.shot(name); await t.close();
  }
};
cases['the main button'] = async b => {   // the line about ready lands once shared its class name: "No attacks" stood small in the button's top left corner
  for (const size of SIZES) {
    const t = await table(b, fixture('attack'), size);
    const at = await t.p.evaluate(() => { const b = document.querySelector('.tw-primary-btn.tw-ready'); if (!b) return 'missing';
      const words = document.createRange(); words.selectNodeContents(b); const w = words.getBoundingClientRect(), r = b.getBoundingClientRect(), off = (a, z, c, d) => Math.abs((a + z) / 2 - (c + d) / 2) < 6;
      return [off(w.left, w.right, r.left, r.right), off(w.top, w.bottom, r.top, r.bottom), getComputedStyle(b).color !== getComputedStyle(document.querySelector('.tw-dim')).color]; });
    eq(`${size}: its words stand in the middle`, at, [true, true, true]); await t.shot('main-button'); await t.close();
  }
};
cases.round = async b => {   // fb-0339
  for (const size of SIZES) {
    const t = await table(b, board(s => { s.turn = 14; s.round = 4; }), size);
    eq(`${size}: round and turn`, await t.p.evaluate(() => document.querySelector('.tw-turn-num').innerText), 'Round 4 \u00b7 Turn 14');
    eq(`${size}: what is counted`, /Turn 14 counts every player's turn/.test(await t.p.evaluate(() => document.querySelector('.tw-turn').title)), true);
    eq(`${size}: nothing covers it`, await t.p.evaluate(() => document.querySelector('.tw-turn-num').getBoundingClientRect().right <= document.querySelector('.tw-rail li').getBoundingClientRect().x), true);
    await t.close();
  }
};
cases['dice and coins'] = async b => {   // fb-0336
  for (const size of SIZES) {
    const t = await table(b, [...board(() => {}), { type: 'message', text: 'Contact Other Plane - Bob rolled 14', chance: 'die', card: 'Contact Other Plane' },
      { type: 'message', text: 'Mana Clash: you flipped 3 coins (1 heads, 2 tails); Bob flipped 3 coins (3 heads).', chance: 'coin', card: 'Mana Clash' }, { type: 'message', text: 'Bob picked You.' }], size);
    const seen = await t.p.evaluate(() => [...document.querySelectorAll('.tw-chance')].map(e => [e.querySelector('text')?.textContent || '', e.querySelector('b').textContent, e.querySelector('small').textContent]));
    eq(`${size}: both are on the table`, seen, [['14', 'Bob rolled 14', 'Contact Other Plane'], ['', 'You flipped 3 coins (1 heads, 2 tails); Bob flipped 3 coins (3 heads)', 'Mana Clash']]);
    eq(`${size}: an ordinary line stays in the log`, await t.p.evaluate(() => document.querySelectorAll('.tw-toast').length), 2);
    eq(`${size}: on the screen`, await inside(t.p, '.tw-chance'), true); await t.shot('dice');
    await sleep(4200); eq(`${size}: gone after a moment`, await t.p.evaluate(() => document.querySelectorAll('.tw-chance').length), 0);
    await t.close();
  }
};
cases['waiting for a friend'] = async b => {   // owner's review: the bar covered the top of the host's board
  for (const size of SIZES) for (const text of ['100', '130']) for (const msg of [{ for: 168, offer: 120 }, { for: 40, nudge: true }, { disconnected: true, graceLeft: 200, ai: true }]) {
    const st = board(() => {}).findLast(x => x.state).state, name = st.players.find(p => p.name !== st.you).name;
    const t = await table(b, [{ type: 'update', state: st }, { type: 'waitingFor', seat: 2, name, ...msg }], size, text);
    const at = `${size} ${text} % ${JSON.stringify(msg)}`;
    const over = await t.p.evaluate(() => { const said = document.createRange(); said.selectNodeContents(document.querySelector('.tw-waiting > span'));
      const parts = [...said.getClientRects(), ...[...document.querySelectorAll('.tw-wait-b')].map(e => e.getBoundingClientRect())];
      const hits = s => [...document.querySelectorAll(s)].filter(e => { const r = e.getBoundingClientRect(); return r.width && parts.some(w => r.left < w.right - 1 && r.right > w.left + 1 && r.top < w.bottom - 1 && r.bottom > w.top + 1); }).length; return [hits('.tw-opp:not([hidden])'), hits('.tw-field .tw-card'), hits('.tw-actions button:not([hidden])')]; });
    eq(`${at}: over nobody's board and no other button`, [over[0], over[1], over[2]], [0, 0, 0]);
    eq(`${at}: every button on the screen and on top`, await t.p.evaluate(() => [...document.querySelectorAll('.tw-wait-b')].every(b => { const r = b.getBoundingClientRect(); return r.bottom <= innerHeight && document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2) === b; })), true);
    if (msg.offer) await t.shot('wait-' + text);
    await t.close();
  }
};
cases.ward = async b => {   // fb-0296
  for (const size of SIZES) {
    const m = structuredClone(fixture('r15p2-unless-ward')), d = m.findLast(x => x.type === 'decision'), it = d.state.stack.find(x => x.controller === 'You');
    Object.assign(it, { source: { ...it.source, name: 'The Rollercrusher Ride' }, spell: false, targetCards: [d.source.id, 1, 2, 3, 4, 5] });
    const t = await table(b, m, size), says = await t.p.evaluate(() => document.querySelector('.tw-dlg').innerText);
    eq(`${size}: who asks for what`, says.includes("Pay {2} for Opponent's Spectral Adversary?") || /Pay .* for Opponent's Spectral Adversary\?/.test(says), true);
    eq(`${size}: what happens if you don't`, says.includes("If you don't pay: The ability of The Rollercrusher Ride is countered. Nothing of it happens, also not to its 5 other targets"), true); await t.shot('ward'); await t.close();
  }
};
// a tutor: 40 different cards of a library
const KINDS = [['Creature', 'Goblin', 'R', 2], ['Creature', 'Elf', 'G', 1], ['Instant', '', 'U', 2], ['Sorcery', '', 'B', 3], ['Artifact', 'Equipment', '', 1], ['Enchantment', '', 'W', 4], ['Land', 'Forest', '', 0], ['Creature', 'Dragon', 'R', 8]];
export const library = Array.from({ length: 40 }, (_, i) => { const [t, sub, c, mv] = KINDS[i % 8]; return { id: i, label: `Card ${i}`, card: { id: 5000 + i, name: `${sub || t} number ${i}`, types: [t], subtypes: sub ? [sub] : [], colors: c ? [c] : [], cmc: mv, manaCost: t === 'Land' ? '' : c ? `{${mv - 1}}{${c}}` : `{${mv}}`, text: '' } }; });
const tutor = () => { const m = structuredClone(fixture('sweep-05-choose')), d = m.findLast(x => x.type === 'decision'); const { type, seq, state } = d; for (const k of Object.keys(d)) delete d[k]; Object.assign(d, { type, seq, state, kind: 'choose', prompt: 'Demonic Tutor - Search your library for a card', options: library, min: 0, max: 1 }); return m; };
cases['searching a library'] = async b => {   // fb-0277
  for (const size of SIZES) {
    const t = await table(b, tutor(), size), shown = () => t.p.evaluate(() => [...document.querySelectorAll('.tw-dlg .tw-tile[data-oid]')].filter(e => e.getClientRects().length).length);
    const set = (label, v) => t.p.selectOption(`.tw-finder select[aria-label="${label}"]`, v);
    eq(`${size}: all of them at first`, await shown(), 40); await t.shot('search');
    await set('Any type', 'Creature'); eq(`${size}: creatures`, await shown(), 15);
    await set('Any color', 'R'); eq(`${size}: red creatures`, await shown(), 10);
    await set('Any mana value', '7'); eq(`${size}: big red ones`, await shown(), 5); await t.shot('search-filtered');
    await set('Any type', ''); await set('Any color', ''); await set('Any mana value', '');
    await t.p.fill('.tw-finder input', 'goblin'); eq(`${size}: a kind of creature typed`, await shown(), 5);
    await t.p.fill('.tw-finder input', 'number 13'); eq(`${size}: a name typed`, await shown(), 1);
    await t.p.keyboard.press('Enter'); eq(`${size}: Enter picks the only one`, await t.p.evaluate(() => document.querySelector('.tw-dlg .tw-picked')?.dataset.oid), '13');
    await t.p.keyboard.press('Enter'); await sleep(300);
    eq(`${size}: and Enter again takes it`, await t.p.evaluate(() => window.__lastReply?.choose), [13]); await t.close();
  }
};

// 0.3.6: a search that stops early says so, is never the gold button, and no key ends it by accident (the server asks once more)
const ask = (o, ward) => { const m = structuredClone(fixture(ward ? 'r15p2-unless-ward' : 'sweep-05-choose')), d = m.findLast(x => x.type === 'decision'), { type, seq, state, source } = d; for (const k of Object.keys(d)) delete d[k]; Object.assign(d, { type, seq, state, min: 1, max: 1, ...(ward ? { source } : {}), ...o }); return m; };
const evo = { id: 77, name: 'Eldritch Evolution', types: ['Sorcery'], manaCost: '{1}{G}{G}', cmc: 3, colors: ['G'], text: 'As an additional cost to cast this spell, sacrifice a creature.' };
cases['stopping a search'] = async b => {
  const five = [...library.slice(0, 5), { id: 5, label: 'Find nothing', button: 'cancel' }];
  const last = t => t.p.evaluate(() => window.__lastReply?.choose || null), forget = t => t.p.evaluate(() => { window.__lastReply = null; });
  const foot = t => t.p.evaluate(() => [...document.querySelectorAll('.tw-dlg footer button')].filter(e => e.getClientRects().length && !/All|Clear/.test(e.textContent)).map(e => e.textContent.trim() + (e.classList.contains('tw-primary') && !e.disabled ? ' *' : '')));
  for (const size of SIZES) {
    let t = await table(b, ask({ kind: 'select', prompt: 'Eldritch Evolution\nSelect a card from your library (choose 1)', source: evo, search: true, options: five }), size);
    eq(`${size}: the way out says what it does, not in gold`, (await foot(t)).filter(x => /nothing/i.test(x)), ['Find nothing']); await t.shot('search-stop');
    for (const k of ['Space', 'Enter']) { await t.p.keyboard.press(k); await sleep(120); eq(`${size}: ${k} ends nothing`, await last(t), null); }
    await t.p.mouse.click(6, size[1] / 2); await sleep(120); eq(`${size}: a click beside the window ends nothing`, await last(t), null);
    await t.p.evaluate(() => document.querySelector('.tw-dlg .tw-min, .tw-dlg [class*=min]')?.click()); await sleep(200); eq(`${size}: nor does putting it away`, await last(t), null); await t.close();
    t = await table(b, ask({ kind: 'select', prompt: 'Eldritch Evolution\nSelect a card from your library (choose 1)', source: evo, search: true, options: five }), size);
    await t.p.keyboard.press('Escape'); await sleep(120); eq(`${size}: Esc is "Find nothing" (the server asks before it is)`, await last(t), [5]); await t.close();
    t = await table(b, ask({ kind: 'select', prompt: 'Select up to 3 cards from your library', source: evo, search: true, min: 0, max: 3, options: five }), size);
    await t.p.click('.tw-dlg .tw-tile[data-oid="1"]'); eq(`${size}: fewer than allowed`, await foot(t), ['Find nothing', 'Take only this one']);
    await t.p.keyboard.press('Enter'); await sleep(120); eq(`${size}: Enter doesn't send fewer`, await last(t), null); await t.shot('search-fewer');
    await t.p.click('.tw-dlg .tw-tile[data-oid="2"]'); await t.p.click('.tw-dlg .tw-tile[data-oid="3"]'); eq(`${size}: all that are allowed`, await foot(t), ['Find nothing', 'OK (3/3) *']);
    await t.p.click('.tw-dlg .tw-tile[data-oid="3"]'); await t.p.click('text=Take only these 2'); await sleep(120); eq(`${size}: two on purpose`, await last(t), [1, 2]); await t.close();
    for (const k of ['Escape', 'Space', 'Enter']) {
      t = await table(b, ask({ kind: 'confirm', prompt: 'Find no card? Eldritch Evolution is used up and finds nothing.', source: evo, important: true, defaultNo: true, searchStop: true, options: [{ id: 0, label: 'Back to the cards', button: 'cancel' }, { id: 1, label: 'Find nothing' }] }), size);
      if (k === 'Escape') { eq(`${size}: the safe answer is the gold one`, await foot(t), ['Back to the cards *', 'Find nothing']); eq(`${size}: in plain words, said once`, (await t.p.evaluate(() => document.querySelector('.tw-dlg').innerText)).match(/Find no card\?|Eldritch Evolution is used up and finds nothing\./g), ['Find no card?', 'Eldritch Evolution is used up and finds nothing.']); await t.shot('search-sure'); }
      await t.p.keyboard.press(k); await sleep(120); eq(`${size}: ${k} goes back to the cards`, await last(t), [0]); await t.close();
    }
  }
};
cases['ward for life or a card'] = async b => {   // fb-0296: the same words for ward that doesn't cost mana
  const m = o => { const x = ask(o, true), d = x.findLast(y => y.type === 'decision'), it = d.state.stack.find(y => y.controller === 'You'); d.source = { ...d.source, text: o.text }; delete d.text; Object.assign(it, { source: { ...it.source, name: 'Arc Trail' }, spell: true, targetCards: [d.source.id, 1], targetPlayers: [] }); return x; };
  for (const size of SIZES) for (const [n, o] of Object.entries({
    life: { kind: 'confirm', prompt: 'Do you want to pay 3 life?', text: 'Menace\n\nWard\u2014Pay 3 life. (Whenever this permanent becomes the target of a spell or ability an opponent controls, counter it unless that player pays 3 life.)', options: [{ id: 0, label: 'Yes', button: 'ok' }, { id: 1, label: 'No', button: 'cancel' }] },
    discard: { kind: 'select', prompt: 'Westgate Regent\n\nSelect 1 card to discard. (or: Counter Arc Trail unless its controller pays {Discard<1/Card>}. )', text: 'Flying\n\nWard\u2014Discard a card.', options: [library[1], library[2], { id: 3, label: 'Cancel', button: 'cancel' }] },
  })) {
    const t = await table(b, m(o), size), says = await t.p.evaluate(() => document.querySelector('.tw-dlg').innerText.replace(/\u2019/g, "'").replace(/\s+/g, ' '));
    eq(`${size} ${n}: what happens if you don't`, says.includes("If you don't: Your Arc Trail is countered. Nothing of it happens, also not to its other target.") || says.includes("If you don't: your Arc Trail is countered. Nothing of it happens, also not to its other target."), true);
    eq(`${size} ${n}: no engine words`, /[<{]Discard|unless its controller/.test(says), false); await t.shot('ward-' + n); await t.close();
  }
};

const b = await browser();
try { for (const [n, f] of Object.entries(cases)) if (!only.length || only.some(o => n.includes(o))) { const f0 = failed; try { await f(b); } catch (e) { failed++; console.log(`FAIL ${n} stopped: ${String(e?.stack || e).slice(0, 500)}`); } console.log(`${failed === f0 ? 'ok  ' : 'BAD '} ${n}`); } } finally { await b.close(); }
if (b.errors.length) { failed++; console.log('page errors', b.errors.slice(0, 4)); }
console.log(failed ? `${failed} FAILED, ${passed} passed` : `ALL ${passed} PASSED`); process.exit(failed ? 1 : 0);
