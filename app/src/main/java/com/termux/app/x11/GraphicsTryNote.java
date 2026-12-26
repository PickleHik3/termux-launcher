package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The note that outlives a frozen phone: which graphics drivers were at work, written to disk
 * before they start and taken away when they are done. One line per driver, tab-separated:
 * {@code profile}, the phone's boot count, the pid that wrote it, the phone and Android build. A
 * note found after the phone started again, with no shutdown in between, names what froze it.
 * {@code termux-x11-gpu-setup} writes the same line for each way it tries. Pure.
 */
final class GraphicsTryNote {

    /** What a note found on disk means. */
    enum Meaning {
        /** Its writer still runs. */
        GOING,
        /** The phone was shut down or restarted properly, or the note is another phone's. */
        NOTHING,
        /** Its writer is gone and the phone never restarted: Android or the user ended it. */
        STOPPED,
        /** The phone had to be forced to restart. */
        FROZE
    }

    /** The boot count when Android does not say. */
    static final int NO_BOOT = -1;

    @NonNull final Set<String> profiles;
    final int boot;
    final int pid;
    @NonNull final String build;

    GraphicsTryNote(@NonNull Collection<String> profiles, int boot, int pid, @NonNull String build) {
        this.profiles = Collections.unmodifiableSet(new LinkedHashSet<>(profiles));
        this.boot = boot;
        this.pid = pid;
        this.build = build;
    }

    @NonNull
    String format() {
        StringBuilder out = new StringBuilder();
        for (String profile : profiles) {
            out.append(profile).append('\t').append(boot).append('\t').append(pid).append('\t').append(build).append('\n');
        }
        return out.toString();
    }

    /** Null when no line reads: a file cut short, or empty. */
    @Nullable
    static GraphicsTryNote parse(@Nullable String text) {
        if (text == null) return null;
        List<String> profiles = new ArrayList<>();
        int boot = NO_BOOT;
        int pid = 0;
        String build = "";
        for (String line : text.split("\n")) {
            String[] fields = line.split("\t", -1);
            if (fields.length < 4 || X11GpuProbe.Profile.of(fields[0]) == null) continue;
            try {
                boot = Integer.parseInt(fields[1].trim());
                pid = Integer.parseInt(fields[2].trim());
            } catch (NumberFormatException e) {
                continue;
            }
            build = fields[3].trim();
            profiles.add(fields[0]);
        }
        return profiles.isEmpty() ? null : new GraphicsTryNote(profiles, boot, pid, build);
    }

    /**
     * What this note means at boot {@code bootNow} on {@code buildNow}. {@code endedCleanly}: the
     * last boot that ended in a proper shutdown. {@code running}: the pid is still the writer.
     */
    @NonNull
    Meaning meaning(int bootNow, int endedCleanly, @NonNull String buildNow, boolean running) {
        if (boot == NO_BOOT || bootNow == NO_BOOT || !phone(build).equals(phone(buildNow))) return Meaning.NOTHING;
        if (boot != bootNow) return boot == endedCleanly ? Meaning.NOTHING : Meaning.FROZE;
        return running ? Meaning.GOING : Meaning.STOPPED;
    }

    /** The phone in a {@code Build.FINGERPRINT} ("brand/product/device:release/id/..."): what comes before the release. */
    @NonNull
    static String phone(@NonNull String build) {
        int colon = build.indexOf(':');
        return colon < 0 ? build : build.substring(0, colon);
    }
}
