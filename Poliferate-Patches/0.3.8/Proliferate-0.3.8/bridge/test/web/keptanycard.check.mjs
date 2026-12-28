// fb-0442: "Always give this answer" for Suture Priest was kept for the name of the creature that came in, so the next one asked again.
// Where the server says it is the same for every card (anyCard) the answer holds; where it matters which card (no anyCard) it stays with
// the name; an answer kept by an older version still counts.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { withDialogs } from './dialogstand.mjs';
export default async ({ eq, page }) => {
  const { createDecider, rememberKey, noRemember } = await page('table/decide.js'), { DEFAULTS } = await page('table/util.js');
  const had = Object.getOwnPropertyDescriptor(globalThis, 'cancelAnimationFrame');
  globalThis.cancelAnimationFrame = () => {};
  try { await withDialogs(page, async ({ seat }) => {
    const ask = (who, by, text, more = {}) => ({ type: 'decision', kind: 'confirm', min: 1, max: 1, card: { id: 7, name: who }, abilityText: text, options: [{ id: 0, label: 'Yes' }, { id: 1, label: 'No' }],
      prompt: `Use triggered ability of ${who}?\nTriggered by: ${by}`, ...more });
    const GAIN = 'you gain 1 life.', LOSE = 'that player loses 1 life.', any = { anyCard: true };
    const priest = (by, text = GAIN, more = any) => ask('Suture Priest', by, text, more);
    /** The kept answers; what is sent when this question comes: "Yes", "No" or "asks". */
    const says = (kept, d) => {
      const ctx = seat(), sent = [], me = { name: 'You', life: 40, library: 60, battlefield: [], hand: [] };
      Object.assign(ctx, { decision: { ...d, seq: 1 }, state: { turn: 3, phase: 'MAIN1', players: [me], stack: [{}] }, settings: { ...structuredClone(DEFAULTS), remembered: kept }, metrics: { autoAnswered: 0, actions: 0, clicks: 0 },
        send: m => sent.push(m), toast() {}, saveSettings() {}, isOut: () => false, collapseAuto() {}, splitPiles() {}, expandFor() {}, pileMembers: () => [], findCard: () => null, hideCasting() {}, showCasting() {}, controllerOf: () => 'You', playerAnchor: () => null, playerPanel: () => null, poisonMax: () => 10, anim: { shake() {}, speed: 1 }, player: () => me, arrows: { aiming: false, snap: null, startAim() {}, stopAim() {}, settle() {}, follow() {} }, dialogs: { current: null, open() {}, close() {} } });
      return createDecider(ctx).autoAnswer(ctx.decision) ? d.options.find(o => o.id === sent[0]?.choose?.[0])?.label : 'asks';
    };
    const kept = { [rememberKey(priest('Grizzly Bears (12)'))]: 'Yes' };
    eq('the box "Always give this answer" is there', noRemember(priest('Grizzly Bears (12)')), false);
    eq('the same creature, another one, a token', ['Grizzly Bears (31)', 'Hunted Troll (40)', 'Faerie Token (41)'].map(b => says(kept, priest(b))), ['Yes', 'Yes', 'Yes']);
    eq('her other ability has its own answer', says(kept, priest('Hunted Troll (40)', LOSE)), 'asks');
    eq('another card with the same words too', says(kept, ask("Soul's Attendant", 'Hunted Troll (40)', GAIN, any)), 'asks');
    const dop = by => ask('Renegade Doppelganger', by, 'becomes a copy of that creature.'), one = { [rememberKey(dop('Grizzly Bears (12)'))]: 'No' };
    eq('where it matters which creature, the answer stays with its name', [says(one, dop('Grizzly Bears (31)')), says(one, dop('Colossal Dreadmaw (40)'))], ['No', 'asks']);
    const old = { [rememberKey(priest('Grizzly Bears (12)', GAIN, {}))]: 'No' };
    eq('kept by an older version, for one name', [says(old, priest('Grizzly Bears (31)')), says(old, priest('Hunted Troll (40)'))], ['No', 'asks']);
    eq('the newer answer wins', says({ ...old, ...kept }, priest('Grizzly Bears (31)')), 'Yes');
    eq('an attacker in the question', rememberKey(ask('X', 'a', '', { anyCard: true, prompt: 'Use triggered ability of X?\nAttacker: Bear (3)' })), rememberKey(ask('X', 'a', '', { anyCard: true, prompt: 'Use triggered ability of X?\nAttacker: Elk (4)' })));
  }); } finally { if (had) Object.defineProperty(globalThis, 'cancelAnimationFrame', had); else delete globalThis.cancelAnimationFrame; }
};
