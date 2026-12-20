package com.mclauncher.core;

import com.google.gson.Gson;
import com.mclauncher.core.model.AssetIndex;
import com.mclauncher.core.model.VersionManifest;
import com.mclauncher.core.model.VersionMeta;
import com.mclauncher.core.model.VersionMeta.FileRef;
import com.mclauncher.core.model.VersionMeta.Library;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** Downloads a Minecraft version (client jar, libraries, assets) into a .minecraft-style folder. */
public final class GameInstaller {
    public static final String MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    public static final String ASSET_URL = "https://resources.download.minecraft.net/";

    /** One file to download. */
    public static final class Job {
        public final String url;
        public final Path dest;
        public final String sha1;

        public Job(String url, Path dest, String sha1) {
            this.url = url;
            this.dest = dest;
            this.sha1 = sha1;
        }
    }

    /** What a version needs on disk, computed without touching the network. */
    public static final class Plan {
        public final List<Job> jobs = new ArrayList<>();
        public final List<Path> classpath = new ArrayList<>();
        public final List<Path> nativeJars = new ArrayList<>();
    }

    private final Gson gson = new Gson();
    private final Path root;
    private final Os os;
    private final Set<String> features;

    public GameInstaller(Path root, Os os, Set<String> features) {
        this.root = root;
        this.os = os;
        this.features = features;
    }

    public VersionManifest fetchManifest() throws IOException {
        return gson.fromJson(Downloader.fetchString(MANIFEST_URL), VersionManifest.class);
    }

    public InstallResult install(String versionId, ProgressListener l) throws IOException {
        InstallResult r = installMeta(loadVersion(versionId, l), l);
        Files.deleteIfExists(installMarker(versionId));
        markInstalled(versionId);
        return r;
    }

    /** File whose presence says this version finished a full install (all downloads verified). */
    public Path installMarker(String versionId) {
        return root.resolve("versions").resolve(versionId).resolve(".mcl_installed");
    }

    public boolean isInstalled(String versionId) {
        return Files.isRegularFile(installMarker(versionId));
    }

    public void markInstalled(String versionId) throws IOException {
        Files.createFile(installMarker(versionId));
    }

    /** Same as {@link #install} but reads only what is already on disk: no network, no downloads. */
    public InstallResult resolveInstalled(String versionId) throws IOException {
        VersionMeta meta = readFromDisk(versionId);
        Plan plan = planLibraries(meta);
        Path nativesDir = root.resolve("versions").resolve(meta.id).resolve("natives");
        return new InstallResult(meta, plan.classpath, plan.nativeJars, root.resolve("assets"), nativesDir);
    }

    private VersionMeta readFromDisk(String versionId) throws IOException {
        Path json = root.resolve("versions").resolve(versionId).resolve(versionId + ".json");
        if (!Files.isRegularFile(json)) throw new IOException("Version " + versionId + " is not installed");
        VersionMeta meta = gson.fromJson(new String(Files.readAllBytes(json), StandardCharsets.UTF_8), VersionMeta.class);
        if (meta.inheritsFrom != null && !meta.inheritsFrom.isEmpty()) {
            meta = VersionMerger.merge(meta, readFromDisk(meta.inheritsFrom));
        }
        return meta;
    }

    /**
     * Loads a version JSON. Vanilla versions are downloaded from the manifest; versions that only exist on disk
     * (Fabric/Forge profiles, or any version while offline) are read from versions/&lt;id&gt;/&lt;id&gt;.json.
     * Modded versions are merged with the version they inherit from.
     */
    public VersionMeta loadVersion(String versionId, ProgressListener l) throws IOException {
        Path json = root.resolve("versions").resolve(versionId).resolve(versionId + ".json");
        VersionManifest.Entry entry = null;
        IOException manifestError = null;
        try {
            entry = fetchManifest().find(versionId);
        } catch (IOException ex) {
            manifestError = ex;
        }
        if (entry != null) {
            l.onProgress("version", 0, 1);
            Downloader.download(entry.url, json, entry.sha1);
            l.onProgress("version", 1, 1);
        } else if (!Files.isRegularFile(json)) {
            throw manifestError != null ? manifestError : new IOException("Unknown version: " + versionId);
        }
        VersionMeta meta = gson.fromJson(new String(Files.readAllBytes(json), StandardCharsets.UTF_8), VersionMeta.class);
        if (meta.inheritsFrom != null && !meta.inheritsFrom.isEmpty()) {
            meta = VersionMerger.merge(meta, loadVersion(meta.inheritsFrom, l));
        }
        return meta;
    }

    /** Installs from an already-loaded version JSON (also handy for offline tests). */
    public InstallResult installMeta(VersionMeta meta, ProgressListener l) throws IOException {
        Plan plan = planLibraries(meta);
        runJobs(plan.jobs, l);

        Path assetsRoot = root.resolve("assets");
        if (meta.assetIndex != null) {
            Path idx = assetsRoot.resolve("indexes").resolve(meta.assetIndex.id + ".json");
            Downloader.download(meta.assetIndex.url, idx, meta.assetIndex.sha1);
            AssetIndex index = gson.fromJson(new String(Files.readAllBytes(idx), StandardCharsets.UTF_8), AssetIndex.class);
            List<Job> assetJobs = new ArrayList<>();
            for (AssetIndex.Obj o : index.objects.values()) {
                String prefix = o.hash.substring(0, 2);
                assetJobs.add(new Job(ASSET_URL + prefix + "/" + o.hash,
                        assetsRoot.resolve("objects").resolve(prefix).resolve(o.hash), o.hash));
            }
            runJobs(assetJobs, l);
            copyLegacyAssets(index, assetsRoot);
        }

        Path nativesDir = root.resolve("versions").resolve(meta.id).resolve("natives");
        return new InstallResult(meta, plan.classpath, plan.nativeJars, assetsRoot, nativesDir);
    }

    /** Works out libraries, natives and the client jar for this platform. No network access. */
    public Plan planLibraries(VersionMeta meta) {
        Plan plan = new Plan();
        Path libs = root.resolve("libraries");
        for (Library lib : meta.libraries) {
            if (!Rules.allowed(lib.rules, os, features)) continue;

            FileRef a = lib.downloads != null ? lib.downloads.artifact : null;
            if (a != null && a.path != null) {
                Path p = libs.resolve(a.path);
                if (a.url != null && !a.url.isEmpty()) plan.jobs.add(new Job(a.url, p, a.sha1));
                plan.classpath.add(p);
            } else if (a == null && lib.url != null && lib.name != null) {
                String rel = mavenPath(lib.name, null);
                Path p = libs.resolve(rel);
                plan.jobs.add(new Job(lib.url + rel, p, null));
                plan.classpath.add(p);
            }

            if (lib.natives != null && lib.natives.containsKey(os.name)
                    && lib.downloads != null && lib.downloads.classifiers != null) {
                String cls = lib.natives.get(os.name).replace("${arch}", os.arch.equals("x86") ? "32" : "64");
                FileRef f = lib.downloads.classifiers.get(cls);
                if (f != null && f.path != null) {
                    Path p = libs.resolve(f.path);
                    plan.jobs.add(new Job(f.url, p, f.sha1));
                    plan.nativeJars.add(p);
                }
            }
        }
        if (meta.downloads != null && meta.downloads.client != null) {
            String jarId = meta.jarId != null ? meta.jarId : meta.id;
            Path jar = root.resolve("versions").resolve(jarId).resolve(jarId + ".jar");
            plan.jobs.add(new Job(meta.downloads.client.url, jar, meta.downloads.client.sha1));
            plan.classpath.add(jar);
        }
        return plan;
    }

    /** group:artifact:version[:classifier] -> group/path/artifact/version/artifact-version[-classifier].jar */
    public static String mavenPath(String name, String classifierOverride) {
        String[] p = name.split(":");
        String classifier = classifierOverride != null ? classifierOverride : (p.length > 3 ? p[3] : null);
        return p[0].replace('.', '/') + "/" + p[1] + "/" + p[2] + "/" + p[1] + "-" + p[2]
                + (classifier != null ? "-" + classifier : "") + ".jar";
    }

    private void copyLegacyAssets(AssetIndex index, Path assetsRoot) throws IOException {
        if (!index.virtual && !index.map_to_resources) return;
        Path target = index.virtual ? assetsRoot.resolve("virtual").resolve("legacy") : root.resolve("resources");
        for (Map.Entry<String, AssetIndex.Obj> e : index.objects.entrySet()) {
            String hash = e.getValue().hash;
            Path src = assetsRoot.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
            Path dst = target.resolve(e.getKey());
            if (Files.exists(dst)) continue;
            Files.createDirectories(dst.getParent());
            Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void runJobs(List<Job> jobs, ProgressListener l) throws IOException {
        Map<Path, Job> unique = new LinkedHashMap<>();
        for (Job j : jobs) unique.put(j.dest, j);
        final int total = unique.size();
        final AtomicInteger done = new AtomicInteger();
        ExecutorService ex = Executors.newFixedThreadPool(8);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (final Job j : unique.values()) {
                futures.add(ex.submit(() -> {
                    Downloader.download(j.url, j.dest, j.sha1);
                    l.onProgress("download", done.incrementAndGet(), total);
                    return null;
                }));
            }
            for (Future<Object> f : futures) {
                try {
                    f.get();
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IOException(ie);
                } catch (ExecutionException ee) {
                    Throwable c = ee.getCause();
                    throw c instanceof IOException ? (IOException) c : new IOException(c);
                }
            }
        } finally {
            ex.shutdownNow();
        }
    }
}
