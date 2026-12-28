// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 0.3.6: the link on a friend's page that opens the app (JoinLink). The registry test writes under a name of its own and takes it away again. */
final class JoinLinkTests {
    private JoinLinkTests() {}

    static Map<String, UpdateTests.Test> all() {
        Map<String, UpdateTests.Test> m = new LinkedHashMap<>();
        m.put("joinLinkAddress", JoinLinkTests::joinLinkAddress);
        m.put("joinLinkRegistry", JoinLinkTests::joinLinkRegistry);
        m.put("joinLinkAtFirstStart", JoinLinkTests::joinLinkAtFirstStart);
        m.put("joinLinkOpensRunningApp", JoinLinkTests::joinLinkOpensRunningApp);
        m.put("joinLinkWhileStarting", JoinLinkTests::joinLinkWhileStarting);
        m.put("joinLinkPackages", JoinLinkTests::joinLinkPackages);
        return m;
    }

    private static void check(boolean ok, String what) { LiveTests.check(ok, what); }

    static final List<String> HOSTILE = List.of("", " ", "K7QP4M", "proliferate:", "proliferate://", "proliferate://join", "proliferate://join/", "proliferate:join/K7QP4M", "proliferate:/join/K7QP4M",
            "proliferate://join//K7QP4M", "proliferate://join/K7QP4", "proliferate://join/K7QP4MM", "proliferate://join/K7QP4O", "proliferate://join/K7QP41", "proliferate://join/K7QP4\u017F", "proliferate://join/K7QP4\u212A",
            "proliferate://join/K7QP4M//", "proliferate://join/K7QP4M/x", "proliferate://join/K7QP4M?relay=wss://evil.example", "proliferate://join/K7QP4M#/settings", "proliferate://join/K7QP4M&x=1", "proliferate://join/K7QP4M\n", "\nproliferate://join/K7QP4M",
            "proliferate://join/K7QP4M ", " proliferate://join/K7QP4M", "proliferate://join/K7QP4M\" --port 1", "proliferate://join/K7QP4M%0A", "proliferate://join/%4B7QP4M", "proliferate://join/../quit", "proliferate://join/192.168.1.20:7780/K7QP4M",
            "proliferate://user@join/K7QP4M", "proliferate://join:80/K7QP4M", "proliferate://join.evil.example/K7QP4M", "proliferate://quit/K7QP4M", "proliferate://join/K7QP4M\0", "https://join/K7QP4M", "xproliferate://join/K7QP4M",
            "javascript:alert(1)//join/K7QP4M", "file:///C:/Windows/System32/calc.exe", "proliferate://join/<img src=x>", "--app=http://evil.example", "proliferate://join/" + "A".repeat(100_000));

    /** Six letters of a room code are taken, or nothing. */
    static void joinLinkAddress() {
        for (String ok : List.of("proliferate://join/K7QP4M", "proliferate://join/K7QP4M/", "proliferate://join/k7qp4m", "PROLIFERATE://JOIN/K7QP4M")) check("K7QP4M".equals(JoinLink.code(ok)), ok);
        for (String no : HOSTILE) check(JoinLink.code(no) == null, "nothing is taken from: " + no.substring(0, Math.min(80, no.length())));
        check(JoinLink.code((String) null) == null && JoinLink.code(new String[0]) == null && JoinLink.code((String[]) null) == null, "no address");
        check(JoinLink.code(new String[] {"proliferate://join/K7QP4M", "--x"}) == null, "more than the address: not from a link");
        for (char c : OnlineHost.CODE_CHARS.toCharArray()) check(("ABCDE" + c).equals(JoinLink.code(JoinLink.address("ABCDE" + c))), "every letter a room can have: " + c);
        check(JoinLink.place("K7QP4M").equals("#/online?join=K7QP4M"), "the join screen");
        String table = "ABCDEFGHJKLM2345";   // a table that looks for players on Discord
        check(table.equals(JoinLink.code("proliferate://table/" + table)) && JoinLink.address(table).equals("proliferate://table/" + table) && JoinLink.place(table).equals("#/online?table=" + table), "a table from Discord");
        for (String no : List.of("proliferate://table/K7QP4M", "proliferate://join/" + table, "proliferate://table/" + table + "A", "proliferate://table/" + table + "?x=1", "proliferate://table/ABCDEFGHJKLM234O")) check(JoinLink.code(no) == null, "nothing is taken from: " + no);
    }

    static void joinLinkRegistry() throws Exception {
        String copy = "\"C:\\Apps\\Proliferate\\Proliferate.exe\" \"%1\"";
        Path none = Path.of("Z:\\nowhere\\Proliferate.exe");
        check(JoinLink.state(null, none).equals("none") && JoinLink.state("", none).equals("other"), "no entry; one without a command");
        if (!ProliferateMain.isWindows()) { System.out.println("  skipped: only Windows has a registry"); return; }
        for (String c : List.of("calc.exe", "\"C:\\x\\calc.exe\" \"%1\"", copy + " --more", "\"C:\\x\\NotProliferate.exe\" \"%1\"", "\"C:\\x\\Proliferate.exe\" %1")) check(JoinLink.state(c, none).equals("other"), "another program's: " + c);

        String key = "proliferate-selftest-" + ProcessHandle.current().pid(), data = System.getProperty("proliferate.data");
        Path dir = Files.createTempDirectory("prolif-link");
        System.setProperty("proliferate.data", dir.resolve("data").toString());
        try {
            Path a = exe(dir.resolve("O'Brien & S\u00F6hne \u65E5\u672C (1)")), b = exe(dir.resolve("beta"));
            check(JoinLink.read(key) == null, "nothing there before");
            check(JoinLink.register(key, a, false).equals("here") && JoinLink.command(a).equals(JoinLink.read(key)), "written, whatever the folder is called: " + JoinLink.read(key));
            check(JoinLink.register(key, a, false).equals("here"), "again: the same");
            check(JoinLink.register(key, b, false).equals("copy") && JoinLink.command(a).equals(JoinLink.read(key)), "another copy leaves it alone");
            check(JoinLink.remove(key, b).equals("copy") && JoinLink.read(key) != null, "and does not take it away");
            check(JoinLink.register(key, b, true).equals("here") && JoinLink.command(b).equals(JoinLink.read(key)), "asked for in Settings: this copy");
            Files.delete(b);
            check(JoinLink.register(key, a, false).equals("here"), "a copy that is gone is replaced");
            check(JoinLink.remove(key, a).equals("none") && JoinLink.read(key) == null, "taken away");
            reg("add", "HKCU\\Software\\Classes\\" + key + "\\shell\\open\\command", "/ve", "/d", "C:\\other\\game.exe %1", "/f");
            check(JoinLink.register(key, a, true).equals("other") && JoinLink.remove(key, a).equals("other") && JoinLink.read(key).equals("C:\\other\\game.exe %1"), "another program's entry is never touched");
            try (var s = Files.list(dir.resolve("data"))) { check(s.findAny().isEmpty(), "no file is left behind"); }
        } finally {
            reg("delete", "HKCU\\Software\\Classes\\" + key, "/f");
            if (data == null) System.clearProperty("proliferate.data"); else System.setProperty("proliferate.data", data);
            ProliferateMain.deleteTree(dir);
        }
        check(JoinLink.read(key) == null, "the test's own entry is gone");
        if (System.getenv("PROLIFERATE_DATA_DIR") != null && System.getenv("PROLIFERATE_LINK_KEY") == null) check(JoinLink.keyName() == null && JoinLink.settings(dir, true).isEmpty(), "a copy with a place of its own writes nothing");
    }

    private static Path exe(Path dir) throws Exception { return Files.writeString(Files.createDirectories(dir).resolve("Proliferate.exe"), "stand-in"); }

    private static void reg(String... args) throws Exception {
        java.util.ArrayList<String> c = new java.util.ArrayList<>(List.of("reg.exe"));
        c.addAll(List.of(args));
        new ProcessBuilder(c).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
    }

    /** 0.3.8: the first start of the zip tells Windows about the link, before anybody opened Play with friends; not when it is switched off in Settings. */
    static void joinLinkAtFirstStart() throws Exception {
        if (!ProliferateMain.isWindows()) return;
        String key = "proliferate-selftest-start-" + ProcessHandle.current().pid();
        try (InstallTests.Fake f = new InstallTests.Fake("O'Brien & S\u00F6hne")) {
            Files.createDirectories(f.dir.resolve("bob/data"));
            Files.writeString(f.dir.resolve("bob/data/join-link.off"), "off");
            InstallTests.Click b = f.click("bob", "PROLIFERATE_LINK_KEY", key);
            check(!f.waitFor(f.port).isEmpty(), "the app runs: " + b.text());
            Thread.sleep(3000);
            check(JoinLink.read(key) == null, "switched off: nothing written");
        }
        try (InstallTests.Fake f = new InstallTests.Fake("O'Brien & S\u00F6hne")) {
            InstallTests.Click a = f.click("anna", "PROLIFERATE_LINK_KEY", key);
            check(!f.waitFor(f.port).isEmpty(), "the app runs: " + a.text());
            String want = JoinLink.command(f.root.toRealPath().resolve("Proliferate.exe"));   // the temp folder can come as RUNNER~1
            for (int i = 0; i < 40 && !want.equals(JoinLink.read(key)); i++) Thread.sleep(250);
            check(want.equals(JoinLink.read(key)), "the link opens this copy: " + JoinLink.read(key));
        } finally {
            reg("delete", "HKCU\\Software\\Classes\\" + key, "/f");
        }
        check(JoinLink.read(key) == null, "the test's own entry is gone");
    }

    /** The app runs: a link opens its window on the join screen and ends; no second server. Anything else is a click on the icon. */
    static void joinLinkOpensRunningApp() throws Exception {
        try (InstallTests.Fake f = new InstallTests.Fake("O'Brien & S\u00F6hne")) {
            InstallTests.Click a = f.click("anna");
            String before = f.waitFor(f.port);
            check(!before.isEmpty(), "the app runs: " + a.text());
            InstallTests.Click b = f.clickWith("anna", List.of("proliferate://join/k7qp4m"));
            check(b.ends(20) == 0 && b.text().contains("opening #/online?join=K7QP4M"), "the join screen: " + b.text());
            InstallTests.Click other = f.clickWith("anna", List.of("proliferate://join/ABCDEF"));
            check(other.ends(20) == 0 && other.text().contains("opening #/online?join=ABCDEF"), "another link: another room: " + other.text());
            for (String no : List.of("proliferate://join/K7QP4M?relay=wss://evil.example", "proliferate://join/../../quit", "proliferate://join/K7QP4M\" --port 1")) {
                InstallTests.Click c = f.clickWith("anna", List.of(no));
                check(c.ends(20) == 0 && !c.text().contains("Join link") && !c.text().contains("evil"), "ignored without a word: " + no + ": " + c.text());
            }
            check(before.equals(f.get(f.port, "/api/status")) && a.p().isAlive(), "still the one server");
        }
    }

    /** The link is clicked while the app starts (from its icon), and once more: the join screen comes, once. */
    static void joinLinkWhileStarting() throws Exception {
        try (InstallTests.Fake f = new InstallTests.Fake("Proliferate")) {
            InstallTests.Click a = f.click("anna", "FAKE_DELAY", "4000");
            Thread.sleep(1500);
            InstallTests.Click b = f.clickWith("anna", List.of("proliferate://join/K7QP4M")), c = f.clickWith("anna", List.of("proliferate://join/K7QP4M"));
            check(b.ends(40) == 0 && c.ends(40) == 0, "both end: " + b.text() + c.text());
            check(b.text().contains("waiting for it") && c.text().contains("waiting for it"), "both waited for the start: " + b.text() + c.text());
            check(b.text().contains("Join link") != c.text().contains("Join link"), "one of them opens it: " + b.text() + c.text());
            check(a.p().isAlive() && !f.get(f.port, "/api/status").isEmpty(), "one app: " + a.text());
        }
        try (InstallTests.Fake f = new InstallTests.Fake("Proliferate")) {   // the link itself starts it
            InstallTests.Click a = f.clickWith("anna", List.of("proliferate://join/K7QP4M"), "FAKE_DELAY", "3000");
            Thread.sleep(1000);
            InstallTests.Click b = f.clickWith("anna", List.of("proliferate://join/K7QP4M"));
            check(b.ends(40) == 0 && !b.text().contains("Join link"), "a double click: the first one opens the window: " + b.text());
            check(a.p().isAlive() && !f.waitFor(f.port).isEmpty(), "the app runs: " + a.text());
        }
    }

    /** The Store's and the Mac's packages tell the system about the address. */
    static void joinLinkPackages() throws Exception {
        Path root = LiveTests.bridge.resolve("..").normalize();
        String store = Files.readString(root.resolve("tools/package-store.ps1")), mac = Files.readString(root.resolve("tools/mac/Info.plist"));
        check(store.contains("<uap3:Protocol Name=\"proliferate\" Parameters=\"&quot;%1&quot;\">"), "the Store's manifest: one argument, in quotes");
        check(mac.contains("<key>CFBundleURLSchemes</key><array><string>proliferate</string></array>"), "the Mac's Info.plist");
        javax.xml.parsers.DocumentBuilderFactory x = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        x.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        x.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(mac.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
}
