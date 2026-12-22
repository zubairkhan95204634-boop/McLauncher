package com.mclauncher.app;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.PrintWriter;
import java.io.RandomAccessFile;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Diagnostics that survive a dead process. Notes go to the app's internal storage (always writable)
 * from every process of the app, so after a crash the log still says which process got how far.
 */
public final class Diag {
    private Diag() { }

    private static File dir(Context c) {
        File d = new File(c.getApplicationContext().getFilesDir(), "diag");
        d.mkdirs();
        return d;
    }

    private static String processName() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/cmdline"))) {
            String s = r.readLine();
            if (s != null) {
                int z = s.indexOf('\0');
                s = z >= 0 ? s.substring(0, z) : s;
                int colon = s.indexOf(':');
                return colon >= 0 ? s.substring(colon) : "main";
            }
        } catch (Exception ignored) {
            // fall through
        }
        return "?";
    }

    private static void append(File f, String text) {
        try (FileOutputStream out = new FileOutputStream(f, true)) {
            out.write(text.getBytes("UTF-8"));
        } catch (Exception ignored) {
            // diagnostics are best effort
        }
    }

    public static void note(Context c, String line) {
        String time = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new Date());
        append(new File(dir(c), "trace.log"), time + " [" + processName() + "] " + line + "\n");
    }

    /** Notes a problem with its full stack trace, including every "caused by". */
    public static void noteError(Context c, String what, Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        note(c, what + ": " + sw);
    }

    /** Clears the previous attempt's notes. Call when the user starts a new launch. */
    public static void reset(Context c) {
        new File(dir(c), "trace.log").delete();
        new File(dir(c), "crash.log").delete();
    }

    /** Writes any uncaught Java exception of this process to crash.log, then lets the process die as usual. */
    public static void installCrashHandler(Context c) {
        final Context app = c.getApplicationContext();
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            append(new File(dir(app), "crash.log"),
                    "Uncaught exception in " + processName() + " / " + thread.getName() + ":\n" + sw + "\n");
            note(app, "CRASH: " + e);
            if (old != null) old.uncaughtException(thread, e);
        });
    }

    /** Everything useful in one text: notes, crash report, the game's console output and the JVM crash file. */
    public static String readAll(Context c, File gameDir) {
        StringBuilder sb = new StringBuilder();
        section(sb, "steps", read(new File(dir(c), "trace.log"), 8000));
        section(sb, "crash", read(new File(dir(c), "crash.log"), 8000));
        section(sb, "game output", read(new File(gameDir, "logs/mclauncher-latest.log"), 14000));
        section(sb, "jvm crash report", read(new File(gameDir, "logs/hs_err.log"), 5000));
        return sb.length() == 0 ? "(nothing was recorded yet)" : sb.toString();
    }

    private static void section(StringBuilder sb, String title, String body) {
        if (body.trim().isEmpty()) return;
        sb.append("==== ").append(title).append(" ====\n").append(body).append("\n\n");
    }

    private static String read(File f, int maxBytes) {
        if (!f.isFile()) return "";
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
