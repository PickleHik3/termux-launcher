package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.colours.TerminalColours;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

/**
 * The Text tab's cursor and colour scheme, as {@link EditSession.Keyed} settings over the files the
 * terminal reads: the cursor's shape and blink in termux.properties (as {@code terminal.cursor_style}
 * and {@code terminal.cursor_blink} write them), the scheme through {@link TerminalColours}. Every
 * other key goes to {@code others}, the card's settings kept in the preferences.
 *
 * <p>The scheme in force is read from colors.properties once and kept until a pick here or
 * {@link #forgetScheme} (a change from outside): a card refresh, which runs on every frame of a
 * slider drag, reads no file.
 *
 * <p>The animation is the blink's rate and what the cursor does, as one value. It reads "off" or
 * "on:rate", with ":comet" and the like behind it for an animation, so an Undo back to a blink the
 * user set by hand (500 ms, say) puts that rate back. A tile's name alone picks it: "blink" keeps
 * the rate in force or writes {@link SettingDeclarations#CURSOR_BLINK_ON_RATE}, "comet" leaves the
 * blink as it is.
 */
public final class CursorAndColours implements EditSession.Keyed {

    /** What the cursor and colours need from the screen. */
    public interface Host {
        /** termux.properties' value for {@code key}, or null when it holds none. */
        @Nullable
        String property(@NonNull String key);

        /** Writes termux.properties' {@code key}; every terminal wears the cursor at once. */
        void writeCursorProperty(@NonNull String key, @NonNull String value);

        @NonNull
        TerminalColours colours();

        /** The colour scheme changed: the terminals take it now, the chrome with the window's rebuild. */
        void coloursChanged();
    }

    /** The animation that is none. */
    private static final String NONE = "none";

    @NonNull private final Host mHost;
    @NonNull private final EditSession.Keyed mOthers;
    /** The scheme in force as last read; null until read, and after a change. */
    @Nullable private String mScheme;

    public CursorAndColours(@NonNull Host host, @NonNull EditSession.Keyed others) {
        mHost = host;
        mOthers = others;
    }

    @Nullable
    @Override
    public Object get(@NonNull String key) {
        switch (key) {
            case SCHEME: {
                if (mScheme == null) mScheme = mHost.colours().current();
                return mScheme;
            }
            case CURSOR_STYLE: {
                String stored = mHost.property(TermuxPropertyConstants.KEY_TERMINAL_CURSOR_STYLE);
                return SettingDeclarations.TERMINAL_CURSOR_STYLE.storedChoiceOrDefault(stored);
            }
            case CURSOR_BLINK: {
                int rate = blinkRate();
                String animation = animation();
                return (rate > 0 ? "on:" + rate : "off") + (NONE.equals(animation) ? "" : ":" + animation);
            }
            default: return mOthers.get(key);
        }
    }

    @Override
    public void set(@NonNull String key, @NonNull Object value) {
        switch (key) {
            case SCHEME: {
                String before = mHost.colours().current();
                boolean chosen = mHost.colours().choose(value.toString());
                mScheme = null;
                if (chosen && !before.equals(get(SCHEME))) mHost.coloursChanged();
                return;
            }
            case CURSOR_STYLE: {
                String style = value.toString();
                if (!SettingDeclarations.TERMINAL_CURSOR_STYLE.storedChoices.contains(style)) return;
                if (style.equals(get(CURSOR_STYLE))) return;
                mHost.writeCursorProperty(TermuxPropertyConstants.KEY_TERMINAL_CURSOR_STYLE, style);
                return;
            }
            case CURSOR_BLINK: {
                int rate = rateOf(value.toString());
                String animation = animationOf(value.toString());
                if (rate < 0 || !SettingDeclarations.TERMINAL_CURSOR_ANIMATION.storedChoices.contains(animation)) return;
                if (!animation.equals(animation()))
                    mHost.writeCursorProperty(TermuxPropertyConstants.KEY_TERMINAL_CURSOR_ANIMATION, animation);
                if (rate != blinkRate())
                    mHost.writeCursorProperty(TermuxPropertyConstants.KEY_TERMINAL_CURSOR_BLINK_RATE,
                        Integer.toString(rate));
                return;
            }
            default: mOthers.set(key, value);
        }
    }

    /** Wallpaper colours or colors.properties changed from outside: the scheme is read again when asked. */
    public void forgetScheme() {
        mScheme = null;
    }

    /** The blink rate in force, as the terminal reads it: 0 for off. */
    private int blinkRate() {
        return SettingDeclarations.cursorBlinkRate(
            mHost.property(TermuxPropertyConstants.KEY_TERMINAL_CURSOR_BLINK_RATE));
    }

    /** What the cursor does while it blinks, as the terminal reads it. */
    @NonNull
    private String animation() {
        return SettingDeclarations.TERMINAL_CURSOR_ANIMATION.storedChoiceOrDefault(
            mHost.property(TermuxPropertyConstants.KEY_TERMINAL_CURSOR_ANIMATION));
    }

    /** The tile a value stands on: "off", "blink" or the animation's name. */
    @NonNull
    static String tileOf(@Nullable Object value) {
        String text = String.valueOf(value);
        String animation = value == null ? NONE : animationOf(text);
        return !NONE.equals(animation) ? animation : text.startsWith("on") ? "blink" : "off";
    }

    /** The animation a value names, whether or not there is one called that. */
    @NonNull
    private static String animationOf(@NonNull String value) {
        String[] parts = value.split(":");
        if ("off".equals(parts[0])) return parts.length > 1 ? parts[1] : NONE;
        if ("on".equals(parts[0])) return parts.length > 2 ? parts[2] : NONE;
        return "blink".equals(value) ? NONE : value;
    }

    /** The rate a value writes; -1 for one that names none. */
    private int rateOf(@NonNull String value) {
        String[] parts = value.split(":");
        if ("off".equals(parts[0])) return 0;
        if ("blink".equals(value)) return blinkRate() > 0 ? blinkRate() : SettingDeclarations.CURSOR_BLINK_ON_RATE;
        if (!"on".equals(parts[0])) return blinkRate();
        try {
            int rate = Integer.parseInt(parts.length > 1 ? parts[1] : "");
            return rate >= TermuxPropertyConstants.IVALUE_TERMINAL_CURSOR_BLINK_RATE_MIN
                && rate <= TermuxPropertyConstants.IVALUE_TERMINAL_CURSOR_BLINK_RATE_MAX ? rate : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
