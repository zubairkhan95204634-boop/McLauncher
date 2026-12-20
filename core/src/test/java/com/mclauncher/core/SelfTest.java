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

    private static int countLib(VersionMeta m, String groupArtifact) {
        int n = 0;
        for (VersionMeta.Library l : m.libraries) {
            if (l.name != null && l.name.startsWith(groupArtifact + ":")) n++;
        }
        return n;
    }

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

        o.os = os;
        LaunchCommandBuilder.Parts parts = LaunchCommandBuilder.parts(res, acc, o);
        check("parts: main class and no java path", parts.mainClass.equals("net.minecraft.client.main.Main")
                && !parts.jvmArgs.contains("/usr/bin/java"));
        check("parts: jvm args hold memory and classpath flag", parts.jvmArgs.contains("-Xmx2048M") && parts.jvmArgs.contains("-cp"));
        check("parts: game args hold username", parts.gameArgs.contains("Steve"));

        String fabric = "{\"id\":\"fabric-loader-0.15-1.20.1\",\"inheritsFrom\":\"1.20.1\","
                + "\"mainClass\":\"net.fabricmc.loader.impl.launch.knot.KnotClient\","
                + "\"libraries\":[{\"name\":\"a:b:2\",\"url\":\"http://m/\"},{\"name\":\"net.fabricmc:loader:0.15\",\"url\":\"http://m/\"}],"
                + "\"arguments\":{\"game\":[],\"jvm\":[\"-DFabricMcEmu=x\"]}}";
        VersionMeta merged = VersionMerger.merge(new Gson().fromJson(fabric, VersionMeta.class), meta);
        check("merge: child main class wins", merged.mainClass.endsWith("KnotClient"));
        check("merge: id is the child's", merged.id.equals("fabric-loader-0.15-1.20.1"));
        check("merge: client jar comes from parent", "1.20.1".equals(merged.jarId));
        check("merge: same library appears once, child version wins", countLib(merged, "a:b") == 1 && merged.libraries.get(0).name.equals("a:b:2"));
        check("merge: parent assets kept", merged.assetIndex != null && merged.assetIndex.id.equals("5"));
        check("merge: jvm args are parent then child", merged.arguments.jvm.size() == meta.arguments.jvm.size() + 1);
        GameInstaller.Plan mp = gi.planLibraries(merged);
        check("merge: client jar path uses parent folder", mp.classpath.get(mp.classpath.size() - 1).toString().endsWith("versions/1.20.1/1.20.1.jar"));

        check("java version: 1.8.0_392 is 8", JavaFinder.parseMajor("openjdk version \"1.8.0_392\"") == 8);
        check("java version: 17.0.9 is 17", JavaFinder.parseMajor("openjdk version \"17.0.9\" 2023") == 17);
        check("java version: 21 is 21", JavaFinder.parseMajor("java version \"21\"") == 21);
        check("java version: garbage is -1", JavaFinder.parseMajor("command not found") == -1);
        List<JavaFinder.JavaInstall> installs = java.util.Arrays.asList(
                new JavaFinder.JavaInstall("j8", 8), new JavaFinder.JavaInstall("j21", 21), new JavaFinder.JavaInstall("j17", 17));
        check("java pick: smallest that is new enough", JavaFinder.pick(installs, 17).command.equals("j17"));
        check("java pick: none when too old", JavaFinder.pick(installs, 25) == null);

        System.out.println(failures == 0 ? "\nALL PASSED" : "\n" + failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
