package com.termux.app.x11;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.editmode.EditSession;
import com.termux.app.fragments.settings.termux.X11DisplayPreferencesFragment;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * The Display's settings as edit mode's Display tab reads and writes them (its scale, {@link
 * EditSession.Keyed#TOUCH_MODE} and the keyboard rows): through the same store Settings › Linux
 * apps › Display writes, so a running Display hears each change.
 */
public final class DisplayInputSettings {

    /** The Display's own key for its touch mode. */
    static final String KEY_TOUCH_MODE = "touchMode";
    /** The Display's own keys for its size: the resolution mode and the scaled mode's percent. */
    static final String KEY_RESOLUTION_MODE = "displayResolutionMode";
    static final String KEY_SCALE = "displayScale";

    @NonNull private final Context mContext;
    @Nullable private X11DisplayPreferencesFragment.X11DisplayPreferencesDataStore mStore;

    /**
     * How long the scale waits after the slider's last tick before the Display takes it: each
     * write re-lays a running Display, so a drag re-sizes it once, as the scale rail's lift does.
     */
    static final long SCALE_SETTLE_MS = 300;
    /** The scale a drag has asked for and the Display has not taken yet; read back as the value. */
    @Nullable private Integer mPendingScale;
    private final android.os.Handler mMain = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mWriteScale = this::writePendingScale;

    public DisplayInputSettings(@NonNull Context context) {
        mContext = context.getApplicationContext();
    }

    /** Whether {@code key} is one of the Display tab's. */
    public static boolean owns(@NonNull String key) {
        switch (key) {
            case EditSession.Keyed.DISPLAY_SCALE:
            case EditSession.Keyed.TOUCH_MODE:
            case EditSession.Keyed.DISPLAY_ANDROID_KEYBOARD:
            case EditSession.Keyed.DISPLAY_AUTO_KEYBOARD:
                return true;
            default:
                return false;
        }
    }

    /**
     * The value of {@code key}, or null where there is none to show: the Display's store did not
     * open, scale under a fixed or custom size, or Auto keyboard before Linux apps are set up (it needs
     * their input method).
     */
    @Nullable
    public Object get(@NonNull String key) {
        switch (key) {
            case EditSession.Keyed.DISPLAY_SCALE: {
                if (mPendingScale != null) return mPendingScale;
                String mode = store().getString(KEY_RESOLUTION_MODE, null);
                return mode == null ? null
                    : DisplayScaleSteps.shownScale(mode, store().getInt(KEY_SCALE, DisplayScaleSteps.STEPS[0]));
            }
            case EditSession.Keyed.TOUCH_MODE: {
                String mode = store().getString(KEY_TOUCH_MODE, null);
                return X11AppSettings.isTouchMode(mode) ? mode : null;
            }
            case EditSession.Keyed.DISPLAY_ANDROID_KEYBOARD:
                return store().getBoolean(TERMUX_APP.KEY_X11_ANDROID_KEYBOARD, false) ? 1 : 0;
            case EditSession.Keyed.DISPLAY_AUTO_KEYBOARD:
                if (!GuiAppsSetupGuide.isSetUp(mContext)) return null;
                return store().getBoolean(TERMUX_APP.KEY_X11_KEYBOARD_FOLLOWS_TEXT, true) ? 1 : 0;
            default:
                return null;
        }
    }

    /** Writes {@code value} for {@code key}; false for a key that is not the Display tab's. */
    public boolean set(@NonNull String key, @NonNull Object value) {
        switch (key) {
            case EditSession.Keyed.DISPLAY_SCALE:
                mPendingScale = Math.max(DisplayScaleSteps.SCALE_MIN,
                    Math.min(DisplayScaleSteps.SCALE_MAX, (Integer) value));
                mMain.removeCallbacks(mWriteScale);
                mMain.postDelayed(mWriteScale, SCALE_SETTLE_MS);
                return true;
            case EditSession.Keyed.TOUCH_MODE:
                if (X11AppSettings.isTouchMode((String) value)) store().putString(KEY_TOUCH_MODE, (String) value);
                return true;
            case EditSession.Keyed.DISPLAY_ANDROID_KEYBOARD:
                store().putBoolean(TERMUX_APP.KEY_X11_ANDROID_KEYBOARD, (Integer) value != 0);
                return true;
            case EditSession.Keyed.DISPLAY_AUTO_KEYBOARD:
                store().putBoolean(TERMUX_APP.KEY_X11_KEYBOARD_FOLLOWS_TEXT, (Integer) value != 0);
                return true;
            default:
                return false;
        }
    }

    /** As the window's scale rail writes it: the percent, then the mode the Display re-lays on. */
    private void writePendingScale() {
        Integer percent = mPendingScale;
        mPendingScale = null;
        if (percent == null) return;
        String mode = DisplayScaleSteps.modeForScale(percent);
        if (DisplayScaleSteps.MODE_SCALED.equals(mode)) store().putInt(KEY_SCALE, percent);
        store().putString(KEY_RESOLUTION_MODE, mode);
    }

    @NonNull
    private X11DisplayPreferencesFragment.X11DisplayPreferencesDataStore store() {
        if (mStore == null) mStore = new X11DisplayPreferencesFragment.X11DisplayPreferencesDataStore(mContext);
        return mStore;
    }
}
