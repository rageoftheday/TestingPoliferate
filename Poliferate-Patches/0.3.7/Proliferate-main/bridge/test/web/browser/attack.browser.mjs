// Attacking, and other questions, on the real table page, desktop and phone: pages of table/fixtures in a browser, no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/attack.browser.mjs [case ...]      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> keeps pictures
// exit code 0 = every case passed. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), only = process.argv.slice(2), SHOTS = process.env.SHOTS;
const fixture = f => JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures', f + '.json'), 'utf8'));
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };

/** The table with these messages. */
async function table(b, messages, { phone = false, state = {} } = {}) {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone, state });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: messages }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&steps=reply`); p.setDefaultTimeout(5000); await sleep(1500);
  const d = [].concat(messages).find(m => m.kind === 'attack');
  return {
    p, close,
    card: async name => { const id = d ? d.options.find(o => o.card.name === name).card.id : name; await p.locator(`.tw-card[data-cid="${id}"]`).first().click({ position: { x: 20, y: 20 } }); await sleep(450); },
    player: async name => { const f = async s => { const l = p.locator(s).filter({ visible: true }).first(); if (!await l.count()) return false; await l.click({ position: { x: 60, y: 14 } }); return true; };
      await f(`.tw-otab[data-name="${name}"]`) || await f(`.tw-opp[data-name="${name}"] .tw-opp-head`) || await f(`.tw-m [data-player="${name}"]`); await sleep(450); },
    too: async name => { await p.locator(`[data-name="${name}"] .tw-aim-b`).filter({ visible: true }).first().click(); await sleep(450); },
    press: async re => { await p.locator('.tw-actions button').filter({ hasText: re }).first().click(); await sleep(400); },
    says: () => p.evaluate(() => document.querySelector('.tw-prompt')?.innerText.replace(/\s+/g, ' ').trim()),
    toasts: () => p.evaluate(() => [...document.querySelectorAll('.tw-toast')].map(x => x.innerText.trim())),
    shot: async n => { if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `${n}${phone ? '-phone' : ''}.png`) }); },
    sent: () => p.evaluate(() => window.__lastReply?.choose || null).then(ids => ids && ids.map(i => { const o = d.options.find(o => o.id === i); return `${o.card.name}>${o.defender}`; }).sort().join(' ')),
  };
}
const cases = {};
const plain = () => { const m = fixture('r18a-goad'); for (const o of m[0].options) { delete o.mustAttack; delete o.mustBest; delete o.mustWhy; } return m; };

for (const phone of [false, true]) {
  const at = phone ? 'phone: ' : '';
  cases[at + 'creature then player'] = async b => {
    const t = await table(b, plain(), { phone });
    await t.card('Grizzly Bears'); await t.shot('attack-1-picked'); await t.player('Ashling'); await t.shot('attack-2-sent');
    await t.press(/^Attack/);
    eq(at + 'the creature attacks the player clicked after it', await t.sent(), 'Grizzly Bears>Ashling'); await t.close();
  };
  cases[at + 'split'] = async b => {
    const t = await table(b, plain(), { phone });
    await t.card('Grizzly Bears'); await t.player('Ashling'); await t.card('Hill Giant'); await t.player('Corvina'); await t.press(/^Attack/);
    eq(at + 'two creatures, two players', await t.sent(), 'Grizzly Bears>Ashling Hill Giant>Corvina'); await t.close();
  };
  cases[at + 'buttons'] = async b => {
    // fb-0265: "→ Ashling" sent every creature, so a second player was never attacked
    const t = await table(b, plain(), { phone }), labels = () => t.p.evaluate(() => [...document.querySelectorAll('.tw-btn-atk .tw-all-t')].map(x => x.innerText.trim()));
    eq(at + 'the box says how', (await t.says()).includes(phone ? 'then tap the player they attack' : 'then click the player they attack'), true); await t.shot('attack-0-start');
    eq(at + 'nothing picked: the buttons send all', await labels(), ['All → Brannoc', 'All → Ashling', 'All → Corvina']);
    await t.card('Grizzly Bears'); eq(at + 'one picked: they send it', await labels(), ['It → Brannoc', 'It → Ashling', 'It → Corvina']); await t.shot('attack-3-it');
    await t.press(/→ Ashling/); eq(at + '... then the rest', await labels(), ['Rest → Brannoc', 'Rest → Ashling', 'Rest → Corvina']); await t.shot('attack-4-rest');
    await t.card('Hill Giant'); await t.press(/→ Corvina/); await t.press(/→ Brannoc/); await t.shot('attack-5-three'); await t.press(/^Attack/);
    eq(at + 'three players attacked with the buttons alone', await t.sent(), 'Grizzly Bears>Ashling Hill Giant>Corvina Slug Token>Brannoc Slug Token>Brannoc Slug Token>Brannoc Slug Token>Brannoc Slug Token>Brannoc Toxrill, the Corrosive>Brannoc'); await t.close();
  };
  cases[at + 'barred'] = async b => {
    // fb-0244: a creature that can't attack the player aimed at went to another one without a word
    const m = plain(), id = m[0].options.find(o => o.card.name === 'Hill Giant').card.id;
    m[0].options = m[0].options.filter(o => o.card.id !== id || o.defender !== 'Ashling');
    m[0].cantAttack = [{ id, name: 'Hill Giant', defender: 'Ashling', by: 'Chronomantic Escape' }];
    const t = await table(b, m, { phone });
    await t.player('Ashling'); await t.card('Hill Giant'); await t.shot('attack-6-barred');
    eq(at + 'why it goes elsewhere is said', (await t.toasts()).at(-1), "Hill Giant can't attack Ashling (Chronomantic Escape), so it attacks Corvina");
    await t.press(/^Attack/); eq(at + 'and it does', await t.sent(), 'Hill Giant>Corvina'); await t.close();
  };
  cases[at + 'goaded'] = async b => {
    const t = await table(b, fixture('r18a-goad'), { phone });
    await t.player('Ashling'); await t.press(/^Attack/);
    eq(at + 'goaded creatures filled in go to the player clicked', await t.sent(), 'Hill Giant>Ashling Slug Token>Ashling Toxrill, the Corrosive>Ashling'); await t.close();
  };
  // no. 46: three goaded creatures and Silent Arbiter
  const arbiter = refused => { const m = fixture('r18a-goad'); m[0].state.attackRules = { max: 1, legal: [{ card: 253, defender: 'Brannoc' }] }; if (refused) m[0].prompt += ' Last try was invalid: ' + refused; return m; };
  cases[at + 'Silent Arbiter'] = async b => {
    const t = await table(b, arbiter(), { phone });
    await t.shot('arbiter'); await t.press(/^Attack/);
    eq(at + 'Silent Arbiter: what is filled in is legal', await t.sent(), 'Toxrill, the Corrosive>Brannoc'); await t.close();
  };
  cases[at + 'Silent Arbiter, another one'] = async b => {
    const t = await table(b, arbiter(), { phone });
    await t.card('Hill Giant'); await t.press(/^Attack/);
    eq(at + 'another goaded one takes its place', (await t.sent())?.split('>')[0], 'Hill Giant'); await t.close();
  };
  cases[at + 'Silent Arbiter, all'] = async b => {
    const t = await table(b, arbiter(), { phone });
    await t.press(/→ Ashling/); await t.press(/^Attack/);
    eq(at + '"All" sends as many as can', (await t.sent())?.split(' ').filter(x => x.includes('>')).length, 1); await t.close();
  };
  cases[at + 'refused'] = async b => {
    const t = await table(b, arbiter('Forge says this attack is not legal (a requirement or restriction is broken). Must attack if able: Toxrill, the Corrosive'), { phone });
    await t.shot('refused');
    eq(at + 'the reason is on the page', await t.p.evaluate(() => [...document.querySelectorAll('.tw-chip-bad')].map(x => x.innerText.trim())), ['A card in play doesn\u2019t allow this attack. Must attack if able: Toxrill, the Corrosive.']); await t.close();
  };
}
cases['planeswalker'] = async b => {
  const m = [].concat(fixture('sweep-01-attack')), d = m.find(x => x.kind === 'attack'), jace = d.state.players.flatMap(p => p.battlefield || []).find(c => c.name === 'Jace Beleren');
  const t = await table(b, m);
  await t.p.locator('[data-view="all"]').click(); await sleep(600);
  await t.card('Grizzly Bears'); await t.card('Serra Angel'); await t.p.locator(`.tw-card[data-cid="${jace.id}"]`).first().click(); await sleep(400); await t.press(/^Attack/);
  eq('two creatures, then the planeswalker', (await t.sent()).replace(/Soldier Token>\w+ ?/, '').trim(), 'Grizzly Bears>Jace Beleren Serra Angel>Jace Beleren'); await t.close();
};
cases['attack here too'] = async b => {
  const t = await table(b, plain());
  await t.card('Grizzly Bears'); await t.too('Ashling'); await t.shot('attack-3-too'); await t.card('Hill Giant'); await t.press(/^Attack/);
  eq('"Attack here too" leaves the first one', await t.sent(), 'Grizzly Bears>Brannoc Hill Giant>Ashling'); await t.close();
};

// fb-0244: the commander question
for (const phone of [false, true]) cases[`commander${phone ? ', phone' : ''}`] = async b => {
  const at = phone ? 'phone: ' : '', asked = t => t.p.evaluate(() => /into the command zone\?/.test(document.querySelector('.tw-table').innerText));
  const old = { 'play.settings': JSON.stringify({ autoPay: true, commanderHome: true }) };
  let t = await table(b, fixture('r15p2-cmd-graveyard'), { phone, state: old });
  eq(at + 'asked, also with the old "on" stored', [await asked(t), await t.p.evaluate(() => window.__lastReply || null)], [true, null]); await t.shot('commander');
  await t.p.locator('.tw-check:has-text("send my commander") input').check(); await t.p.locator('button[data-key="y"]').click(); await sleep(400);
  eq(at + 'Yes, and "don\u2019t ask again" is kept', await t.p.evaluate(() => [window.__lastReply.choose, JSON.parse(localStorage.getItem('play.settings')).commanderHome]), [[0], true]);
  await t.p.reload(); await sleep(1500);
  eq(at + 'the next time it goes home by itself', [await asked(t), await t.p.evaluate(() => window.__lastReply?.choose)], [false, [0]]);
  await t.close();
};

// fb-0224: extra turns on the top bar
for (const wide of [390, 1024, 1400]) cases[`extra turn, ${wide}`] = async b => {
  const phone = wide < 500;
  const m = fixture('r18a-goad'); m[0].state.extraTurn = true; m[0].state.nextExtraTurn = { player: 'Brannoc', count: 1 };
  const t = await table(b, m, { phone });
  if (wide === 1024) { await t.p.setViewportSize({ width: 1024, height: 700 }); await sleep(600); }
  const seen = await t.p.evaluate(() => { const e = document.querySelector('.tw-turn-num'), r = e.getBoundingClientRect(), over = [...document.querySelectorAll('.tw-top *')].filter(x => !x.contains(e) && !e.contains(x) && [...x.childNodes].some(n => n.nodeType === 3 && n.data.trim()) && x.getClientRects().length).some(x => { const q = x.getBoundingClientRect(); return q.width && q.left < r.right - 1 && q.right > r.left + 1 && q.top < r.bottom - 1 && q.bottom > r.top + 1; }); const x = e.querySelector('.tw-xnext'); return [`${document.querySelector('.tw-turn-who').innerText}|${e.innerText}`.replace(/\s+/g, ' '), r.right <= innerWidth && x.scrollWidth <= x.clientWidth + 1, over]; });
  await t.shot('extra-' + wide);
  eq(`${wide}: ` + 'this turn and the next are named, in full', seen, [phone ? "Your extra turn|Turn 3 \u00b7 extra turn next: Brannoc's extra turn" : "Your extra turn|Turn 3 \u00b7 next: Brannoc's extra turn", true, false]);
  await t.close();
};

// no. 48: a hand that scrolls stays beside "Playable now", also scrolled to its end
for (const wide of [1280, 1400, 1920]) cases[`big hand, ${wide}`] = async b => {
  const m = [].concat(fixture('priority-playzone')), me = m.at(-1).state.players.find(p => p.name === m.at(-1).state.you), one = me.hand[0];
  me.hand = Array.from({ length: 20 }, (_, i) => ({ ...one, id: 7000 + i, name: `Card ${i + 1}` }));
  const t = await table(b, m); await t.p.setViewportSize({ width: wide, height: Math.round(wide * 9 / 16) }); await sleep(900);
  /** What a click at the middle of each "Playable now" card hits, and whether the hand's cards are drawn over it. */
  const free = () => t.p.evaluate(() => { const tray = document.querySelector('.tw-playzone').getBoundingClientRect(), hand = document.querySelector('.tw-hand').getBoundingClientRect(), nav = [...document.querySelectorAll('.tw-handnav:not([hidden])')].map(x => x.getBoundingClientRect()); return [hand.left >= tray.right - 1, nav.every(r => r.left >= tray.right - 1), hand.right <= document.querySelector('.tw-actions').getBoundingClientRect().left + 1]; });
  eq(`${wide}: the hand starts beside the tray`, await free(), [true, true, true]); await t.shot('hand-' + wide);
  await t.p.evaluate(() => { const h = document.querySelector('.tw-hand'); h.scrollLeft = 1e6; }); await sleep(500);
  eq(`${wide}: and at its end`, await free(), [true, true, true]); await t.shot('hand-end-' + wide);
  eq(`${wide}: the last card is in view, nothing more is counted`, await t.p.evaluate(() => { const h = document.querySelector('.tw-hand').getBoundingClientRect(), c = [...document.querySelectorAll('.tw-hand > .tw-card')].at(-1).getBoundingClientRect(); return [c.right <= h.right + 4, document.querySelector('.tw-handnav-r').hidden]; }), [true, true]);
  await t.close();
};
// no. 49: K'rrik, "Pay 2 life" for the second {B} too, on a phone where the lands could pay all of it
for (const phone of [false, true]) cases[`K'rrik${phone ? ', phone' : ''}`] = async b => {
  const pay = (seq, prompt, life) => { const m = structuredClone([].concat(fixture('payMana'))[0]); m.seq = seq; m.prompt = prompt; m.canPay = true; m.plannedTaps = m.options.filter(o => o.card).slice(0, 2).map(o => ({ id: o.card.id, name: o.card.name })); m.options = m.options.filter(o => o.card || o.button); if (life) m.options.push({ id: 50, label: 'Pay 2 life instead of {B}' }); return m; };
  const t = await table(b, [pay(1, 'Pay Mana Cost: {B}{B}', true), pay(2, 'Pay Mana Cost: {B}', true), pay(3, 'Pay Mana Cost: {1}', false)], { phone });
  const sent = () => t.p.evaluate(() => (window.__replies || []).map(r => r.choose[0]));
  await t.shot('krrik'); await t.press(/Pay 2 life/); eq((phone ? 'phone: ' : '') + 'the first one', await sent(), [50]);
  await t.press(/Pay 2 life/);
  const auto = [].concat(fixture('payMana'))[0].options.find(o => /^auto/i.test(o.label)).id;
  eq((phone ? 'phone: ' : '') + 'the second one can be chosen; what only mana pays is still paid at once on a phone', await sent(), phone ? [50, 50, auto] : [50, 50]);
  await t.close();
};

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
