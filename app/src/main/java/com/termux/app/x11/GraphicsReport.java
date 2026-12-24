package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/**
 * What Share result on the Graphics page hands to another app: this phone's graphics chip, what its
 * test found and which drivers froze it. For whoever looks after the launcher, so it is in English
 * and in the ids the code uses; it names the phone's model and nothing about its user. Pure.
 */
public final class GraphicsReport {

    private GraphicsReport() {}

    /**
     * {@code phone}, {@code android} and {@code launcher}: the model, the Android version and the
     * launcher's own. {@code pick}: the choice on the page; {@code now}: what it draws with.
     */
    @NonNull
    public static String text(@NonNull String phone, @NonNull String android, @NonNull String launcher,
                              @NonNull X11GpuProbe.Result gpu, @NonNull String pick, @NonNull X11GpuProbe.Profile now,
                              @NonNull GraphicsEvidence evidence, @NonNull Map<String, GraphicsGuard.Freeze> froze) {
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        StringBuilder out = new StringBuilder("Termux Launcher graphics test\n");
        out.append("Phone: ").append(phone).append(", Android ").append(android).append('\n');
        out.append("Launcher: ").append(launcher).append('\n');
        out.append("Graphics chip: ").append(gpu.gpu).append('\n');
        out.append("Linux apps open in: ").append(evidence.windows ? "windows" : "one screen").append('\n');
        out.append("Drawing with: ").append(now.id).append(" (choice: ").append(pick).append(")\n");
        X11GpuProfileStore.Results results = evidence.results;
        if (results == null) {
            out.append("Not tested\n");
        } else {
            out.append("Tested: ").append(day.format(new Date(results.timestamp)));
            if (results.refreshRate > 0) out.append(", screen ").append(results.refreshRate).append(" Hz");
            out.append('\n');
            for (X11GpuProfileStore.Score score : results.byProfile.values()) {
                out.append("- ").append(score.profile).append(": ").append(result(score));
                if (score.window != null) out.append("; window ").append(result(score.window));
                if (score.xWindow != null) out.append("; X11 window ").append(result(score.xWindow));
                if (results.provenForBattery(score.profile)) out.append("; in step with the screen");
                if (!score.renderer.isEmpty()) out.append("; ").append(score.renderer);
                String versions = results.versions(score.profile);
                if (!versions.isEmpty()) out.append("; ").append(versions);
                out.append('\n');
            }
        }
        for (Map.Entry<String, GraphicsGuard.Freeze> one : froze.entrySet()) {
            out.append("May have frozen the phone: ").append(one.getKey()).append(", ")
                .append(one.getValue().testing ? "during the test" : "with Linux apps open").append(", ")
                .append(day.format(new Date(one.getValue().at))).append('\n');
        }
        return out.toString();
    }

    @NonNull
    private static String result(@Nullable X11GpuProfileStore.Score score) {
        if (score == null) return "";
        return score.outcome == X11GpuProfileStore.Outcome.OK ? "score " + score.score : score.outcome.id;
    }
}
