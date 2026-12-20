package com.mclauncher.core;

import com.mclauncher.core.model.VersionMeta;
import com.mclauncher.core.model.VersionMeta.Library;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Combines a modded version (Fabric, Forge, ...) with the vanilla version named in its inheritsFrom field. */
public final class VersionMerger {
    private VersionMerger() { }

    public static VersionMeta merge(VersionMeta child, VersionMeta parent) {
        VersionMeta m = new VersionMeta();
        m.id = child.id;
        m.type = child.type != null ? child.type : parent.type;
        m.mainClass = child.mainClass != null ? child.mainClass : parent.mainClass;
        m.minecraftArguments = child.minecraftArguments != null ? child.minecraftArguments : parent.minecraftArguments;
        m.assets = child.assets != null ? child.assets : parent.assets;
        m.assetIndex = child.assetIndex != null ? child.assetIndex : parent.assetIndex;
        m.javaVersion = child.javaVersion != null ? child.javaVersion : parent.javaVersion;

        boolean childHasClient = child.downloads != null && child.downloads.client != null;
        m.downloads = childHasClient ? child.downloads : parent.downloads;
        m.jarId = childHasClient ? child.id : (parent.jarId != null ? parent.jarId : parent.id);

        // Child libraries come first and win over parent libraries with the same group:artifact[:classifier].
        Set<String> seen = new HashSet<>();
        List<Library> libs = new ArrayList<>();
        for (Library lib : child.libraries) {
            if (seen.add(key(lib))) libs.add(lib);
        }
        for (Library lib : parent.libraries) {
            if (seen.add(key(lib))) libs.add(lib);
        }
        m.libraries = libs;

        if (child.arguments != null || parent.arguments != null) {
            VersionMeta.Arguments a = new VersionMeta.Arguments();
            if (parent.arguments != null) {
                a.game.addAll(parent.arguments.game);
                a.jvm.addAll(parent.arguments.jvm);
            }
            if (child.arguments != null) {
                a.game.addAll(child.arguments.game);
                a.jvm.addAll(child.arguments.jvm);
            }
            m.arguments = a;
        }
        return m;
    }

    private static String key(Library lib) {
        if (lib.name == null) return "unnamed:" + System.identityHashCode(lib);
        String[] p = lib.name.split(":");
        return p.length >= 2 ? p[0] + ":" + p[1] + (p.length > 3 ? ":" + p[3] : "") : lib.name;
    }
}
