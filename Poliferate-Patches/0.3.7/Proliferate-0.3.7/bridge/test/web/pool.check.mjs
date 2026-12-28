// fb-0247, fb-0257: your floating mana is one symbol for each colour with its count
export default async ({ eq, page }) => {
  const { poolHtml } = await page('table/util.js');
  const words = p => poolHtml(p).replace(/<[^>]*>/g, ' ').replace(/\s+/g, ' ').trim(), pips = p => (poolHtml(p).match(/tw-pip-pop/g) || []).length;
  eq('no mana: nothing', [poolHtml({}), poolHtml(null), poolHtml({ R: 0 })], ['', '', '']);
  eq('one of a colour: no count', words({ G: 1 }), 'G');
  eq('two of a colour: counted, not repeated', [words({ R: 2, C: 1 }), pips({ R: 2, C: 1 })], ['R \u00d72 C', 2]);
  eq('eighteen', [words({ B: 18, R: 4 }), pips({ B: 18, R: 4 })], ['B \u00d718 R \u00d74', 2]);
  eq('a loop\'s mana stays short, the exact number is in the hint', [words({ R: 531441 }), poolHtml({ R: 531441 }).includes('title="531,441 floating"')], ['R \u00d7531K', true]);
};
