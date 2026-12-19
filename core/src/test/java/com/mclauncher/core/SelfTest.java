package com.mclauncher.core;

import com.google.gson.Gson;
import com.mclauncher.core.model.VersionMeta;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Offline checks for rules, library planning and launch command building. Exits 1 on failure. */
public final class SelfTest {
    private static int failures = 0;

    private static final String SAMPLE = "{"
            + "\"id\":\"1.20.1\",\"type\":\"release\",\"mainClass\":\"net.minecraft.client.main.Main\",\"assets\":\"5\","
            + "\"assetIndex\":{\"id\":\"5\",\"sha1\":\"x\",\"url\":\"http://x/idx.json\"},"
            + "\"downloads\":{\"client\":{\"url\":\"http://x/client.jar\",\"sha1\":\"x\",\"size\":1}},"
            + "\"libraries\":["
            + "{\"name\":\"a:b:1\",\"downloads\":{\"artifact\":{\"path\":\"a/b/1/b-1.jar\",\"url\":\"http://x/b.jar\",\"sha1\":\"x\",\"size\":1}}},"
            + "{\"name\":\"win:only:1\",\"downloads\":{\"artifact\":{\"path\":\"win/only/1/only-1.jar\",\"url\":\"http://x/o.jar\",\"sha1\":\"x\",\"size\":1}},"
            + "\"rules\":[{\"action\":\"allow\",\"os\":{\"name\":\"windows\"}}]},"
            + "{\"name\":\"nat:old:1\",\"natives\":{\"linux\":\"natives-linux\"},\"downloads\":{\"classifiers\":{\"natives-linux\":"
            + "{\"path\":\"nat/old/1/old-1-natives-linux.jar\",\"url\":\"http://x/n.jar\",\"sha1\":\"x\",\"size\":1}}}}"
            + "],"
            + "\"arguments\":{\"game\":[\"--username\",\"${auth_player_name}\","
            + "{\"rules\":[{\"action\":\"allow\",\"features\":{\"has_custom_resolution\":true}}],"
            + "\"value\":[\"--width\",\"${resolution_width}\",\"--height\",\"${resolution_height}\"]}],"
            + "\"jvm\":[{\"rules\":[{\"action\":\"allow\",\"os\":{\"name\":\"osx\"}}],\"value\":\"-XstartOnFirstThread\"},"
            + "\"-Djava.library.path=${natives_directory}\",\"-cp\",\"${classpath}\"]}}";

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) failures++;
    }

    public static void main(String[] args) {
        VersionMeta meta = new Gson().fromJson(SAMPLE, VersionMeta.class);
        Path root = Paths.get("/tmp/mc-selftest");
        Os os = Os.androidArm64();

        GameInstaller gi = new GameInstaller(root, os, Collections.<String>emptySet());
        GameInstaller.Plan plan = gi.planLibraries(meta);
        String cpStr = plan.classpath.toString();
        check("normal library is on classpath", cpStr.contains("b-1.jar"));
        check("windows-only library is skipped on linux", !cpStr.contains("only-1.jar"));
        check("client jar is last on classpath", cpStr.endsWith("1.20.1.jar]"));
        check("old-style native jar picked for linux", plan.nativeJars.size() == 1);
        check("maven path", GameInstaller.mavenPath("com.foo:bar:2.0", null).equals("com/foo/bar/2.0/bar-2.0.jar"));
        check("maven path with classifier", GameInstaller.mavenPath("a.b:c:1:natives", null).equals("a/b/c/1/c-1-natives.jar"));

        Account acc = Account.offline("Steve");
        check("offline uuid is deterministic", acc.uuid.equals(Account.offline("Steve").uuid));
        check("offline uuid differs per name", !acc.uuid.equals(Account.offline("Alex").uuid));

        InstallResult res = new InstallResult(meta, plan.classpath, plan.nativeJars,
                root.resolve("assets"), root.resolve("versions/1.20.1/natives"));
        LaunchOptions o = new LaunchOptions();
        o.os = os;
        o.gameDir = root;
        o.javaPath = "/usr/bin/java";

        List<String> cmd = LaunchCommandBuilder.build(res, acc, o);
        String joined = String.join(" ", cmd);
        check("starts with java path", cmd.get(0).equals("/usr/bin/java"));
        check("memory flag present", cmd.contains("-Xmx2048M"));
        check("mac-only jvm arg skipped on linux", !cmd.contains("-XstartOnFirstThread"));
        check("username substituted", joined.contains("--username Steve"));
        check("no resolution args by default", !cmd.contains("--width"));
        check("no unresolved placeholders", !joined.contains("${"));
        check("mainClass before game args", cmd.indexOf("net.minecraft.client.main.Main") < cmd.indexOf("--username"));

        o.width = 1280;
        o.height = 720;
        List<String> cmd2 = LaunchCommandBuilder.build(res, acc, o);
        int w = cmd2.indexOf("--width");
        check("custom resolution adds width/height", w >= 0 && cmd2.get(w + 1).equals("1280"));

        Os mac = new Os("osx", "arm64");
        o.os = mac;
        check("mac-only jvm arg included on osx", LaunchCommandBuilder.build(res, acc, o).contains("-XstartOnFirstThread"));

        Set<String> f = new HashSet<>();
        check("rules: no rules = allowed", Rules.allowed(null, os, f));

        System.out.println(failures == 0 ? "\nALL PASSED" : "\n" + failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
