package com.termux.app.x11;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.app.install.InstallJob;
import com.termux.app.sound.LauncherSound;
import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.app.wayland.MesaWaylandOverlay;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The parts Linux apps on this phone still lack, for Settings' Finish setting up row: what a
 * finished set-up is short of, and what a notice named when an app opened ({@link
 * LinuxAppPiecesOffer}) and nobody installed. A phone that does neither lacks nothing. The answer
 * is kept, so the row is there as Settings opens instead of arriving after it.
 */
public final class LinuxAppPartsLeft {

    private static final String LOG_TAG = "LinuxAppPartsLeft";
    /** The last answer, and the parts the user does not want to hear about; no backup carries them. */
    private static final String KEY_LEFT = "launcher_install_parts_left";
    private static final String KEY_HIDDEN = "launcher_install_parts_hidden";
    /** The graphics add-on among the parts: not there, or there for another Mesa. */
    static final String ADD_ON_MISSING = "+graphics";
    static final String ADD_ON_OUTDATED = "+graphics-update";

    /** Package names in install order, then the graphics add-on; never empty. */
    @NonNull private final List<String> parts;

    private LinuxAppPartsLeft(@NonNull List<String> parts) {
        this.parts = parts;
    }

    /** What the last look found, or null when nothing is left or the user hid it. Main thread. */
    @MainThread
    @Nullable
    public static LinuxAppPartsLeft last(@NonNull Context context) {
        SharedPreferences store = GuiAppsSetupGuide.preferences(context);
        String kept = store.getString(KEY_LEFT, "");
        if (kept == null || kept.isEmpty()) return null;
        List<String> parts = Arrays.asList(kept.split(" "));
        return hidden(store).containsAll(parts) ? null : new LinuxAppPartsLeft(parts);
    }

    /**
     * Looks again off the main thread, for the graphics test too ({@link GraphicsTestLeft}), then
     * runs {@code done} on it. {@code graphicsComing}: the graphics pieces install by themselves, so
     * they are not the user's to finish.
     */
    @MainThread
    public static void look(@NonNull Context context, boolean graphicsComing, @NonNull Runnable done) {
        Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            try {
                find(app, graphicsComing);
                GraphicsTestLeft.find(app);
            } catch (RuntimeException e) {
                // The last answer stands.
                Logger.logWarn(LOG_TAG, "Could not look for what Linux apps lack: " + e);
            }
            new Handler(Looper.getMainLooper()).post(done);
        }, "linux-app-parts-left");
        thread.setDaemon(true);
        thread.start();
    }

    @NonNull
    private static Set<String> hidden(@NonNull SharedPreferences store) {
        return new HashSet<>(store.getStringSet(KEY_HIDDEN, Collections.emptySet()));
    }

    /** Keeps what is left now; the last answer stands when the package database cannot be read. */
    @WorkerThread
    private static void find(@NonNull Context context, boolean graphicsComing) {
        AppEdition edition = AppEdition.of(context.getPackageName());
        SharedPreferences store = GuiAppsSetupGuide.preferences(context);
        boolean finished = !GuiAppsSetup.routesFor(edition).isEmpty() && GuiAppsSetupGuide.finished(store, edition);
        Set<String> told = new HashSet<>(store.getStringSet(LinuxAppPiecesOffer.KEY_TOLD, Collections.emptySet()));
        if (!finished && told.isEmpty()) {
            store.edit().remove(KEY_LEFT).apply();
            return;
        }

        LinuxDisplayBackend display = LinuxDisplayBackend.current(context);
        LinuxAppsNeeds.Facts facts = LinuxAppsNeedsProbe.facts(context, display);
        if (facts.installed.isEmpty()) return;
        LinuxAppsNeeds.Missing shared = LinuxAppsNeeds.missing(facts);
        List<String> wanted = LinuxAppsNeeds.wanted(edition, display, facts.driver);
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context);
        String windowManager = preferences == null ? "" : preferences.getX11WindowManager();
        boolean sound = LauncherSound.get(context).status() != LauncherSound.Status.OFF;
        boolean distro = finished && GuiAppsSetupGuide.read(store, edition).route == GuiAppsSetup.Route.DISTRO;

        List<String> missing = new ArrayList<>(shared.packages);
        List<String> byApps = LinuxAppPiecesOffer.used(wanted, display, false, false, windowManager, sound);
        File prefix = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        for (DesktopCatalogue.Desktop desktop : DesktopCatalogue.all()) {
            for (String name : DesktopPieces.missingFromInstalledDesktop(desktop.packages(),
                file -> new File(prefix, file).exists())) {
                if (!missing.contains(name)) missing.add(name);
                byApps.add(name);
            }
        }
        List<String> left = left(missing, finished
            ? LinuxAppPiecesOffer.used(wanted, display, false, distro, windowManager, sound)
            : Collections.emptyList(), told, byApps);
        boolean addOn = shared.graphicsAddOn && !distro && (finished || left.contains("mesa"));

        if (graphicsComing) {
            left.removeAll(LinuxAppsNeeds.graphicsPackages(edition, X11GpuProbe.Profile.TURNIP_ZINK));
            addOn = false;
        }
        if (addOn) left.add(facts.graphicsAddOn == MesaWaylandOverlay.State.MISMATCH ? ADD_ON_OUTDATED : ADD_ON_MISSING);
        store.edit().putString(KEY_LEFT, String.join(" ", left)).putStringSet(KEY_HIDDEN, stillHidden(hidden(store),
            facts.installed, facts.graphicsAddOn == MesaWaylandOverlay.State.USE)).apply();
    }

    /**
     * What stays hidden: all but what is there now, whose going away again is news. A part that is
     * only not needed at the moment (another display, Sound off) stays hidden. Pure.
     */
    @NonNull
    static Set<String> stillHidden(@NonNull Set<String> hidden, @NonNull Collection<String> installed,
                                   boolean addOnWorks) {
        Set<String> still = new HashSet<>(hidden);
        still.removeAll(new HashSet<>(installed));
        if (addOnWorks) still.removeAll(Arrays.asList(ADD_ON_MISSING, ADD_ON_OUTDATED));
        return still;
    }

    /**
     * The {@code missing} packages worth a word: one a finished set-up uses ({@code bySetup}), or
     * one the user was told about that Linux apps still use ({@code byApps}). Pure.
     */
    @NonNull
    static List<String> left(@NonNull List<String> missing, @NonNull Collection<String> bySetup,
                             @NonNull Collection<String> told, @NonNull Collection<String> byApps) {
        List<String> left = new ArrayList<>();
        for (String name : missing) {
            if (bySetup.contains(name) || (told.contains(name) && byApps.contains(name))) left.add(name);
        }
        return left;
    }

    /** What is left, in one line. */
    @NonNull
    public String text(@NonNull Context context) {
        if (parts.size() == 1 && parts.contains(ADD_ON_OUTDATED)) return context.getString(R.string.linux_mesa_stale_title);
        if (parts.size() == 1 && parts.contains(ADD_ON_MISSING)) return context.getString(R.string.linux_mesa_missing_title);
        return context.getResources().getQuantityString(R.plurals.finish_setup_linux_parts, parts.size(), parts.size());
    }

    /** The parts by name: "fcitx5, mesa, graphics add-on". */
    @NonNull
    public String names(@NonNull Context context) {
        List<String> names = packages();
        if (addOn()) names.add(context.getString(R.string.finish_setup_graphics_add_on));
        return String.join(", ", names);
    }

    /** Says nothing more about these parts; another one going missing is said again. */
    @MainThread
    public void hide(@NonNull Context context) {
        SharedPreferences store = GuiAppsSetupGuide.preferences(context);
        Set<String> hidden = hidden(store);
        hidden.addAll(parts);
        store.edit().putStringSet(KEY_HIDDEN, hidden).apply();
    }

    /** The install of all of them. */
    @NonNull
    public InstallJob job(@NonNull Context context) {
        return LinuxAppPiecesOffer.job(context.getApplicationContext(), packages(), addOn(),
                LinuxDisplayBackend.current(context))
            // Everything an earlier try left out is in this one.
            .settling(failed -> failed.kind == InstallJob.Kind.MISSING);
    }

    @NonNull
    private List<String> packages() {
        List<String> packages = new ArrayList<>(parts);
        packages.remove(ADD_ON_MISSING);
        packages.remove(ADD_ON_OUTDATED);
        return packages;
    }

    private boolean addOn() {
        return parts.contains(ADD_ON_MISSING) || parts.contains(ADD_ON_OUTDATED);
    }
}
