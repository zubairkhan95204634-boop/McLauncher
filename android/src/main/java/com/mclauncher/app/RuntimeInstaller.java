package com.mclauncher.app;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Unpacks the Java runtime bundled in assets/runtime/jre&lt;major&gt;.zip (an ARM64 OpenJDK build)
 * into the app's private storage, once per runtime.
 */
public final class RuntimeInstaller {
    private RuntimeInstaller() { }

    public static File dir(Context c, int major) {
        return new File(c.getFilesDir(), "runtime/jre" + major);
    }

    public static boolean isInstalled(Context c, int major) {
        return new File(dir(c, major), ".installed").isFile() && findLibJvm(dir(c, major)) != null;
    }

    /** Extracts the runtime if needed. @throws IOException if the zip is not bundled or cannot be unpacked */
    public static File ensure(Context c, int major) throws IOException {
        File target = dir(c, major);
        if (isInstalled(c, major)) return target;
        deleteRecursively(target);
        if (!target.mkdirs()) throw new IOException("Cannot create " + target);

        InputStream raw;
        try {
            raw = c.getAssets().open("runtime/jre" + major + ".zip");
        } catch (IOException e) {
            throw new IOException("Java " + major + " runtime is not bundled in this build (assets/runtime/jre" + major + ".zip)", e);
        }
        String base = target.getCanonicalPath() + File.separator;
        try (ZipInputStream zin = new ZipInputStream(raw)) {
            ZipEntry e;
            byte[] buf = new byte[65536];
            while ((e = zin.getNextEntry()) != null) {
                File out = new File(target, e.getName());
                if (!out.getCanonicalPath().startsWith(base)) continue; // zip-slip guard
                if (e.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                out.getParentFile().mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = zin.read(buf)) > 0) os.write(buf, 0, n);
                }
                // Keep the executable bit: ART and the linker want real permissions on shared libraries.
                out.setReadable(true, false);
                out.setExecutable(true, false);
            }
        }
        if (findLibJvm(target) == null) throw new IOException("libjvm.so not found inside the runtime zip");
        new File(target, ".installed").createNewFile();
        return target;
    }

    /** Finds .../server/libjvm.so anywhere under the runtime folder. */
    public static File findLibJvm(File root) {
        return find(root, "libjvm.so", 6);
    }

    /** The java.home: the folder that contains "lib". */
    public static File javaHome(File libJvm) {
        File f = libJvm.getParentFile();
        while (f != null && !f.getName().equals("lib")) f = f.getParentFile();
        return f != null ? f.getParentFile() : libJvm.getParentFile();
    }

    private static File find(File dir, String name, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null || depth < 0) return null;
        for (File k : kids) {
            if (k.isFile() && k.getName().equals(name)) return k;
        }
        for (File k : kids) {
            if (k.isDirectory()) {
                File r = find(k, name, depth - 1);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static void deleteRecursively(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) deleteRecursively(k);
        }
        f.delete();
    }
}
