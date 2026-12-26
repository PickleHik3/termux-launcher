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
 * The VAJ base a fresh install gets: the bootstrap accepted in the VAJ workspace
 * (CURRENT_STATE.md), for aarch64 alone, with the SHA-256 of its file. The file is checked whole
 * before anything in it is unpacked. {@code scripts/pin-bootstrap.sh} is for the Termux edition's.
 */
final class BootstrapPackage {

    static final String RELEASE = "bootstrap-aarch64-88985cead420";
    private static final String SHA256_AARCH64 = "88985cead42037536291fc2575dc04e22e4bceb1b4f1c6601e3c008ed09dc204";

    @NonNull final String url;
    @NonNull final String sha256;

    private BootstrapPackage(@NonNull String arch, @NonNull String sha256) {
        this.url = "https://github.com/PickleHik3/vaj-bootstrap-artifacts/releases/download/" + RELEASE
            + "/bootstrap-" + arch + ".zip";
        this.sha256 = sha256;
    }

    /** The package for {@code arch}, by Termux's name for it. */
    @NonNull
    static BootstrapPackage forArch(@NonNull String arch) {
        if ("aarch64".equals(arch)) return new BootstrapPackage(arch, SHA256_AARCH64);
        throw new IllegalArgumentException("Unsupported architecture for VAJ bootstrap: " + arch);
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
