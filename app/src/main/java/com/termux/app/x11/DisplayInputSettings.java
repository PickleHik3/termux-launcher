package com.termux.app.x11;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.editmode.EditSession;
import com.termux.app.fragments.settings.termux.X11DisplayPreferencesFragment;
import com.termux.app.place.PlaceLayoutStore;
import com.termux.app.place.PlaceOrientation;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * The Display's settings as edit mode's Display tab reads and writes them (its scale, {@link
 * EditSession.Keyed#TOUCH_MODE} and the keyboard rows): through the same store Settings › Linux
 * apps › Display writes, so a running Display hears each change, and the keyboard's mode through
 * the layout store, which holds it per orientation.
 */
public final class DisplayInputSettings {

    /** The Display's own key for its touch mode. */
    static final String KEY_TOUCH_MODE = "touchMode";
    /** The Display's own keys for its size: the resolution mode and the scaled mode's percent. */
    static final String KEY_RESOLUTION_MODE = "displayResolutionMode";
    static final String KEY_SCALE = "displayScale";

    /** {@link EditSession.Keyed#DISPLAY_KEYBOARD_MODE}'s two choices. */
    public static final String MODE_OVERLAY = KeyboardMode.OVERLAY.storageValue();
    public static final String MODE_RESIZE = KeyboardMode.RESIZE.storageValue();

    /** What only the activity has. */
    public interface Places {
        @Nullable PlaceLayoutStore places();
    }

    @NonNull private final Context mContext;
    @NonNull private final Places mPlaces;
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

    public DisplayInputSettings(@NonNull Context context, @NonNull Places places) {
        mContext = context.getApplicationContext();
        mPlaces = places;
    }

    /** Whether {@code key} is one of the Display tab's. */
    public static boolean owns(@NonNull String key) {
        switch (key) {
            case EditSession.Keyed.DISPLAY_SCALE:
            case EditSession.Keyed.TOUCH_MODE:
            case EditSession.Keyed.DISPLAY_ANDROID_KEYBOARD:
            case EditSession.Keyed.DISPLAY_AUTO_KEYBOARD:
            case EditSession.Keyed.DISPLAY_KEYBOARD_MODE:
                return true;
            default:
                return false;
        }
    }

    /**
     * The value of {@code key}, or null where there is none to show: the Display's store did not
     * open, scale under a fixed or custom size, Auto keyboard before Linux apps are set up (it needs
     * their input method), or no layout.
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
            case EditSession.Keyed.DISPLAY_KEYBOARD_MODE: {
                PlaceLayoutStore places = mPlaces.places();
                if (places == null) return null;
                return modeValue(places.keyboardMode(PlaceOrientation.PORTRAIT),
                    places.keyboardMode(PlaceOrientation.LANDSCAPE));
            }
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
            case EditSession.Keyed.DISPLAY_KEYBOARD_MODE: {
                PlaceLayoutStore places = mPlaces.places();
                if (places == null) return true;
                KeyboardMode[] modes = modesOf((String) value);
                places.setKeyboardMode(PlaceOrientation.PORTRAIT, modes[0]);
                places.setKeyboardMode(PlaceOrientation.LANDSCAPE, modes[1]);
                return true;
            }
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

    /** One value for both orientations while they agree, else {@code portrait,landscape}. */
    @NonNull
    static String modeValue(@NonNull KeyboardMode portrait, @NonNull KeyboardMode landscape) {
        String common = DisplayKeyboardModeChoice.commonValue(portrait, landscape);
        return common != null ? common : portrait.storageValue() + "," + landscape.storageValue();
    }

    /** The portrait and landscape modes {@code value} ({@link #modeValue}'s form) stands for. */
    @NonNull
    static KeyboardMode[] modesOf(@NonNull String value) {
        int comma = value.indexOf(',');
        if (comma < 0) {
            KeyboardMode both = DisplayKeyboardModeChoice.modeOf(value);
            return new KeyboardMode[] {both, both};
        }
        return new KeyboardMode[] {DisplayKeyboardModeChoice.modeOf(value.substring(0, comma)),
            DisplayKeyboardModeChoice.modeOf(value.substring(comma + 1))};
    }

    @NonNull
    private X11DisplayPreferencesFragment.X11DisplayPreferencesDataStore store() {
        if (mStore == null) mStore = new X11DisplayPreferencesFragment.X11DisplayPreferencesDataStore(mContext);
        return mStore;
    }
}
