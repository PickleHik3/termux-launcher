package com.termux.app.install;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;

import com.termux.R;

import java.util.Objects;
import java.util.function.Predicate;

/**
 * One install the {@link InstallRun} runs: what it is (its {@link Kind} and, for a desktop, which),
 * the command, the password to keep out of sight, and how the caller learns whether it worked.
 */
public final class InstallJob {

    /** The kinds of install; a kind and its {@link #key} name a job, so asking twice queues once. */
    public enum Kind {
        /** Set up Linux apps: everything they need, plus the apps, desktop and distro picked. */
        LINUX_APPS(R.string.install_title_linux_apps),
        /** The missing part of what Linux apps need ({@code LinuxAppsNeeds}). */
        MISSING(R.string.install_title_missing),
        /** A desktop from the Desktops page; {@link #label} is its name. */
        DESKTOP_INSTALL(R.string.install_title_desktop),
        /** A desktop removed; {@link #label} is its name. */
        DESKTOP_REMOVE(R.string.install_title_desktop_remove),
        /** The graphics test, which installs what it tests. */
        GRAPHICS_TEST(R.string.install_title_graphics_test),
        /** Mesa, Turnip and the graphics add-on a fresh install sets up on its own. */
        GRAPHICS(R.string.install_title_graphics),
        /** The tools the first-launch flow's First time setup card asked for. */
        FIRST_SETUP(R.string.install_title_first_setup),
        /** What the Assistant's extensions run in, or a package of them; {@link #label} is its name. */
        EXTENSION(R.string.install_title_desktop),
        /** The Linux folder the Assistant's chats can work in. */
        SANDBOX(R.string.assistant_sandbox_title),
        /** The browser the Assistant opens pages in. */
        BROWSER(R.string.assistant_web_title),
        /** A coding agent from the launcher's store; {@link #label} is its name. */
        AGENT(R.string.install_title_desktop);

        /** The screen's title; a desktop's takes its name as {@code %1$s}. */
        @StringRes public final int title;

        Kind(@StringRes int title) {
            this.title = title;
        }

        /** The kind stored under {@code name}, or null. */
        @Nullable
        static Kind of(@Nullable String name) {
            if (name != null) for (Kind kind : values()) if (kind.name().equals(name)) return kind;
            return null;
        }
    }

    /** Whether a run that exited 0 did what it was for (a marker file, a package now there). */
    public interface Check {
        @WorkerThread
        boolean worked();
    }

    /** Told how a run ended, on the main thread; holds no page (the page listens to the run). */
    public interface Effect {
        @MainThread
        void ended(boolean worked);
    }

    @NonNull public final Kind kind;
    /** What the title names (a desktop, an extension's package), or empty. */
    @NonNull public final String label;
    /** What tells two jobs of one kind apart (a desktop's id), or empty. */
    @NonNull public final String key;
    @NonNull public final String command;
    @Nullable public final String secret;
    @Nullable public final Check check;
    @Nullable public final Effect effect;
    /** The longest it may run before it is ended as failed, or 0 for no limit. */
    public final long limitMs;
    /**
     * Stop interrupts it as Ctrl-C would and lets it end on its own (a script that traps the
     * interrupt to put back what it installed), rather than ending it.
     */
    public final boolean interrupts;
    /** The failed jobs, besides the same one, this one leaves nothing to finish of; or null. */
    @Nullable private final Predicate<InstallJob> settles;

    private InstallJob(@NonNull Kind kind, @NonNull String label, @NonNull String key,
                       @NonNull String command, @Nullable String secret, @Nullable Check check,
                       @Nullable Effect effect, long limitMs, boolean interrupts,
                       @Nullable Predicate<InstallJob> settles) {
        this.kind = kind;
        this.label = label;
        this.key = key;
        this.command = command;
        this.secret = secret;
        this.check = check;
        this.effect = effect;
        this.limitMs = limitMs;
        this.interrupts = interrupts;
        this.settles = settles;
    }

    @NonNull
    public static InstallJob of(@NonNull Kind kind, @NonNull String command) {
        return new InstallJob(kind, "", "", command, null, null, null, 0, false, null);
    }

    @NonNull public InstallJob named(@NonNull String label, @NonNull String key) {
        return new InstallJob(kind, label, key, command, secret, check, effect, limitMs, interrupts, settles);
    }

    @NonNull public InstallJob secret(@Nullable String secret) {
        return new InstallJob(kind, label, key, command, secret, check, effect, limitMs, interrupts, settles);
    }

    @NonNull public InstallJob checkedBy(@Nullable Check check) {
        return new InstallJob(kind, label, key, command, secret, check, effect, limitMs, interrupts, settles);
    }

    @NonNull public InstallJob then(@Nullable Effect effect) {
        return new InstallJob(kind, label, key, command, secret, check, effect, limitMs, interrupts, settles);
    }

    /** Ends it as failed once it has run {@code ms}. */
    @NonNull public InstallJob limit(long ms) {
        return new InstallJob(kind, label, key, command, secret, check, effect, ms, interrupts, settles);
    }

    /** Stop interrupts it rather than ending it ({@link #interrupts}). */
    @NonNull public InstallJob interruptedToStop() {
        return new InstallJob(kind, label, key, command, secret, check, effect, limitMs, true, settles);
    }

    /** Also puts away the failed jobs {@code failed} answers true for once it starts. */
    @NonNull public InstallJob settling(@Nullable Predicate<InstallJob> failed) {
        return new InstallJob(kind, label, key, command, secret, check, effect, limitMs, interrupts, failed);
    }

    /** Whether {@code failed} has nothing left to finish once this job runs. */
    public boolean settles(@NonNull InstallJob failed) {
        if (failed.sameAs(this) || settles != null && settles.test(failed)) return true;
        // A desktop that is being removed is not waiting to be finished any more.
        return kind == Kind.DESKTOP_REMOVE && failed.kind == Kind.DESKTOP_INSTALL && failed.key.equals(key);
    }

    /** Whether {@code other} is the same install (kind and key), whatever its command. */
    public boolean sameAs(@Nullable InstallJob other) {
        return other != null && other.kind == kind && other.key.equals(key);
    }

    @Override
    public String toString() {
        return kind + (key.isEmpty() ? "" : "(" + key + ")");
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, key);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof InstallJob && sameAs((InstallJob) o);
    }
}
