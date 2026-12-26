package com.termux.app.launcher.widget.builtin;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.app.chrome.OnGlass;

/**
 * The colours the Calendar's own drawing uses on the ground it stands on now: the solid card, the
 * Look's glass over whatever is behind it, or the bare wallpaper. The text roles come from the
 * widget's style, which is already measured there; what the style has no role for (a day that is
 * over, the accent as a shape, a calendar's own colour) is held to a contrast here, so a design
 * reads the same whichever way the widget's Glass row is set. With no card the ground is only the
 * average of a picture that goes on changing under the ink, so there nothing settles for the lower
 * contrast large figures may have.
 */
final class CalendarInk {
    /** How much of the strong ink a day that is over keeps, where the ground lets it. */
    private static final float PAST_SHARE = 0.55f;
    private static final float PAST_STEP = 0.05f;
    /** How much of the strong ink a line between two parts keeps. */
    private static final int LINE_ALPHA = 0x47;

    /** Numbers and titles; and the quieter ink of a weekend and of a second line. */
    @ColorInt final int strong;
    @ColorInt final int soft;
    /** A day that is over: fainter than {@link #soft}, never under 3:1, with no card 4.5:1. */
    @ColorInt final int past;
    /** Today's shape and what stands on it. */
    @ColorInt final int fill;
    @ColorInt final int onFill;
    /** The accent as a large figure (3:1, with no card 4.5:1), and as small text (4.5:1). */
    @ColorInt final int accent;
    @ColorInt final int accentText;
    @ColorInt final int line;
    @ColorInt private final int ground;

    CalendarInk(@ColorInt int ground, @ColorInt int strong, @ColorInt int soft,
                @ColorInt int primary, @ColorInt int onPrimary, boolean bare) {
        this.ground = ColorUtils.setAlphaComponent(ground, 255);
        this.strong = strong;
        this.soft = soft;
        double large = bare ? OnGlass.TARGET_BODY_TEXT : OnGlass.TARGET_LARGE_TEXT;
        past = past(this.ground, strong, large);
        int[] today = CalendarTodayDiscPolicy.todayDiscColours(this.ground, primary, onPrimary, strong);
        fill = today[0];
        onFill = today[1];
        accent = OnGlass.inkOn(this.ground, primary, large);
        accentText = OnGlass.inkOn(this.ground, primary, OnGlass.TARGET_BODY_TEXT);
        line = ColorUtils.setAlphaComponent(strong, LINE_ALPHA);
    }

    @NonNull static CalendarInk of(@NonNull BuiltinWidgetStyle style, @ColorInt int ground) {
        return new CalendarInk(ground, style.onSurface, style.onSurfaceVariant, style.primary,
            style.onPrimary, style.bare);
    }

    /** An event's dot or bar in its calendar's {@code colour}, moved only as far as it needs to show. */
    @ColorInt int mark(@ColorInt int colour) {
        return OnGlass.inkOn(ground, ColorUtils.setAlphaComponent(colour, 255),
            OnGlass.TARGET_LARGE_TEXT);
    }

    @ColorInt private static int past(@ColorInt int ground, @ColorInt int strong, double least) {
        for (float share = PAST_SHARE; share < 1f; share += PAST_STEP) {
            int faded = ColorUtils.blendARGB(ground, strong, share);
            if (OnGlass.ratio(faded, ground) >= least) return faded;
        }
        return strong;
    }
}
