package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
 * The Nix base a fresh install gets: the zips on this repository's {@code nix-bootstrap} release.
 * They are replaced in place there, so an app already shipped cannot name the SHA-256 of the one
 * it will get, and none is checked. {@code scripts/pin-bootstrap.sh} is for the Termux edition's.
 */
final class BootstrapPackage {

    static final String RELEASE = "nix-bootstrap";

    @NonNull final String url;

    private BootstrapPackage(@NonNull String arch) {
        this.url = "https://github.com/PickleHik3/termux-launcher/releases/download/" + RELEASE
            + "/bootstrap-nix-" + arch + ".zip";
    }

    /** The package for {@code arch}, by Termux's name for it. */
    @NonNull
    static BootstrapPackage forArch(@NonNull String arch) {
        return new BootstrapPackage(arch);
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
            save(in, file, null);
        }
    }

    /**
     * Writes {@code in} to {@code file}; throws, leaving no file, unless its SHA-256 is
     * {@code sha256}. Null checks nothing.
     */
    static void save(@NonNull InputStream in, @NonNull File file, @Nullable String sha256) throws IOException {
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
            good = sha256 == null || sha256.contentEquals(actual);
            if (!good) throw new IOException("The downloaded file is not the expected one: its SHA-256 is "
                + actual + ", not " + sha256);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is not available", e);
        } finally {
            if (!good) file.delete();
        }
    }
}
