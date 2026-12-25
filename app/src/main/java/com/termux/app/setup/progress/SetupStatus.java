package com.termux.app.setup.progress;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One thing setup still has going: what it is about, and whether it goes on by itself or needs the
 * user. Pure; {@link SetupProgress} reads the parts it is made from.
 */
public final class SetupStatus {

    public enum Kind {
        /** Stopped, and only the user can go on. */
        ATTENTION,
        /** Finished with something the user can use now: said until it is sent away. */
        READY,
        /** Running. */
        WORKING,
        /** Waits for a connection or its turn, and goes on by itself. */
        WAITING
    }

    /** What it is about, which is also where a tap goes. */
    public enum About { TERMINAL, INSTALL, MODELS, GRAPHICS, SHELL, FONT }

    @NonNull public final Kind kind;
    @NonNull public final About about;
    /** The install it is about; null for the rest. */
    @Nullable public final InstallJob job;
    /** Tells one failure from the next, so sending one away never hides another. */
    @NonNull private final String key;
    /** The install runner's own record, when another job has taken this one's place. */
    @Nullable InstallRun.Unfinished kept;

    private SetupStatus(@NonNull Kind kind, @NonNull About about, @Nullable InstallJob job, @NonNull String key) {
        this.kind = kind;
        this.about = about;
        this.job = job;
        this.key = key;
    }

    /** What the parts of setup say now. */
    static final class Parts {
        boolean terminalFailed;
        boolean terminalPreparing;
        @NonNull InstallRun.State install = InstallRun.State.IDLE;
        @Nullable InstallJob job;
        long startedAtMs;
        /** The job in line behind {@link #job}: its turn comes in the same breath the other ends. */
        @Nullable InstallJob next;
        /** That job stands in line because there is no terminal to run it in yet. */
        boolean nextWaits;
        /** Installs that did not finish and were followed by another. */
        @NonNull List<InstallRun.Unfinished> unfinished = new ArrayList<>();
        boolean modelsLive;
        /** A download that goes on by itself once there is a connection. */
        boolean modelsWaiting;
        /** When a model download last failed or ran out of space, or 0. */
        long modelFailedAtMs;
        boolean graphicsWaiting;
        /** The terminal font the first launch asked for is on its way. */
        boolean fontLive;
        /** It did not arrive; the font from before is still in use. */
        boolean fontFailed;
        /** The Trmx setup asked for is in: new terminals open in Fish. */
        boolean shellReady;
    }

    /** Everything outstanding, what needs the user first; empty once all of it is done. */
    @NonNull
    static List<SetupStatus> of(@NonNull Parts parts) {
        List<SetupStatus> all = new ArrayList<>();
        if (parts.terminalFailed) all.add(new SetupStatus(Kind.ATTENTION, About.TERMINAL, null, "terminal"));
        // In the order they were started: the terminal's tools go on before what came after them.
        List<InstallRun.Unfinished> unfinished = new ArrayList<>(parts.unfinished);
        unfinished.sort((a, b) -> Long.compare(a.startedAtMs, b.startedAtMs));
        boolean last = parts.install == InstallRun.State.FAILED || parts.install == InstallRun.State.INTERRUPTED;
        for (InstallRun.Unfinished kept : unfinished) {
            if (last && kept.startedAtMs > parts.startedAtMs) {
                all.add(new SetupStatus(Kind.ATTENTION, About.INSTALL, parts.job, "install" + parts.startedAtMs));
                last = false;
            }
            SetupStatus status = new SetupStatus(Kind.ATTENTION, About.INSTALL, kept.job, "install" + kept.startedAtMs);
            status.kept = kept;
            all.add(status);
        }
        if (last) all.add(new SetupStatus(Kind.ATTENTION, About.INSTALL, parts.job, "install" + parts.startedAtMs));
        if (parts.modelFailedAtMs > 0L)
            all.add(new SetupStatus(Kind.ATTENTION, About.MODELS, null, "models" + parts.modelFailedAtMs));
        if (parts.fontFailed) all.add(new SetupStatus(Kind.ATTENTION, About.FONT, null, "font"));
        if (parts.shellReady) all.add(new SetupStatus(Kind.READY, About.SHELL, null, "shell"));
        if (parts.terminalPreparing && !parts.terminalFailed)
            all.add(new SetupStatus(Kind.WORKING, About.TERMINAL, null, ""));
        if (parts.install == InstallRun.State.RUNNING)
            all.add(new SetupStatus(Kind.WORKING, About.INSTALL, parts.job, ""));
        else if (parts.next != null && !parts.nextWaits)
            all.add(new SetupStatus(Kind.WORKING, About.INSTALL, parts.next, ""));
        if (parts.fontLive) all.add(new SetupStatus(Kind.WORKING, About.FONT, null, ""));
        if (parts.modelsLive) all.add(new SetupStatus(Kind.WORKING, About.MODELS, null, ""));
        if (parts.next != null && parts.nextWaits && parts.install != InstallRun.State.RUNNING)
            all.add(new SetupStatus(Kind.WAITING, About.INSTALL, parts.next, ""));
        if (parts.modelsWaiting && !parts.modelsLive)
            all.add(new SetupStatus(Kind.WAITING, About.MODELS, null, ""));
        if (parts.graphicsWaiting && parts.install != InstallRun.State.RUNNING)
            all.add(new SetupStatus(Kind.WAITING, About.GRAPHICS, null, ""));
        return all;
    }

    /** Whether it is something being set up that stopped: not a test, a removal, or what tries again by itself. */
    boolean isStoppedSetup() {
        if (kind != Kind.ATTENTION) return false;
        if (about != About.INSTALL) return true;
        return job != null && (job.kind == InstallJob.Kind.LINUX_APPS || job.kind == InstallJob.Kind.MISSING
            || job.kind == InstallJob.Kind.DESKTOP_INSTALL || job.kind == InstallJob.Kind.FIRST_SETUP);
    }

    /** Told once by its key, unlike work, which is one thing however many jobs it takes. */
    private boolean news() {
        return kind == Kind.ATTENTION || kind == Kind.READY;
    }

    /**
     * What the user sent away. Work sent away stays away until all of it has ended, however many
     * jobs follow; something that needs the user comes up anyway, once each.
     */
    static final class Dismissed {
        private boolean work;
        @NonNull private final Set<String> news = new HashSet<>();

        void add(@NonNull SetupStatus status) {
            if (status.news()) news.add(status.key);
            else work = true;
        }

        /** Whether {@code status} was sent away. */
        boolean holds(@NonNull SetupStatus status) {
            return status.news() ? news.contains(status.key) : work;
        }

        /** The first of {@code all} not sent away, or null. */
        @Nullable
        SetupStatus first(@NonNull List<SetupStatus> all) {
            boolean working = false;
            Set<String> keys = new HashSet<>();
            for (SetupStatus status : all) {
                if (status.news()) keys.add(status.key);
                else working = true;
            }
            if (!working) work = false;
            news.retainAll(keys);
            for (SetupStatus status : all) {
                if (!holds(status)) return status;
            }
            return null;
        }
    }

    /** Whether the card says the same for {@code a} and {@code b}. */
    static boolean same(@NonNull List<SetupStatus> a, @NonNull List<SetupStatus> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!same(a.get(i), b.get(i))) return false;
        return true;
    }

    static boolean same(@Nullable SetupStatus a, @Nullable SetupStatus b) {
        if (a == null || b == null) return a == b;
        return a.kind == b.kind && a.about == b.about && a.key.equals(b.key) && a.kept == b.kept
            && (a.job == null ? b.job == null : b.job != null && a.job.kind == b.job.kind
                && java.util.Objects.equals(a.job.label, b.job.label));
    }
}
