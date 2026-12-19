package com.mclauncher.app;

import android.content.Context;

import java.util.List;

/**
 * Placeholder runtime used until the native pieces (JRE, LWJGL3, GL bridge) are integrated.
 * It does not start the game; the activity shows the exact command that a real runtime would run.
 */
public final class StubGameRuntime implements GameRuntime {

    @Override
    public String javaPath(Context context) {
        return "java"; // replaced by the bundled JRE path in the real runtime
    }

    @Override
    public boolean isReady(Context context) {
        return false;
    }

    @Override
    public void launch(Context context, List<String> command) throws Exception {
        throw new UnsupportedOperationException(
                "Game runtime is not installed yet (JRE + LWJGL3 + OpenGL bridge still to be integrated).");
    }
}
