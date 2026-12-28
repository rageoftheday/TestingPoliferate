// fb-0299: a saved Pauper deck was shown and opened as a Commander deck with errors. Which lists count as 60-card Constructed decks.
export default async ({ eq, page }) => {
  const { constructed } = await page('common/decksave.js');
  const list = (mainCards, ...lines) => ({ mainCards, lines: lines.map(([count, name, section]) => ({ ok: true, count, name, section })) });
  eq('four of a card', constructed(list(60, [4, 'Counterspell'], [56, 'Island'])), true);
  eq('only pairs', constructed(list(60, [2, 'Counterspell'], [2, 'Brainstorm'], [56, 'Island'])), true);
  eq('an unfinished Commander list: one of each', constructed(list(65, [1, 'Counterspell'], [1, 'Sol Ring'], [63, 'Island'])), false);
  eq('pairs in the sideboard only', constructed(list(60, [1, 'Counterspell'], [2, 'Annul', 'sideboard'], [59, 'Island'])), false);
  eq('100 cards', constructed(list(100, [2, 'Counterspell'], [98, 'Island'])), false);
  eq('40 cards', constructed(list(40, [2, 'Counterspell'], [38, 'Island'])), false);
};
