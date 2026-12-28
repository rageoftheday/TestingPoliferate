// fb-0299: a saved Pauper deck was shown and opened as a Commander deck with errors. Which lists count as 60-card Constructed decks.
export default async ({ eq, page }) => {
  globalThis.location ??= { protocol: 'http:', host: 'localhost', hostname: 'localhost', search: '', hash: '', pathname: '/', origin: 'http://localhost', href: 'http://localhost/' };   // (as in bugreport.check.mjs)
  const { constructed } = await page('common/decksave.js');
  const list = (mainCards, ...lines) => ({ mainCards, lines: lines.map(([count, name, section]) => ({ ok: true, count, name, section })) });
  eq('four of a card', constructed(list(60, [4, 'Counterspell'], [56, 'Island'])), true);
  eq('only pairs', constructed(list(60, [2, 'Counterspell'], [2, 'Brainstorm'], [56, 'Island'])), true);
  eq('an unfinished Commander list: one of each', constructed(list(65, [1, 'Counterspell'], [1, 'Sol Ring'], [63, 'Island'])), false);
  eq('pairs in the sideboard only', constructed(list(60, [1, 'Counterspell'], [2, 'Annul', 'sideboard'], [59, 'Island'])), false);
  eq('100 cards', constructed(list(100, [2, 'Counterspell'], [98, 'Island'])), false);
  eq('40 cards', constructed(list(40, [2, 'Counterspell'], [38, 'Island'])), false);
  // its details said "No commander set", as if something was missing
  // a stand-in for the browser, only while the page's file is read
  const stand = { window: globalThis, MutationObserver: class { observe() {} disconnect() {} }, IntersectionObserver: class { observe() {} unobserve() {} disconnect() {} }, matchMedia: () => ({ matches: false, addEventListener() {} }), addEventListener() {}, localStorage: { getItem: () => null, setItem() {}, removeItem() {} },
    document: { documentElement: { classList: { add() {}, remove() {}, toggle() {}, contains: () => false }, dataset: {}, style: {} }, addEventListener() {}, querySelector: () => null, createElement: () => ({ style: {}, classList: { add() {} } }) } }, was = {};
  for (const k in stand) { was[k] = Object.getOwnPropertyDescriptor(globalThis, k); Object.defineProperty(globalThis, k, { value: stand[k], configurable: true, writable: true }); }
  try {
    const { deckInfoHtml } = await page('common/deckinfo.js'), line = d => /<p class="dim">([^<]*)<\/p>/.exec(deckInfoHtml({ name: 'Faeries', of: 60, have: 60 }, d))?.[1];
    eq('a 60-card deck needs no commander', [line({ sixty: true }), line({}), line({ commanders: ['Krenko, Mob Boss'] })], ['60-card deck', 'No commander set', 'Krenko, Mob Boss']);
  } finally { for (const k in was) if (was[k]) Object.defineProperty(globalThis, k, was[k]); else delete globalThis[k]; }
};
