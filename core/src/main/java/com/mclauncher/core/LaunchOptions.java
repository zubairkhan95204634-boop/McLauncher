package com.mclauncher.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Per-launch settings. */
public final class LaunchOptions {
    public String javaPath = "java";
    public Path gameDir;
    public int maxMemoryMb = 2048;
    public Integer width;
    public Integer height;
    public List<String> extraJvmArgs = new ArrayList<>();
    public String launcherName = "MCLauncher";
    public String launcherVersion = "0.1";
    public Os os = Os.current();
}
