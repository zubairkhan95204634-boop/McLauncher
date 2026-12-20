package com.mclauncher.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the game's JVM. Declared with android:process=":game" in the manifest, so every launch
 * gets a fresh process (a process can only create one JVM). For now it shows the game's console
 * output; the graphics surface is the next milestone.
 */
public class GameActivity extends Activity {
    public static final String EXTRA_MAJOR = "major";
    public static final String EXTRA_JVM_ARGS = "jvmArgs";
    public static final String EXTRA_MAIN = "mainClass";
    public static final String EXTRA_APP_ARGS = "appArgs";
    public static final String EXTRA_GAME_DIR = "gameDir";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView logView;
    private ScrollView scroll;
    private File logFile;
    private volatile String finalStatus = "starting...";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        logView = new TextView(this);
        logView.setTextSize(11);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);
        logView.setTextIsSelectable(true);
        logView.setPadding(pad, pad, pad, pad);
        scroll = new ScrollView(this);
        scroll.addView(logView);
        setContentView(scroll);

        File gameDir = new File(getIntent().getStringExtra(EXTRA_GAME_DIR));
        File logs = new File(gameDir, "logs");
        logs.mkdirs();
        logFile = new File(logs, "mclauncher-latest.log");

        final int major = getIntent().getIntExtra(EXTRA_MAJOR, 17);
        final String[] jvmArgs = getIntent().getStringArrayExtra(EXTRA_JVM_ARGS);
        final String mainClass = getIntent().getStringExtra(EXTRA_MAIN);
        final String[] appArgs = getIntent().getStringArrayExtra(EXTRA_APP_ARGS);

        Thread t = new Thread(() -> runGame(major, jvmArgs, mainClass, appArgs, gameDir), "jvm-main");
        t.start();
        refreshLoop();
    }

    private void runGame(int major, String[] jvmArgs, String mainClass, String[] appArgs, File gameDir) {
        try {
            File runtime = RuntimeInstaller.ensure(this, major);
            File libJvm = RuntimeInstaller.findLibJvm(runtime);
            File home = RuntimeInstaller.javaHome(libJvm);
            File tmp = new File(getCacheDir(), "jvm-tmp");
            tmp.mkdirs();

            JvmBridge.redirectOutput(logFile.getAbsolutePath());

            // Library folders of the runtime (lib, lib/aarch64, lib/server, lib/jli ...).
            StringBuilder ld = new StringBuilder();
            collectLibDirs(new File(home, "lib"), ld, 3);
            Os.setenv("LD_LIBRARY_PATH", ld.toString(), true);
            Os.setenv("JAVA_HOME", home.getAbsolutePath(), true);
            Os.setenv("HOME", gameDir.getAbsolutePath(), true);
            Os.setenv("TMPDIR", tmp.getAbsolutePath(), true);

            // Android only reads LD_LIBRARY_PATH at process start, so load the launcher library explicitly.
            File jli = findFile(new File(home, "lib"), "libjli.so", 4);
            if (jli != null) JvmBridge.preload(jli.getAbsolutePath());

            List<String> opts = new ArrayList<>();
            opts.add("-Djava.home=" + home.getAbsolutePath());
            opts.add("-Djava.io.tmpdir=" + tmp.getAbsolutePath());
            opts.add("-Duser.home=" + gameDir.getAbsolutePath());
            opts.add("-Duser.dir=" + gameDir.getAbsolutePath());
            opts.add("-Dos.name=Linux");
            for (int i = 0; i < jvmArgs.length; i++) {
                String a = jvmArgs[i];
                // The JNI invocation API has no -cp switch; the java launcher normally translates it.
                if ((a.equals("-cp") || a.equals("-classpath")) && i + 1 < jvmArgs.length) {
                    opts.add("-Djava.class.path=" + jvmArgs[++i]);
                } else {
                    opts.add(a);
                }
            }

            System.out.println("MCLauncher: starting JVM " + major + " from " + libJvm);
            int rc = JvmBridge.run(libJvm.getAbsolutePath(), opts.toArray(new String[0]), mainClass, appArgs);
            finalStatus = describe(rc);
        } catch (Throwable e) {
            finalStatus = "Launch error: " + e;
        }
    }

    private static String describe(int rc) {
        switch (rc) {
            case 0: return "Game main() returned normally.";
            case 1: return "Game main() threw an exception (see the log above).";
            case -1: return "Could not load libjvm.so (see the dlopen message above).";
            case -2: return "libjvm.so has no JNI_CreateJavaVM.";
            case -3: return "The JVM refused to start (bad JVM option or not enough memory).";
            case -4: return "Main class or main() not found on the classpath.";
            default: return "Finished with code " + rc;
        }
    }

    private static void collectLibDirs(File dir, StringBuilder out, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null || depth < 0) return;
        boolean hasSo = false;
        for (File k : kids) {
            if (k.isFile() && k.getName().endsWith(".so")) hasSo = true;
        }
        if (hasSo) {
            if (out.length() > 0) out.append(':');
            out.append(dir.getAbsolutePath());
        }
        for (File k : kids) {
            if (k.isDirectory()) collectLibDirs(k, out, depth - 1);
        }
    }

    private static File findFile(File dir, String name, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null || depth < 0) return null;
        for (File k : kids) {
            if (k.isFile() && k.getName().equals(name)) return k;
        }
        for (File k : kids) {
            if (k.isDirectory()) {
                File r = findFile(k, name, depth - 1);
                if (r != null) return r;
            }
        }
        return null;
    }

    private void refreshLoop() {
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                logView.setText(readTail(logFile, 12000) + "\n\n[" + finalStatus + "]");
                scroll.fullScroll(ScrollView.FOCUS_DOWN);
                ui.postDelayed(this, 1000);
            }
        }, 500);
    }

    private static String readTail(File f, int maxBytes) {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long len = r.length();
            long start = Math.max(0, len - maxBytes);
            r.seek(start);
            byte[] b = new byte[(int) (len - start)];
            r.readFully(b);
            return new String(b, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }
}
