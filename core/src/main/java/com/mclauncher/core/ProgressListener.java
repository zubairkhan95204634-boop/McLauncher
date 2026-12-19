package com.mclauncher.core;

/** Progress callback for installs. May be called from worker threads. */
public interface ProgressListener {
    void onProgress(String stage, int done, int total);

    ProgressListener NONE = (stage, done, total) -> { };
}
