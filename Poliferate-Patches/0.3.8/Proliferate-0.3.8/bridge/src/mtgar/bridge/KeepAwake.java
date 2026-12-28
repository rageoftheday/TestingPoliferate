// Proliferate bridge. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * 0.3.6: this PC doesn't fall asleep by itself while friends play on it (the screen may still turn off). Not a setting: a request that
 * ends with the helper that makes it. Windows: SetThreadExecutionState, asked by a second small Java of our own (main, below); Mac:
 * caffeinate. The helper waits for the end of its input, so it goes away with the app, even after a crash. Closing the lid or
 * choosing Sleep still puts the PC to sleep. Where it doesn't work the game goes on without it.
 * 0.3.8: it was a hidden PowerShell with an encoded command, which is just what antivirus programs look for (players had alarms).
 */
final class KeepAwake {
    private KeepAwake() {}

    /** Java 17's own way to call Windows; tools/package-app.ps1 puts it into the runtime. */
    private static final String FOREIGN = "jdk.incubator.foreign";
    private static final int CONTINUOUS = 0x80000000, SYSTEM_REQUIRED = 1;

    /** "Is a helper running and did it say that Windows took the request?" (tests) */
    static volatile String state = "off";
    private static Thread watch;

    /** Awake from now until needed says no (asked every few seconds). A second call while it runs changes nothing. */
    static synchronized void during(BooleanSupplier needed) {
        if (Platform.ANDROID || watch != null && watch.isAlive()) return;
        watch = new Thread(() -> {
            Process p = null;
            try {
                p = start();
                if (p == null) return;
                while (needed.getAsBoolean() && p.isAlive()) Thread.sleep(CHECK_MS);
            } catch (java.io.IOException | RuntimeException e) {
                System.err.println("Keep awake: not available (" + e.getMessage() + ")");
            } catch (InterruptedException e) {
                // the app ends
            } finally {
                state = "off";
                if (p != null) {
                    try { p.getOutputStream().close(); } catch (java.io.IOException e) { /* gone */ }
                    if (Platform.MAC) p.destroy();
                }
            }
        }, "keep-awake");
        watch.setDaemon(true);
        watch.start();
    }

    static long CHECK_MS = 5000;

    private static Process start() throws java.io.IOException {
        List<String> cmd;
        if (Platform.WINDOWS) {
            String classes;
            try {
                classes = Path.of(KeepAwake.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
            } catch (java.net.URISyntaxException e) {
                throw new java.io.IOException(e);
            }
            cmd = List.of(Path.of(System.getProperty("java.home"), "bin", "java.exe").toString(), "-Xmx16m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1",
                    "--add-modules", FOREIGN, "--enable-native-access=ALL-UNNAMED", "-cp", classes, "mtgar.bridge.KeepAwake");
        } else if (Platform.MAC) {
            cmd = List.of("caffeinate", "-i", "-w", String.valueOf(ProcessHandle.current().pid()));
        } else {
            return null;
        }
        Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        if (Platform.MAC) { state = "awake"; return p; }
        Thread says = new Thread(() -> {
            try (java.io.BufferedReader r = p.inputReader(StandardCharsets.UTF_8)) {
                String line = r.readLine();
                boolean ok = "awake".equals(line);
                state = ok ? "awake" : "refused";
                System.err.println(ok ? "Keep awake: this PC stays awake while friends play" : "Keep awake: Windows did not take the request (" + line + ")");
                while (r.readLine() != null) { /* nothing more comes */ }
            } catch (java.io.IOException e) { /* closed */ }
        }, "keep-awake-says");
        says.setDaemon(true);
        says.start();
        return p;
    }

    /** The helper on Windows. The request belongs to this thread: Windows drops it when the thread ends, however that comes about. */
    public static void main(String[] args) throws Throwable {
        MethodHandle set = setThreadExecutionState();
        int before = (int) set.invoke(CONTINUOUS | SYSTEM_REQUIRED);
        int now = (int) set.invoke(CONTINUOUS | SYSTEM_REQUIRED);   // answers what was set until now: did Windows take it?
        boolean ok = before != 0 && (now & SYSTEM_REQUIRED) != 0;
        System.out.println(ok ? "awake" : "refused " + before + " " + now);
        if (ok) while (System.in.read() >= 0) { /* until the app closes this, or is gone */ }
        set.invoke(CONTINUOUS);
    }

    /** kernel32's SetThreadExecutionState. By name, because the module is not there while the app is compiled (nor on a Mac or Android). */
    private static MethodHandle setThreadExecutionState() throws Exception {
        String root = System.getenv("SystemRoot");
        System.load(Path.of(root == null ? "C:\\Windows" : root, "System32", "kernel32.dll").toString());
        Class<?> linker = Class.forName(FOREIGN + ".CLinker"), lookup = Class.forName(FOREIGN + ".SymbolLookup"), layout = Class.forName(FOREIGN + ".MemoryLayout"),
                function = Class.forName(FOREIGN + ".FunctionDescriptor"), addressable = Class.forName(FOREIGN + ".Addressable");
        Object at = ((java.util.Optional<?>) lookup.getMethod("lookup", String.class).invoke(lookup.getMethod("loaderLookup").invoke(null), "SetThreadExecutionState")).orElseThrow();
        Object uint = linker.getField("C_LONG").get(null), one = java.lang.reflect.Array.newInstance(layout, 1);
        java.lang.reflect.Array.set(one, 0, uint);
        Object says = function.getMethod("of", layout, one.getClass()).invoke(null, uint, one);
        return (MethodHandle) linker.getMethod("downcallHandle", addressable, MethodType.class, function)
                .invoke(linker.getMethod("getInstance").invoke(null), at, MethodType.methodType(int.class, int.class), says);
    }
}
