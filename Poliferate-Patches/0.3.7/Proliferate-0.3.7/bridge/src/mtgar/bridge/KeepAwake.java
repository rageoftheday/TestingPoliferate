// Proliferate bridge. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * 0.3.6: this PC doesn't fall asleep by itself while friends play on it (the screen may still turn off). Not a setting: a request that
 * ends with the helper that makes it. Windows: SetThreadExecutionState, asked by a small hidden PowerShell (Java can't call it and the
 * app has no library that can); Mac: caffeinate. The helper waits for the end of its input, so it goes away with the app, even after a
 * crash. Closing the lid or choosing Sleep still puts the PC to sleep. Where it doesn't work the game goes on without it.
 */
final class KeepAwake {
    private KeepAwake() {}

    private static final String WINDOWS = "$t = Add-Type -PassThru -Name Awake -Namespace Proliferate -MemberDefinition "
            + "'[System.Runtime.InteropServices.DllImport(\"kernel32.dll\")] public static extern uint SetThreadExecutionState(uint f);'; "
            + "$was = $t::SetThreadExecutionState([uint32]2147483649); [Console]::Out.WriteLine(\"awake $was\"); [void][Console]::In.ReadToEnd(); "
            + "[void]$t::SetThreadExecutionState([uint32]2147483648)";   // ES_CONTINUOUS | ES_SYSTEM_REQUIRED, then ES_CONTINUOUS alone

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
            String root = System.getenv("SystemRoot");
            cmd = List.of((root == null ? "C:\\Windows" : root) + "\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive",
                    "-WindowStyle", "Hidden", "-EncodedCommand", Base64.getEncoder().encodeToString(WINDOWS.getBytes(StandardCharsets.UTF_16LE)));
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
                // the answer is the state before: 0 = Windows refused
                boolean ok = line != null && line.startsWith("awake ") && !line.equals("awake 0");
                state = ok ? "awake" : "refused";
                System.err.println(ok ? "Keep awake: this PC stays awake while friends play" : "Keep awake: Windows did not take the request (" + line + ")");
                while (r.readLine() != null) { /* nothing more comes */ }
            } catch (java.io.IOException e) { /* closed */ }
        }, "keep-awake-says");
        says.setDaemon(true);
        says.start();
        return p;
    }
}
