// fb-0398: the order of replacement effects (Hardened Scales, Branching Evolution): the box "Always use this order for these effects" and Auto are in the
// window; ticked once, the next question is answered by itself; the settings forget it again.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/effectorder.browser.mjs      SHOTS=<folder> keeps a picture
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const m = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/bigboard.json'), 'utf8'))).find(x => x.state), s = m.state;
const cards = [['Hardened Scales', 'If one or more +1/+1 counters would be put on a creature you control, that many plus one +1/+1 counters are put on it instead.'], ['Branching Evolution', 'If one or more +1/+1 counters would be put on a creature you control, twice that many +1/+1 counters are put on that creature instead.']];
s.combat = []; s.stack = [];
const ask = [{ type: 'decision', kind: 'order', seq: 9, min: 1, max: 2, ordered: true, prompt: 'Reorder replacement effects (first = Apply first)', autoOrder: [0, 1], state: s,
  options: cards.map(([name, text], id) => ({ id, label: `${name} - ${text}`, effect: text, itemKind: 'replacement', card: { id: 8000 + id, name, types: ['Enchantment'], colors: ['G'], text } })) }];
const b = await browser(), { ctx, page: p, close } = await b.open(fakeServer(), {});
await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: ask }));
await p.setViewportSize({ width: 1366, height: 768 });
const load = async () => { await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-card'); await sleep(1200); };
const open = () => p.evaluate(() => { const w = document.querySelector('.tw-modal'); return !!w && !w.hidden && !!w.querySelector('.tw-olist'); });
await load();
eq('the question is open', await open(), true);
eq('the box and Auto', await p.evaluate(() => { const l = document.querySelector('.tw-modal .tw-dlg-left').innerText; return [l.includes('Always use this order for these effects'), /Auto/.test(l)]; }), [true, true]);
await p.keyboard.press('1'); await p.locator('.tw-modal .tw-dlg-left label', { hasText: 'Always use this order' }).click(); await sleep(200);
if (process.env.SHOTS) await p.screenshot({ path: path.join(process.env.SHOTS, 'effectorder.png') });
await p.keyboard.press('Enter'); await sleep(400);
await load(); eq('the next one is answered by itself', await open(), false);
await p.evaluate(() => { for (const k of Object.keys(localStorage)) { const v = localStorage.getItem(k); if (v.includes('rememberedOrders')) { const j = JSON.parse(v), f = o => { for (const x in o) if (x === 'rememberedOrders') o[x] = {}; else if (o[x] && typeof o[x] === 'object') f(o[x]); }; f(j); localStorage.setItem(k, JSON.stringify(j)); } } });
await load(); eq('forgotten: asked again', await open(), true);
eq('no page error', b.errors, []); await close(); await b.close(); console.log(`effectorder  ${passed} passed, ${failed} failed`); process.exit(failed ? 1 : 0);
