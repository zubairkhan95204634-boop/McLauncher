package com.mclauncher.core.model;

import com.google.gson.JsonElement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** One version's JSON (versions/&lt;id&gt;/&lt;id&gt;.json). Only the fields a launcher needs. */
public class VersionMeta {
    public String id;
    public String type;
    public String mainClass;
    public String minecraftArguments; // legacy (pre-1.13)
    public String inheritsFrom;       // modded versions: merged with the parent by VersionMerger
    public String assets;
    public AssetIndexRef assetIndex;
    public Downloads downloads;
    public JavaVersion javaVersion;
    public List<Library> libraries = new ArrayList<>();
    public Arguments arguments;       // modern (1.13+)
    /** Version folder that holds the client jar (the parent's id for merged modded versions). Not part of the JSON. */
    public transient String jarId;

    public static class AssetIndexRef {
        public String id;
        public String sha1;
        public String url;
        public long size;
        public long totalSize;
    }

    public static class Downloads {
        public FileRef client;
    }

    public static class FileRef {
        public String path;
        public String url;
        public String sha1;
        public long size;
    }

    public static class JavaVersion {
        public String component;
        public int majorVersion;
    }

    /** Entries are either plain strings or {rules, value} objects, so they stay raw until resolved. */
    public static class Arguments {
        public List<JsonElement> game = new ArrayList<>();
        public List<JsonElement> jvm = new ArrayList<>();
    }

    public static class Rule {
        public String action; // allow / disallow
        public OsRule os;
        public Map<String, Boolean> features;
    }

    public static class OsRule {
        public String name;
        public String arch;
        public String version; // regex, ignored for now
    }

    public static class Library {
        public String name; // group:artifact:version[:classifier]
        public LibDownloads downloads;
        public List<Rule> rules;
        public Map<String, String> natives; // old style: os -> classifier
        public String url;                  // maven base url for libs without downloads.artifact
    }

    public static class LibDownloads {
        public FileRef artifact;
        public Map<String, FileRef> classifiers;
    }
}
