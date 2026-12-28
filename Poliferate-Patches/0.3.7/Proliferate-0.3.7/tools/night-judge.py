"""Finds what the AI did wrong in the games of bridge/test NightGames. No AI needed.
  python tools/night-judge.py <folder> [kind]     one page: every kind counted, with its best example (game, turn, card)
                                                  with a kind: all its flags, one line each
Every flag is a suspicion: look the turn up in g<n>.log before changing anything."""
import json, sys, glob, os, re, collections
D = sys.argv[1]; ONLY = sys.argv[2] if len(sys.argv) > 2 else None
flags = []          # kind, weight, game, turn, player, card, text
idleCards = collections.Counter(); trig = {}; act = {}; ends = []; perGame = {}
HARM = {'Destroy', 'DealDamage', 'Sacrifice', 'Fight', 'EachDamage', 'DamageAll'}
nm = lambda c: c.rsplit('#', 1)[0]
def num(x):
    try: return int(str(x).replace('+', ''))
    except ValueError: return None
for f in sorted(glob.glob(os.path.join(D, 'g*.jsonl')), key=lambda f: int(re.search(r'g(\d+)\.jsonl$', f)[1])):
    ev = [json.loads(l) for l in open(f, encoding='utf-8', errors='replace') if l.startswith('{') and l.rstrip().endswith('}')]
    if not ev or ev[-1]['e'] != 'end': continue
    G = ev[0]['game']; end = ev[-1]; ends.append((ev[0], end))
    def flag(kind, w, e, p, card, text): flags.append((kind, w, G, e.get('t', 0), p, card, text))
    if 'exception' in end: flag('crash', 1000, end, '', end['exception'].split('\n')[0][:120], end['exception'][:300].replace('\n', ' '))
    if end.get('timedOut'): flag('time limit', 60, {'t': end.get('turns', 0)}, '', '', f"stopped after {end['ms'] // 1000} s")
    if end.get('turnCapReached'): flag('turn limit', 50, {'t': end.get('turns', 0)}, '', '', '')
    if end.get('stoppedBy'): flag('stopped', 500, {'t': end.get('turns', 0)}, '', '', str(end['stoppedBy']))
    lastAtt = {}; idle = {}; noLand = {}; combat = None; sureKill = {}; counts = {}; life = {}; lastBlk = {}
    stackWho = {}
    for i, e in enumerate(ev):
        k = e['e']
        if k == 'err':
            tx = e['text']
            if re.search('findByView|not found in any zone|confirmAction', tx): continue
            if re.search(r'Exception|Error|at forge\.|SVar|not found|unimplemented|Unknown', tx) :
                m = re.search(r'[\w.]*(?:Exception|Error)[^\n]*|[^\n]*(?:SVar|not found|Unknown)[^\n]*', tx)
                flag('engine error', 300, e, e['ap'], (m[0] if m else tx.split('\n')[0])[:110].strip(), tx[:600].replace('\n', ' | '))
            elif 'imeout' in tx or 'too long' in tx: flag('AI thought too long', 30, e, e['ap'], '', tx[:200].replace('\n', ' '))
        elif k == 'slow' and e['ms'] > 5000: flag('slow', e['ms'] / 1000, e, e['ap'], '', f"{e['ms'] / 1000:.0f} s after {e['after']}")
        elif k == 'turn':
            for (p, on), l in sureKill.items():
                if any(x['n'] == on for x in e['pl']) and len(e['pl']) == l.get('alive', len(e['pl'])):   # not when it killed somebody else
                    sent = l.get('sent')
                    flag('lethal missed', 100 + l['sure'] - l['life'], l, p, on, f"{l['sure']} damage was sure against {l['life']} life ({l['attackers']} attackers, {l['blockers']} creatures there); sent {sent or 'nobody'}")
            sureKill = {}; counts = {}; life = {x['n']: x['life'] for x in e['pl']}
        elif k == 'lethal': sureKill[(e['p'], e['on'])] = e; e['alive'] = len(life)
        elif k == 'life':
            life[e['p']] = e['to']
        elif k == 'cast':
            card = nm(e['c']); own = e['p']
            if e['k'] != 'trig':
                c = counts[(own, e['c'], e['api'])] = counts.get((own, e['c'], e['api']), 0) + 1
                if e['k'] == 'act' and e['ph'] in ('UPKEEP', 'DRAW') and own == e['ap'] and e.get('cost', 0) > 0 and card != 'Skyscribing': flag('mana spent in its own upkeep', 10 * e['cost'], e, own, card, e['text'])
                if c == 8: flag('same ability 8 times a turn', 40, e, own, card, e['text'])
            res = next((x for x in ev[i + 1:i + 60] if x['e'] == 'res' and x['c'] == e['c'] and x['k'] == e['k']), None)
            e['resolved'] = res
            for t in e.get('tg', []):
                api = t['api']; a, d = num(t.get('NumAtt')), num(t.get('NumDef'))
                mine = t.get('own', t.get('pl')) == own
                val = t.get('v', 100 + 30 * t.get('cmc', 0)); what = nm(t.get('c', t.get('sa', t.get('pl', ''))))
                neg = (a is not None and a < 0) or (d is not None and d < 0) or str(t.get('NumAtt', '')).startswith('-') or str(t.get('NumDef', '')).startswith('-')
                harm = api in HARM or (api == 'ChangeZone' and t.get('zone') == 'Battlefield' and t.get('Destination') in ('Exile', 'Graveyard', 'Hand', 'Library')) or (api == 'Pump' and neg) or (api == 'PutCounter' and 'M1M1' in t.get('CounterType', '')) or (api == 'Counter')
                help_ = (api == 'Pump' and not neg and ((a or 0) > 0 or (d or 0) > 0 or t.get('KW'))) or (api == 'PutCounter' and t.get('CounterType') == 'P1P1') or (api == 'Attach' and t.get('attachLogic') in ('Pump',)) or api in ('Regenerate', 'Untap')
                if api == 'Untap' : help_ = False
                forced = e['k'] == 'trig'
                if harm and mine and re.search(r'onto the battlefield|[Rr]eturn', e['text']): harm = False   # it comes back
                if harm and mine and card not in ('Proteus Staff', 'Jace, Multiverse Architect'): flag('harms its own' + (' (trigger)' if forced else ''), val / 10 + (0 if forced else 15), e, own, card, f"{api} at its own {what} (value {val}): {e['text']}")
                if help_ and not mine and not (forced and api == 'Pump') and 'IsCurse' not in t: flag('helps a rival' + (' (trigger)' if forced else ''), 25, e, own, card, f"{api} at {t.get('own')}'s {what}: {e['text']}")
                if api == 'Attach' and t.get('attachLogic') == 'Curse' and mine: flag('harms its own', 30, e, own, card, f"curse aura on its own {what}")
                if api == 'Counter' and not mine and t.get('cmc', 9) <= 1 and e['k'] == 'spell': flag('counterspell on a tiny spell', 20, e, own, card, f"at {what} (mana value {t.get('cmc')})")
        elif k == 'res':
            card = nm(e['c']); own = e['p']; dv = e.get('dv', {})
            if e.get('fizzled'):
                if e['k'] != 'trig': flag('fizzled', 5, e, own, card, e.get('text', ''))
            elif e['k'] == 'trig':
                q = trig.setdefault((card, e['api']), [0, 0, G, e['t'], e.get('text', ''), False]); q[0] += 1
                if not e['fx'] and not dv and not (e['st'] and 'Pump' in e['api']) and not re.search('Goad|Monarch|Effect|Counter|Delayed|Protect', e['api']): q[1] += 1; q[2:5] = [G, e['t'], e.get('text', '')]; q[5] = q[5] or e.get('opt', False)
            elif e['k'] == 'act':
                q = act.setdefault((card, e['api']), [0, 0, G, e['t'], e.get('text', '')]); q[0] += 1
                if not e['fx'] and not dv and e['st'] <= 1 and not re.search('Goad|Effect|Protect|Pump', e['api']): q[1] += 1; q[2:5] = [G, e['t'], e.get('text', '')]
            elif not e['fx'] and not dv and e['st'] <= 1 and not re.search('Goad|Effect|Counter|Delayed|Pump|Copy', e['api']): flag('spell did nothing', 25, e, own, card, e.get('text', ''))
            d = {p: [int(x) for x in v.split(',')] for p, v in dv.items()}
            if e['k'] != 'trig' and own in d and d[own][1] < -150 and re.search('All|Each|Repeat', e['api']):
                rival = min([v[1] for p, v in d.items() if p != own] or [0])
                if d[own][1] < rival: flag('wipe hurt itself most', -(d[own][1] - rival) / 10, e, own, card, f"own board {d[own][1]}, worst rival {rival}")
            dead = [p for p, v in d.items() if v[3] <= 0 and v[0] < 0]
            for c in e.get('could', []):
                p, cc = c.split(':', 1); v = d.get(p, [0, 0, 0, 1, 0])
                if v[3] <= 0 and v[0] < 0: flag('counterspell held while dying', 200, e, p, nm(cc), f"{card} killed it")
                elif v[1] < -300: flag('counterspell held', -v[1] / 10, e, p, nm(cc), f"{card} (mana value {e.get('cmc')}) cost it {-v[1]} of {v[4]} board")
            if own in d and d[own][3] <= 0 and d[own][0] < 0: flag('killed itself', 150, e, own, card, f"life {d[own][3]} ({d[own][0]})")
        elif k == 'att':
            combat = {'e': e, 'dead': {}, 'dmg': 0}; lastAtt[e['p']] = e
            for (p, on), l in sureKill.items():
                l['sent'] = ', '.join(f"{sum(a['at'] == x for a in e['a'])} at {x}" for x in sorted({a['at'] for a in e['a']}))
            if not any(a['at'] in ('P1', 'P2', 'P3', 'P4') for a in e['a']): pass
            # what it lost and won by the end of the turn
            atk = {a['c']: a for a in e['a']}; lost = won = dealt = 0; deadNames = []; T = e['t']; bl = []; other = False
            for x in ev[i + 1:]:
                if x['e'] == 'turn' or (x['e'] == 'res' and x['ph'] not in ('COMBAT_DECLARE_ATTACKERS', 'COMBAT_DECLARE_BLOCKERS', 'COMBAT_FIRST_STRIKE_DAMAGE', 'COMBAT_DAMAGE', 'COMBAT_END')): break
                if x['e'] == 'cast' and x['p'] != e['p'] and x['k'] != 'trig': other = True
                if x['e'] == 'blk': bl += [b for y in x['b'] for b in y['by']]
                if x['e'] == 'z' and x['from'] == 'Battlefield' and x['to'] in ('Graveyard', 'Exile', 'Command', 'None', 'null'):
                    if x['c'] in atk: lost += atk[x['c']]['v'] * (.4 if atk[x['c']].get('tok') else 1); deadNames.append(nm(x['c']))
                    elif any(b['c'] == x['c'] for b in bl): won += next(b['v'] for b in bl if b['c'] == x['c'])
                if x['e'] == 'life' and x['p'] != e['p'] and x['to'] < x['from']: dealt += x['from'] - x['to']
            must = any(a.get('must') for a in e['a'])
            if lost > 0 and lost - won > 150 and dealt < 5 and not must and not other:
                flag('attack only lost creatures', (lost - won) / 10, e, e['p'], ', '.join(deadNames[:4]), f"sent {len(e['a'])}, lost {len(deadNames)} (value {lost:.0f}), killed value {won}, {dealt} damage")
        elif k == 'blk':
            p = e['p']; lastBlk[p] = e
            if e['through'] >= e['life'] > 0:   # enough came through: a fog, or something that keeps it alive
                for key in [x for x in sureKill if x[1] == p]: del sureKill[key]
            if e['through'] >= e['life'] > 0:
                if e['could'] < e['life']: flag('no block when dying', 180, e, p, ', '.join(map(nm, e['idle'][:4])), f"{e['through']} damage at {e['life']} life; with these blocking {e['could']}")
                a = lastAtt.get(p)
                if a and a['ap'] == p and 0 < e['t'] - a['t'] < 5:
                    tapped = [x for x in a['a'] if x.get('tap') and not x.get('must')]
                    hits = sorted((x['dmg'] for x in e['open']), reverse=True)
                    if tapped and sum(hits[len(tapped):]) < e['life']:
                        flag('attacked, then died on the swing back', 120, a, p, ', '.join(nm(x['c']) for x in tapped[:4]), f"sent {len(tapped)}, then {e['through']} damage at {e['life']} life in turn {e['t']}")
            for b in e['b']:
                if b['dies'] or not all(x['dies'] for x in b['by']): continue
                val = sum(x['v'] * (.4 if x.get('tok') else 1) for x in b['by'])
                after = e['life'] - e['through'] - b['dmg']
                if after >= 12 and val >= 120 and b['dmg'] < 8: flag('chump block without need', val / 10 + after, e, p, ', '.join(nm(x['c']) for x in b['by']), f"blocks {nm(b['c'])} ({b['p']}/{b['d']}) at {e['life']} life; {b['dmg']} damage would have come through")
        elif k == 'eot':
            p = e['ap']; now = {}
            for s in e['idle']:
                ty, rest = s.split(':', 1)
                if ty == 'L':
                    continue
                if e['mana'] <= 0: continue   # only a cheaper way to cast it
                n = rest.split('|')[0]; now[n] = (idle.get(n, (0,))[0] + 1, ty, rest)
                if now[n][0] == 3: idleCards[(nm(n), ty, rest.split('|')[-1])] += 1; flag('card kept 3 turns with mana (' + {'M': 'marked not for the AI', 'I': 'instant', 'C': 'creature', 'S': 'other'}[ty] + ')', {'C': 30, 'S': 15, 'M': 8, 'I': 3}[ty], e, p, nm(n), f"{e['mana']} mana left; {rest.split('|')[-1]}")
            for n in [n for n in idle if n.split('@')[0] and idle[n][3] == p and n not in now]: del idle[n]
            for n, v in now.items(): idle[n] = (*v, p)
            if any(s.startswith('L:') for s in e['idle']) and e['landsThisTurn'] == 0: flag('land in hand not played', 12, e, p, next(nm(s[2:]) for s in e['idle'] if s.startswith('L:')), '')
for (c, api), q in trig.items():
    if q[0] >= 2 and q[1] == q[0]: flags.append(('trigger never does anything', q[1] + (0 if not q[5] else 3), q[2], q[3], '', c, f"{q[1]} of {q[0]} resolved without effect{' (optional)' if q[5] else ''} [{api}]: {q[4]}"))
for (c, api), q in act.items():
    if q[1] >= 2 and q[1] / q[0] > .5: flags.append(('ability used for nothing', q[1], q[2], q[3], '', c, f"{q[1]} of {q[0]} without effect [{api}]: {q[4]}"))
if ONLY:
    for x in sorted((x for x in flags if x[0].startswith(ONLY)), key=lambda x: -x[1]): print(f"g{x[2]} t{x[3]} {x[4]} | {x[5]} | {x[6]}"[:300])
    sys.exit()
n = len(ends); ms = sum(e['ms'] - e.get('judgeMs', 0) for _, e in ends); turns = sum(e.get('turns', 0) for _, e in ends)
print(f"{n} games, {turns} turns, {ms / max(1, turns):.0f} ms a turn; no winner {sum(not e.get('winner') for _, e in ends)}; judge's own errors {sum(e.get('judgeErrors', 0) for _, e in ends)} {next((e['judgeError'] for _, e in ends if 'judgeError' in e), '')[:150]}")
by = collections.defaultdict(list)
for x in flags: by[x[0]].append(x)
for k, xs in sorted(by.items(), key=lambda kv: -sum(x[1] for x in kv[1])):
    b = max(xs, key=lambda x: x[1]); top = collections.Counter(x[5] for x in xs).most_common(3)
    print(f"{len(xs):4} {k}  | best: g{b[2]} t{b[3]} {b[4]} {b[5]}: {b[6]}"[:235])
    if len(xs) > 3 and top[0][1] > 1: print("       most: " + "; ".join(f"{c} x{m}" for c, m in top)[:160])
