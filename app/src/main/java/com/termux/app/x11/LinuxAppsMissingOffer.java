package com.termux.app.x11;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.shared.logger.Logger;

import java.util.function.Consumer;

/**
 * Set-up installs for the display chosen when it runs, so a later change of Linux apps open in
 * can leave that display short of pieces (Xwayland and the graphics add-on for Wayland Display).
 * This looks for them off the main thread and offers Install what's missing for them (after a
 * notice, once set-up has run: {@link GuiAppsSetupGuide#lacksPieces}).
 */
public final class LinuxAppsMissingOffer {

    private static final String LOG_TAG = "LinuxAppsMissingOffer";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private LinuxAppsMissingOffer() {}

    /**
     * What {@code display} lacks, handed to {@code answer} on the main thread: null when set-up has
     * not run, nothing is missing, or the look failed.
     */
    public static void look(@NonNull Context context, @NonNull LinuxDisplayBackend display,
                            @NonNull Consumer<LinuxAppsNeeds.Missing> answer) {
        Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            LinuxAppsNeeds.Missing found = null;
            try {
                SharedPreferences prefs = GuiAppsSetupGuide.preferences(app);
                AppEdition edition = AppEdition.of(app.getPackageName());
                // The cheap half first: before set-up has run there is nothing to probe for.
                if (!GuiAppsSetup.routesFor(edition).isEmpty()
                    && GuiAppsSetupGuide.finished(prefs, edition)) {
                    LinuxAppsNeeds.Missing missing = LinuxAppsNeeds.missing(
                        LinuxAppsNeedsProbe.facts(app, display));
                    if (GuiAppsSetupGuide.lacksPieces(prefs, edition, missing)) found = missing;
                }
            } catch (Throwable e) {
                // Nothing to offer is the safe answer.
                Logger.logWarn(LOG_TAG, "Could not look for what " + display + " lacks: " + e);
            }
            LinuxAppsNeeds.Missing result = found;
            MAIN.post(() -> answer.accept(result));
        }, "linux-apps-missing");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Whether {@code display} lacks a piece of its own ({@link DisplaySwitchPolicy}), handed to
     * {@code answer} on the main thread as what is missing: null when it lacks none, the phone does
     * not use Linux apps yet, or the look failed.
     */
    public static void lookAnyTime(@NonNull Context context, @NonNull LinuxDisplayBackend display,
                                   @NonNull Consumer<LinuxAppsNeeds.Missing> answer) {
        Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            LinuxAppsNeeds.Missing found = null;
            try {
                AppEdition edition = AppEdition.of(app.getPackageName());
                LinuxAppsNeeds.Missing missing = LinuxAppsNeeds.missing(
                    LinuxAppsNeedsProbe.facts(app, display));
                boolean hasGuide = !GuiAppsSetup.routesFor(edition).isEmpty();
                boolean finished = hasGuide && GuiAppsSetupGuide.finished(GuiAppsSetupGuide.preferences(app), edition);
                if (DisplaySwitchPolicy.needsSetup(hasGuide, finished, GuiAppsSetupGuide.displayStored(app),
                    display, missing)) {
                    found = missing;
                }
            } catch (Throwable e) {
                Logger.logWarn(LOG_TAG, "Could not look for what " + display + " lacks: " + e);
            }
            LinuxAppsNeeds.Missing result = found;
            MAIN.post(() -> answer.accept(result));
        }, "linux-apps-missing-any");
        thread.setDaemon(true);
        thread.start();
    }

    /** Settings pages that show their own card when the display changes; main thread. */
    private static final java.util.Set<Object> PAGES =
        java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    /** The next display change was made by Set up Linux apps itself, which is already setting up. */
    private static volatile boolean sQuietNext;

    /** A settings page with a Display row is in front ({@code on}) or not: it asks, so this does not. */
    public static void pageHandlesSwitch(@NonNull Object page, boolean on) {
        if (on) PAGES.add(page); else PAGES.remove(page);
    }

    /** The next change of the display is Set up Linux apps' own: no notice for it. */
    public static void quietNextChange() {
        sQuietNext = true;
    }

    /**
     * Held here for the life of the process: the store keeps its listeners weakly. Set once by
     * {@link #watchDisplayChoice}.
     */
    @Nullable private static SharedPreferences.OnSharedPreferenceChangeListener sDisplayWatch;

    /**
     * Follow Linux apps open in for the life of the process, whichever door changes it (either
     * Settings page, {@code launcherctl}, Set up Linux apps): shells started from now on get the
     * display chosen, and every change gets {@link #afterDisplayChange}. Main process, once; a build
     * without the Wayland host has no choice to follow.
     */
    @MainThread
    public static void watchDisplayChoice(@NonNull Context context) {
        if (!com.termux.app.wayland.WaylandSupport.available() || sDisplayWatch != null) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(app);
        SharedPreferences store = preferences == null ? null : preferences.getSharedPreferences();
        if (store == null) return;
        sDisplayWatch = (changed, key) -> {
            if (!com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                .KEY_LINUX_DISPLAY_BACKEND.equals(key)) return;
            // An install that keeps its X11 Display stores it at start-up: nobody changed anything.
            if (preferences.isLinuxDisplayKept()
                && LinuxDisplayBackend.VALUE_X11.equals(preferences.getLinuxDisplayBackend())) return;
            preferences.noteLinuxDisplayChosen();
            // Told on the thread that wrote; the look and the notice want the main one.
            MAIN.post(() -> {
                com.termux.app.wayland.WaylandAppRunner.shared(app).setWaylandChosen(
                    LinuxDisplayBackend.current(app) == LinuxDisplayBackend.WAYLAND);
                if (sQuietNext) {
                    sQuietNext = false;
                    return;
                }
                // A settings page with the Display row asks with a card of its own.
                if (!PAGES.isEmpty()) return;
                afterDisplayChange(app, LinuxDisplayBackend.current(app));
            });
        };
        store.registerOnSharedPreferenceChangeListener(sDisplayWatch);
    }

    /**
     * Linux apps open in has just changed to {@code display}: when a finished set-up lacks pieces
     * there, a notice says so and its tap installs them. Nothing when nothing is missing.
     */
    @MainThread
    public static void afterDisplayChange(@NonNull Context context, @NonNull LinuxDisplayBackend display) {
        look(context, display, missing -> {
            // Switched again while it looked: that change made its own look.
            if (missing == null || LinuxDisplayBackend.current(context) != display) return;
            offer(context, display, display == LinuxDisplayBackend.WAYLAND
                    ? R.string.linux_display_switch_missing_wayland_title
                    : R.string.linux_display_switch_missing_x11_title,
                R.string.linux_display_switch_missing_tap_sub, R.string.linux_missing_nothing);
        });
    }

    /**
     * A notice whose tap runs Install what's missing for {@code display} on the install screen; a
     * look that then finds nothing says {@code nothing}.
     */
    @MainThread
    public static void offer(@NonNull Context context, @NonNull LinuxDisplayBackend display,
                             int title, int tapSub, int nothing) {
        com.termux.app.notice.AppNotice.shell(context, context.getString(title),
            context.getString(tapSub), null, true,
            () -> com.termux.app.fragments.settings.termux.InstallRunFragment.runMissing(context,
                display, () -> com.termux.app.notice.AppNotice.show(context, nothing)),
            // Long enough to read the offer and reach for it.
            com.termux.app.notice.AppNoticeItem.Hold.UNDO.ms);
    }
}
