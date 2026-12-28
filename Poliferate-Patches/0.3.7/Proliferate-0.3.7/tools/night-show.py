"""One stretch of a night game, short: python tools/night-show.py <folder> <game> <first turn> <last turn> [word to look for]"""
import json, sys, os
D, g, a, b = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); word = sys.argv[5] if len(sys.argv) > 5 else ''
P = {'COMBAT_BEGIN': 'CB', 'COMBAT_DECLARE_ATTACKERS': 'CA', 'COMBAT_DECLARE_BLOCKERS': 'BL', 'COMBAT_DAMAGE': 'DM', 'END_OF_TURN': 'END'}
for l in open(os.path.join(D, f'g{g}.jsonl'), encoding='utf-8'):
    e = json.loads(l); k = e['e']
    if k == 'start': print(e['kind'], e['style'], 'STRONG' if e['strong'] else '', e['decks']); continue
    if not (a <= e.get('t', -1) <= b): continue
    ph = P.get(e['ph'], e['ph']); s = ''
    cr = lambda x: f"{x['c']} {x['p']}/{x['d']}"
    if k == 'turn': s = '--- ' + e['ap'] + ' | ' + ' | '.join(f"{x['n']} life {x['life']} hand {x['hand']} lands {x['lands']} cr {x['cr']}({x['untapped']} up) pow {x['pow']} board {x['board']}" for x in e['pl'])
    elif k == 'cast': s = f"{e['p']} {e['k']} {e['c']}: {e['text'][:110]}" + (' TG ' + ', '.join((t.get('c') or t.get('pl') or t.get('sa', '')) + '@' + str(t.get('own', '')) for t in e['tg']) if e.get('tg') else '')
    elif k == 'res' and (e.get('fizzled') or e.get('dv')): s = f"   -> {e['c']}" + (' FIZZLED' if e.get('fizzled') else '') + f" {e.get('dv', '')}"
    elif k == 'att': s = f"{e['p']} ATTACKS " + ', '.join(cr(x) + '>' + x['at'] + ('!' if x.get('must') else '') for x in e['a']) + ' | home ' + ', '.join(e['home'])
    elif k == 'blk': s = f"{e['p']} (life {e['life']}) BLOCKS " + '; '.join(f"{cr(x)}{' dies' if x['dies'] else ''} by " + '+'.join(cr(y) + (' dies' if y['dies'] else '') for y in x['by']) for x in e['b']) + f" | through {e['through']}, with idle {len(e['idle'])}: {e['could']}"
    elif k == 'life': s = f"   {e['p']} {e['from']}->{e['to']}"
    elif k == 'z' and e['from'] == 'Battlefield': s = f"   gone {e['c']} ({e.get('ctl')}) to {e['to']}"
    elif k == 'lethal': s = f"LETHAL for {e['p']} on {e['on']}: {e['sure']} of {e['life']}"
    elif k == 'eot': s = f"END mana {e['mana']} idle {e['idle']}"
    elif k == 'err' and 'findByView' not in e['text']: s = 'ERR ' + e['text'][:300]
    if s and word in s: print(f"t{e['t']} {ph}: {s}"[:420])
