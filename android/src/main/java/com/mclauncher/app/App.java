package com.mclauncher.app;

import android.app.Application;

/** Runs in every process of the app (launcher and :game), so crashes in either one get recorded. */
public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Diag.installCrashHandler(this);
        Diag.note(this, "process started");
    }
}
