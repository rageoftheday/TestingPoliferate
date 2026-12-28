// 0.3.6: thousands of the same trigger and token come short ({id, same, src}; StackPack.packCards) and read back whole
export default async ({ eq, page }) => {
  const { unpackStack } = await page('table/util.js');
  const s = unpackStack({ stack: [{ id: 9, text: 'a', source: { id: 3, name: 'Scute Swarm' } }, { id: 8, same: 9, src: 4 }, { id: 7, same: 9 }],
    players: [{ name: 'You', battlefield: [{ id: 3, name: 'Scute Swarm', counters: { P1P1: 1 } }, { id: 4, same: 3 }, { id: 5, name: 'Forest' }] }, { name: 'Bob' }] });
  eq('the stack', s.stack.map(i => [i.id, i.text, i.source.id, i.source.name]), [[9, 'a', 3, 'Scute Swarm'], [8, 'a', 4, 'Scute Swarm'], [7, 'a', 3, 'Scute Swarm']]);
  eq('the battlefield', s.players[0].battlefield.map(c => [c.id, c.name]), [[3, 'Scute Swarm'], [4, 'Scute Swarm'], [5, 'Forest']]);
  eq('each its own', s.players[0].battlefield[0].counters !== s.players[0].battlefield[1].counters, true);
};
