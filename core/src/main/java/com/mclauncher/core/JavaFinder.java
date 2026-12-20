package com.mclauncher.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds Java installs on a PC and picks one that is new enough for a Minecraft version. */
public final class JavaFinder {
    private static final Pattern VERSION = Pattern.compile("version \"(\\d+)(?:\\.(\\d+))?");

    private JavaFinder() { }

    /** One working Java. {@code command} is what to put first in the launch command. */
    public static final class JavaInstall {
        public final String command;
        public final int major;

        public JavaInstall(String command, int major) {
            this.command = command;
            this.major = major;
        }

        @Override
        public String toString() {
            return "Java " + major + " (" + command + ")";
        }
    }

    /** "1.8.0_392" -> 8, "17.0.9" -> 17, "21" -> 21. Returns -1 if the text has no version. */
    public static int parseMajor(String javaVersionOutput) {
        Matcher m = VERSION.matcher(javaVersionOutput);
        if (!m.find()) return -1;
        int first = Integer.parseInt(m.group(1));
        if (first == 1 && m.group(2) != null) return Integer.parseInt(m.group(2));
        return first;
    }

    /** Smallest installed major version that is at least {@code requiredMajor}, or null if none is. */
    public static JavaInstall pick(List<JavaInstall> installs, int requiredMajor) {
        JavaInstall best = null;
        for (JavaInstall j : installs) {
            if (j.major >= requiredMajor && (best == null || j.major < best.major)) best = j;
        }
        return best;
    }

    /** Runs "java -version" on the command. Returns null if it does not run or is not a Java. */
    public static JavaInstall probe(String command) {
        Process p = null;
        try {
            p = new ProcessBuilder(command, "-version").redirectErrorStream(true).start();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = p.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            int major = parseMajor(new String(out.toByteArray(), StandardCharsets.UTF_8));
            return major > 0 ? new JavaInstall(command, major) : null;
        } catch (IOException e) {
            return null;
        } finally {
            if (p != null) p.destroy();
        }
    }

    /** Looks at this launcher's own Java, JAVA_HOME, PATH and the usual install folders. */
    public static List<JavaInstall> findAll() {
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        String exe = windows ? "java.exe" : "java";

        Map<String, String> candidates = new LinkedHashMap<>(); // real path -> command
        addCandidate(candidates, Paths.get(System.getProperty("java.home", ""), "bin", exe));
        String javaHome = System.getenv("JAVA_HOME");
        if (javaHome != null && !javaHome.isEmpty()) addCandidate(candidates, Paths.get(javaHome, "bin", exe));

        List<Path> roots = new ArrayList<>();
        String home = System.getProperty("user.home", "");
        roots.add(Paths.get("/usr/lib/jvm"));
        roots.add(Paths.get("/usr/java"));
        roots.add(Paths.get(home, ".sdkman", "candidates", "java"));
        roots.add(Paths.get(home, ".jdks"));
        roots.add(Paths.get("/Library/Java/JavaVirtualMachines"));
        for (String env : new String[] {"ProgramFiles", "ProgramFiles(x86)"}) {
            String pf = System.getenv(env);
            if (pf == null) continue;
            for (String vendor : new String[] {"Java", "Eclipse Adoptium", "Microsoft", "Zulu", "Amazon Corretto", "BellSoft"}) {
                roots.add(Paths.get(pf, vendor));
            }
        }
        for (Path r : roots) {
            if (!Files.isDirectory(r)) continue;
            try (DirectoryStream<Path> dirs = Files.newDirectoryStream(r)) {
                for (Path d : dirs) {
                    addCandidate(candidates, d.resolve("bin").resolve(exe));
                    addCandidate(candidates, d.resolve("Contents").resolve("Home").resolve("bin").resolve(exe));
                }
            } catch (IOException ignored) {
                // unreadable folder: skip it
            }
        }

        List<JavaInstall> found = new ArrayList<>();
        for (String command : candidates.values()) {
            JavaInstall j = probe(command);
            if (j != null) found.add(j);
        }
        JavaInstall onPath = probe("java");
        if (onPath != null) found.add(onPath);

        Collections.sort(found, new Comparator<JavaInstall>() {
            @Override
            public int compare(JavaInstall a, JavaInstall b) {
                return Integer.compare(a.major, b.major);
            }
        });
        return found;
    }

    private static void addCandidate(Map<String, String> into, Path java) {
        if (!Files.isRegularFile(java)) return;
        try {
            into.put(java.toRealPath().toString(), java.toString());
        } catch (IOException e) {
            into.put(java.toString(), java.toString());
        }
    }
}
