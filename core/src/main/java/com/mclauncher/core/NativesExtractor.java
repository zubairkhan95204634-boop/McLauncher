package com.mclauncher.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Extracts old-style native jars (pre-1.19) into the natives folder. */
public final class NativesExtractor {
    private NativesExtractor() { }

    public static void extract(List<Path> jars, Path destDir) throws IOException {
        Files.createDirectories(destDir);
        for (Path jar : jars) {
            try (InputStream raw = Files.newInputStream(jar); ZipInputStream zin = new ZipInputStream(raw)) {
                ZipEntry e;
                while ((e = zin.getNextEntry()) != null) {
                    if (e.isDirectory() || e.getName().startsWith("META-INF/")) continue;
                    Path out = destDir.resolve(e.getName()).normalize();
                    if (!out.startsWith(destDir.normalize())) continue; // zip-slip guard
                    Files.createDirectories(out.getParent());
                    Files.copy(zin, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }
}
