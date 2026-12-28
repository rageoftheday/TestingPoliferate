// "Change art" (common/printfacts.js): what is found, how the game's list and Scryfall's go together, which set code is asked
export default async ({ eq, page }) => {
  const m = await page('common/printfacts.js');
  eq('sets the game names otherwise', ['MB1', 'cfx', 'UGF', 'C21'].map(m.scrySet), ['plst', 'con', 'ugin', 'c21']);
  const p = (set, setName, year, number, tags = [], more = {}) => ({ set, code: set, scry: set.toLowerCase(), setName, year, date: year + '-01-01', number, tags, ...more });
  const list = [p('XLN', 'Tales with cmr Inside', '2024', '1'), p('CMR', 'Commander Legends', '2020', '472'), p('CMM', 'Commander Masters', '2023', '410', ['Borderless']), p('C20', 'Commander 2020', '2020', '252', [], { artist: 'Mike Bierek' }), p('MPS_KLD', 'Kaladesh Inventions', '2016', '24', ['Full art'], { scry: 'mps' })];
  const find = (q, tag) => m.searchPrints(list, q, tag).map(x => x.set);
  eq('nothing typed', find('').length, 5);
  eq('a set name', find('commander legends'), ['CMR']);
  eq('the set of that very name first', m.searchPrints([p('CLB', 'Commander Legends: Battle for Baldur\'s Gate', '2022', '871'), list[1]], 'Commander Legends').map(x => x.set), ['CMR', 'CLB']);
  eq('words in any order', find('legends COMMANDER'), ['CMR']);
  eq('a set code comes first', find('cmr'), ['CMR', 'XLN']);
  eq('a year', find('2020'), ['CMR', 'C20']);
  eq('Scryfall\'s code', find('mps'), ['MPS_KLD']);
  eq('a number', find('#410'), ['CMM']);
  eq('a kind', find('borderless'), ['CMM']);
  eq('an artist', find('bierek'), ['C20']);
  eq('a filter and words', [find('', 'Full art'), find('2020', 'Full art')], [['MPS_KLD'], []]);
  eq('no such', find('zzz'), []);
  eq('the one in the deck, whichever way its set is written', [m.samePrint(list[4], { set: 'MPS_KLD', number: '24' }), m.samePrint(list[4], { set: 'mps', number: 24 }), m.samePrint(list[4], { set: 'CMR', number: '24' })], [true, true, false]);

  const card = (set, collector_number, x = {}) => ({ name: 'Sol Ring', set, collector_number, set_name: set, released_at: '2026-01-01', lang: 'en', finishes: ['foil', 'nonfoil'], image_uris: { normal: `https://cards.scryfall.io/normal/front/${set}${collector_number}.jpg?1` }, ...x });
  const s = m.slim(card('sld', '1494★', { border_color: 'borderless', finishes: ['foil'], lang: 'ja', frame_effects: ['showcase'] }), 'Sol Ring');
  eq('what is kept of a Scryfall card', [s.u, s.t, s.l], ['front/sld1494★.jpg?1', ['Borderless', 'Showcase', 'Foil only'], 'Japanese']);
  eq('two faces: the picture of the one asked for', m.slim({ ...card('isd', '51'), image_uris: undefined, card_faces: [{ name: 'A', image_uris: { normal: 'a' } }, { name: 'B', image_uris: { normal: 'b' } }] }, 'B').u, 'b');
  const own = [{ ...p('CMR', 'Commander Legends', '2020', '472'), tags: undefined, kind: undefined }, { ...p('CMM', 'Commander Masters', '2023', '410'), tags: undefined, kind: 'Borderless' }];
  const scry = [card('cmr', '472', { released_at: '2020-01-01' }), card('sld', '9'), card('new', '1'), card('cmr', '9', { digital: true })].map(c => m.slim(c, 'Sol Ring'));
  const got = m.mergePrints(own, scry, { sets: ['cmr', 'cmm', 'sld'] });
  eq('Scryfall adds pictures, and printings of sets the game knows', [got.prints.map(x => [x.set, !!x.url, x.tags]), got.unknown], [[['SLD', true, []], ['CMM', false, ['Borderless']], ['CMR', true, []]], 1]);
  // a Secret Lair is one "set" since 2019: the year of the card, not of the set; until Scryfall says it (or offline) none
  const lair = [p('CMM', 'Commander Masters', '2023', '410'), p('SLD', 'Secret Lair Drop', '2019', '1011'), p('SLD', 'Secret Lair Drop', '2019', '7')], days = [card('sld', '1011', { released_at: '2024-03-04' }), card('sld', '7', { released_at: '2020-02-01' })].map(c => m.slim(c, 'Sol Ring'));
  eq('the year of a Secret Lair card, newest first', m.mergePrints(lair, days, {}).prints.map(x => [x.number, x.year]), [['1011', '2024'], ['410', '2023'], ['7', '2020']]);
  eq('no wrong year while it isn\'t known', m.mergePrints(lair, [], {}).prints.map(x => x.year), ['2023', '', '']);
  const f = (n, art, finishes, x = {}) => m.slim(card('pip', n, { finishes, illustration_id: art, ...x }), 'Sol Ring'), b = { border_color: 'borderless' };
  const pip = m.mergePrints([], [f('239', 'artwork1', ['nonfoil']), f('359', 'artwork2', ['nonfoil', 'foil'], b), f('887', 'artwork2', ['foil'], { ...b, promo_types: ['surgefoil', 'universesbeyond'], promo: true }),
    f('900', 'artwork3', ['foil'], { promo_types: ['doublerainbow', 'serialized'] }), f('901', 'artwork4', ['foil', 'etched'])], { sets: ['pip'] }).prints;
  const nums = (...a) => m.searchPrints(pip, ...a).map(x => x.number).sort(), at = n => pip.find(x => x.number === n), is = (...a) => { const x = m.foilOf(...a); return x && [x.name, x.print.number]; };
  eq('a foil copy with the same picture is no card of its own', nums(''), ['239', '359', '900', '901']);
  eq('the foils of each card', ['239', '359', '900', '901'].map(n => [at(n).regular, at(n).foils.map(x => [x.name, x.print.number])]), [[true, []], [true, [['Foil', '359'], ['Surge foil', '887']]], [false, [['Serialized', '900']]], [false, [['Foil', '901'], ['Etched foil', '901']]]]);
  eq('found by the foil\'s number and name', [nums('887'), nums('surge')], [['359'], ['359']]);
  const cur = (number, finish = '') => ({ set: 'PIP', number, finish });
  eq('which box is ticked', [is(at('359'), cur('359')), is(at('359'), cur('359', 'foil')), is(at('359'), cur('887')), is(at('359'), null, '#887'), is(at('900'), null), is(at('901'), cur('901', 'etched'))], [null, ['Foil', '359'], ['Surge foil', '887'], ['Surge foil', '887'], ['Serialized', '900'], ['Etched foil', '901']]);
  eq('in the deck', [m.inDeck(at('359'), cur('887')), m.inDeck(at('239'), cur('887'))], [true, false]);
  const box = {}, before = globalThis.localStorage;
  globalThis.localStorage = { getItem: k => box[k] ?? null, setItem: (k, v) => { box[k] = v; } };
  m.rememberFoil('PIP', '887', 'Surge foil');
  eq('what the deck page says', [cur('887', 'foil'), cur('359', 'foil'), cur('359', 'etched'), cur('359')].map(m.foilName), ['Surge foil', 'Foil', 'Etched foil', '']);
  if (before === undefined) delete globalThis.localStorage; else globalThis.localStorage = before;
  eq('offline: the game\'s own list', m.mergePrints(own, []).prints.map(x => x.set), ['CMR', 'CMM']);
};
