// 0.3.6, players' small wishes: the words beside the turn, the lands, dice and coins, and the filters of a search (fb-0339, fb-0214, fb-0218, fb-0336, fb-0277)
export default async ({ eq, page }) => {
  const { roundWords, readyWords, chanceWords } = await page('table/util.js'), { finderChoices, finderFits } = await page('table/dialogs.js');
  const four = [{}, {}, {}, {}];
  eq('the round', roundWords({ turn: 14, round: 4, players: four })?.text, 'Round 4');
  eq('no round from an older server, none alone at the table', [roundWords({ turn: 14, players: four }), roundWords({ turn: 3, round: 3, players: [{}] })], [null, null]);
  const land = (tapped, name = 'Forest') => ({ name, types: ['Land'], typeLine: 'Basic Land - Forest', tapped });
  const r = readyWords({ battlefield: [land(true), land(false), land(false), { name: 'Sol Ring', types: ['Artifact'], typeLine: 'Artifact' }], manaReady: 4 });
  eq('lands ready', [r.up, r.lands, r.mana], [2, 3, 4]);
  eq('nothing to say', readyWords({ battlefield: [] }), null);
  eq('a die', chanceWords({ chance: 'die', text: 'You rolled 9.', card: 'Contact Other Plane' }), { die: true, n: '9', what: 'You rolled 9', card: 'Contact Other Plane' });
  eq('coins', chanceWords({ chance: 'coin', text: 'Mana Clash: you flipped 8 coins (3 heads, 5 tails).', card: 'Mana Clash' }), { die: false, n: '', what: 'You flipped 8 coins (3 heads, 5 tails)', card: 'Mana Clash' });
  eq('any other message shows nothing', chanceWords({ text: 'You rolled 9.' }), null);
  const cards = [{ name: 'Forest', types: ['Land'], supertypes: ['Basic'], subtypes: ['Forest'], cmc: 0, colors: [] }, { name: 'Goblin Guide', types: ['Creature'], subtypes: ['Goblin', 'Scout'], cmc: 1, colors: ['R'], manaCost: '{R}' },
    { name: 'Sol Ring', types: ['Artifact'], cmc: 1, colors: [], manaCost: '{1}' }, { name: 'Ulamog', types: ['Creature'], subtypes: ['Eldrazi'], cmc: 11, colors: [], manaCost: '{11}' }];
  const fit = f => cards.filter(c => finderFits(c, f)).map(c => c.name);
  eq('only what is there can be picked', finderChoices(cards), { type: ['Creature', 'Artifact', 'Land'], mv: [1, 7], color: ['R', 'C'] });
  eq('by type, by mana value, by color', [fit({ type: 'Creature' }), fit({ mv: '1' }), fit({ mv: '7' }), fit({ color: 'R' }), fit({ color: 'C' })], [['Goblin Guide', 'Ulamog'], ['Goblin Guide', 'Sol Ring'], ['Ulamog'], ['Goblin Guide'], ['Sol Ring', 'Ulamog']]);
  eq('a word: name or creature type', [fit({ q: 'gob' }), fit({ q: 'eldrazi' }), fit({ q: 'ring', type: 'Creature' }), fit({})], [['Goblin Guide'], ['Ulamog'], [], cards.map(c => c.name)]);
  // a hidden card in the list gives nothing away
  eq('an unknown card', [finderChoices([{}, null]), finderFits({}, { type: 'Creature' })], [{ type: [], mv: [], color: [] }, false]);
};
