package com.termux.app.terminal;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.chrome.scene.SceneController;
import com.termux.app.chrome.scene.ScenePreview;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * What the Starfield pane look needs to know about the wallpaper (spec decision 8): its pan, the
 * same {@code tlViewOffset} the scene draws with, and whether it is the bundled Starfield, so a
 * pane's far and mid stars can sit where the wallpaper draws them. Main thread only;
 * {@link RetroEffectBinder} reads it before each frame, and a pan that moved wraps one new effect.
 *
 * <p>The activity writes the pan beside the numbers it gives the scene
 * ({@code SceneController#setWallPanPx}, {@code #setStackDrift}), worked out the same way.
 */
public final class StarSkyFeed {

    /** The bundled Starfield wallpaper's source, read from the app's assets. */
    static final String STARFIELD_ASSET = "shaders/examples/starfield.glsl";

    private static float sPanX;
    private static float sPanY;
    private static boolean sOneSky;

    private StarSkyFeed() {}

    /** {@code tlViewOffset.x}: the wall's pan in screens. */
    public static float panX() {
        return sPanX;
    }

    /** {@code tlViewOffset.y}: the stack's pan down in screen heights. */
    public static float panY() {
        return sPanY;
    }

    /** Whether the wallpaper in use is the bundled Starfield (or an unedited copy of it). */
    public static boolean oneSky() {
        return sOneSky;
    }

    /** As {@code SceneController#setWallPanPx}: the pan in px over the screen's width. */
    @MainThread
    public static void setWallPanPx(float panPx, int widthPx) {
        sPanX = widthPx > 0 ? panPx / widthPx : 0f;
    }

    /**
     * As {@code SceneController#setStackDrift} for a shader: the stack's drift down through the
     * standard reach, over the screen's height.
     */
    @MainThread
    public static void setStackDrift(boolean driftOn, float position, int firstLevel,
                                     int lastLevel, int heightPx) {
        float panPx = SceneController.stackDriftPx(driftOn, false, null, heightPx, position,
            firstLevel, lastLevel);
        sPanY = heightPx > 0 ? panPx / heightPx : 0f;
    }

    @VisibleForTesting
    static void setOneSky(boolean oneSky) {
        sOneSky = oneSky;
    }

    /**
     * Whether a shader's text is the bundled Starfield's: the same once line endings and
     * trailing blanks are left out, so a saved copy counts and any edit does not.
     */
    public static boolean sameSource(@Nullable String a, @Nullable String b) {
        if (a == null || b == null) return false;
        return normalize(a).equals(normalize(b));
    }

    @NonNull
    private static String normalize(@NonNull String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (String line : text.replace("\r", "").split("\n", -1)) {
            int end = line.length();
            while (end > 0 && Character.isWhitespace(line.charAt(end - 1))) end--;
            out.append(line, 0, end).append('\n');
        }
        return out.toString().trim();
    }

    /**
     * Watches the wallpaper choice while the activity is started: on each change of the stored
     * choice, or of the one Edit mode is trying, the shader in use is compared with the bundled
     * Starfield off the main thread, and {@link #oneSky} is set from the answer. A new choice
     * installs a new scene layer, whose layout runs the panes' next pre-draw.
     */
    public static final class Watch implements SharedPreferences.OnSharedPreferenceChangeListener {

        private static final ExecutorService READER = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "StarSkyWatch");
            t.setDaemon(true);
            return t;
        });

        @NonNull private final Context mContext;
        @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());
        @NonNull private final Runnable mPreviewListener = this::check;
        @Nullable private SharedPreferences mPrefs;
        /** Redrawn when the answer changes, so the panes' next pre-draw reads it. */
        @Nullable private android.view.View mRedraw;
        /** Bumped by every check, so an answer that a later check overtook is dropped. */
        private int mGeneration;
        /** The bundled source, read once. */
        @Nullable private volatile String mBundled;

        public Watch(@NonNull Context context) {
            mContext = context.getApplicationContext();
        }

        /** From onStart: listens and checks once. */
        @MainThread
        public void attach(@Nullable SharedPreferences prefs, @Nullable android.view.View redraw) {
            detach();
            mPrefs = prefs;
            mRedraw = redraw;
            if (prefs != null) prefs.registerOnSharedPreferenceChangeListener(this);
            ScenePreview.addListener(mPreviewListener);
            check();
        }

        /** From onStop. */
        @MainThread
        public void detach() {
            SharedPreferences prefs = mPrefs;
            mPrefs = null;
            if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
            mRedraw = null;
            ScenePreview.removeListener(mPreviewListener);
            mGeneration++;
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences prefs, @Nullable String key) {
            if (TERMUX_APP.KEY_WALLPAPER_MOTION.equals(key)
                || ShaderStore.KEY_MOTION_APPLIED_AT.equals(key))
                check();
        }

        @MainThread
        private void check() {
            int generation = ++mGeneration;
            SharedPreferences prefs = mPrefs;
            WallpaperMotion previewed = ScenePreview.motion();
            WallpaperMotion motion = previewed != null ? previewed
                : prefs == null ? WallpaperMotion.photo() : ShaderStore.readMotion(prefs);
            if (!SceneController.isSupported() || motion.kind != WallpaperMotion.Kind.SHADER
                || motion.id == null) {
                answer(false);
                return;
            }
            File source = ShaderStore.sourceFile(mContext, motion.id);
            READER.execute(() -> {
                String bundled = mBundled;
                if (bundled == null) mBundled = bundled = readAsset(mContext, STARFIELD_ASSET);
                boolean match = sameSource(ShaderStore.readText(source), bundled);
                mMain.post(() -> {
                    if (generation == mGeneration) answer(match);
                });
            });
        }

        private void answer(boolean oneSky) {
            if (oneSky == sOneSky) return;
            sOneSky = oneSky;
            android.view.View redraw = mRedraw;
            if (redraw != null) redraw.invalidate();
        }

        @Nullable
        private static String readAsset(@NonNull Context context, @NonNull String path) {
            try (InputStream in = context.getAssets().open(path)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                return null;
            }
        }
    }
}
