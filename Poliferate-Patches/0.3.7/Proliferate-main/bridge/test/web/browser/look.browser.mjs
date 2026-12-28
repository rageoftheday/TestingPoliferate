// Cards you look at, and two commanders side by side, on the real table page, desktop and phone: no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/look.browser.mjs [case ...]      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> keeps pictures
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), only = process.argv.slice(2), SHOTS = process.env.SHOTS;
const fixture = f => JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures', f + '.json'), 'utf8'));
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
async function table(b, messages, phone) {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: messages }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); p.setDefaultTimeout(5000);
  await p.waitForSelector('.tw-table'); await sleep(1200);
  return { p, close, shot: async n => { if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `${n}${phone ? '-phone' : ''}.png`) }); } };
}
const base = fixture('qa3-reveal'), shown = base.find(m => m.type === 'reveal').cards, question = base.find(m => m.type === 'decision');
const look = (n, more) => ({ type: 'reveal', text: `Cards from Player 2's library`, look: true, cards: Array.from({ length: n }, (_, i) => ({ ...shown[i % shown.length], id: 900 + i })), ...more });
const open = p => p.evaluate(() => !document.querySelector('.tw-look').hidden);
const cases = {};
for (const phone of [false, true]) {
  const at = phone ? 'phone: ' : '';
  cases[at + 'look'] = async b => {
    for (const n of [1, 3, 10]) {
      const t = await table(b, [look(n), question], phone);
      eq(`${at}${n}: it opens`, await open(t.p), true); await t.shot(`look-${n}`);
      const g = await t.p.evaluate(() => {
        const R = document.querySelector('.tw-look-box').getBoundingClientRect(), ok = document.querySelector('.tw-look-ok').getBoundingClientRect(), c = document.querySelector('.tw-look-grid .tw-card').getBoundingClientRect();
        const top = document.elementFromPoint(ok.x + ok.width / 2, ok.y + ok.height / 2);
        return { inside: R.x >= 0 && R.y >= 0 && R.right <= innerWidth && R.bottom <= innerHeight, button: ok.bottom <= innerHeight && !!top?.closest('.tw-look-ok'), middle: Math.abs(R.x + R.width / 2 - innerWidth / 2) < 30, wide: Math.round(c.width) };
      });
      eq(`${at}${n}: in the middle, the button in reach`, [g.inside, g.button, g.middle], [true, true, true]);
      eq(`${at}${n}: cards big enough to read (${g.wide})`, g.wide >= (phone ? 85 : n === 1 ? 200 : 110), true);
      if (n === 1) {
        await t.p.keyboard.press(' '); await t.p.keyboard.press('Enter'); await t.p.mouse.click(12, 200); await sleep(7000);
        eq(at + 'after 8 seconds, Space, Enter and a click beside it: still open', await open(t.p), true);
        eq(at + 'the game behind it got no answer', await t.p.evaluate(() => window.__lastReply?.choose || null), null);
      }
      await t.p.locator('.tw-look-ok').click(); await sleep(300);
      eq(`${at}${n}: the button closes it`, await open(t.p), false);
      await t.close();
    }
  };
  cases[at + 'the card that made you look'] = async b => {   // owner: Tibalt's Trickery stood at the top left, too small to read
    const source = { id: 77, name: "Tibalt's Trickery", types: ['Instant'], colors: ['R'], manaCost: '{1}{R}', text: 'Counter target spell. Its controller mills that many cards, then exiles cards from the top of their library.' };
    for (const [w, h] of phone ? [[390, 844], [844, 390]] : [[1366, 700], [1920, 950], [2560, 950]]) for (const n of [1, 2, 3, 10]) {
      const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone }); await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [look(n, { source }), question] })); await p.setViewportSize({ width: w, height: h });
      await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-look-ok'); await sleep(900);
      const g = await p.evaluate(() => { const r = s => document.querySelector(s).getBoundingClientRect(), s = r('.tw-look-src .tw-card'), c = r('.tw-look-grid .tw-card'), k = r('.tw-look-ok'), G = document.querySelector('.tw-look-grid');
        return { share: s.height / c.height, wide: Math.round(s.width), scrolls: G.scrollHeight - G.clientHeight > 1, button: k.bottom <= innerHeight && !!document.elementFromPoint(k.x + k.width / 2, k.y + k.height / 2)?.closest('.tw-look-ok') }; });
      const small = phone && w < h && n > 1;   // (upright only one card has room for it: else in the heading, a tap shows it big)
      eq(`${w}x${h}, ${n}: readable beside the cards (${g.share.toFixed(2)}, ${g.wide} px)`, small ? g.wide >= 50 : g.share >= .6 && g.share <= 1 && g.wide >= (phone ? 90 : 135), true);
      eq(`${w}x${h}, ${n}: the button in reach, nothing scrolls`, [g.button, g.scrolls && !(phone && n > 3)], [true, false]); await close();
    }
  };
  if (!phone) cases['the card a question is about'] = async b => {
    for (const [f, wide] of [['qa2-confirm-src', 135], ['qa2-x', 135], ['r15p2-longlabel', 135], ['qa3b-scry1', 105], ['qa2-group', 90]]) {   // (the last one fills the window already: it stays as it was)
      const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB }); await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: fixture(f) })); await p.setViewportSize({ width: 1366, height: 700 });
      await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); await p.waitForSelector('.tw-dlg .tw-src-tile'); await sleep(900);
      const g = await p.evaluate(() => { const d = document.querySelector('.tw-dlg'), R = d.getBoundingClientRect(); return [Math.round(document.querySelector('.tw-dlg .tw-src-tile .tw-card').getBoundingClientRect().width), R.bottom <= innerHeight && R.top >= 0]; });
      eq(`${f}: readable (${g[0]} px), the window stays inside`, [g[0] >= wide, g[1]], [true, true]); await close();
    }
  };
  cases[at + 'two looks, a reveal'] = async b => {
    const t = await table(b, [look(1), look(2), { ...look(1), look: undefined, text: 'Player 2 reveals a card' }, question], phone);
    eq(at + 'the button says there is one more', await t.p.locator('.tw-look-ok').innerText(), 'Next');
    eq(at + 'what others reveal stays a note at the side', await t.p.evaluate(() => !document.querySelector('.tw-reveal').hidden), true);
    await t.p.locator('.tw-look-ok').click(); await sleep(700); eq(at + 'the second one', await t.p.locator('.tw-look-grid .tw-tile').count(), 2);
    await t.p.keyboard.press('Escape'); await sleep(300); eq(at + 'Esc closes it', await open(t.p), false);
    await t.close();
  };
  cases[at + 'two commanders'] = async b => {
    for (const where of ['Battlefield', 'Graveyard', 'Command zone', 'Library']) for (const players of [2, 4]) {
      const f = fixture(players === 2 ? 'r10-status-1v1' : 'qa6-board4'), L = Array.isArray(f) ? f : [f];
      for (const m of L) for (const q of m.state?.players || []) if (q.commanders) {
        const c = q.commanders[0] || { name: 'Kraum, Ludevic\'s Opus' };
        q.commanders = [1, 2].map(i => ({ ...c, id: 7000 + i, zone: where.replace(' zone', ''), zoneLabel: where, tax: 2, timesCast: 1 }));
      }
      const t = await table(b, L, phone);
      await t.shot(`two-${players}-${where.replace(' ', '')}`);
      const bad = await t.p.evaluate(() => {
        const out = [];
        for (const box of document.querySelectorAll('.tw-cmd-two')) {
          if (!box.getClientRects().length) continue;
          const r = [...box.querySelectorAll('.tw-cmdwhere, .tw-tax, .tw-cmdcast')].filter(x => x.getClientRects().length).map(x => { const g = document.createRange(); g.selectNodeContents(x); const q = g.getBoundingClientRect(); return { t: x.textContent, l: q.left, r: q.right, y: q.top, slot: x.closest('.tw-cmdslot') }; });
          for (const a of r) for (const c of r) if (a.slot !== c.slot && a.l < c.l && Math.abs(a.y - c.y) < 4 && c.l - a.r < 4) out.push(`${a.t}|${c.t} ${Math.round(c.l - a.r)}px`);
        }
        return [document.querySelectorAll('.tw-cmd-two').length > 0, out];
      });
      eq(`${at}${players} players, ${where}: words beside each other keep apart`, bad, [true, []]);
      await t.close();
    }
  };
}
const b = await browser();
try {
  for (const [name, run] of Object.entries(cases)) {
    if (only.length && !only.some(o => name.includes(o))) continue;
    try { await run(b); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${e && e.message || e}`); }
  }
  eq('no page errors', b.errors, []);
} finally { await b.close(); }
console.log(failed ? `${failed} FAILED` : `ALL ${passed} PASSED`);
process.exitCode = failed || !passed ? 1 : 0;
