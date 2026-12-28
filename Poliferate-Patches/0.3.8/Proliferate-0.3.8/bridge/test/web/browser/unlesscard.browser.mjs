// "Pay 3 life?" for a trigger shows the card it is about (fb-0490); "!" stays in a deck's name (fb-0484): no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/unlesscard.browser.mjs      WEB=<another copy's bridge/web>   SHOTS=<folder> keeps the pictures
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const ok = (name, yes, got) => { if (yes) passed++; else { failed++; console.log(`FAIL ${name}: ${JSON.stringify(got)}`); } };
const base = JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/r10-autopay.json'), 'utf8'));
for (const k of ['paidWith', 'plannedTaps', 'autoPayText']) delete base[k];
const athreos = { id: 901, name: 'Athreos, God of Passage', types: ['Enchantment', 'Creature'], text: 'Whenever another creature you own dies, return it to your hand unless target opponent pays 3 life.' }, bears = { id: 902, name: 'Grizzly Bears', types: ['Creature'], power: 2, toughness: 2 };
const life = { ...structuredClone(base), kind: 'confirm', prompt: 'Do you want to pay 3 life?', source: athreos, card: bears, options: [{ id: 0, label: 'Yes', button: 'ok' }, { id: 1, label: 'No', button: 'cancel' }] };
const fiend = { id: 903, name: 'Plague Fiend', types: ['Creature'], text: 'Whenever Plague Fiend deals combat damage to a creature, destroy that creature unless its controller pays {2}.' };
const mana = { ...structuredClone(base), prompt: "Pay {2} for Opponent's Plague Fiend? If you don't pay, its effect happens.", source: fiend, card: bears, unless: true, optional: true, payFor: 'Opponent', unlessCard: 'Plague Fiend', unlessText: fiend.text };
mana.options = mana.options.map(o => o.button === 'cancel' ? { ...o, label: "Don't pay" } : o);
const plain = structuredClone(mana); delete plain.card;
const b = await browser();
await Promise.all([[1366, 768], [390, 844], [844, 390]].flatMap(([w, h]) => [['life', life], ['mana', mana], ['plain', plain]].map(async ([name, fixture]) => {
  const { page: p, errors = [], close } = await b.open(fakeServer(), { web: WEB, ...(Math.min(w, h) < 500 ? { phone: true } : {}) });
  await p.setViewportSize({ width: w, height: h });
  await p.route('**/fixtures/r10-autopay.json*', r => r.fulfill({ contentType: 'application/json', body: JSON.stringify(fixture) }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=r10-autopay`); await p.waitForSelector('.tw-dlg-body', { timeout: 30000 }).catch(() => {}); await sleep(1500);
  const got = await p.evaluate(() => {
    const dlg = document.querySelector('.tw-dlg-body')?.closest('.tw-dlg, .tw-dialog, [role=dialog]') || document.querySelector('.tw-dlg-body')?.parentElement, box = e => { const r = e.getBoundingClientRect(); return { w: Math.round(r.width), inside: r.left >= 0 && r.top >= 0 && r.right <= innerWidth + 1 && r.bottom <= innerHeight + 1 }; };
    return { text: dlg?.textContent.replace(/\s+/g, ' ').trim(), tiles: [...(dlg?.querySelectorAll('.tw-dlg-body .tw-tile') || [])].map(box), buttons: [...(dlg?.querySelectorAll('button') || [])].filter(x => /^(yes|no|pay|don)/i.test(x.textContent.trim())).map(box) };
  });
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `${name}-${w}.png`) });
  const at = `${w}x${h} ${name}`, has = /Grizzly Bears/.test(got.text || '');
  ok(`${at}: ${name === 'plain' ? 'no card, nothing about one' : 'it names the creature and shows it'}`, name === 'plain' ? !has && got.tiles.length === 1 : has && got.tiles.length === (name === 'life' ? 1 : 2) && got.tiles.every(t => t.w > 30), got);
  ok(`${at}: both answers on screen`, got.buttons.length >= 2 && got.buttons.every(x => x.inside), got);
  ok(`${at}: no page errors`, !errors.length, errors);
  await close();
})));
{
  const { page: p, close } = await b.open(fakeServer(), { web: WEB });
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=r10-autopay`);
  const names = await p.evaluate(async () => { const { cleanDeckName: c } = await import('/app/common/decksave.js'); return [c('Go Wide!'), c('Why?! <Now>'), c('Faldorn: "Wolves" / <Exile>?*')]; });
  ok('"!" stays, what a file name cannot have goes', JSON.stringify(names) === '["Go Wide!","Why ! Now","Faldorn Wolves Exile"]', names);
  await close();
}
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
