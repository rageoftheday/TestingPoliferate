// mtg-ar bridge. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.HashMap;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * 0.3.3 (checklist A143: 33 Zulaport Cutthroats dying together = 1,089 triggers = one 685 KB question, near the online relay's
 * frame limit): a stack item that reads exactly like an earlier one is sent as {"id":n,"same":first item's id}. Only for a
 * client that says it can read this ("packStack":true in a reply or in its smartStops); every other client gets the stack as
 * before. The order and the ids are unchanged, so the client only has to put the first item's fields back.
 *
 * 0.3.6 (2,762 Scute Swarm triggers, 5,524 of them on the board: 4 MB for each look): to a client that says "packCards":true
 * - a trigger that reads like an earlier one but comes from another card of the same kind is {"id":n,"same":first item's id,"src":that card's id}
 * - a card on a battlefield that looks like an earlier one of the same player is {"id":n,"same":that card's id}.
 */
final class StackPack {
    private StackPack() {}

    /** 0.3.6: packs state.stack by what the items say, whichever card each one comes from, and every battlefield. In place. */
    static void packCards(JsonObject state) {
        if (state == null) return;
        if (state.has("stack") && state.get("stack").isJsonArray()) {
            JsonArray stack = state.getAsJsonArray("stack"), out = new JsonArray();
            Map<String, JsonElement> first = new HashMap<>();
            for (JsonElement e : stack) {
                JsonObject it = e.getAsJsonObject(), src = it.has("source") ? it.getAsJsonObject("source") : null;
                JsonElement same = first.putIfAbsent(without(it, "source") + (src == null ? "" : without(src, null)), it.get("id"));
                if (same == null) { out.add(e); continue; }
                JsonObject o = new JsonObject();
                o.add("id", it.get("id"));
                o.add("same", same);
                if (src != null && src.has("id")) o.add("src", src.get("id"));
                out.add(o);
            }
            state.add("stack", out);
        }
        if (state.has("players")) for (JsonElement p : state.getAsJsonArray("players")) {
            JsonObject pj = p.getAsJsonObject();
            if (!pj.has("battlefield") || !pj.get("battlefield").isJsonArray() || pj.getAsJsonArray("battlefield").size() < 2) continue;
            JsonArray out = new JsonArray();
            Map<String, JsonElement> first = new HashMap<>();
            for (JsonElement e : pj.getAsJsonArray("battlefield")) {
                JsonObject c = e.getAsJsonObject();
                JsonElement same = c.has("id") ? first.putIfAbsent(without(c, null), c.get("id")) : null;
                if (same == null) { out.add(e); continue; }
                JsonObject o = new JsonObject();
                o.add("id", c.get("id"));
                o.add("same", same);
                out.add(o);
            }
            pj.add("battlefield", out);
        }
    }

    /** Is anything in this message's state short in the way only a "packCards" client reads? */
    static boolean hasCards(JsonObject message) {
        if (message == null || !message.has("state") || !message.get("state").isJsonObject()) return false;
        JsonObject state = message.getAsJsonObject("state");
        if (state.has("stack")) for (JsonElement e : state.getAsJsonArray("stack")) if (e.isJsonObject() && e.getAsJsonObject().has("src")) return true;
        if (state.has("players")) for (JsonElement p : state.getAsJsonArray("players")) {
            JsonElement b = p.getAsJsonObject().get("battlefield");
            if (b != null && b.isJsonArray()) for (JsonElement e : b.getAsJsonArray()) if (e.isJsonObject() && e.getAsJsonObject().has("same")) return true;
        }
        return false;
    }

    /** All it says, except its id (and one more field). */
    private static String without(JsonObject o, String field) {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, JsonElement> e : o.entrySet())
            if (!e.getKey().equals("id") && !e.getKey().equals(field)) s.append(e.getKey()).append('=').append(e.getValue()).append(';');
        return s.toString();
    }

    /** Packs state.stack in place. */
    static void pack(JsonObject state) {
        if (state == null || !state.has("stack") || !state.get("stack").isJsonArray()) return;
        JsonArray stack = state.getAsJsonArray("stack"), out = new JsonArray();
        Map<String, JsonElement> first = new HashMap<>();
        for (JsonElement e : stack) {
            JsonObject body = e.getAsJsonObject().deepCopy();
            JsonElement id = body.remove("id");
            JsonElement same = first.putIfAbsent(body.toString(), id);
            if (same == null) { out.add(e); continue; }
            JsonObject o = new JsonObject();
            o.add("id", id);
            o.add("same", same);
            out.add(o);
        }
        state.add("stack", out);
    }

    /** The reply's (or its smartStops') "packStack" (or "packCards"), or null when it says nothing. */
    static Boolean asked(JsonObject reply) { return asked(reply, "packStack"); }

    static Boolean asked(JsonObject reply, String what) {
        if (reply == null) return null;
        JsonElement p = reply.has(what) ? reply.get(what)
                : reply.has("smartStops") && reply.get("smartStops").isJsonObject() ? reply.getAsJsonObject("smartStops").get(what) : null;
        return p == null || !p.isJsonPrimitive() ? null : (Boolean) p.getAsBoolean();
    }

    /** A message for a page that doesn't read "same": its state's stack in full (nothing to do for most messages). */
    static void unpackAny(JsonObject message) {
        if (message != null && message.has("state") && message.get("state").isJsonObject()) unpackState(message.getAsJsonObject("state"));
    }

    static void unpackState(JsonObject state) {
        if (state != null && state.has("players")) for (JsonElement p : state.getAsJsonArray("players")) {
            JsonElement b = p.getAsJsonObject().get("battlefield");
            boolean packed = false;
            if (b != null && b.isJsonArray()) for (JsonElement e : b.getAsJsonArray()) packed |= e.isJsonObject() && e.getAsJsonObject().has("same");
            if (packed) p.getAsJsonObject().add("battlefield", unpack(b.getAsJsonArray()));
        }
        if (state == null || !state.has("stack") || !state.get("stack").isJsonArray()) return;
        for (JsonElement e : state.getAsJsonArray("stack")) if (e.isJsonObject() && e.getAsJsonObject().has("same")) { unpack(state); return; }
    }

    /** What the client does. */
    static void unpack(JsonObject state) { state.add("stack", unpack(state.getAsJsonArray("stack"))); }

    private static JsonArray unpack(JsonArray packed) {
        JsonArray out = new JsonArray();
        Map<Integer, JsonObject> by = new HashMap<>();
        for (JsonElement e : packed) {
            JsonObject o = e.getAsJsonObject();
            if (o.has("same")) {
                JsonObject full = by.get(o.get("same").getAsInt()).deepCopy();
                full.add("id", o.get("id"));
                if (o.has("src")) full.getAsJsonObject("source").add("id", o.get("src"));
                o = full;
            } else by.put(o.get("id").getAsInt(), o);
            out.add(o);
        }
        return out;
    }
}
