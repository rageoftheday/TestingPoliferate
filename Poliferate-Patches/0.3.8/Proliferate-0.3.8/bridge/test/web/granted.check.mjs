// fb-0380 (issue 36): "you may have it fight Grothama" on your attacking Feather was asked as "Use Feather, the Redeemed's ability?": the
// question, the stack and the trigger order name the card that gives the ability and whose it is
import { withDialogs } from './dialogstand.mjs';
export default async ({ eq, page }) => {
  const { grantedFrom, foldStack } = await page('table/util.js');
  const by = (controller, id = 7) => ({ id, name: 'Grothama, All-Devouring', controller });
  eq('whose it is', [grantedFrom({ grantedBy: by('Bob') }, 'You'), grantedFrom({ grantedBy: by('You') }, 'You'), grantedFrom({ grantedBy: { name: 'Snake Umbra' } }, 'You'), grantedFrom({}, 'You')], ['Bob\u2019s Grothama, All-Devouring', 'your Grothama, All-Devouring', 'Snake Umbra', '']);
  const it = (id, g) => ({ id, text: 'the same', controller: 'You', source: { name: 'Feather' }, grantedBy: g });
  eq('two players\u2019 cards are never one run on the stack', foldStack([it(1, by('Bob')), it(2, by('Bob')), it(3, by('Cas', 8)), it(4, by('Cas', 8))]).length, 4);
  const { createDialogs } = await page('table/dialogs.js');
  await withDialogs(page, async ({ seat }) => {
    const ask = { kind: 'confirm', prompt: 'Use triggered ability of Feather, the Redeemed?\nAttacker: Feather, the Redeemed', source: { id: 1, name: 'Feather, the Redeemed' }, grantedBy: by('Bob'), grantN: 1, grantOf: 2,
      abilityText: 'You may have it fight Grothama, All-Devouring.', abilityTrigger: 'Whenever this creature attacks, you may have it fight Grothama, All-Devouring.', options: [{ id: 0, label: 'Yes', button: 'ok' }, { id: 1, label: 'No', button: 'cancel' }], min: 1, max: 1 };
    const { rememberKey } = await page('table/decide.js'), k = (...a) => rememberKey({ ...ask, ...a[0] });
    eq('a kept answer is for that player\u2019s card', [k({ grantN: 2 }) === k({}), k({ grantedBy: by('Cas', 8) }) === k({})], [true, false]);
    const html = d => { const ctx = seat(); createDialogs(ctx).open(d); return ctx.root.at['.tw-modal'].innerHTML; };
    const h = html(ask);
    eq('the title', /<h2[^>]*>([^<]*)</.exec(h)?.[1], 'Bob\u2019s Grothama, All-Devouring: use it for Feather? (1 of 2)');
    eq('what happens, with the creature\u2019s name', [h.includes('Whenever Feather, the Redeemed attacks, you may have it fight Grothama, All-Devouring.'), /use triggered ability/i.test(h)], [true, false]);
    eq('its own ability: as before', /<h2[^>]*>([^<]*)</.exec(html({ ...ask, grantedBy: undefined, grantN: undefined, grantOf: undefined }))?.[1].replace('&#39;', "'"), "Use Feather, the Redeemed's ability?");
  });
};
