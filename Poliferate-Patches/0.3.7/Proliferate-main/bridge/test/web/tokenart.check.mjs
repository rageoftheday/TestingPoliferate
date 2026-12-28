// Owner's Urza game, Dec 24 2026: Wurmcoil Engine's two tokens had no picture: Scryfall files them as plain "Wurm"
export default async ({ eq, page }) => {
  const { tokenMatches } = await page('table/images.js');
  const wurm = (tokenText, tokenPT = '3/3') => ({ name: 'Phyrexian Wurm Token', token: true, colors: [], tokenPT, tokenText });
  const print = (name, oracle_text, power = '3', toughness = '3', colors = []) => ({ name, oracle_text, power, toughness, colors, lang: 'en', layout: 'token', type_line: 'Token Artifact Creature \u2014 Wurm' });
  eq('the deathtouch Wurm', tokenMatches(print('Wurm', 'Deathtouch'), wurm('Deathtouch')), true);
  eq('the lifelink Wurm', tokenMatches(print('Wurm', 'Lifelink'), wurm('Lifelink')), true);
  eq('not the other one', tokenMatches(print('Wurm', 'Lifelink'), wurm('Deathtouch')), false);
  eq('not a green 6/6 Wurm', tokenMatches(print('Wurm', '', '6', '6', ['G']), wurm('Deathtouch')), false);
  eq('the newer small one by its full name', tokenMatches(print('Phyrexian Wurm', 'Deathtouch', '1', '2', ['B']), { ...wurm('Deathtouch', '1/2'), colors: ['B'] }), true);
  eq('a plain Wurm never takes a Phyrexian print', tokenMatches(print('Phyrexian Wurm', 'Deathtouch'), { ...wurm('Deathtouch'), name: 'Wurm Token' }), false);
  // a legendary token's print says so in its text, Forge in its type line
  const tuktuk = { name: 'Tuktuk the Returned', token: true, colors: [], tokenPT: '5/5', tokenText: '' }, says = 'Tuktuk the Returned is legendary.';
  eq('Tuktuk the Returned', tokenMatches(print('Tuktuk the Returned', says, '5', '5'), tuktuk), true);
  eq('with a rule besides', [tokenMatches(print('Tuktuk the Returned', says + '\nFlying', '5', '5'), tuktuk), tokenMatches(print('Tuktuk the Returned', says + '\nFlying', '5', '5'), { ...tuktuk, tokenText: 'Flying' })], [false, true]);
};
