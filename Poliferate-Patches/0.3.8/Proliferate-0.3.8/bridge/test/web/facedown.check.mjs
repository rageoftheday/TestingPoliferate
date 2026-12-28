// fb-0226 (Scarlet Witch): cards exiled face down that you may look at show their face in the picker; one you may not see stays a card back
import { withDialogs } from './dialogstand.mjs';
export default ({ eq, page }) => withDialogs(page, ({ open, ask }) => {
  const card = (id, name) => ({ id, name, types: [], faceDown: true }), w = open(ask('Choose a card to play', [card(1, 'Divination'), card(2, 'Shock'), card(3, '')]));
  eq('known face-down cards are open, an unknown one is a back', w.tiles.map(t => t.kids[0].cls.has('tw-facedown')), [false, false, true]);
});
