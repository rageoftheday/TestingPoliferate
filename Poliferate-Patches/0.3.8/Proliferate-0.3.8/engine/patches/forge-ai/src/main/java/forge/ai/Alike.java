package forge.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.keyword.KeywordInterface;

/**
 * Proliferate (fb-0331: 1,000 Squirrels, the AI thought for more than half a minute each turn): creatures that are the same to combat, so
 * that a pile of tokens is thought about once and not once for each token. Used only when there are {@link #MANY} creatures or more on a
 * side: smaller boards are played exactly as before.
 */
public final class Alike {
    private Alike() {
    }

    /** Answers of this thought about one of a kind, for all of them; only on a big board. */
    private static final ThreadLocal<Map<String, Object>> ANSWERS = new ThreadLocal<>();

    @SuppressWarnings("unchecked")
    public static <T> T answer(final String question, final Card c, final java.util.function.Supplier<T> ask) {
        final Map<String, Object> answers = ANSWERS.get();
        final String kind = answers == null || !c.getGame().isBigThought() ? null : kind(c);
        if (kind == null) {
            return ask.get();
        }
        final String key = question + '/' + kind;
        Object known = answers.get(key);
        if (known == null) {
            known = ask.get();
            answers.put(key, known);
        }
        return (T) known;
    }

    /** From how many creatures on it is worth it. */
    public static final int MANY = 30;

    /** What {@link #kind} said in this thought; "" = like no other. */
    private static final ThreadLocal<Map<Card, String>> SCOPE = new ThreadLocal<>();

    /** One thought of the AI, during which no creature changes. Inside another one it is part of that. */
    public static final class Scope implements AutoCloseable {
        private final boolean outer, first;

        private Scope() {
            first = Game.beginThought();
            outer = SCOPE.get() == null;
            if (outer) {
                SCOPE.set(new IdentityHashMap<>());
                ANSWERS.set(new HashMap<>());
            }
        }

        @Override
        public void close() {
            if (outer) {
                SCOPE.remove();
                ANSWERS.remove();
            }
            if (first) {
                Game.endThought();
            }
        }
    }

    public static Scope scope() {
        return new Scope();
    }

    /** The same text for creatures that are the same in combat; null for one that is like no other. */
    public static String kind(final Card c) {
        final Map<Card, String> known = SCOPE.get();
        if (known == null) {
            return text(c);
        }
        String k = known.get(c);
        if (k == null) {
            k = text(c);
            known.put(c, k == null ? "" : k.intern());
            return k;
        }
        return k.isEmpty() ? null : k;
    }

    private static String text(final Card c) {
        if (c.hasCardAttachments() || c.isCommander() || c.isFaceDown() || c.isPhasedOut() || c.isPaired() || c.canBlockAny() || c.canBlockAdditional() > 0
                || !c.getMustBlockCards().isEmpty() || c.isGoaded() || c.isExertedBy(c.getController())) {
            return null;
        }
        final List<String> words = new ArrayList<>();
        for (final KeywordInterface k : c.getKeywords()) {
            words.add(k.getOriginal());
        }
        Collections.sort(words);
        return c.getName() + '|' + c.isToken() + '|' + c.getController().getId() + '|' + c.getOwner().getId() + '|' + c.getNetPower() + '|' + c.getNetToughness() + '|'
                + c.getNetCombatDamage() + '|' + c.getDamage() + '|' + c.isTapped() + '|' + c.isSick() + '|' + c.getCounters() + '|' + words + '|' + c.getType() + '|'
                + c.getSVar("MustAttack") + '|' + c.getSVar("SacMe") + '|' + c.hasSVar("EndOfTurnLeavePlay");
    }

    /** Whether a list is long enough to be looked at by kinds. */
    public static boolean many(final Iterable<?> list) {
        if (list instanceof java.util.Collection<?> c) {
            return c.size() >= MANY;
        }
        int n = 0;
        for (final Object ignored : list) {
            if (++n >= MANY) {
                return true;
            }
        }
        return false;
    }

    /** The list with no more than so many of each kind, in the same order; the list itself when it is short. */
    public static List<Card> some(final Iterable<Card> list, final int ofEach) {
        final List<Card> out = new ArrayList<>();
        final Map<String, Integer> had = many(list) ? new HashMap<>() : null;
        for (final Card c : list) {
            final String k = had == null ? null : kind(c);
            if (k == null || had.merge(k, 1, Integer::sum) <= ofEach) {
                out.add(c);
            }
        }
        return out;
    }
}
