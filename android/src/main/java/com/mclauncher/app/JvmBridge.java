package com.mclauncher.app;

/** Thin wrapper over the native JVM launcher (jvm_launcher.c). Use only inside the :game process. */
public final class JvmBridge {
    static {
        System.loadLibrary("mcl_jvm");
    }

    private JvmBridge() { }

    /** Sends the process's stdout and stderr to this file. */
    public static native boolean redirectOutput(String path);

    /** dlopen with an absolute path, so libraries loaded later by name can resolve it. */
    public static native boolean preload(String path);

    /** See jvm_launcher.c for the return codes. */
    public static native int run(String libjvmPath, String[] jvmArgs, String mainClass, String[] appArgs);
}
