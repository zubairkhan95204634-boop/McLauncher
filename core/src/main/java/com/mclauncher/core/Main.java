package com.mclauncher.core;

import com.mclauncher.core.model.VersionManifest;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;

/** Tiny PC command-line front end for testing core: list | install | cmd. */
public final class Main {
    private Main() { }

    public static void main(String[] a) throws Exception {
        if (a.length == 0) {
            System.out.println("Usage:\n  list\n  install <version> <dir>\n  cmd <version> <dir> <playerName>");
            return;
        }
        switch (a[0]) {
            case "list": {
                GameInstaller gi = new GameInstaller(Paths.get("."), Os.current(), Collections.<String>emptySet());
                VersionManifest m = gi.fetchManifest();
                System.out.println("latest release: " + m.latest.release + ", snapshot: " + m.latest.snapshot);
                for (VersionManifest.Entry e : m.versions) {
                    if ("release".equals(e.type)) System.out.println(e.id);
                }
                break;
            }
            case "install":
            case "cmd": {
                Path dir = Paths.get(a[2]);
                GameInstaller gi = new GameInstaller(dir, Os.current(), Collections.<String>emptySet());
                InstallResult r = gi.install(a[1], (stage, done, total) -> {
                    if (done == total || done % 100 == 0) System.out.println(stage + " " + done + "/" + total);
                });
                NativesExtractor.extract(r.nativeJars, r.nativesDir);
                if (a[0].equals("cmd")) {
                    LaunchOptions o = new LaunchOptions();
                    o.gameDir = dir;
                    List<String> cmd = LaunchCommandBuilder.build(r, Account.offline(a[3]), o);
                    System.out.println(String.join(" ", cmd));
                } else {
                    System.out.println("Installed " + a[1] + " into " + dir);
                }
                break;
            }
            default:
                System.out.println("Unknown command: " + a[0]);
        }
    }
}
