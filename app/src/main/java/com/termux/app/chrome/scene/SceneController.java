package com.termux.app.chrome.scene;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.wallpaper.LiveWallpaperApplier;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.terminal.DebugChoice;
import com.termux.terminal.DebugSwitch;
import com.termux.terminal.LatencyProbe;
import com.termux.view.TerminalView;

import java.io.File;
import java.util.List;

/**
 * Owns the moving wallpaper's layer for one activity and feeds it the launcher's events. The
 * choice is {@link TERMUX_APP#KEY_WALLPAPER_MOTION} ({@link WallpaperMotion}); with a photo chosen
 * and {@code debug.tl.shader_file} unset every entry point is a field read, and no view exists.
 *
 * <p>The layer is a SurfaceView inserted into the wallpaper backdrop's own parent (the ground
 * layer) directly above the backdrop and below everything else the window holds (the ground strip,
 * panes, chrome, widgets), sized
 * and offset by margins to the whole decor. Its surface sits behind the window; the view punches a
 * transparent hole in the window where it is, so everything drawn before it in the tree (the
 * backdrop, the root's background) is cleared there and the scene replaces the system-wallpaper
 * show-through, while everything drawn after it composites over the scene as it did over the
 * wallpaper.</p>
 *
 * <p>At start: a stored AGSL Live scene is migrated once ({@link WallpaperMotion.Migration}), and
 * a pending marker left by an apply that never drew {@link ShaderSafety#PENDING_CLEAR_MS} (the
 * process died) reverts to photo before any surface is made. Video (wave B) has no layer yet.</p>
 */
public final class SceneController implements LatencyProbe.CommitListener {

    private static final String TAG = "SceneController";

    /** What the controller needs from the activity. */
    public interface Host {
        /** The terminal panes, in view or not. */
        @NonNull List<TerminalView> paneViews();

        /** The focused pane, or null. */
        @Nullable TerminalView focusedPane();

        boolean lazyMode();

        /** The preferences the wallpaper choice is stored in, or null before they exist. */
        @Nullable TermuxAppSharedPreferences preferences();

        /** Where the widget behind a Layered photo's subject is hosted, or null before it exists. */
        @Nullable com.termux.app.chrome.wallpaper.BehindLayer behindStage();

        /** Whether Home is the place in front (no Workspace over it): every touch there wakes the scene. */
        default boolean homeInFront() {
            return false;
        }

        /** Whether the screen point lies on the Dock: a touch there wakes the scene. */
        default boolean overDock(float rawX, float rawY) {
            return false;
        }

        /**
         * A scene went up on the wallpaper ({@code moves}) or came down for good: glass over a
         * moving ground shows it live, whatever else is beneath.
         */
        default void groundMoves(boolean moves) {}
    }

    private static final DebugChoice SHADER_FILE =
        new DebugChoice(SceneFramePolicy.PROP_SHADER_FILE, "", DebugSwitch.SYSTEM_PROPERTIES);
    private static final DebugChoice VIDEO_FILE =
        new DebugChoice(SceneFramePolicy.PROP_VIDEO_FILE, "", DebugSwitch.SYSTEM_PROPERTIES);
    private static final DebugChoice RATE =
        new DebugChoice(SceneFramePolicy.PROP_RATE, "", DebugSwitch.SYSTEM_PROPERTIES);
    private static final DebugChoice GLASS =
        new DebugChoice(SceneFramePolicy.PROP_GLASS, "lowres", DebugSwitch.SYSTEM_PROPERTIES);
    private static final DebugChoice GLASS_RATE =
        new DebugChoice(SceneFramePolicy.PROP_GLASS_RATE, "", DebugSwitch.SYSTEM_PROPERTIES);

    private static final DebugChoice TRACE_INVAL =
        new DebugChoice("debug.tl.scene_trace_inval", "0", DebugSwitch.SYSTEM_PROPERTIES);

    /** The pending marker is a crash sign only when found as the process starts. */
    private static boolean sPendingChecked;

    @NonNull private final Activity mActivity;
    @NonNull private final FrameLayout mContainer;
    @Nullable private final View mBackdrop;
    @NonNull private final Host mHost;
    @NonNull private final int[] mLoc = new int[2];
    @Nullable private SceneLayerView mLayer;
    /** The widget behind and the front drawn over a Layered photo's shader, directly above {@link #mLayer}; or null. */
    @Nullable private ShaderFrontView mFront;
    private float mPageOffset;
    /** The wall's pan in screens for a framed video; see {@link #setWallPanPx}. */
    private float mWallPanScreens;
    /** The stack's pan down in screen heights; see {@link #setStackDrift}. */
    private float mWallPanDownScreens;
    private boolean mStackDriftOn;
    private float mStackPosition;
    private int mStackFirstLevel;
    private int mStackLastLevel;
    private boolean mAttached;
    @Nullable private SceneInvalTrace mInvalTrace;
    /** The persisted choice as of the last attach or {@link #refresh}; read here, never per touch. */
    @NonNull private WallpaperMotion mMotion = WallpaperMotion.photo();
    /** The stored shader's settings, re-read on every refresh. */
    @Nullable private ShaderStore.Meta mMeta;
    /** What the stored choice plays, set by {@link #currentSpec}; null while a debug file or nothing plays. */
    @Nullable private SceneSource mSource;
    /** The stored shader as of the last refresh, the one the running layer was built from, and one that failed its check. */
    @Nullable private ShaderStamp mStoredStamp, mRunningStamp, mRejectedStamp;
    /** A changed source or texture is being checked offscreen before the layer is rebuilt. */
    @Nullable private ShaderStamp mCheckingStamp;
    private static final java.util.concurrent.ExecutorService CHECKER =
        java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ShaderCheck");
            t.setDaemon(true);
            return t;
        });

    /**
     * The video's rate in Hz (15, 30 or 60), written by the picker (feat/gl-picker's
     * {@code ShaderStore.KEY_VIDEO_RATE}; one literal until the branches meet).
     */
    static final String KEY_VIDEO_RATE = ShaderStore.KEY_VIDEO_RATE;
    private int mVideoRateHz = SceneFramePolicy.DEFAULT_RATE_HZ;
    /** The debug file a layer gave up on: not tried again until the property changes. */
    @Nullable private String mDebugGaveUp;
    /** The debug video path being or last imported, and the name it was stored under once done. */
    @Nullable private String mDebugVideoPath;
    @Nullable private String mDebugVideoName;
    /** The current gesture began over the keyboard: its moves are typing, not the scene's. */
    private boolean mGestureOverKeys;
    /** Which touches wake the scene (ADR 0066); built on the first touch, from the view config. */
    @Nullable private TouchWake mTouchWake;
    private final Runnable mHoldCheck = this::checkHold;
    /** The clock of the last layer that went, and its shader: the same shader built again goes on from it. */
    @Nullable private String mClockKey;
    private double mClockSec;
    /** The layer went with the screen turning off: the layer built when it comes back wakes. */
    private boolean mWakeOnReturn;
    /** The window last seen in front (its id): a different one is a window switch, which wakes the scene. */
    @Nullable private Object mFocusedWindow;
    @Nullable private SharedPreferences mStore;
    /** Edit mode's card started, changed or ended a try ({@link ScenePreview}). */
    private final Runnable mPreviewListener = this::refresh;
    private final SharedPreferences.OnSharedPreferenceChangeListener mChoiceListener =
        (prefs, key) -> {
            if (TERMUX_APP.KEY_WALLPAPER_MOTION.equals(key)
                || ShaderStore.KEY_MOTION_APPLIED_AT.equals(key) || KEY_VIDEO_RATE.equals(key)
                || VideoVariants.KEY_VARIANT_REV.equals(key) || TERMUX_APP.KEY_LIVE_BLUR.equals(key)) {
                refresh();
            }
        };
    private boolean mPowerWatched;
    private boolean mPowerHold;
    private final BroadcastReceiver mPowerReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_USER_PRESENT.equals(intent.getAction())) {
                // Unlocked: the wallpaper plays as Home shows again (ADR 0066).
                SceneLayerView layer = mLayer;
                if (layer != null) layer.wakeMotion();
                return;
            }
            updatePowerHold();
        }
    };
    @Nullable private PowerManager.OnThermalStatusChangedListener mThermalListener;

    private final View.OnLayoutChangeListener mPlace =
        (v, l, t, r, b, ol, ot, or, ob) -> place();

    public SceneController(@NonNull Activity activity, @NonNull FrameLayout container,
                           @Nullable View backdrop, @NonNull Host host) {
        mActivity = activity;
        mContainer = container;
        mBackdrop = backdrop;
        mHost = host;
    }

    /** Shaders need OpenGL ES 3 and {@code Bitmap.wrapHardwareBuffer} for the glass: API 29 and later. */
    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
    }

    /**
     * Whether a moving wallpaper plays: only with Live blur on, where every glass blurs what moves
     * behind it. With it off the glass would stand on the scene's one shared frame, blurred for
     * whichever surface asked last; the wallpaper shows its still instead. Pure.
     */
    static boolean plays(boolean supported, int sdk, boolean liveBlur) {
        return supported && com.termux.app.chrome.LiveBlurPolicy.offered(sdk) && liveBlur;
    }

    /** {@link #plays} on this phone, now. */
    private boolean plays() {
        return plays(isSupported(), Build.VERSION.SDK_INT,
            com.termux.app.chrome.LiveBlurSwitch.on(mActivity, mHost.preferences()));
    }

    /** From onStart. */
    public void attach() {
        mAttached = true;
        LatencyProbe.setCommitListener(this);
        listenForChoice();
        ScenePreview.addListener(mPreviewListener);
        migrateLiveScene();
        readChoice();
        checkPending();
        poll();
    }

    /**
     * Re-reads the persisted choice and applies it now: a different shader switches the layer, the
     * same shader takes the new rate and quality in place. Cheap when nothing changed. Triggered by
     * this controller's own preference listener (while attached); a caller may also call it directly.
     */
    public void refresh() {
        if (!mAttached) return;
        readChoice();
        poll();
    }

    @Nullable
    private SharedPreferences store() {
        TermuxAppSharedPreferences prefs = mHost.preferences();
        return prefs == null ? null : prefs.getSharedPreferences();
    }

    private void readChoice() {
        SharedPreferences store = store();
        // Edit mode's card trying a choice plays it in place of the stored one.
        WallpaperMotion previewed = ScenePreview.motion();
        WallpaperMotion motion = previewed != null ? previewed
            : store == null ? WallpaperMotion.photo() : ShaderStore.readMotion(store);
        if (motion.kind == WallpaperMotion.Kind.SHADER && motion.id != null) {
            // Re-read on every refresh: an edit of the shader in use keeps the same motion string.
            mMeta = ShaderStore.readMeta(mActivity, motion.id);
            File texture = ShaderStore.textureFile(mActivity, motion.id, mMeta);
            File depth = ShaderStore.depthFile(mActivity, motion.id, mMeta);
            mStoredStamp = new ShaderStamp(ShaderStore.sourceFile(mActivity, motion.id).lastModified(),
                mMeta.texture, texture == null ? 0L : texture.lastModified(),
                mMeta.depth, depth == null ? 0L : depth.lastModified(), mMeta.quality, mMeta.rateHz);
        } else {
            mMeta = null;
            mStoredStamp = null;
        }
        if (!motion.equals(mMotion)) mRejectedStamp = null;
        mMotion = motion;
        mVideoRateHz = store == null ? SceneFramePolicy.DEFAULT_RATE_HZ : videoRateHz(store);
    }

    /** The one-time move off the AGSL scenes: clear the old keys, put the remembered photo back. */
    private void migrateLiveScene() {
        SharedPreferences store = store();
        if (store == null) return;
        String old = store.getString(TERMUX_APP.KEY_LIVE_WALLPAPER_SCENE, null);
        if (WallpaperMotion.Migration.plan(old) != WallpaperMotion.Migration.Plan.CLEAR_AND_RESTORE_PHOTO) return;
        Log.i(TAG, "Live scene " + old + " is gone: clearing its keys and putting the photo back");
        SharedPreferences.Editor edit = store.edit();
        for (String key : WallpaperMotion.Migration.OLD_KEYS) edit.remove(key);
        edit.apply();
        LiveWallpaperApplier.putBackRememberedPhoto(mActivity, null);
    }

    /**
     * Once per process: a marker means the last apply never drew 3 s, so go back to photo. A marker
     * naming a proven key is left from a stop between a proof's two writes, and only goes.
     */
    private void checkPending() {
        if (sPendingChecked) return;
        sPendingChecked = true;
        if (!ShaderStore.hasPending(mActivity)) return;
        if (!mMotion.moves() || ShaderStore.pendingIsStale(mActivity)) {
            ShaderStore.clearPending(mActivity);
            return;
        }
        // Never started (Live blur was off): not on trial; it is tried when it first plays.
        if (!ShaderStore.pendingArmed(mActivity)) return;
        Log.w(TAG, "pending marker found at start: " + mMotion + " never ran 3 s, back to photo");
        revertToPhoto();
    }

    private void listenForChoice() {
        SharedPreferences store = store();
        if (store == mStore) return;
        unlistenForChoice();
        if (store == null) return;
        com.termux.shared.settings.preferences.PreferenceDraft.listen(store, mChoiceListener);
        mStore = store;
    }

    private void unlistenForChoice() {
        SharedPreferences store = mStore;
        mStore = null;
        if (store != null) com.termux.shared.settings.preferences.PreferenceDraft.unlisten(store, mChoiceListener);
    }

    /**
     * From onStop: the layer goes away with the screen it was drawn on. Its program stays the
     * running one: onStart puts the same layer back, and only a different wallpaper by then
     * ({@link Running#installing}, or none) clears it, so a return to Home does not flip the panes'
     * sky while the program builds again.
     */
    public void detach() {
        PowerManager pm = mActivity.getSystemService(PowerManager.class);
        mWakeOnReturn = pm != null && !pm.isInteractive();
        mAttached = false;
        mContainer.removeCallbacks(mHoldCheck);
        LatencyProbe.clearCommitListener(this);
        unlistenForChoice();
        ScenePreview.removeListener(mPreviewListener);
        removeLayer(false);
    }

    /** Every window touch: the pointer for {@code iMouse}; a touch-down also re-reads the properties (at most once a second). */
    public void onWindowTouch(@NonNull MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            poll();
            // Taps on the keyboard and the extra keys are typing, and the scene does not see typing.
            mGestureOverKeys = overKeys(mActivity.getWindow().getDecorView(), ev.getRawX(), ev.getRawY());
        }
        SceneLayerView layer = mLayer;
        if (layer == null || mGestureOverKeys) return;
        TouchWake wake = touchWake();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                layer.touchDown(ev.getRawX(), ev.getRawY());
                // The event's own times: the cancel a long-press card sends carries the same clock.
                if (wake.down(ev.getRawX(), ev.getRawY(), ev.getDownTime(),
                        mHost.homeInFront(), mHost.overDock(ev.getRawX(), ev.getRawY()))) {
                    layer.wakeMotion();
                } else {
                    mContainer.removeCallbacks(mHoldCheck);
                    mContainer.postDelayed(mHoldCheck,
                        Math.max(0L, wake.holdAtMs() - SystemClock.uptimeMillis()));
                }
                break;
            case MotionEvent.ACTION_MOVE:
                layer.touchMove(ev.getRawX(), ev.getRawY());
                wake.move(ev.getRawX(), ev.getRawY());
                break;
            case MotionEvent.ACTION_UP:
                layer.touchUp(ev.getRawX(), ev.getRawY());
                wake.up();
                mContainer.removeCallbacks(mHoldCheck);
                break;
            case MotionEvent.ACTION_CANCEL:
                layer.touchUp(ev.getRawX(), ev.getRawY());
                mContainer.removeCallbacks(mHoldCheck);
                if (wake.cancel(ev.getEventTime())) layer.wakeMotion();
                break;
            default:
                break;
        }
    }

    @NonNull
    private TouchWake touchWake() {
        TouchWake wake = mTouchWake;
        if (wake == null) {
            ViewConfiguration config = ViewConfiguration.get(mActivity);
            wake = new TouchWake(ViewConfiguration.getLongPressTimeout(), config.getScaledTouchSlop());
            mTouchWake = wake;
        }
        return wake;
    }

    /** A finger held still for the long-press timeout wakes the scene, anywhere. */
    private void checkHold() {
        TouchWake wake = mTouchWake;
        SceneLayerView layer = mLayer;
        if (wake != null && layer != null && wake.holdDue(SystemClock.uptimeMillis())) {
            layer.wakeMotion();
        }
    }

    /** Whether a shown keyboard or extra-keys view lies under the screen point. */
    /** Which view classes are rows of keys, asked of every view in the window on each press. */
    private static final android.util.ArrayMap<Class<?>, Boolean> KEY_CLASSES = new android.util.ArrayMap<>();

    private static boolean isKeys(@NonNull View view) {
        if (view instanceof juloo.keyboard2.Keyboard2View) return true;
        Boolean keys = KEY_CLASSES.get(view.getClass());
        if (keys == null) {
            keys = view.getClass().getSimpleName().contains("ExtraKeys");
            KEY_CLASSES.put(view.getClass(), keys);
        }
        return keys;
    }

    private boolean overKeys(@NonNull View view, float x, float y) {
        // Walked from the decor down, so a view is reached only while its parents show.
        if (view.getVisibility() != View.VISIBLE) return false;
        if (isKeys(view)) {
            view.getLocationOnScreen(mLoc);
            return x >= mLoc[0] && x < mLoc[0] + view.getWidth()
                && y >= mLoc[1] && y < mLoc[1] + view.getHeight();
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (overKeys(group.getChildAt(i), x, y)) return true;
            }
        }
        return false;
    }

    /** A terminal bell. The shader contract has no bell input; kept for the activity's call site. */
    public void onBell(@Nullable TerminalView pane) {}

    /**
     * The window in focus on the Workspace in front (its id; null on Home), told again whenever it
     * may have changed. Another window than the last wakes the scene (ADR 0066); the same one told
     * again, as a running command causes, does not.
     */
    public void onFocusedWindow(@Nullable Object window) {
        Object was = mFocusedWindow;
        mFocusedWindow = window;
        if (was == null || window == null || was.equals(window)) return;
        SceneLayerView layer = mLayer;
        if (layer != null) layer.wakeMotion();
    }

    /**
     * A key was committed. The scene does not react to typing (the keyboard, the echo and the trail
     * already move with every key); instead a shader and the glass pass hold still while typing
     * goes on, so they cost nothing on the GPU exactly when latency matters. A video plays on.
     */
    @Override
    public void onCommit() {
        SceneLayerView layer = mLayer;
        if (layer != null) layer.holdForTyping();
    }

    /** What should run now: the debug file, else the stored shader, else nothing. */
    @Nullable
    private SceneLayerView.Spec currentSpec(long now) {
        mSource = null;
        String path = SHADER_FILE.get(now);
        if (path != null && !path.trim().isEmpty()) {
            path = path.trim();
            if (path.equals(mDebugGaveUp)) return null;
            return new SceneLayerView.Spec("file:" + path, new File(path), null, null,
                ShaderSafety.Quality.HALF, true);
        }
        String videoPath = VIDEO_FILE.get(now);
        if (videoPath != null && !videoPath.trim().isEmpty()) {
            videoPath = videoPath.trim();
            if (videoPath.equals(mDebugGaveUp)) return null;
            if (!videoPath.equals(mDebugVideoPath)) importDebugVideo(videoPath);
            String name = mDebugVideoName;
            if (name == null) return null;
            File played = VideoVariants.playable(mActivity, mVideoRateHz);
            if (played == null) played = VideoImport.file(mActivity, name);
            return new SceneLayerView.Spec("vfile:" + videoPath + ":" + name + "@" + played.getName(),
                played, true);
        }
        mDebugVideoPath = null;
        mDebugVideoName = null;
        mDebugGaveUp = null;
        mSource = SceneSource.resolve(mActivity, mMotion, mVideoRateHz, mMeta);
        return mSource == null ? null : mSource.spec();
    }

    /** Copies the debug file in on a worker thread, then polls again on main; a file that cannot be imported is given up on. */
    private void importDebugVideo(@NonNull String path) {
        mDebugVideoPath = path;
        mDebugVideoName = null;
        Activity activity = mActivity;
        new Thread(() -> {
            VideoImport.Result r = VideoImport.importFile(activity, android.net.Uri.fromFile(new File(path)));
            if (r.ok) Log.i(TAG, "debug video " + path + ": " + r.hint);
            else Log.w(TAG, "debug video " + path + " not imported: " + r.error);
            activity.runOnUiThread(() -> {
                if (!path.equals(mDebugVideoPath)) return;
                if (r.ok) mDebugVideoName = r.name; else mDebugGaveUp = path;
                poll();
            });
        }, "DebugVideoImport").start();
    }

    private void poll() {
        if (!mAttached) return;
        long now = SystemClock.uptimeMillis();
        SceneLayerView.Spec spec = plays() ? currentSpec(now) : null;
        // A different shader is a different layer.
        if (mLayer != null && (spec == null || !mLayer.key().equals(spec.key))) removeLayer();
        if (spec != null && mLayer != null && !spec.debugFile) checkForRebuild();
        if (spec != null && mLayer == null) {
            installLayer(spec);
            mRunningStamp = spec.debugFile ? null : mStoredStamp;
        }
        // No layer (a photo now, or no shader support): no program runs, whatever ran before a stop.
        if (mLayer == null) sRunning.publish(null, null);
        SceneLayerView layer = mLayer;
        if (layer == null || spec == null) return;
        String rateProp = RATE.get(now);
        int choiceRate = mSource == null ? SceneFramePolicy.DEFAULT_RATE_HZ : mSource.rateHz();
        int sceneRate = rateProp == null || rateProp.isEmpty()
            ? choiceRate : SceneFramePolicy.parseRate(rateProp);
        layer.setRateHz(sceneRate);
        layer.setQuality(spec.quality);
        layer.setPowerHold(mPowerHold);
        layer.setKeepMoving(mMeta != null && mMeta.keepMoving);
        layer.setKnobs(mMeta != null ? mMeta.knobs : ShaderKnobs.DEFAULT);
        layer.setGlassLowRes(SceneFramePolicy.glassLowRes(GLASS.get(now)));
        layer.setGlassRateHz(SceneFramePolicy.parseGlassRate(GLASS_RATE.get(now), sceneRate));
    }

    /**
     * The shader in use was edited: a new source or texture is compiled and drawn offscreen first
     * ({@link ShaderCheck}) and only then replaces the running layer, which goes on from the old
     * one's clock; a failing one is logged and the running program stays. Quality and rate apply
     * in place.
     */
    private void checkForRebuild() {
        ShaderStamp stored = mStoredStamp;
        WallpaperMotion motion = mMotion;
        if (stored == null || motion.id == null) return;
        if (ShaderStamp.decide(mRunningStamp, stored) != ShaderStamp.Change.REBUILD) {
            mRunningStamp = stored;
            return;
        }
        if (stored.equals(mRejectedStamp) || stored.equals(mCheckingStamp)) return;
        mCheckingStamp = stored;
        final File source = ShaderStore.sourceFile(mActivity, motion.id);
        CHECKER.execute(() -> {
            String text = ShaderStore.readText(source);
            final List<ShaderErrors.Error> errors = text == null
                ? java.util.Collections.singletonList(new ShaderErrors.Error(-1, "cannot read " + source))
                : ShaderCheck.run(text);
            mActivity.runOnUiThread(() -> onRebuildChecked(motion, stored, errors));
        });
    }

    private void onRebuildChecked(@NonNull WallpaperMotion motion, @NonNull ShaderStamp stamp,
                                  @NonNull List<ShaderErrors.Error> errors) {
        if (stamp.equals(mCheckingStamp)) mCheckingStamp = null;
        if (!mAttached || !motion.equals(mMotion) || !stamp.equals(mStoredStamp)) return;
        if (!ShaderCheck.passed(errors)) {
            Log.w(TAG, "edited shader " + motion + " does not pass, the running one stays:\n"
                + ShaderErrors.format(errors));
            mRejectedStamp = stamp;
            return;
        }
        Log.i(TAG, "edited shader " + motion + " passed, rebuilding the layer");
        // The running source stays until the replacement builds (or the layer gives up).
        removeLayer(false);
        poll();
    }

    /** {@link #KEY_VIDEO_RATE}: 15, 30 or 60; anything else is 30. */
    static int videoRateHz(@NonNull SharedPreferences store) {
        int hz;
        try {
            hz = store.getInt(KEY_VIDEO_RATE, SceneFramePolicy.DEFAULT_RATE_HZ);
        } catch (ClassCastException e) {
            // Stored as text: read it as the rate's digits.
            hz = SceneFramePolicy.parseRate(store.getString(KEY_VIDEO_RATE, ""));
        }
        return hz == 15 || hz == 60 ? hz : SceneFramePolicy.DEFAULT_RATE_HZ;
    }

    /** {@code tlPageOffset}, 0..1, for the layer now and any layer installed later. */
    public void setPageOffset(float offset) {
        mPageOffset = offset;
        SceneLayerView layer = mLayer;
        if (layer != null) layer.setPageOffset(offset);
    }

    /**
     * The wall's pan in px from Home page 1's view ({@code WallCanvas#anchoredPanPx}, the same
     * number a photo's glass samples at), for a framed video: it shows the window that far along
     * its picture. Kept for a layer installed later; nothing to a layer without a framing.
     */
    public void setWallPanPx(float panPx) {
        int widthPx = mActivity.getResources().getDisplayMetrics().widthPixels;
        mWallPanScreens = widthPx > 0 ? panPx / widthPx : 0f;
        SceneLayerView layer = mLayer;
        if (layer != null) layer.setWallPan(mWallPanScreens);
        ShaderFrontView front = mFront;
        if (front != null) front.setPanPx(panPx);
    }

    /**
     * Trmx's stack position, for the scene's own drift down ({@link #stackDriftPx}): a shader's
     * {@code tlViewOffset.y} and a framed video's drop. The reach comes from the scene on screen,
     * never from the managed still (an app-only scene installs none), so it is kept here and
     * applied again when a layer arrives. {@code driftOn} false (Drift off, landscape, reduced
     * motion, no stack) sends zero.
     */
    public void setStackDrift(boolean driftOn, float position, int firstLevel, int lastLevel) {
        mStackDriftOn = driftOn;
        mStackPosition = position;
        mStackFirstLevel = firstLevel;
        mStackLastLevel = lastLevel;
        applyStackDrift();
    }

    /**
     * The scene's pan down in px for the stack's position: a shader drifts through the standard
     * reach below, a framed video through the room its framing keeps below its home view (none
     * for a centre cover), whatever the managed still holds.
     */
    public static float stackDriftPx(boolean driftOn, boolean video, @Nullable float[] videoHome,
                                     int heightPx, float position, int firstLevel, int lastLevel) {
        if (!driftOn || heightPx <= 0) return 0f;
        int reachPx;
        if (video) {
            if (videoHome == null) return 0f;
            float homeHeight = videoHome[3] - videoHome[1];
            if (homeHeight <= 0f) return 0f;
            reachPx = Math.round(Math.max(0f, 1f - videoHome[3]) / homeHeight * heightPx);
        } else {
            reachPx = Math.round(com.termux.app.chrome.HomeViewPolicy.driftReachBelow() * heightPx);
        }
        return com.termux.app.wall.WallCanvas.stackPanPx(position, firstLevel, lastLevel, reachPx);
    }

    /**
     * A scene's own sideways pan in px along the Beside strip, for a scene with no managed still to
     * borrow a reach from (an app-only shader): the standard reaches ({@code WallCanvas#STANDARD_REACH_LEFT},
     * {@code STANDARD_REACH_RIGHT}) of a screen {@code widthPx} wide, spread over the strip's stops
     * by the same rule the picture pans by. {@code driftOn} is Wallpaper Drift on, motion not reduced and
     * portrait ({@code TermuxActivity#sceneDriftAllowed}, the Below path's gate): off, there is no pan.
     */
    public static float besideScenePanPx(boolean driftOn, int widthPx, float rowPosition, int rowCount, int homeStop,
                                         float stackPosition, int firstLevel, int lastLevel) {
        if (!driftOn || widthPx <= 0) return 0f;
        return com.termux.app.wall.WallCanvas.besidePanPx(true, rowPosition, rowCount, homeStop,
            stackPosition, firstLevel, lastLevel,
            Math.round(com.termux.app.wall.WallCanvas.STANDARD_REACH_LEFT * widthPx),
            Math.round(com.termux.app.wall.WallCanvas.STANDARD_REACH_RIGHT * widthPx));
    }

    private void applyStackDrift() {
        SceneLayerView layer = mLayer;
        int heightPx = mActivity.getResources().getDisplayMetrics().heightPixels;
        float panPx = layer == null ? 0f : stackDriftPx(mStackDriftOn, layer.isVideo(),
            layer.videoHome(), heightPx, mStackPosition, mStackFirstLevel, mStackLastLevel);
        mWallPanDownScreens = heightPx > 0 ? panPx / heightPx : 0f;
        if (layer != null) layer.setWallPanDown(mWallPanDownScreens);
        ShaderFrontView front = mFront;
        if (front != null) front.setPanDownPx(panPx);
    }

    private void installLayer(@NonNull SceneLayerView.Spec spec) {
        if (!spec.debugFile) ShaderStore.armPending(mActivity);
        SceneLayerView[] built = new SceneLayerView[1];
        SceneLayerView layer = new SceneLayerView(mActivity, spec, mHost::lazyMode,
            new SceneLayerView.Listener() {
                @Override public void onRevert(@NonNull String reason) {
                    onLayerReverted(spec, reason);
                }

                @Override public void onBuilt(@NonNull String source) {
                    sRunning.built(built[0], mLayer, source, spec.key);
                }
            });
        built[0] = layer;
        sRunning.installing(spec.key);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(0, 0);
        // The backdrop's own parent holds the layer, so it sits directly above the backdrop wherever
        // the backdrop lives (the ground layer; the root container before the window layers).
        ViewGroup host = hostFor(mContainer, mBackdrop);
        int index = insertIndex(host, mBackdrop);
        mLayer = layer;
        mHost.groundMoves(true);
        // A debug file or a choice only tried is not the stored choice: it proves nothing.
        if (!spec.debugFile && ScenePreview.motion() == null) layer.setProofKey(ShaderStore.proofKey(mActivity, mMotion));
        watchPower();
        layer.setPowerHold(mPowerHold);
        pushLook(layer);
        layer.setPageOffset(mPageOffset);
        layer.setWallPan(mWallPanScreens);
        // A return to Home continues the scene where it stopped (ADR 0066 decision 3).
        if (spec.key.equals(mClockKey)) layer.startClockAt(mClockSec);
        // Screen on and unlock wake it; a plain return to Home does not.
        if (mWakeOnReturn) {
            mWakeOnReturn = false;
            layer.wakeMotion();
        }
        host.addView(layer, index, lp);
        if (spec.layeredId != null) {
            // A shader on a Layered photo: the widget behind and the subject go over the output,
            // above the layer.
            ShaderFrontView front = new ShaderFrontView(mActivity, spec.layeredId, spec.photoHome,
                layer::followsPan, mHost.behindStage());
            mFront = front;
            host.addView(front, index + 1, new FrameLayout.LayoutParams(0, 0));
        }
        applyStackDrift();
        mContainer.addOnLayoutChangeListener(mPlace);
        place();
        installInvalTrace(layer);
    }

    /** {@code tlDark} and {@code tlColor0..2} from the activity's Material roles (the scheme writes them when it is on). */
    private void pushLook(@NonNull SceneLayerView layer) {
        ShaderLook look = ShaderLook.resolve(mActivity);
        layer.setLook(look.dark, look.accent, look.surface, look.onSurface);
    }

    /** The layer cannot go on (a second lost context, no ES 3, a stored shader that no longer builds). */
    private void onLayerReverted(@NonNull SceneLayerView.Spec spec, @NonNull String reason) {
        Log.w(TAG, "shader " + spec.key + " stopped: " + reason);
        if (spec.debugFile) {
            mDebugGaveUp = spec.video != null ? mDebugVideoPath : spec.source.getPath();
            removeLayer();
            return;
        }
        revertToPhoto();
    }

    /** Back to photo with a one-line notice; the preference listener removes the layer. */
    private void revertToPhoto() {
        if (ScenePreview.motion() != null) {
            // A choice only tried: it stops, and the stored one is left as the user set it.
            Log.w(TAG, "previewed " + mMotion + " stopped; the stored choice stays");
            removeLayer();
            return;
        }
        TermuxAppSharedPreferences prefs = mHost.preferences();
        int message = mMotion.kind == WallpaperMotion.Kind.VIDEO
            ? R.string.wallpaper_motion_reverted_video : R.string.wallpaper_motion_reverted;
        if (prefs != null) ShaderStore.apply(mActivity, prefs.getSharedPreferences(), WallpaperMotion.photo());
        else ShaderStore.clearPending(mActivity);
        mMotion = WallpaperMotion.photo();
        mMeta = null;
        removeLayer();
        com.termux.app.notice.AppNotice.show(mActivity, com.termux.app.notice.AppNoticeItem.Kind.WARNING,
            R.drawable.ic_rl_wallpaper, mActivity.getString(message), null, false);
    }

    @Nullable private java.util.List<android.view.ViewGroup.LayoutParams> mInvalTraceParams;

    /** Debug builds with debug.tl.scene_trace_inval=1: wrap the content root's children in the invalidation recorder. */
    private void installInvalTrace(@NonNull SceneLayerView layer) {
        if (mInvalTrace != null || !"1".equals(TRACE_INVAL.get(SystemClock.uptimeMillis()))) return;
        if ((mActivity.getApplicationInfo().flags
            & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
            return;
        }
        android.view.ViewGroup content = com.termux.app.window.WindowLayers.windowRoot(mActivity);
        if (content == null || content.getChildCount() == 0) return;
        // The window root holds the shell and the editor and notices hosts: the recorder wraps them all.
        SceneInvalTrace trace = new SceneInvalTrace(mActivity, layer::drawCount);
        java.util.ArrayList<View> children = new java.util.ArrayList<>();
        java.util.ArrayList<android.view.ViewGroup.LayoutParams> params = new java.util.ArrayList<>();
        for (int i = 0; i < content.getChildCount(); i++) {
            children.add(content.getChildAt(i));
            params.add(content.getChildAt(i).getLayoutParams());
        }
        content.removeAllViews();
        for (int i = 0; i < children.size(); i++) {
            android.view.ViewGroup.LayoutParams clp = params.get(i);
            trace.addView(children.get(i), new FrameLayout.LayoutParams(clp.width, clp.height));
        }
        content.addView(trace, new FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        mInvalTrace = trace;
        mInvalTraceParams = params;
        android.util.Log.i("TLSceneInval", "recorder attached over " + children.size() + " content children");
    }

    private void removeInvalTrace() {
        SceneInvalTrace trace = mInvalTrace;
        if (trace == null) return;
        mInvalTrace = null;
        android.view.ViewGroup content = (android.view.ViewGroup) trace.getParent();
        java.util.List<android.view.ViewGroup.LayoutParams> params = mInvalTraceParams;
        mInvalTraceParams = null;
        if (content == null || params == null || trace.getChildCount() != params.size()) return;
        java.util.ArrayList<View> children = new java.util.ArrayList<>();
        for (int i = 0; i < trace.getChildCount(); i++) children.add(trace.getChildAt(i));
        trace.removeAllViews();
        content.removeView(trace);
        for (int i = 0; i < children.size(); i++) content.addView(children.get(i), params.get(i));
    }

    private void removeLayer() {
        removeLayer(true);
    }

    /** {@code cleared}: no program runs after this; false when a rebuilt layer follows at once. */
    private void removeLayer(boolean cleared) {
        SceneLayerView layer = mLayer;
        if (layer == null) return;
        mLayer = null;
        // Whatever takes it down (a stop too, after which a still choice puts none back up): a
        // layer that follows says so as it goes up.
        mHost.groundMoves(false);
        mClockKey = layer.key();
        mClockSec = layer.clockSec();
        unwatchPower();
        mContainer.removeOnLayoutChangeListener(mPlace);
        removeInvalTrace();
        ShaderFrontView front = mFront;
        mFront = null;
        if (front != null) {
            front.destroy();
            if (front.getParent() instanceof ViewGroup) ((ViewGroup) front.getParent()).removeView(front);
        }
        layer.destroy();
        if (layer.getParent() instanceof ViewGroup) ((ViewGroup) layer.getParent()).removeView(layer);
        LiveSceneFrame.clear();
        if (cleared) sRunning.publish(null, null);
    }

    /** What reads the running program's source; main thread. */
    public interface RunningListener {
        /** {@code source} is the text the scene's program was built from, null with none on screen. */
        void onRunning(@Nullable String source);
    }

    @NonNull private static final Running sRunning = new Running();

    /**
     * The source of the shader the wallpaper draws right now: set when a layer's program builds,
     * cleared when the layer goes for good. An edit that does not pass, a passed edit until its
     * replacement builds, and a stop until the next start leave it as it was. Main thread.
     */
    @Nullable
    public static String runningSource() {
        return sRunning.source();
    }

    /** The one reader of {@link #runningSource} changes (the Starfield panes), or null. Main thread. */
    public static void setRunningListener(@Nullable RunningListener listener) {
        sRunning.setListener(listener);
    }

    /**
     * The running program's source and the layer key it was built for, told to its listener on
     * every change. Pure, so the rules are tested without an activity. Main thread.
     */
    public static final class Running {
        @Nullable String source;
        @Nullable String key;
        @Nullable RunningListener listener;

        @Nullable
        public String source() {
            return source;
        }

        public void setListener(@Nullable RunningListener listener) {
            this.listener = listener;
        }

        /** A layer's program built: published only while that layer is still the one up. */
        public void built(@Nullable Object layer, @Nullable Object current, @NonNull String source,
                   @NonNull String key) {
            if (layer != null && layer == current) publish(source, key);
        }

        /**
         * A layer for {@code key} goes up: a source left from another wallpaper is stale now; one
         * of the same key (a start after a stop, a passed edit) stays until the new one builds.
         */
        public void installing(@NonNull String key) {
            if (!key.equals(this.key)) publish(null, null);
        }

        /** {@code source} runs now for {@code key}; null when no program runs. */
        public void publish(@Nullable String source, @Nullable String key) {
            this.key = source == null ? null : key;
            if (source == null ? this.source == null : source.equals(this.source)) return;
            this.source = source;
            RunningListener l = listener;
            if (l != null) l.onRunning(source);
        }
    }

    /**
     * The view that holds the layer: the backdrop's parent when that is a FrameLayout, else the
     * container. A layer added to the container while the backdrop sits one level down would go
     * under the backdrop's whole parent, and the backdrop would paint over the scene.
     */
    @NonNull
    static ViewGroup hostFor(@NonNull FrameLayout container, @Nullable View backdrop) {
        if (backdrop != null && backdrop.getParent() instanceof FrameLayout) {
            return (FrameLayout) backdrop.getParent();
        }
        return container;
    }

    /** The child index directly above the backdrop in {@code host}; 0 when it is not a child. */
    static int insertIndex(@NonNull ViewGroup host, @Nullable View backdrop) {
        return backdrop == null ? 0 : host.indexOfChild(backdrop) + 1;
    }

    /** The running layer's hold reason for the detail page ({@link ShaderSafety#REASON_TOO_HEAVY}), or null. */
    @Nullable
    public String heldReason() {
        SceneLayerView layer = mLayer;
        return layer == null ? null : layer.heldReason();
    }

    // ---- Battery saver and heat -----------------------------------------------------------------

    /** While a layer exists: listens for battery saver and thermal changes (SceneFramePolicy.holdAtStill decides). */
    private void watchPower() {
        if (mPowerWatched || !isSupported()) return;
        mPowerWatched = true;
        IntentFilter filter = new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mActivity.registerReceiver(mPowerReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            mActivity.registerReceiver(mPowerReceiver, filter);
        }
        PowerManager pm = mActivity.getSystemService(PowerManager.class);
        if (pm != null) {
            mThermalListener = status -> updatePowerHold();
            pm.addThermalStatusListener(mActivity.getMainExecutor(), mThermalListener);
        }
        mPowerHold = currentPowerHold();
    }

    private void unwatchPower() {
        if (!mPowerWatched) return;
        mPowerWatched = false;
        try {
            mActivity.unregisterReceiver(mPowerReceiver);
        } catch (IllegalArgumentException ignored) {
            // Not registered: nothing to undo.
        }
        PowerManager pm = mActivity.getSystemService(PowerManager.class);
        PowerManager.OnThermalStatusChangedListener l = mThermalListener;
        mThermalListener = null;
        if (pm != null && l != null) pm.removeThermalStatusListener(l);
    }

    private boolean currentPowerHold() {
        PowerManager pm = mActivity.getSystemService(PowerManager.class);
        if (pm == null) return false;
        return SceneFramePolicy.holdAtStill(pm.isPowerSaveMode(), pm.getCurrentThermalStatus());
    }

    private void updatePowerHold() {
        mPowerHold = currentPowerHold();
        SceneLayerView layer = mLayer;
        if (layer != null) layer.setPowerHold(mPowerHold);
    }

    /** Sizes the layer to the whole decor: margins pull it out to the window's origin. */
    private void place() {
        SceneLayerView layer = mLayer;
        if (layer == null) return;
        View origin = layer.getParent() instanceof View ? (View) layer.getParent() : mContainer;
        View root = origin.getRootView();
        origin.getLocationOnScreen(mLoc);
        int w = root.getWidth(), h = root.getHeight();
        int left = -mLoc[0], top = -mLoc[1];
        fit(layer, w, h, left, top);
        ShaderFrontView front = mFront;
        if (front != null) fit(front, w, h, left, top);
    }

    /** Sizes {@code view} to the decor, when it is not that size already. */
    private static void fit(@NonNull View view, int w, int h, int left, int top) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
        if (lp.width == w && lp.height == h && lp.leftMargin == left && lp.topMargin == top) return;
        lp.width = w;
        lp.height = h;
        lp.leftMargin = left;
        lp.topMargin = top;
        view.setLayoutParams(lp);
    }
}
