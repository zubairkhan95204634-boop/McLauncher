package com.mclauncher.core;

import com.mclauncher.core.model.VersionMeta;

import java.nio.file.Path;
import java.util.List;

/** Everything the launch step needs after a version has been installed. */
public final class InstallResult {
    public final VersionMeta meta;
    /** Libraries followed by the client jar. */
    public final List<Path> classpath;
    /** Old-style native jars that must be extracted into {@link #nativesDir}. */
    public final List<Path> nativeJars;
    public final Path assetsRoot;
    public final Path nativesDir;

    public InstallResult(VersionMeta meta, List<Path> classpath, List<Path> nativeJars,
                         Path assetsRoot, Path nativesDir) {
        this.meta = meta;
        this.classpath = classpath;
        this.nativeJars = nativeJars;
        this.assetsRoot = assetsRoot;
        this.nativesDir = nativesDir;
    }
}
