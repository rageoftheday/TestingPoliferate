// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The same game on every PC (play with friends: another player's Proliferate plays along and takes over when the host is gone).
 *   java engine/FixedOrder.java engine/forge        after engine/patches was copied over the Forge checkout, before it is built. Twice does no harm.
 *
 * Forge keeps cards, abilities and players in hash maps and sets, and goes through them in the order of their hash numbers. Those come from
 * memory addresses (SpellAbility.class.hashCode() too), so two equal things may be taken in another order on another PC, or at the next start.
 * Here they are taken in the order they were put in. Nothing else changes: the same content, the same questions.
 * What does the work at run time is forge.util.FixedOrder (engine/patches/forge-core).
 */
public class FixedOrder {
    private static final String[][] RULES = {
        {"(?<![\\w.])new (?:java\\.util\\.)?HashMap(?=[<(])", "new java.util.LinkedHashMap"},
        {"(?<![\\w.])new (?:java\\.util\\.)?HashSet(?=[<(])", "new java.util.LinkedHashSet"},
        {"(?<![\\w.])HashMap(<[^>()]*>)?::new", "java.util.LinkedHashMap$1::new"},
        {"(?<![\\w.])HashSet(<[^>()]*>)?::new", "java.util.LinkedHashSet$1::new"},
        {"(?<![\\w.])Maps\\.newHashMap(?=\\()", "Maps.newLinkedHashMap"},
        {"(?<![\\w.])Maps::newHashMap\\b", "Maps::newLinkedHashMap"},
        {"(?<![\\w.])Maps\\.newHashMapWithExpectedSize(?=\\()", "Maps.newLinkedHashMapWithExpectedSize"},
        {"(?<![\\w.])Sets\\.newHashSet(?=\\()", "forge.util.FixedOrder.newHashSet"},
        {"(?<![\\w.])Sets::newHashSet\\b", "forge.util.FixedOrder::newHashSet"},
        {"(?<![\\w.])Sets\\.newHashSetWithExpectedSize(?=\\()", "Sets.newLinkedHashSetWithExpectedSize"},
        {"(?<![\\w.])HashMultiset(?=(\\.|::)create)", "com.google.common.collect.LinkedHashMultiset"},
        {"(?<![\\w.])HashMultimap(?=(\\.|::)create)", "com.google.common.collect.LinkedHashMultimap"},
        {"(?<![\\w.])HashBasedTable\\.create(?=\\()", "forge.util.FixedOrder.newTable"},
        {"(?<![\\w.])Collectors\\.(toSet|toMap|groupingBy)(?=\\()", "forge.util.FixedOrder.$1"},
        {"(?<![\\w.])Sets\\.newConcurrentHashSet(?=\\()", "forge.util.FixedOrder.newSharedSet"},
        {"(?<![\\w.])MultimapBuilder\\.hashKeys(?=\\()", "MultimapBuilder.linkedHashKeys"},
        {"\\.hashSetValues(?=\\()", ".linkedHashSetValues"},
        {"(?<!ArrayListMultimap<\\w{1,20}, \\w{1,20}> \\w{1,40} = )(?<![\\w.])ArrayListMultimap\\.create(?=\\()", "forge.util.FixedOrder.newListMultimap"},
        // the address of a class: its name does as well
        {"\\b(SpellAbility|ReplacementEffect)\\.class\\.hashCode\\(\\)", "\"$1\".hashCode()"},
        {"Objects\\.hash\\((Trigger|StaticAbility)\\.class,", "Objects.hash(\"$1\","},
    };

    public static void main(String[] a) throws IOException {
        int files = 0, places = 0;
        for (String part : List.of("forge-game", "forge-ai")) {
            Path from = Path.of(a[0], part, "src", "main", "java");
            if (!Files.isDirectory(from)) continue;
            List<Path> all;
            try (Stream<Path> s = Files.walk(from)) { all = s.filter(p -> p.toString().endsWith(".java")).sorted().toList(); }
            for (Path p : all) {
                String was = Files.readString(p, StandardCharsets.UTF_8), is = was;
                for (String[] r : RULES) {
                    var m = Pattern.compile(r[0]).matcher(is);
                    places += (int) m.results().count();
                    is = m.reset().replaceAll(r[1]);
                }
                if (!is.equals(was)) is = withoutUnusedImports(is);
                if (!is.equals(was)) { Files.writeString(p, is, StandardCharsets.UTF_8); files++; }
            }
        }
        System.out.println("fixed order: " + places + " places in " + files + " files");
    }

    /** An import whose name is used nowhere else any more goes: Forge's build (checkstyle) stops at one. */
    static String withoutUnusedImports(String src) {
        var m = Pattern.compile("(?m)^import (?:static )?[\\w.]+\\.(\\w+);[^\\n]*\\R").matcher(src);
        String code = Pattern.compile("(?m)^import [^\\n]*$|(?s:/\\*.*?\\*/)|//[^\\n]*").matcher(src).replaceAll("");
        return m.replaceAll(r -> Pattern.compile("(?<![\\w.])" + r.group(1) + "\\b").matcher(code).find()
                || Pattern.compile("@(?:link|linkplain|see|throws|exception|value)\\s+" + r.group(1) + "\\b").matcher(src).find() ? java.util.regex.Matcher.quoteReplacement(r.group()) : "");
    }
}
