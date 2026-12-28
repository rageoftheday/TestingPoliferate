// fb-0390 (issue 40): "Always give this answer" said Yes for ever to Activated Sleeper copying itself, and no question ever showed.
// The same kept answer 15 times on the same board: the question is the player's again.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { withDialogs } from './dialogstand.mjs';
export default async ({ eq, page }) => {
  const { createDecider, rememberKey } = await page('table/decide.js'), { DEFAULTS } = await page('table/util.js');
  const had = Object.getOwnPropertyDescriptor(globalThis, 'cancelAnimationFrame');
  globalThis.cancelAnimationFrame = () => {};
  try { await withDialogs(page, async ({ seat }) => {
    const ask = { type: 'decision', kind: 'confirm', min: 1, max: 1, card: { id: 7, name: 'Activated Sleeper' }, options: [{ id: 0, label: 'Yes' }, { id: 1, label: 'No' }],
      prompt: 'Apply replacement effect of Activated Sleeper?\nYou may have Activated Sleeper enter as a copy of any creature card in a graveyard.' };
    const table = () => {
      const ctx = seat(), sent = [], me = { name: 'You', life: 40, library: 60, battlefield: [], hand: [] };
      Object.assign(ctx, { state: { turn: 3, phase: 'MAIN1', players: [me], stack: [{}] }, settings: { ...structuredClone(DEFAULTS), remembered: { [rememberKey(ask)]: 'Yes' } }, metrics: { autoAnswered: 0, actions: 0, clicks: 0 },
        send: m => sent.push(m), toast() {}, saveSettings() {}, isOut: () => false, collapseAuto() {}, splitPiles() {}, expandFor() {}, pileMembers: () => [], findCard: () => null, hideCasting() {}, showCasting() {}, controllerOf: () => 'You', playerAnchor: () => null, playerPanel: () => null, poisonMax: () => 10, anim: { shake() {}, speed: 1 }, player: () => me, arrows: { aiming: false, snap: null, startAim() {}, stopAim() {}, settle() {}, follow() {} }, dialogs: { current: null, open() {}, close() {} } });
      const decide = createDecider(ctx); let seq = 0;
      /** One question arrives, as in table.js: true = answered by itself, false = the window opens. */
      const comes = d => { ctx.decision = { ...ask, seq: ++seq, ...d }; return decide.autoAnswer(ctx.decision); };
      return { ctx, sent, comes, decide, run: (n, before = () => {}) => Array.from({ length: n }, (_, i) => { before(i); return comes(); }).indexOf(false) };
    };
    const loop = table();
    eq('the same board: 15 answers by themselves, then the question shows (of 40 the 16th and the 32nd)', [loop.run(40), loop.sent.filter(m => m.choose?.[0] === 0).length], [15, 38]);
    const no = table(); no.run(16); no.decide.choose(1);
    eq('No there is sent as No, once, and nothing answers behind it', [no.sent.length, no.sent[15].choose, no.ctx.decision], [16, [1], null]);
    const pile = table(); pile.ctx.state.stack = Array(40).fill({});
    eq('40 triggers in a pile, each finds a smaller stack: never asked', pile.run(40, i => { pile.ctx.state.stack = Array(40 - i).fill({}); }), -1);
    const turns = table(); turns.run(15); turns.ctx.state.turn++;
    eq('the next turn counts from zero', turns.run(16), 15);
    const rest = table(), q = { card: undefined, source: { id: 9, name: 'Redoubled Stormsinger' }, prompt: 'Send the rest of these tokens at B too?' };
    rest.ctx.settings.remembered[rememberKey({ ...ask, ...q })] = 'Yes';
    eq('fb-0392: whom the rest of the tokens attack is asked in every combat, a kept Yes is not used', [rest.comes(q), rest.sent.length], [false, 0]);
    // the server has a way out of its own (LoopStop.java: it asks after 10, then lets it go on as often as you said): the 15 here must not ask in between
    const both = table(), chain = (running, done) => both.decide.onLoop({ type: 'loop', running, chain: true, source: 'Activated Sleeper', done });
    both.run(6); chain(true, 6); both.run(4); chain(false, 0);
    const asked = both.comes({ loopStop: { source: 'Activated Sleeper', count: 10, how: 'optional', go: 1, most: 1000 } });
    const on = both.run(6); chain(true, 16); eq('the server asks after 10, you say 60 more: not asked here in between', [asked, on, both.run(54), both.sent.length], [false, -1, -1, 70]);
    eq('its next question is shown again', both.comes({ askAgain: true }), false);
  }); } finally { if (had) Object.defineProperty(globalThis, 'cancelAnimationFrame', had); else delete globalThis.cancelAnimationFrame; }
};
