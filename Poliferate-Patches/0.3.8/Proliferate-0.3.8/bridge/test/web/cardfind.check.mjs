// My Collection: filters as a view, its chips, what is kept for the next visit, the rows of a grouped list, what a move of many cards sends
export default async ({ eq, page }) => {
  const c = await page('common/cardfind.js');
  const sorted = o => ({ ...o, f: Object.entries(o.f).sort((a, b) => a[0] < b[0] ? -1 : 1) }), v = c.newView();
  c.toggleColor(v.f, 'G'); c.toggleColor(v.f, 'W'); v.f.exact = true;
  c.toggle(v.f, 'types', 'Creature'); c.toggle(v.f, 'mv', '7'); c.toggle(v.f, 'mv', '2'); c.toggle(v.f, 'sets', 'CMR');
  Object.assign(v.f, { lead: true, from: 5, copies: 5, foil: true });
  v.place = 'binder:Trade'; v.group = 'set'; v.dir = 'back'; v.q = 'sol';
  eq('one chip a filter, in words', c.chips(v, () => 'Commander Legends', () => 'Trade').map(x => x.text), ['Trade', 'Commanders', 'Exactly White, Green', 'Creature', 'Mana value 2, 7+', 'Commander Legends', '$5 or more', 'More than four copies', 'Foil']);
  eq('behind "More filters"', c.hiddenFilters(v), 7);
  eq('kept for the next visit, not the search', sorted(c.readView(c.saveView(v))), sorted({ ...v, q: '' }));
  eq('what goes out', Object.fromEntries(new URLSearchParams(c.askFor(v, 200, 100).split('?')[1])), { q: 'sol', place: 'binder:Trade', sort: 'name', offset: '200', limit: '100', dir: 'back', group: 'set', f: JSON.stringify(v.f) });
  for (const { key } of c.chips(v)) c.drop(v, key);
  eq('every chip off: nothing is left', [v.f, v.place], [{}, '']);
  eq('colorless and a color exclude each other', [c.toggleColor({ colors: 'W', exact: true }, ''), c.toggleColor({ colors: '' }, 'R'), c.toggleColor({ colors: 'R', exact: true }, 'R')], [{ colors: '' }, { colors: 'R' }, {}]);
  eq('rubbish or a newer version\'s view', [c.readView('{'), c.readView('{"sort":"smell","group":7,"f":{"types":"x","colors":"Z","copies":3,"from":-1}}')], [c.newView(), c.newView()]);

  const g = [{ key: 'a', names: 3 }, { key: 'b', names: 2 }, { key: 'c', names: 1 }];
  let r = c.rowsOf(g, new Set(['b']), 6);
  eq('headers, a closed group', [r.count, [0, 1, 3, 4, 5, 6].map(i => { const x = r.at(i); return x.row ?? x.group.key + (x.closed ? '-' : ''); })], [7, ['a', 0, 2, 'b-', 'c', 5]]);
  eq('where a card stands', [0, 2, 3, 5].map(r.lineOf), [1, 3, -1, 6]);
  r = c.rowsOf(null, new Set(), 9);
  eq('no groups', [r.count, r.at(4), r.lineOf(4)], [9, { row: 4 }, 4]);
  eq('many groups start closed', [c.startsClosed(g).size, c.startsClosed(Array.from({ length: 13 }, (_, i) => ({ key: '' + i }))).size], [0, 13]);

  const a = c.newView(), b = { ...c.newView(), place: 'binder:Rares', f: { foil: true, types: ['Land'] } };
  eq('chosen in two views: each card goes with the copies that were shown', c.parts(new Map([['A', c.scope(a)], ['B', c.scope(b)], ['C', c.scope(a)]])), [{ names: ['A', 'C'], place: '', f: {} }, { names: ['B'], place: 'binder:Rares', f: { foil: true } }]);
};
