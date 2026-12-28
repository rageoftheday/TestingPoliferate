// fb-0438: a commander under a mutated pile keeps its own picture in the command box, the table shows the top card's: no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/pilecommander.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web');
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const b = await browser(), SVG = '<svg xmlns="http://www.w3.org/2000/svg" width="63" height="88"/>';
const O = { name: 'Otrimi, the Ever-Playful', set: 'C20', collectorNumber: '12', art: 1 }, G = { name: 'Gemrazer', set: 'IKO', collectorNumber: '155', art: 1 }, T = { name: 'Beast Token', token: true, tokenSet: 'M10', tokenNumber: '5', imageKey: 't:g_3_3_beast|M10|5' };
// on top of the pile: another card, a token, the commander itself
for (const [what, top, table] of [['another card on top', G, 'iko/155'], ['a token on top', T, 'none'], ['the commander on top', O, 'c20/12']]) {
  const q = [].concat(JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/priority.json'), 'utf8')))[0], me = q.state.players[0];
  me.battlefield.push({ id: 9001, ...top, types: ['Creature'], colors: ['G'], text: '', power: 4, toughness: 4, basePower: 4, baseToughness: 4, tapped: false, commander: true, chosen: { merged: [top.name, 'Otrimi, the Ever-Playful'] } });
  me.command = []; me.commanders = [{ id: 9001, ...O, zone: 'Battlefield', zoneLabel: 'Battlefield', timesCast: 1, tax: 2 }];
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [q] }));
  await ctx.route('https://api.scryfall.com/**', r => { const m = /^\/cards\/(\w+)\/(\w+)$/.exec(new URL(r.request().url()).pathname); return m && !/^t/.test(m[1]) ? r.fulfill({ json: { lang: 'en', image_uris: { normal: `https://cards.scryfall.io/normal/${m[1]}/${m[2]}.svg` } } }) : r.fulfill({ status: 404, json: {} }); });
  await ctx.route('https://cards.scryfall.io/**', r => r.fulfill({ contentType: 'image/svg+xml', body: SVG }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-cmd-away .tw-card.tw-has-img', { timeout: 15000 }).catch(() => {}); await sleep(2500);   // the pictures come one after the other
  const pic = s => p.evaluate(s => (/normal\/(\w+\/\w+)/.exec(document.querySelector(s)?.outerHTML) || [0, 'none'])[1], s);
  eq(`${what}: the box`, await pic('.tw-cmd-away .tw-card'), 'c20/12');
  eq(`${what}: the table`, await pic('.tw-card[data-cid="9001"]:not(.tw-cmd-away *)'), table);
  await close();
}
await b.close?.();
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
