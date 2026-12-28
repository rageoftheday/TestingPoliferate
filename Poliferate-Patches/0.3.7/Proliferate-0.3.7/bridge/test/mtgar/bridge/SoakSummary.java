// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** One short page about all FriendsSoak runs in a folder (at most 60 lines). */
final class SoakSummary {
    private SoakSummary() {}

    private static List<String[]> rows(Path f) throws java.io.IOException {
        List<String[]> l = new ArrayList<>();
        if (Files.exists(f)) for (String s : Files.readAllLines(f)) l.add(s.split("\t", -1));
        return l;
    }

    static void write(Path out) throws java.io.IOException {
        List<String[]> games = rows(out.resolve("games.tsv")), faults = rows(out.resolve("failures.tsv")), memory = rows(out.resolve("memory.tsv"));
        List<String> b = new ArrayList<>();
        int played = 0, secs = 0, answers = 0, looks = 0, bad = 0, turns = 0;
        Map<String, Integer> trouble = new TreeMap<>();
        for (String[] g : games) {
            played += Integer.parseInt(g[1]); secs += Integer.parseInt(g[2]); turns += Integer.parseInt(g[3]); answers += Integer.parseInt(g[4]); looks += Integer.parseInt(g[5]);
            if (!g[6].equals("0")) bad++;
            for (String t : g[8].trim().split(" ")) if (t.contains("=")) trouble.merge(t.split("=")[0], Integer.parseInt(t.split("=")[1]), Integer::sum);
        }
        b.add("# Friends soak: " + out.getFileName());
        b.add(games.size() + " tables, " + played + " games, " + secs / 60 + " minutes, " + turns + " turns, " + answers + " answers, " + looks + " times all boards compared; " + bad + " tables with a fault");
        b.add("Trouble: " + trouble);
        int rep = rows(out.resolve("repeated.tsv")).size();
        if (rep > 0) b.add("Played again because this PC's own network stood still: " + rep + " tables (what they said: stalled.tsv)");
        Map<String, List<String[]>> groups = new LinkedHashMap<>();
        for (String[] f : faults) groups.computeIfAbsent(f[1], k -> new ArrayList<>()).add(f);
        List<Map.Entry<String, List<String[]>>> sorted = new ArrayList<>(groups.entrySet());
        sorted.sort((x, y) -> y.getValue().size() - x.getValue().size());
        b.add("## Faults: " + faults.size() + " in " + groups.size() + " groups");
        for (var g : sorted) {
            if (b.size() > 46) { b.add("... " + (sorted.size() - sorted.indexOf(g)) + " more groups in failures.tsv"); break; }
            String[] f = g.getValue().get(0);
            b.add("- " + g.getValue().size() + " x " + g.getKey() + " (seed " + f[0] + (g.getValue().size() > 1 ? ", " + g.getValue().get(1)[0] : "") + ")");
            for (int i = 2; i < 5 && i < f.length; i++) if (!f[i].isBlank()) b.add("    " + (f[i].length() > 330 ? f[i].substring(0, 330) : f[i]));
        }
        b.add("## Slowest waits");
        List<String[]> slow = new ArrayList<>(games);
        slow.sort((x, y) -> Long.compare(Long.parseLong(y[7]), Long.parseLong(x[7])));
        for (String[] g : slow.subList(0, Math.min(4, slow.size()))) b.add("- " + Long.parseLong(g[7]) / 1000.0 + " s, seed " + g[0] + ": " + (g[10].length() > 260 ? g[10].substring(0, 260) : g[10]));
        b.add("## Memory (tables so far: MB, threads, finished games still held)");
        StringBuilder m = new StringBuilder();
        for (String[] r : memory.subList(Math.max(0, memory.size() - 14), memory.size())) m.append(r[1]).append(": ").append(r[2]).append(", ").append(r[3]).append(", ").append(r[4]).append(r.length > 5 ? " (end); " : "; ");
        b.add(m.toString());
        Files.write(out.resolve("SUMMARY.md"), b);
    }
}
