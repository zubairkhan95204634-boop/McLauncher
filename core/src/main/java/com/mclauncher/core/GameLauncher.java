package com.mclauncher.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** Starts the game process on a PC and forwards its console output line by line. */
public final class GameLauncher {
    private GameLauncher() { }

    public static Process start(List<String> command, Path workDir, Consumer<String> onLine) throws IOException {
        Files.createDirectories(workDir);
        final Process p = new ProcessBuilder(command)
                .directory(workDir.toFile())
                .redirectErrorStream(true)
                .start();
        Thread reader = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) onLine.accept(line);
            } catch (IOException ignored) {
                // process ended
            }
        }, "game-output");
        reader.setDaemon(true);
        reader.start();
        return p;
    }
}
