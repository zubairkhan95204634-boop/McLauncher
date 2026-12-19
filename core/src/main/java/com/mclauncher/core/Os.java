package com.mclauncher.core;

/** Describes the platform the game will run on (used for Mojang rule matching). */
public final class Os {
    /** "linux", "windows" or "osx" (Mojang's names). */
    public final String name;
    /** "x86", "x86_64" or "arm64". */
    public final String arch;

    public Os(String name, String arch) {
        this.name = name;
        this.arch = arch;
    }

    public static Os current() {
        String n = System.getProperty("os.name", "").toLowerCase();
        String a = System.getProperty("os.arch", "").toLowerCase();
        String name = n.contains("win") ? "windows"
                : (n.contains("mac") || n.contains("darwin")) ? "osx" : "linux";
        String arch = (a.contains("aarch64") || a.contains("arm64")) ? "arm64"
                : (a.equals("x86") || a.equals("i386") || a.equals("i686")) ? "x86" : "x86_64";
        return new Os(name, arch);
    }

    /** Android runs the game like Linux/arm64 (this is also what PojavLauncher does). */
    public static Os androidArm64() {
        return new Os("linux", "arm64");
    }
}
