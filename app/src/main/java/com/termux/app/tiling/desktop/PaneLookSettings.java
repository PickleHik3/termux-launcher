package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxSurface;
import com.termux.app.x11.X11AppSettingsStore;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.function.LongFunction;

/**
 * {@link PaneLook.Source} read from the settings (#423): the Windows surface's Opacity
 * from the Trmx look, the panes' own Corners and title bar side, the gap, rim, dim, Linux opacity and what the keyboard
 * does to the panes from their declarations, an app's own Opacity from its page. Read fresh on every call.
 */
public final class PaneLookSettings implements PaneLook.Source {

    /** The settings' keys the panes' look reads start with this (and an app's own opacity's prefix). */
    public static final String PREF_PREFIX = "terl_windows_";

    /** Whether a changed preference {@code key} is one the panes wear. */
    public static boolean readsKey(@Nullable String key) {
        return key != null && (key.startsWith(PREF_PREFIX)
            || key.equals(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_LINUX_OPACITY)
            || key.startsWith(X11AppSettingsStore.PREFS_KEY_OPACITY_PREFIX));
    }

    /**
     * The live look: one object for the activity to hold. {@code chipAppClass} gives a Linux
     * pane's class by its id; {@code onResolved} runs on a worker thread when a class has found its app.
     */
    @NonNull
    public static PaneLookSettings live(@NonNull android.content.Context context,
                                          @NonNull TermuxAppSharedPreferences preferences,
                                          @NonNull TrmxLookStore looks,
                                          @NonNull LongFunction<String> chipAppClass,
                                          @NonNull Runnable onResolved) {
        LinuxWindowAppIds ids = LinuxWindowAppIds.live(onResolved);
        return new PaneLookSettings(preferences, looks, new X11AppSettingsStore(context),
            linuxId -> ids.of(chipAppClass.apply(linuxId)));
    }

    @NonNull private final TermuxAppSharedPreferences mPreferences;
    @NonNull private final TrmxLookStore mLooks;
    @Nullable private final X11AppSettingsStore mApps;
    @NonNull private final LongFunction<String> mAppIdOf;

    /**
     * @param apps per-app settings; null when Linux apps have none
     * @param appIdOf the app id of a Linux window by its id, or null/empty while unknown
     */
    public PaneLookSettings(@NonNull TermuxAppSharedPreferences preferences, @NonNull TrmxLookStore looks,
                              @Nullable X11AppSettingsStore apps, @NonNull LongFunction<String> appIdOf) {
        mPreferences = preferences;
        mLooks = looks;
        mApps = apps;
        mAppIdOf = appIdOf;
    }

    /** The panes' own gap; the Margin (#499) stays the control bar's air at the screen's edges. */
    @Override public int gapDp() { return mPreferences.getTrmxWindowsTileGapDp(); }

    @Override public int cornerDp() { return cornersDp(mPreferences.getTrmxWindowsCornersDp(), mLooks); }

    /** The windows' corners, dp: their own value {@code ownDp}, or Global's Corners while it is negative. */
    public static int cornersDp(int ownDp, @NonNull TrmxLookStore looks) {
        return ownDp >= 0 ? ownDp : looks.cornerRadiusDp();
    }

    @Override public boolean titleBarAtBottom() { return mPreferences.isTrmxWindowsTitleBarAtBottom(); }

    @Override public boolean titleBarOff() { return mPreferences.isTrmxWindowsTitleBarOff(); }

    @Override public boolean frameSinglePane() { return mPreferences.isTrmxWindowsFrameSinglePane(); }

    /** A tiled window's glass: the windows beside the content ({@code TrmxGlass.resolve}). */
    @Override public int glassOpacity() {
        return com.termux.app.look.TrmxGlass.resolve(TrmxSurface.WINDOWS, mLooks).opacityPercent;
    }

    /** Builds a pane's glass over the shared blurred wallpaper; the activity gives it. */
    public interface GlassFactory {
        @Nullable android.graphics.drawable.Drawable build(float radiusPx, @NonNull android.view.View anchor,
                                                           int blurDp, int tintPercent, long paneId,
                                                           boolean floating);
    }

    @Nullable private GlassFactory mGlass;

    /** Answers {@link #floatTitleInk}: the ink that reads on a Float's glass at a screen rect. */
    public interface FloatTitleInk {
        int at(@NonNull android.graphics.Rect screenRect, int themeInk);
    }

    @Nullable private FloatTitleInk mFloatTitleInk;

    public void setFloatTitleInk(@Nullable FloatTitleInk ink) {
        mFloatTitleInk = ink;
    }

    @Override public int floatTitleInk(@NonNull android.graphics.Rect screenRect, int themeInk) {
        FloatTitleInk ink = mFloatTitleInk;
        return ink == null ? themeInk : ink.at(screenRect, themeInk);
    }

    public void setGlass(@Nullable GlassFactory glass) {
        mGlass = glass;
    }

    @Override public int glassBlurDp() {
        return com.termux.app.look.TrmxGlass.resolve(TrmxSurface.WINDOWS, mLooks).blurDp;
    }

    @Override public int floatGlassBlurDp() { return com.termux.app.look.TrmxGlass.floatBlurDp(mLooks); }

    @Nullable @Override
    public android.graphics.drawable.Drawable glass(float radiusPx, @NonNull android.view.View anchor,
                                                    int tintPercent, long paneId, boolean floating) {
        // Asked at no blur too, so the factory lets go of a glass the pane wore before.
        return mGlass == null ? null
            : mGlass.build(radiusPx, anchor, Math.max(0, floating ? floatGlassBlurDp() : glassBlurDp()),
                tintPercent, paneId, floating);
    }

    @Nullable private PaneGroundTint mGroundTint;

    /** The Tint's rule for pane grounds; the activity gives its glass factory's mix to it. */
    public void setGroundTint(@Nullable PaneGroundTint tint) {
        mGroundTint = tint;
    }

    @Override public int shellGroundColour(int background) {
        return mGroundTint == null ? background : mGroundTint.shell(background);
    }

    /** The contrast floor of a shell pane's ground; the activity gives it ({@link PaneInkFloor}). */
    public interface InkFloor {
        int groundAlpha(@NonNull android.view.View frame, int lookAlpha, int ground, int foreground);
    }

    @Nullable private InkFloor mInkFloor;

    public void setInkFloor(@Nullable InkFloor floor) {
        mInkFloor = floor;
    }

    @Nullable private java.util.function.IntSupplier mFloorGeneration;

    /** What the floor was measured on moving ({@link PaneLook.Source#floorGeneration}); the activity gives it. */
    public void setFloorGeneration(@Nullable java.util.function.IntSupplier generation) {
        mFloorGeneration = generation;
    }

    @Override public int floorGeneration() {
        return mFloorGeneration == null ? 0 : mFloorGeneration.getAsInt();
    }

    @Override public int shellGroundAlpha(@NonNull android.view.View frame, int lookAlpha, int ground,
                                          int foreground) {
        return mInkFloor == null ? lookAlpha : mInkFloor.groundAlpha(frame, lookAlpha, ground, foreground);
    }

    @Override public int groundColour(int surface) {
        return mGroundTint == null ? surface : mGroundTint.flat(surface);
    }

    @NonNull @Override
    public String tintKey() {
        com.termux.app.look.TrmxGlass.Worn worn = com.termux.app.look.TrmxGlass.resolve(TrmxSurface.WINDOWS, mLooks);
        return com.termux.app.chrome.TrmxGlassSpecs.hueName(worn) + "/" + worn.tintAmountPercent;
    }

    /** The rim is always drawn: its opacity is the colour's alpha ({@link RimColour}); the old switch is not read. */
    @Override public boolean rimOn() { return true; }

    @NonNull @Override public String rimColour() { return mPreferences.getTrmxWindowsRimColour(); }

    @Override public int unfocusedDimPercent() { return mPreferences.getTrmxWindowsUnfocusedDim(); }

    @NonNull @Override
    public com.termux.app.tiling.KeyboardFold.Mode keyboardMode() {
        return com.termux.app.tiling.KeyboardFold.Mode.of(mPreferences.isTrmxWindowsFoldTabs());
    }

    @Override
    public int linuxOpacity(@NonNull String appId) {
        Integer own = mApps == null || appId.isEmpty() ? null : mApps.opacity(appId);
        return own != null ? PaneLook.clampOpacity(own) : mPreferences.getTrmxLinuxOpacity();
    }

    @NonNull @Override
    public String appIdOf(long linuxId) {
        String id = mAppIdOf.apply(linuxId);
        return id == null ? "" : id;
    }
}
