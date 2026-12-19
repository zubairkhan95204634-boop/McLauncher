package com.mclauncher.core;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.mclauncher.core.model.VersionMeta;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Mojang rule evaluation and argument-list resolution. */
public final class Rules {
    private static final Gson GSON = new Gson();
    private static final Type RULES_TYPE = new TypeToken<List<VersionMeta.Rule>>() { }.getType();

    private Rules() { }

    /** No rules = allowed. Otherwise the last matching rule wins; nothing matching = disallowed. */
    public static boolean allowed(List<VersionMeta.Rule> rules, Os os, Set<String> features) {
        if (rules == null || rules.isEmpty()) return true;
        boolean allowed = false;
        for (VersionMeta.Rule r : rules) {
            if (matches(r, os, features)) allowed = "allow".equals(r.action);
        }
        return allowed;
    }

    private static boolean matches(VersionMeta.Rule r, Os os, Set<String> features) {
        if (r.os != null) {
            if (r.os.name != null && !r.os.name.equals(os.name)) return false;
            if (r.os.arch != null && !r.os.arch.equals(os.arch)) return false;
        }
        if (r.features != null) {
            for (Map.Entry<String, Boolean> e : r.features.entrySet()) {
                boolean has = features.contains(e.getKey());
                if (has != Boolean.TRUE.equals(e.getValue())) return false;
            }
        }
        return true;
    }

    /** Turns the raw "arguments.game"/"arguments.jvm" list into plain strings for this platform. */
    public static List<String> resolveArgs(List<JsonElement> raw, Os os, Set<String> features) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (JsonElement el : raw) {
            if (el.isJsonPrimitive()) {
                out.add(el.getAsString());
                continue;
            }
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            List<VersionMeta.Rule> rules = obj.has("rules") ? GSON.fromJson(obj.get("rules"), RULES_TYPE) : null;
            if (!allowed(rules, os, features)) continue;
            JsonElement val = obj.get("value");
            if (val == null) continue;
            if (val.isJsonArray()) {
                for (JsonElement v : val.getAsJsonArray()) out.add(v.getAsString());
            } else {
                out.add(val.getAsString());
            }
        }
        return out;
    }
}
