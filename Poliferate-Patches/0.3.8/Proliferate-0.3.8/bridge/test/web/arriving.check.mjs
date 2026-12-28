// A commander on the stack that already lies on its player's board (table/arriving.js), and what is said when it doesn't get there
export default async ({ eq, page }) => {
  const { arrivals, offStackText } = await page('table/arriving.js');
  const card = (o = {}) => ({ id: 1, name: 'Kilo', commander: true, types: ['Creature'], ...o });
  const on = (c, it = {}, bf = []) => [...arrivals({ stack: [{ spell: true, controller: 'Ann', source: c, ...it }], players: [{ name: 'Ann', battlefield: bf }] })].map(([p, cs]) => p + ':' + cs.map(x => x.name)).join();
  eq('a commander being cast', on(card()), 'Ann:Kilo');
  eq('any other card', on(card({ commander: undefined })), '');
  eq('its own trigger', on(card(), { spell: false }), '');
  eq('face down: nothing given away', on(card({ faceDown: true })), '');
  eq('hidden', on(card({ name: '(hidden)' })), '');
  eq('mutating onto another', on(card(), { targetCards: [5] }), '');
  eq('its adventure', on(card({ types: ['Sorcery'] })), '');
  eq('there already', on(card(), {}, [{ id: 1 }]), '');
  const two = arrivals({ stack: [{ spell: true, controller: 'Ann', source: card({ id: 2, name: 'B' }) }, { spell: true, controller: 'Ann', source: card({ name: 'A' }) }], players: [] });
  eq('two at once: the first cast first', two.get('Ann').map(c => c.name), ['A', 'B']);
  eq('nothing yet', [...arrivals(null)], []);
  const said = (zone, offStack, whose = 'your', more = {}) => offStackText('Kilo', { zone, offStack, ...more }, whose, 'You');
  eq('countered', said('Command', { what: 'countered', by: 'Counterspell', player: 'Pia' }), 'Kilo was countered by Counterspell (Pia). Back to the command zone.');
  eq('exiled', said('Exile', { what: 'exiled', by: 'Mindbreak Trap', player: 'You' }, "Ann's"), 'Kilo was exiled by Mindbreak Trap (you). It is in exile now.');
  eq('sent back', said('Hand', { what: 'returned', by: 'Unsubstantiate', player: 'Pia' }), 'Kilo was sent back by Unsubstantiate (Pia). Back to your hand.');
  eq('no target left', said('Graveyard', { what: 'noTarget' }), 'Kilo had no target left. It is in your graveyard now.');
  eq('an older server', said('Graveyard', null, "Ann's"), "Kilo did not come into play. It is in Ann's graveyard now.");
  eq('nothing known', said('Hidden', null), '');
};
