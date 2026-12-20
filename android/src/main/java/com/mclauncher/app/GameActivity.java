package com.mclauncher.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.RandomAccessFile;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the game's JVM and shows the game's console output.
 *
 * Declared with android:process=":game": every launch gets a fresh process, because a process can
 * only create one JVM. With EXTRA_VIEW_ONLY it just shows the last log without starting anything.
 * Every step is written to the log file straight away, so the log still tells how far the launch
 * got when the whole process dies (for example on a native crash).
 */
public class GameActivity extends Activity {
    public static final String EXTRA_MAJOR = "major";
    public static final String EXTRA_JVM_ARGS = "jvmArgs";
    public static final String EXTRA_MAIN = "mainClass";
    public static final String EXTRA_APP_ARGS = "appArgs";
    public static final String EXTRA_GAME_DIR = "gameDir";
    public static final String EXTRA_VIEW_ONLY = "viewOnly";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView logView;
    private ScrollView scroll;
    private File logFile;
    private volatile String finalStatus = "";
    private boolean viewOnly;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        File gameDir = new File(getIntent().getStringExtra(EXTRA_GAME_DIR));
        File logs = new File(gameDir, "logs");
        logs.mkdirs();
        logFile = new File(logs, "mclauncher-latest.log");
        viewOnly = getIntent().getBooleanExtra(EXTRA_VIEW_ONLY, false);

        buildUi();

        if (viewOnly) {
            refreshLoop();
            return;
        }

        try {
            new FileOutputStream(logFile, false).close(); // start a fresh log
        } catch (Exception ignored) {
            // the log is best effort
        }
        log("launch requested, pid " + android.os.Process.myPid());
        installCrashHandler();

        final int major = getIntent().getIntExtra(EXTRA_MAJOR, 17);
        final String[] jvmArgs = getIntent().getStringArrayExtra(EXTRA_JVM_ARGS);
        final String mainClass = getIntent().getStringExtra(EXTRA_MAIN);
        final String[] appArgs = getIntent().getStringArrayExtra(EXTRA_APP_ARGS);
        finalStatus = "starting...";

        Thread t = new Thread(() -> runGame(major, jvmArgs, mainClass, appArgs, gameDir), "jvm-main");
        t.start();
        refreshLoop();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // The JVM cannot be restarted in this process, so never let it be reused.
        if (!viewOnly && isFinishing()) android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void buildUi() {
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (12 * d);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0F1210);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(pad, (int) (28 * d), pad, pad);
        bar.setBackgroundColor(0xFF1A201C);

        TextView title = new TextView(this);
        title.setText(viewOnly ? "Last log" : "Game log");
        title.setTextColor(0xFFEAF2EA);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        bar.addView(smallButton("COPY", v -> copyLog()));
        bar.addView(smallButton("CLOSE", v -> finish()));
        root.addView(bar);

        logView = new TextView(this);
        logView.setTextSize(11);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextColor(0xFFC8E6C9);
        logView.setTextIsSelectable(true);
        logView.setPadding(pad, pad, pad, pad);
        scroll = new ScrollView(this);
        scroll.addView(logView);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private Button smallButton(String text, View.OnClickListener l) {
        float d = getResources().getDisplayMetrics().density;
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(0xFFEAF2EA);
        b.setTextSize(12);
        b.setAllCaps(true);
        b.setOnClickListener(l);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF2E7D32);
        bg.setCornerRadius(10 * d);
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, (int) (38 * d));
        lp.leftMargin = (int) (8 * d);
        b.setLayoutParams(lp);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        return b;
    }

    private void copyLog() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("MCLauncher log", readTail(logFile, 60000)));
        Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show();
    }

    /** Appends one line to the log file right away. Safe to call from any thread. */
    private void log(String line) {
        try (FileOutputStream out = new FileOutputStream(logFile, true)) {
            out.write(("[launcher] " + line + "\n").getBytes("UTF-8"));
        } catch (Exception ignored) {
            // the log is best effort
        }
    }

    private void installCrashHandler() {
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            log("UNCAUGHT in " + thread.getName() + ":\n" + sw);
            if (old != null) old.uncaughtException(thread, e);
        });
    }

    private void runGame(int major, String[] jvmArgs, String mainClass, String[] appArgs, File gameDir) {
        try {
            log("step 1: unpacking Java " + major + " runtime if needed");
            File runtime = RuntimeInstaller.ensure(this, major);
            File libJvm = RuntimeInstaller.findLibJvm(runtime);
            File home = RuntimeInstaller.javaHome(libJvm);
            log("libjvm: " + libJvm);
            log("java.home: " + home);
            File tmp = new File(getCacheDir(), "jvm-tmp");
            tmp.mkdirs();

            log("step 2: loading native bridge");
            JvmBridge.redirectOutput(logFile.getAbsolutePath());

            StringBuilder ld = new StringBuilder();
            collectLibDirs(new File(home, "lib"), ld, 3);
            Os.setenv("LD_LIBRARY_PATH", ld.toString(), true);
            Os.setenv("JAVA_HOME", home.getAbsolutePath(), true);
            Os.setenv("HOME", gameDir.getAbsolutePath(), true);
            Os.setenv("TMPDIR", tmp.getAbsolutePath(), true);

            log("step 3: preloading libjli");
            File jli = findFile(new File(home, "lib"), "libjli.so", 4);
            if (jli != null) log("libjli preload " + (JvmBridge.preload(jli.getAbsolutePath()) ? "ok" : "failed"));

            List<String> opts = new ArrayList<>();
            opts.add("-Djava.home=" + home.getAbsolutePath());
            opts.add("-Djava.io.tmpdir=" + tmp.getAbsolutePath());
            opts.add("-Duser.home=" + gameDir.getAbsolutePath());
            opts.add("-Duser.dir=" + gameDir.getAbsolutePath());
            opts.add("-XX:ErrorFile=" + new File(gameDir, "logs/hs_err.log").getAbsolutePath());
            for (int i = 0; i < jvmArgs.length; i++) {
                String a = jvmArgs[i];
                // The JNI invocation API has no -cp switch; the java launcher normally translates it.
                if ((a.equals("-cp") || a.equals("-classpath")) && i + 1 < jvmArgs.length) {
                    opts.add("-Djava.class.path=" + jvmArgs[++i]);
                } else {
                    opts.add(a);
                }
            }

            log("step 4: starting JVM (" + opts.size() + " options), main " + mainClass);
            int rc = JvmBridge.run(libJvm.getAbsolutePath(), opts.toArray(new String[0]), mainClass, appArgs);
            log("JvmBridge.run returned " + rc);
            finalStatus = describe(rc);
        } catch (Throwable e) {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            log("EXCEPTION:\n" + sw);
            finalStatus = "Launch error: " + e;
        }
    }

    private static String describe(int rc) {
        switch (rc) {
            case 0: return "Game main() returned normally.";
            case 1: return "Game main() threw an exception (see the log).";
            case -1: return "Could not load libjvm.so (see the dlopen message in the log).";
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
                String text = readTail(logFile, 14000);
                if (text.isEmpty()) text = "(log is empty)";
                if (!finalStatus.isEmpty()) text += "\n\n== " + finalStatus + " ==";
                logView.setText(text);
                scroll.fullScroll(ScrollView.FOCUS_DOWN);
                ui.postDelayed(this, 1000);
            }
        }, 300);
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
