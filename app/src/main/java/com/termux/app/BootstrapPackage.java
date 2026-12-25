package com.termux.app;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLConnection;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * The Termux base a fresh install gets: one release of Termux's own, with the SHA-256 of its file
 * for each processor type. The file is checked whole before anything in it is unpacked.
 * {@code scripts/pin-bootstrap.sh} moves the pin to Termux's newest release.
 */
final class BootstrapPackage {

    static final String RELEASE = "bootstrap-2026.12.20-r1+apt.android-7";
    private static final String SHA256_AARCH64 = "72825dd591bf09d412bc0f0f1f911c2971a121d9aa8c67e4651d4a595f651309";
    private static final String SHA256_ARM = "e6e6072aa6f823a752292ba039e4814c96be414ceb9b7ea63d93c42aa3a53615";
    private static final String SHA256_X86_64 = "be1914ff2f2f9fafb87da83c1ab5bfa3e098c4c44f3336e843b0c7759d4ba993";
    private static final String SHA256_I686 = "9b6f8541df8bd1acc75bbd74302f32b90bba2a0f7484850bb8247f8c2867159f";

    @NonNull final String url;
    @NonNull final String sha256;

    private BootstrapPackage(@NonNull String arch, @NonNull String sha256) {
        this.url = "https://github.com/termux/termux-packages/releases/download/" + RELEASE
            + "/bootstrap-" + arch + ".zip";
        this.sha256 = sha256;
    }

    /** The package for {@code arch}, by Termux's name for it. */
    @NonNull
    static BootstrapPackage forArch(@NonNull String arch) {
        switch (arch) {
            case "aarch64": return new BootstrapPackage(arch, SHA256_AARCH64);
            case "arm": return new BootstrapPackage(arch, SHA256_ARM);
            case "x86_64": return new BootstrapPackage(arch, SHA256_X86_64);
            case "i686": return new BootstrapPackage(arch, SHA256_I686);
            default: throw new IllegalArgumentException("No bootstrap for " + arch);
        }
    }

    /**
     * Downloads the package to {@code file}. {@code timeoutMs} is how long it may go without a
     * connection, or without a byte: a stalled download has to end.
     */
    void download(@NonNull File file, int timeoutMs) throws IOException {
        URLConnection connection = new URL(url).openConnection();
        connection.setConnectTimeout(timeoutMs);
        connection.setReadTimeout(timeoutMs);
        try (InputStream in = connection.getInputStream()) {
            save(in, file, sha256);
        }
    }

    /** Writes {@code in} to {@code file}; throws, leaving no file, unless its SHA-256 is {@code sha256}. */
    static void save(@NonNull InputStream in, @NonNull File file, @NonNull String sha256) throws IOException {
        boolean good = false;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream checked = new DigestInputStream(in, digest);
                 OutputStream out = new FileOutputStream(file)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = checked.read(buffer)) != -1) out.write(buffer, 0, read);
            }
            StringBuilder actual = new StringBuilder(64);
            for (byte b : digest.digest()) actual.append(String.format("%02x", b & 0xff));
            good = sha256.contentEquals(actual);
            if (!good) throw new IOException("The downloaded file is not the expected one: its SHA-256 is "
                + actual + ", not " + sha256);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is not available", e);
        } finally {
            if (!good) file.delete();
        }
    }
}
