package com.termux.app.sound;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.store.InstalledPackageVersion;

import java.io.File;

/**
 * Whether the sound server can load the fixed AAudio sink that tlstore's {@code pulse-aaudio-sink}
 * item installs. Termux's own {@code module-aaudio-sink} deadlocks when the sink suspends after a
 * pause, and the server then stops answering (measured on a phone, 2026-12-13); the item's module
 * stops and closes its stream off the sink's thread. It sits in {@link #MODULE_DIR} under
 * Termux's file name, which is how PulseAudio finds a module's entry points, so the server
 * reaches it through its module search path ({@link SoundFiles#serverArgv}), searched before
 * Termux's, not by its path. A module loads only into the PulseAudio release it was built with,
 * so it is used only while the item's {@code PULSEAUDIO_VERSION} names the installed release.
 * {@link #usable} is pure; {@link #check} reads the files.
 */
public final class SoundOverlay {

    /** The tlstore item. */
    public static final String ITEM_ID = "pulse-aaudio-sink";
    static final String DIR = SoundPaths.PREFIX + "/opt/tl-pulse-aaudio";
    /** Where the fixed module is; the server searches it before {@link SoundPaths#MODULES_DIR}. */
    static final String MODULE_DIR = DIR + "/lib";

    private SoundOverlay() {}

    /**
     * @param modulePresent  the item's module file exists.
     * @param overlayVersion its {@code PULSEAUDIO_VERSION} line, or null when absent.
     * @param installed      the installed {@code pulseaudio} package version, or null.
     */
    static boolean usable(boolean modulePresent, @Nullable String overlayVersion, @Nullable String installed) {
        if (!modulePresent || overlayVersion == null || overlayVersion.trim().isEmpty() || installed == null) return false;
        return InstalledPackageVersion.upstream(overlayVersion).equals(InstalledPackageVersion.upstream(installed));
    }

    /** Whether the item's module is here, for whichever PulseAudio release. */
    static boolean present() {
        return new File(MODULE_DIR, "module-aaudio-sink.so").isFile();
    }

    /** Reads the item's files and the package database. Off the main thread; never throws. */
    public static boolean check() {
        // Without the module there is no reading the package database for it.
        return present() && usable(true,
            InstalledPackageVersion.firstLine(new File(DIR, "PULSEAUDIO_VERSION")),
            InstalledPackageVersion.installed("pulseaudio"));
    }
}
