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
 * The Display's input settings as edit mode's Display tab reads and writes them ({@link
 * EditSession.Keyed#TOUCH_MODE} and the three after it): through the same store Settings ›
 * Linux apps › Display › Input writes, so a running Display hears each change, and the keyboard's
 * mode through the layout store, which holds it per orientation.
 */
public final class DisplayInputSettings {

    /** The Display's own key for its touch mode. */
    static final String KEY_TOUCH_MODE = "touchMode";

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

    public DisplayInputSettings(@NonNull Context context, @NonNull Places places) {
        mContext = context.getApplicationContext();
        mPlaces = places;
    }

    /** Whether {@code key} is one of the Display tab's. */
    public static boolean owns(@NonNull String key) {
        switch (key) {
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
     * open, Auto keyboard before Linux apps are set up (it needs their input method), or no layout.
     */
    @Nullable
    public Object get(@NonNull String key) {
        switch (key) {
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
