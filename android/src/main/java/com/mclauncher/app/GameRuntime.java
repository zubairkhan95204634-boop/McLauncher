package com.mclauncher.app;

import android.content.Context;

import java.util.List;

/**
 * The part that actually starts the game on the phone.
 *
 * Minecraft Java cannot run on stock Android by itself: it needs an ARM Java runtime (JRE),
 * LWJGL3 built for Android and an OpenGL translation layer (what PojavLauncher ships).
 * Everything above this interface (versions, downloads, launch command) is already portable;
 * a real implementation of this interface plugs those native pieces in.
 */
public interface GameRuntime {

    /** Path of the java executable / JRE home this runtime provides, or null if not installed. */
    String javaPath(Context context);

    /** True once the runtime and graphics layer are installed and can start a game. */
    boolean isReady(Context context);

    /**
     * Starts the game with the command line produced by core's LaunchCommandBuilder.
     * @throws Exception if the game cannot be started
     */
    void launch(Context context, List<String> command) throws Exception;
}
