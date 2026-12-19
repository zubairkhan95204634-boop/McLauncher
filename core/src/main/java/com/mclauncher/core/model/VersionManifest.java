package com.mclauncher.core.model;

import java.util.ArrayList;
import java.util.List;

/** Mojang's version_manifest_v2.json. */
public class VersionManifest {
    public Latest latest;
    public List<Entry> versions = new ArrayList<>();

    public static class Latest {
        public String release;
        public String snapshot;
    }

    public static class Entry {
        public String id;
        public String type; // release, snapshot, old_beta, old_alpha
        public String url;
        public String sha1;
        public String releaseTime;
    }

    public Entry find(String id) {
        for (Entry e : versions) {
            if (e.id.equals(id)) return e;
        }
        return null;
    }
}
