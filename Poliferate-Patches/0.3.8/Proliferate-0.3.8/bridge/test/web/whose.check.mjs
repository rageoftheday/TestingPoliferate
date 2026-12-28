// fb-0356 (Sink into Stupor, a Fog Bank token on every side): a window that lets you choose among permanents of several players says whose each one is
import { withDialogs } from './dialogstand.mjs';
export default async ({ eq, page }) => {
  await withDialogs(page, ({ open, ask }) => {
    const fog = (id, controller, more) => ({ id, name: 'Fog Bank', types: ['Creature'], token: true, controller, power: 0, toughness: 2, tapped: false, ...more });
    const whose = d => open(d).tiles.map(t => t.kids.filter(k => k.cls.has('tw-tile-whose')).map(k => k.textContent).join('|'));
    const PROMPT = 'Sink into Stupor - Return target spell or nonland permanent an opponent controls to its owner’s hand.';
    eq('three players, one token each', whose(ask(PROMPT, [fog(1, 'Ashling'), fog(2, 'Brannoc'), fog(3, 'Corvina')])), ['Ashling’s', 'Brannoc’s', 'Corvina’s']);
    eq('yours says so', whose(ask('Choose a creature', [fog(1, 'You'), fog(2, 'Brannoc')])), ['Yours', 'Brannoc’s']);
    eq('a name is text, never HTML', open(ask('Choose a creature', [fog(1, '<b>x</b>'), fog(2, 'Brannoc')])).tiles[0].kids.find(k => k.cls.has('tw-tile-whose'))?.innerHTML, '&lt;b&gt;x&lt;/b&gt;’s');
    eq('all of one player: nothing to say', whose(ask('Select a creature to sacrifice', [fog(1, 'You'), fog(2, 'You')])), ['', '']);
    eq('cards that are not in play say nothing', whose(ask('Choose a card', [{ id: 1, name: 'Opt', controller: 'You', types: ['Instant'] }, { id: 2, name: 'Opt', controller: 'Brannoc', types: ['Instant'] }])), ['', '']);
  });
};
