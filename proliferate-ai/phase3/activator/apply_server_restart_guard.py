#!/usr/bin/env python3
"""Apply only to the exact pinned Forge networking sources; no archived files altered."""
import argparse
import hashlib
import subprocess
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("forge_root", type=Path)
parser.add_argument("--check", action="store_true")
args = parser.parse_args()
root = args.forge_root
manager = root / "forge-gui/src/main/java/forge/gamemodes/net/server/FServerManager.java"
test = root / "forge-gui-desktop/src/test/java/forge/net/ClientReconnectTest.java"
BASE = ("b3a5037ecf3127ded522c77fb2184f3ff98d996d", "e120143e8779d9cae332f0168c359c796e97cfb6")
VERIFIED = ("f94dd91ff616ad43b02e37cf183a91709d5fc8dd", "72f3e61c1bdde8a3253621931c737c86777a223f")
hashes = tuple(subprocess.check_output(["git", "hash-object", str(f)], text=True).strip()
               for f in (manager, test))
if hashes == VERIFIED:
    print("Pinned verified server lifecycle source and reconnect fixture already present.")
    raise SystemExit(0)
if args.check or hashes != BASE:
    raise SystemExit(f"Server lifecycle source mismatch: {hashes}; expected exact baseline or verified pair")

def replace_once(text, old, new):
    if text.count(old) != 1:
        raise ValueError("Expected precisely one pinned source match: " + old[:100])
    return text.replace(old, new)

def read_pinned(path, sha):
    actual = subprocess.check_output(["git", "hash-object", str(path)], text=True).strip()
    if actual != sha:
        raise ValueError(f"Baseline mismatch at {path}: {actual} != {sha}")
    return path.read_text(encoding="utf-8")

m = read_pinned(manager, "b3a5037ecf3127ded522c77fb2184f3ff98d996d")
t = read_pinned(test, "e120143e8779d9cae332f0168c359c796e97cfb6")
m = replace_once(m, "public void startServer(final int port) {",
                 "public synchronized void startServer(final int port) {")
m = replace_once(m, "final ChannelFuture ch = b.bind(port).sync().channel().closeFuture();",
                 """final ChannelFuture ch = b.bind(port).sync().channel().closeFuture();
            // Bind the shutdown callback to this specific server lifetime.
            final EventLoopGroup startedBoss = bossGroup;""")
m = replace_once(m, """                } finally {
                    stopServer();
                }
            }).start();""", """                } finally {
                    stopServerIfCurrent(startedBoss);
                }
            }).start();""")
m = replace_once(m, """    private synchronized void stopServer(final boolean removeShutdownHook) {""",
                 """    // A previous channel's close thread may arrive after a replacement
    // starts. Serialize both lifecycle transitions and ignore stale callbacks.
    private synchronized void stopServerIfCurrent(final EventLoopGroup expectedBoss) {
        if (bossGroup == expectedBoss) {
            stopServer(true);
        }
    }

    private synchronized void stopServer(final boolean removeShutdownHook) {""")
t = replace_once(t, "import java.util.ArrayList;", """import io.netty.channel.EventLoopGroup;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;""")
t = replace_once(t, """    // Fails if a seated client whose connection drops does not try to reconnect, or tells its listeners the connection closed""",
                 """    // Force the exact stale-callback ordering without sleeping or depending on
    // thread scheduling. Both servers are real live Netty listeners.
    @Test(timeOut = 30_000)
    public void staleCloseCallbackDoesNotStopReplacementServer() throws Exception {
        final Field boss = FServerManager.class.getDeclaredField("bossGroup");
        boss.setAccessible(true);
        final EventLoopGroup oldBoss = (EventLoopGroup) boss.get(server);
        server.stopServer();
        startServer();
        final EventLoopGroup replacement = (EventLoopGroup) boss.get(server);
        Assert.assertNotSame(replacement, oldBoss, "new server must have its own lifecycle");
        final Method close = FServerManager.class.getDeclaredMethod("stopServerIfCurrent", EventLoopGroup.class);
        close.setAccessible(true);
        close.invoke(server, oldBoss);
        Assert.assertTrue(HostingServer.isHosting(), "stale close stopped replacement");
        lobby.getSlot(1).setType(LobbySlotType.AI);
        final Listener refused = join("ReplacementRefused");
        Assert.assertTrue(refused.closed.await(10, TimeUnit.SECONDS),
                "replacement server did not refuse the client normally");
        Assert.assertEquals(clients.get(0).getReconnectState(), ReconnectState.CONNECTED);
        close.invoke(server, replacement);
        Assert.assertFalse(HostingServer.isHosting(), "current close should still stop server");
    }

    // Fails if a seated client whose connection drops does not try to reconnect, or tells its listeners the connection closed""")
def git_blob(data):
    return hashlib.sha1(f"blob {len(data)}\0".encode("ascii") + data).hexdigest()

output = (m.encode("utf-8"), t.encode("utf-8"))
if tuple(map(git_blob, output)) != VERIFIED:
    raise ValueError("Lifecycle patch differs from the independently verified three-run source")
manager.write_bytes(output[0])
test.write_bytes(output[1])
print("Applied exact verified lifecycle source and deterministic stale callback fixture.")
