// fb-0370: a question that only offers something is answered "No" or "Don't reveal", never "Cancel": there is nothing to cancel
import { withDialogs } from './dialogstand.mjs';
export default async ({ eq, page }) => {
  const { createDialogs } = await page('table/dialogs.js');
  await withDialogs(page, ({ seat, ask }) => {
    const words = d => {
      const ctx = seat(); createDialogs(ctx).open(d);
      return ctx.root.at['.tw-modal'].at['.tw-dlg-right'].kids.map(k => k.textContent.replace(/&#39;/g, "'").replace(/ [YN]$/, '')).filter(w => w && w !== 'Choose');
    };
    const island = { id: 7, name: 'Island', types: ['Land'] }, no = { id: 9, label: 'Cancel', button: 'cancel', declines: true };
    const offer = (prompt, cancel, more) => { const d = ask(prompt, [island], more); d.options.push(cancel); return words(d).filter(w => w !== 'OK'); };
    eq('a shock land: Yes and No', words({ type: 'decision', kind: 'confirm', seq: 1, min: 1, max: 1, prompt: 'Do you want to pay 2 life?', options: [{ id: 0, label: 'Yes', button: 'ok' }, { id: 1, label: 'No', button: 'cancel' }] }), ['Yes', 'No']);
    eq('a reveal land', offer('Port Town\n\nSelect 1 Plains or Island cards to reveal (or: enters tapped. )', no), ["Don't reveal"]);
    eq('an offer to sacrifice', offer('Select a creature to sacrifice', no), ["Don't sacrifice"]);
    eq('an offer without such a word', offer('Select a card to put onto the battlefield', no), ['No']);
    eq('a trigger that may have a target', offer('Select target card in your graveyard', no, { kind: 'target' }), ['No target']);
    eq('while a spell is being cast it stays Cancel', offer('Select a creature to sacrifice', { id: 9, label: 'Cancel', button: 'cancel' }), ['Cancel']);
  });
};
