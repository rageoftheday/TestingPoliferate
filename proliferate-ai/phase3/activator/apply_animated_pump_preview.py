#!/usr/bin/env python3
"""Keep live creature types in speculative pump previews and restore the unskipped regression."""
import argparse
from pathlib import Path

PATCHES = (
    (Path("forge-ai/src/main/java/forge/ai/ComputerUtilCard.java"), (('''        Card pumped = new CardCopyService(c).copyCard(false);
        pumped.setSickness(c.hasSickness());''', '''        Card pumped = new CardCopyService(c).copyCard(false);
        // A combat forecast is not a rules-level copy effect. An animated permanent
        // must retain its current creature type in this temporary preview; the
        // printed card copy alone loses the animation and breaks combat evaluation.
        if (c.isCreature() && !pumped.isCreature()) {
            pumped.setType(new CardType(c.getType()));
        }
        pumped.setSickness(c.hasSickness());'''),)),
    (Path("forge-gui-desktop/src/test/java/forge/ai/FlatMonteCarloCombatTrickTest.java"), (('''    public void pumpAnAnimatedManlandThatIsBlocked(final boolean flatMc) {
        if (!flatMc) {
            throw new org.testng.SkipException("PumpAi never targets an animated land: not part of the FlatMC fixes, FlatMC is asserted");
        }
        setUp(flatMc);
        ready("Forest", ai);
        addCardToZone("Giant Growth", ai, ZoneType.Hand);
        final Card vault = ready("Mutavault", ai);''', '''    public void pumpAnAnimatedManlandThatIsBlocked(final boolean flatMc) {
        setUp(flatMc);
        ready("Forest", ai);
        final Card growth = addCardToZone("Giant Growth", ai, ZoneType.Hand);
        final Card vault = ready("Mutavault", ai);'''),
                        ('''        AssertJUnit.assertTrue("setup: Mutavault is a creature", vault.isCreature());
        aiAttack(vault, ready("Grizzly Bears", opp));
        assertCasts("animated manland blocked by a 2/2", flatMc, "Giant Growth", vault);''', '''        AssertJUnit.assertTrue("setup: Mutavault is a creature", vault.isCreature());
        final SpellAbility spell = growth.getFirstSpellAbility();
        spell.setActivatingPlayer(ai);
        final Card preview = ComputerUtilCard.getPumpedCreature(ai, spell, vault, 3, 3, List.of());
        AssertJUnit.assertTrue("pump preview preserves live animated creature type", preview.isCreature());
        AssertJUnit.assertTrue("pump preview preserves live land type", preview.isLand());
        AssertJUnit.assertEquals("temporary preview power", 5, preview.getNetPower());
        AssertJUnit.assertEquals("temporary preview toughness", 5, preview.getNetToughness());
        AssertJUnit.assertEquals("the original land remains unpumped", 2, vault.getNetPower());
        aiAttack(vault, ready("Grizzly Bears", opp));
        assertCasts("animated manland blocked by a 2/2", flatMc, "Giant Growth", vault);'''))),
)

def patch(root: Path, check=False):
    pending = []
    for relative, replacements in PATCHES:
        file = root / relative
        data = file.read_text(encoding="utf-8")
        updated = data
        for before, after in replacements:
            if updated.count(after) == 1:
                continue
            if check or after in updated or updated.count(before) != 1:
                raise RuntimeError(f"Unexpected animated-pump source {relative}; refusing to patch")
            updated = updated.replace(before, after, 1)
        if updated != data:
            pending.append((file, updated))
    for file, updated in pending:
        file.write_text(updated, encoding="utf-8")
    return "applied" if pending else "already applied"

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    print(patch(args.forge_root, args.check))
