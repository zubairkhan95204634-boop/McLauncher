package com.mclauncher.core;

import com.mclauncher.core.model.VersionMeta;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds the full command line (java ... mainClass gameArgs) as a list, so no shell quoting is needed.
 * On PC this goes to ProcessBuilder; on Android the same list is handed to the embedded runtime.
 */
public final class LaunchCommandBuilder {
    private static final Pattern VAR = Pattern.compile("\\$\\{([^\\}]+)\\}");

    private LaunchCommandBuilder() { }

    /** The launch command split into the three parts an embedded JVM needs (no java executable). */
    public static final class Parts {
        public final List<String> jvmArgs;
        public final String mainClass;
        public final List<String> gameArgs;

        Parts(List<String> jvmArgs, String mainClass, List<String> gameArgs) {
            this.jvmArgs = jvmArgs;
            this.mainClass = mainClass;
            this.gameArgs = gameArgs;
        }
    }

    public static List<String> build(InstallResult r, Account acc, LaunchOptions o) {
        Parts p = parts(r, acc, o);
        List<String> cmd = new ArrayList<>();
        cmd.add(o.javaPath);
        cmd.addAll(p.jvmArgs);
        cmd.add(p.mainClass);
        cmd.addAll(p.gameArgs);
        return cmd;
    }

    public static Parts parts(InstallResult r, Account acc, LaunchOptions o) {
        VersionMeta m = r.meta;
        String sep = o.os.name.equals("windows") ? ";" : ":";
        StringBuilder cp = new StringBuilder();
        for (Path p : r.classpath) {
            if (cp.length() > 0) cp.append(sep);
            cp.append(p.toAbsolutePath());
        }

        Map<String, String> v = new HashMap<>();
        v.put("auth_player_name", acc.name);
        v.put("version_name", m.id);
        v.put("game_directory", o.gameDir.toAbsolutePath().toString());
        v.put("assets_root", r.assetsRoot.toAbsolutePath().toString());
        v.put("game_assets", r.assetsRoot.resolve("virtual").resolve("legacy").toAbsolutePath().toString());
        v.put("assets_index_name", m.assetIndex != null ? m.assetIndex.id : String.valueOf(m.assets));
        v.put("auth_uuid", acc.uuid);
        v.put("auth_access_token", acc.accessToken);
        v.put("user_type", acc.userType);
        v.put("version_type", String.valueOf(m.type));
        v.put("natives_directory", r.nativesDir.toAbsolutePath().toString());
        v.put("launcher_name", o.launcherName);
        v.put("launcher_version", o.launcherVersion);
        v.put("classpath", cp.toString());
        v.put("user_properties", "{}");
        v.put("auth_xuid", "");
        v.put("clientid", "");

        Set<String> features = new HashSet<>();
        if (o.width != null && o.height != null) {
            features.add("has_custom_resolution");
            v.put("resolution_width", String.valueOf(o.width));
            v.put("resolution_height", String.valueOf(o.height));
        }

        List<String> jvm = m.arguments != null ? Rules.resolveArgs(m.arguments.jvm, o.os, features) : new ArrayList<>();
        if (jvm.isEmpty()) { // pre-1.13 versions have no jvm arguments section
            jvm.add("-Djava.library.path=${natives_directory}");
            jvm.add("-cp");
            jvm.add("${classpath}");
        }

        List<String> game;
        if (m.arguments != null && !m.arguments.game.isEmpty()) {
            game = Rules.resolveArgs(m.arguments.game, o.os, features);
        } else if (m.minecraftArguments != null) {
            game = new ArrayList<>(Arrays.asList(m.minecraftArguments.trim().split("\\s+")));
            if (o.width != null && o.height != null) {
                game.addAll(Arrays.asList("--width", "${resolution_width}", "--height", "${resolution_height}"));
            }
        } else {
            game = new ArrayList<>();
        }

        List<String> jvmOut = new ArrayList<>();
        jvmOut.add("-Xmx" + o.maxMemoryMb + "M");
        jvmOut.addAll(o.extraJvmArgs);
        for (String s : jvm) jvmOut.add(substitute(s, v));
        List<String> gameOut = new ArrayList<>();
        for (String s : game) gameOut.add(substitute(s, v));
        return new Parts(jvmOut, m.mainClass, gameOut);
    }

    static String substitute(String s, Map<String, String> vars) {
        Matcher mt = VAR.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (mt.find()) {
            String val = vars.get(mt.group(1));
            mt.appendReplacement(sb, Matcher.quoteReplacement(val != null ? val : mt.group()));
        }
        mt.appendTail(sb);
        return sb.toString();
    }
}
