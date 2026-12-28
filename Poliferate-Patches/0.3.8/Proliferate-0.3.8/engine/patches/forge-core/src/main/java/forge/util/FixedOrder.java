// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
package forge.util;

import com.google.common.collect.ListMultimap;
import com.google.common.collect.Multimap;
import com.google.common.collect.Multimaps;
import com.google.common.collect.Table;
import com.google.common.collect.Tables;

import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collector;
import java.util.stream.Collectors;

/** Sets and maps that keep the order things were put in, under the names the hash ones have (engine/FixedOrder.java puts them in their place). */
public final class FixedOrder {
    private FixedOrder() {}

    public static <E> LinkedHashSet<E> newHashSet() { return new LinkedHashSet<>(); }
    @SafeVarargs
    public static <E> LinkedHashSet<E> newHashSet(final E... all) { return new LinkedHashSet<>(Arrays.asList(all)); }
    public static <E> LinkedHashSet<E> newHashSet(final Iterable<? extends E> all) {
        if (all instanceof Collection) { return new LinkedHashSet<>((Collection<? extends E>) all); }
        return newHashSet(all.iterator());
    }
    public static <E> LinkedHashSet<E> newHashSet(final Iterator<? extends E> all) {
        final LinkedHashSet<E> s = new LinkedHashSet<>();
        all.forEachRemaining(s::add);
        return s;
    }

    /** For more than one thread; going through it needs no lock, as with the concurrent one (it is a copy). */
    public static <E> Set<E> newSharedSet() { return new java.util.concurrent.CopyOnWriteArraySet<>(); }

    public static <R, C, V> Table<R, C, V> newTable() { return Tables.newCustomTable(new LinkedHashMap<>(), LinkedHashMap::new); }

    public static <R, C, V> Table<R, C, V> newTable(final Table<? extends R, ? extends C, ? extends V> all) {
        final Table<R, C, V> t = newTable();
        t.putAll(all);
        return t;
    }

    public static <K, V> ListMultimap<K, V> newListMultimap() { return Multimaps.newListMultimap(new LinkedHashMap<>(), java.util.ArrayList::new); }
    public static <K, V> ListMultimap<K, V> newListMultimap(final Multimap<? extends K, ? extends V> all) {
        final ListMultimap<K, V> m = newListMultimap();
        m.putAll(all);
        return m;
    }

    public static <T> Collector<T, ?, Set<T>> toSet() { return Collectors.toCollection(LinkedHashSet::new); }
    public static <T, K> Collector<T, ?, Map<K, java.util.List<T>>> groupingBy(final Function<? super T, ? extends K> key) {
        return Collectors.groupingBy(key, LinkedHashMap::new, Collectors.toList());
    }
    public static <T, K, A, D> Collector<T, ?, Map<K, D>> groupingBy(final Function<? super T, ? extends K> key, final Collector<? super T, A, D> down) {
        return Collectors.groupingBy(key, LinkedHashMap::new, down);
    }
    public static <T, K, D, A, M extends Map<K, D>> Collector<T, ?, M> groupingBy(final Function<? super T, ? extends K> key, final Supplier<M> map, final Collector<? super T, A, D> down) {
        return Collectors.groupingBy(key, map, down);
    }
    public static <T, K, U> Collector<T, ?, Map<K, U>> toMap(final Function<? super T, ? extends K> key, final Function<? super T, ? extends U> value) {
        return toMap(key, value, (x, y) -> { throw new IllegalStateException("twice: " + x); });
    }
    public static <T, K, U> Collector<T, ?, Map<K, U>> toMap(final Function<? super T, ? extends K> key, final Function<? super T, ? extends U> value, final BinaryOperator<U> both) {
        return Collectors.toMap(key, value, both, LinkedHashMap::new);
    }
    public static <T, K, U, M extends Map<K, U>> Collector<T, ?, M> toMap(final Function<? super T, ? extends K> key, final Function<? super T, ? extends U> value, final BinaryOperator<U> both, final Supplier<M> map) {
        return Collectors.toMap(key, value, both, map);
    }
}
