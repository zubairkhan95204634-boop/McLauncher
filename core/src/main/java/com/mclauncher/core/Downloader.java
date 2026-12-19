package com.mclauncher.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Plain HttpURLConnection downloads with SHA-1 verification and retries (works on Android and PC). */
public final class Downloader {
    private static final int RETRIES = 3;

    private Downloader() { }

    public static String sha1(Path p) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            try (InputStream in = Files.newInputStream(p)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean isValid(Path p, String sha1) throws IOException {
        if (!Files.isRegularFile(p)) return false;
        return sha1 == null || sha1.equalsIgnoreCase(sha1(p));
    }

    public static String fetchString(String url) throws IOException {
        IOException last = null;
        for (int i = 0; i < RETRIES; i++) {
            try (InputStream in = open(url); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                last = e;
            }
        }
        throw last;
    }

    /** @return true if the file was downloaded, false if a valid copy already existed. */
    public static boolean download(String url, Path dest, String sha1) throws IOException {
        if (isValid(dest, sha1)) return false;
        Files.createDirectories(dest.toAbsolutePath().getParent());
        Path part = dest.resolveSibling(dest.getFileName() + ".part");
        IOException last = null;
        for (int i = 0; i < RETRIES; i++) {
            try (InputStream in = open(url)) {
                Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
                if (sha1 != null && !sha1.equalsIgnoreCase(sha1(part))) {
                    throw new IOException("SHA1 mismatch for " + url);
                }
                Files.move(part, dest, StandardCopyOption.REPLACE_EXISTING);
                return true;
            } catch (IOException e) {
                last = e;
            }
        }
        Files.deleteIfExists(part);
        throw last;
    }

    private static InputStream open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "MCLauncher/0.1");
        int code = c.getResponseCode();
        if (code != 200) throw new IOException("HTTP " + code + " for " + url);
        return c.getInputStream();
    }
}
