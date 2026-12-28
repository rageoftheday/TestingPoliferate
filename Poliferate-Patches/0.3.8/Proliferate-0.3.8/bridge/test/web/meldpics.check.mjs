// fb-0428: a melded creature shows the melded card's own picture, in the look of the half whose set and number it keeps (table/images.js)
export default async ({ eq, page }) => {
  const asked = [], V = 'Vanille, Cheerful l\'Cie', F = 'Fang, Fearless l\'Cie', R = 'Ragnarok, Divine Deliverance';
  // Scryfall's own list, Dec 26 2026: set, number, name, border, frame, finish, and what it melds into with the version its link names
  const ff = { plain: ['black', ['legendary'], ['foil', 'nonfoil']], line: ['borderless', ['inverted', 'legendary'], ['foil', 'nonfoil']], wide: ['black', ['extendedart', 'legendary'], ['foil', 'nonfoil']], surge: ['borderless', ['inverted', 'legendary'], ['foil']] };
  const rows = [];
  for (const [look, v, r] of [['plain', '211', '99b'], ['line', '392', '381b'], ['wide', '475', '446b'], ['surge', '537', '526b']]) rows.push(['fin', v, V, R, ...ff[look]], ['fin', r.slice(0, -1), F, R, ...ff[look]], ['fin', r, R, R, ...ff[look]]);
  const PAIRS = [['emn', '15', 'Bruna, the Fading Light', '15b', 'Brisela, Voice of Nightmares'], ['bro', '225', 'Urza, Lord Protector', '238b', 'Urza, Planeswalker'], ['bro', '216', 'Mishra, Claimed by Gix', '163b', 'Mishra, Lost to Phyrexia'],
    ['emn', '204', 'Hanweir Battlements', '130b', 'Hanweir, the Writhing Township'], ['bro', '193', 'Titania, Voice of Gaea', '256b', 'Titania, Gaea Incarnate'], ['emn', '96', 'Midnight Scavengers', '96b', 'Chittering Host']];
  for (const [set, a, half, b, whole] of PAIRS) rows.push([set, a, half, whole, ...ff.plain], [set, b, whole, whole, ...ff.plain]);
  const cards = rows.map(([set, n, name, whole, border_color, frame_effects, finishes]) => ({ set, collector_number: n, name, lang: 'en', layout: 'meld', border_color, frame_effects, finishes, promo_types: [], image_uris: { normal: `https://pics/${set}/${n}` },
    all_parts: [{ component: 'meld_part', name }, { component: 'meld_result', name: whole }] }));
  const was = {}, put = (k, v) => { was[k] = Object.getOwnPropertyDescriptor(globalThis, k); Object.defineProperty(globalThis, k, { value: v, configurable: true, writable: true }); };
  put('fetch', async u => {
    u = String(u);
    if (!u.startsWith('https://api.scryfall.com')) return { ok: true, status: 204, headers: { get: () => '' } };
    const p = decodeURIComponent(u.slice(24)); asked.push(p);
    const one = /^\/cards\/(\w+)\/(\w+)$/.exec(p), list = /^\/cards\/search\?.*q=!"(.+)" set:(\w+)$/.exec(p), named = /exact=(.+)$/.exec(p);
    const j = one ? cards.find(c => c.set === one[1] && c.collector_number === one[2]) : list ? { data: cards.filter(c => c.name === list[1] && c.set === list[2]) } : named && { name: named[1], lang: 'en', image_uris: { normal: `https://pics/named/${named[1]}` } };
    return j && (!j.data || j.data.length) ? { ok: true, status: 200, json: async () => j } : { ok: false, status: 404 };
  });
  put('Image', class { set src(v) { queueMicrotask(() => this.onerror()); } });
  put('location', { protocol: 'http:', origin: 'http://localhost', href: 'http://localhost/' });
  try {
    const { imageUrl } = await page('table/images.js'), pic = (name, set, collectorNumber, melded = true) => { asked.length = 0; return imageUrl({ name, set: set.toUpperCase(), collectorNumber, art: 1, ...(melded ? { melded } : {}) }); };
    for (const [v, r] of [['211', '99b'], ['392', '381b'], ['475', '446b'], ['537', '526b'], ['99', '99b']]) eq(`Ragnarok from FIN ${v}`, await pic(R, 'fin', v), `https://pics/fin/${r}`);
    for (const [set, a, , b, whole] of PAIRS) eq(whole, await pic(whole, set, a), `https://pics/${set}/${b}`);
    eq('the half itself keeps its own picture', [await pic(V, 'fin', '211', false), asked.length], ['https://pics/fin/211', 1]);
    // Scryfall has no such version in that set: by its name, never the half
    cards.splice(0, cards.length, ...cards.filter(c => !(c.set === 'bro' && c.name === 'Urza, Planeswalker')));
    eq('no version in that set: by name', await imageUrl({ name: 'Urza, Planeswalker', set: 'BRO', collectorNumber: '225', art: 2, melded: true }), 'https://pics/named/Urza, Planeswalker');
  } finally { for (const k in was) if (was[k]) Object.defineProperty(globalThis, k, was[k]); else delete globalThis[k]; }
};
