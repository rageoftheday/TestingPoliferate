#!/usr/bin/env python3
"""Use an upper bound for Garruk's resolution-only draw count in Phase 3 preview."""
from pathlib import Path
import argparse

SOURCE = Path("forge-ai/src/main/java/forge/ai/ability/DrawAi.java")
ANCHORS = [
    ('''            final int numCards = sa.hasParam("NumCards")
                    ? AbilityUtils.calculateAmount(sa.getHostCard(), sa.getParam("NumCards"), sa) : 1;
            return forge.ai.simulation.DoomsdayPile.drawsThroughPile(ai, numCards);
''', '''            final int numCards = previewDrawCount(ai, sa);
            return forge.ai.simulation.DoomsdayPile.drawsThroughPile(ai, numCards);
'''),
    ('''        int numCards = 1;
        if (sa.hasParam("NumCards")) {
            numCards = AbilityUtils.calculateAmount(source, sa.getParam("NumCards"), sa);
        }
''', '''        int numCards = previewDrawCount(ai, sa);
'''),
    ('''    private boolean targetAI(final Player ai, final SpellAbility sa, final boolean mandatory) {
''', '''    // Garruk's StoreSVar initializes X during resolution, after opponents
    // discard. Do not read a missing or stale X or inspect hidden hand contents.
    // The maximum draw is one per opponent; use that bound for library safety.
    private static int previewDrawCount(final Player ai, final SpellAbility sa) {
        if (SmartAi.on(ai, SmartAi.PHASE3)
                && sa.getParent() != null
                && sa.getApi() == ApiType.Draw
                && sa.getRootAbility().getApi() == ApiType.Discard
                && "Garruk, Veiled Butcher".equals(sa.getHostCard().getName())
                && "X".equals(sa.getParam("NumCards"))) {
            return ai.getOpponents().size();
        }
        return sa.hasParam("NumCards")
                ? AbilityUtils.calculateAmount(sa.getHostCard(), sa.getParam("NumCards"), sa) : 1;
    }

    private boolean targetAI(final Player ai, final SpellAbility sa, final boolean mandatory) {
''')
]

def patch(root: Path, check=False):
    file = root / SOURCE
    data = file.read_text(encoding="utf-8")
    if all(after in data for before, after in ANCHORS):
        return "already applied"
    if check or any(data.count(before) != 1 or after in data for before, after in ANCHORS):
        raise RuntimeError("Unexpected DrawAi source or incomplete patch; refusing")
    for before, after in ANCHORS:
        data = data.replace(before, after, 1)
    file.write_text(data, encoding="utf-8")
    return "applied"

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    print(patch(args.forge_root, args.check))
