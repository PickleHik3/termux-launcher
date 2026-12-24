package com.termux.app.x11;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.termux.app.AppEdition;
import com.termux.shared.logger.Logger;

import java.util.Collections;
import java.util.function.Consumer;

/**
 * Whether the graphics test is still to do on a phone that uses Linux apps: until it has run they
 * draw in software, or with a driver nothing vouches for. Settings' Finish setting up row offers it
 * (the answer is kept, so the row is there as Settings opens), and so do set-up's last step and a
 * switch to Wayland Display. Testing, choosing a driver by hand, or asking not to see it again each
 * end it for good.
 */
public final class GraphicsTestLeft {

    /** The last look's answer, and the user's own; no backup carries them. */
    private static final String KEY_LEFT = "launcher_install_graphics_test_left";
    private static final String KEY_HIDDEN = "launcher_install_graphics_test_hidden";

    private GraphicsTestLeft() {}

    /** What the last look found; what the user did since counts at once. */
    public static boolean last(@NonNull Context context) {
        SharedPreferences store = GuiAppsSetupGuide.preferences(context);
        return store.getBoolean(KEY_LEFT, false) && open(context, store);
    }

    /** Not hidden, nothing picked by hand and no test's results here. */
    private static boolean open(@NonNull Context context, @NonNull SharedPreferences store) {
        return wanted(context, store) && new X11GpuProfileStore(context).results() == null;
    }

    /** The user leaves the choice to the launcher and has not asked to hear no more of the test. */
    private static boolean wanted(@NonNull Context context, @NonNull SharedPreferences store) {
        return !store.getBoolean(KEY_HIDDEN, false)
            && X11GpuProfileStore.AUTO.equals(new X11GpuProfileStore(context).pick());
    }

    public static void hide(@NonNull Context context) {
        GuiAppsSetupGuide.preferences(context).edit().putBoolean(KEY_HIDDEN, true).apply();
    }

    /** Looks again; the graphics chip is asked only once everything cheaper says the test is worth offering. */
    @WorkerThread
    static void find(@NonNull Context context) {
        AppEdition edition = AppEdition.of(context.getPackageName());
        SharedPreferences store = GuiAppsSetupGuide.preferences(context);
        boolean left = false;
        if (edition == AppEdition.TERMUX && open(context, store) && usesLinuxApps(context, store, edition)) {
            X11GpuProbe.Result gpu = X11GpuProbe.probe(context);
            left = worthTesting(gpu, GraphicsGuard.get(context).evidence(gpu), false);
        }
        store.edit().putBoolean(KEY_LEFT, left).apply();
    }

    /** Whether set-up's graphics step offers the test, or only the choices. */
    @WorkerThread
    public static boolean offerInGuide(@NonNull Context context, @NonNull X11GpuProbe.Result gpu,
                                       @NonNull GraphicsEvidence evidence) {
        return AppEdition.of(context.getPackageName()) == AppEdition.TERMUX
            && X11GpuProfileStore.AUTO.equals(new X11GpuProfileStore(context).pick())
            && worthTesting(gpu, evidence, evidence.windows);
    }

    /**
     * Linux apps open in Wayland Display from now on: whether to offer the test, on the main thread.
     * Also where the last one did not try its windows.
     */
    public static void lookForWayland(@NonNull Context context, @NonNull Consumer<Boolean> answer) {
        Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            boolean offer = false;
            try {
                SharedPreferences store = GuiAppsSetupGuide.preferences(app);
                if (AppEdition.of(app.getPackageName()) == AppEdition.TERMUX && wanted(app, store)) {
                    X11GpuProbe.Result gpu = X11GpuProbe.probe(app);
                    offer = worthTesting(gpu, GraphicsGuard.get(app).evidence(gpu), true);
                }
            } catch (RuntimeException e) {
                Logger.logWarn("GraphicsTestLeft", "Could not look whether to offer the graphics test: " + e);
            }
            boolean result = offer;
            new Handler(Looper.getMainLooper()).post(() -> answer.accept(result));
        }, "graphics-test-left");
        thread.setDaemon(true);
        thread.start();
    }

    private static boolean usesLinuxApps(@NonNull Context context, @NonNull SharedPreferences store,
                                         @NonNull AppEdition edition) {
        return GuiAppsSetupGuide.finished(store, edition) || GuiAppsSetupGuide.displayStored(context)
            || !store.getStringSet(LinuxAppPiecesOffer.KEY_TOLD, Collections.emptySet()).isEmpty();
    }

    /**
     * Some driver can be tried here, none has been, and none has frozen the phone. {@code inWindows}:
     * a test that tried them on the X11 screen alone does not count. Pure.
     */
    static boolean worthTesting(@NonNull X11GpuProbe.Result gpu, @NonNull GraphicsEvidence evidence, boolean inWindows) {
        if (gpu.knownFreeze || !evidence.froze.isEmpty()) return false;
        if (evidence.results != null) {
            X11GpuProfileStore.Score software = evidence.results.get(X11GpuProbe.Profile.SOFTWARE.id);
            if (!inWindows || (software != null && software.window != null)) return false;
        }
        for (X11GpuProbe.Recommendation r : gpu.ranked) {
            if (r.profile != X11GpuProbe.Profile.SOFTWARE && r.notTriedReason == null) return true;
        }
        return false;
    }
}
