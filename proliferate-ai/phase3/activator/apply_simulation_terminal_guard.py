#!/usr/bin/env python3
"""Stop simulation turn advancement when stack resolution ends the game."""
import argparse
from pathlib import Path

RELATIVE = Path("forge-game/src/main/java/forge/game/phase/PhaseHandler.java")
METHOD = "    public final boolean devAdvanceThroughTurnEnd(PhaseType targetPhase, Runnable resolver) {"
NEXT = "    public final boolean devAdvanceToPhase(PhaseType targetPhase, Runnable resolver) {"
BEFORE_END = """            if (resolver != null) {
                resolver.run();
            }
            onPhaseEnd();"""
AFTER_END = """            }
            advanceToNextPhase();
            onPhaseBegin();"""
PRE_GUARD = """            if (resolver != null) {
                resolver.run();
            }
            // A resolver can end the game while other objects remain on the stack.
            // Do not end another phase in a terminal simulation.
            if (game.isGameOver()) {
                return false;
            }
            onPhaseEnd();"""
POST_GUARD = """            }
            if (game.isGameOver()) {
                return false;
            }
            advanceToNextPhase();
            onPhaseBegin();"""

def patch(source):
    if source.count(METHOD) != 1 or source.count(NEXT) != 1:
        raise ValueError("Pinned simulation method signatures differ")
    start = source.index(METHOD)
    end = source.index(NEXT, start)
    body = source[start:end]
    if PRE_GUARD in body and POST_GUARD in body:
        return source
    if body.count(BEFORE_END) != 1 or body.count(AFTER_END) != 1:
        raise ValueError("Pinned simulation turn boundaries differ")
    body = body.replace(BEFORE_END, PRE_GUARD).replace(AFTER_END, POST_GUARD)
    return source[:start] + body + source[end:]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    path = args.forge_root / RELATIVE
    original = path.read_text(encoding="utf-8")
    updated = patch(original)
    if args.check and original != updated:
        raise SystemExit("Simulation terminal guard has not been applied")
    if original != updated:
        path.write_text(updated, encoding="utf-8")
    print("Simulation terminal guard verified:", path)

if __name__ == "__main__":
    main()
