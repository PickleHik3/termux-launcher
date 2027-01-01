package com.termux.app.chrome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Rect;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.WindowSpot;
import com.termux.shared.theme.NightMode;

/**
 * The wallpaper the windows' terminals stand on: the one answer that their palette, the text of each window and
 * how far a window's Opacity is lifted are all worked out from.
 *
 * <p>With Adaptive legibility ("Keep text readable") off it is one colour, the mean of the whole wallpaper, the
 * same for every window wherever it stands (the developer, 2026-11-20 and 2026-12-31). With it on, a window reads
 * the wallpaper behind itself, at the spot where it rests. The palette is one for all terminals and always takes
 * the one colour, so no window changes the text of another.
 *
 * <p>A start is drawn before the wallpaper can be read. Until then the answer is the colour last read, kept over a
 * restart, so that the text does not change its colours as the reading lands. It is kept with Android's own
 * description of the wallpaper and only stands in for a wallpaper described the same.
 */
public final class WindowWallpaper {

    public interface Host {
        /** In the launcher's theme. */
        @NonNull Context context();

        /** The window's ink engine; null before the chrome is up, and once it is gone. */
        @Nullable ChromeInk ink();

        /** Whether the launcher shows the wallpaper at all. */
        boolean showsWallpaper();

        /** Android's description of the wallpaper; transparent for none. */
        @ColorInt int wallpaperHint();

        /** {@code spot}'s box on the picture, which stands where it does with {@code spot}'s place in front. */
        void toPicture(@NonNull WindowSpot spot, @NonNull Rect out);

        /** What Home lays over the wallpaper; the Workspaces' tint leaves the windows out. */
        @ColorInt int homeTint();
    }

    private static final String PREFS = "terminal_ground";
    private static final String KEY = "wallpaper_";
    private static final String HINT_KEY = "wallpaper_hint_";

    @NonNull private final Host mHost;
    @NonNull private final Rect mInPicture = new Rect();

    public WindowWallpaper(@NonNull Host host) {
        mHost = host;
    }

    /** What the one palette of all terminals is measured on, opaque; transparent where no wallpaper shows. */
    @ColorInt
    public int forPalette() {
        ChromeInk ink = mHost.ink();
        return ink == null || !mHost.showsWallpaper() ? Color.TRANSPARENT : whole(ink);
    }

    /** What the glass of the window at {@code spot} stands on, opaque; transparent where no wallpaper shows. */
    @ColorInt
    public int behindWindow(@NonNull WindowSpot spot) {
        ChromeInk ink = mHost.ink();
        if (ink == null || !mHost.showsWallpaper()) return Color.TRANSPARENT;
        int read = Color.TRANSPARENT;
        if (ink.isAdaptive()) {
            mHost.toPicture(spot, mInPicture);
            read = ink.windowWallpaper(mInPicture);
        }
        return tinted(spot, Color.alpha(read) == 0 ? whole(ink) : read);
    }

    /** {@link #behindWindow} for that window's text: where {@code foreground} reads worst on it. */
    @ColorInt
    public int behindText(@NonNull WindowSpot spot, @ColorInt int foreground) {
        ChromeInk ink = mHost.ink();
        if (ink == null || !mHost.showsWallpaper()) return Color.TRANSPARENT;
        int read = Color.TRANSPARENT;
        if (ink.isAdaptive()) {
            mHost.toPicture(spot, mInPicture);
            read = ink.windowTextWallpaper(mInPicture, foreground);
        }
        return tinted(spot, Color.alpha(read) == 0 ? whole(ink) : read);
    }

    @ColorInt
    private int tinted(@NonNull WindowSpot spot, @ColorInt int wallpaper) {
        return spot.level == 0 ? OnGlass.backdrop(wallpaper, mHost.homeTint(), Color.TRANSPARENT) : wallpaper;
    }

    @ColorInt
    private int whole(@NonNull ChromeInk ink) {
        int read = ink.wholeWallpaper();
        if (Color.alpha(read) != 0) {
            keep(read);
            return read;
        }
        int kept = kept();
        return Color.alpha(kept) != 0 ? kept : ink.describedWallpaper();
    }

    private void keep(@ColorInt int read) {
        if (kept() == read) return;
        String mode = mode();
        prefs().edit().putInt(KEY + mode, read).putInt(HINT_KEY + mode, mHost.wallpaperHint()).apply();
    }

    /** The colour last read of a wallpaper that Android described as it does this one; transparent for none. */
    @ColorInt
    private int kept() {
        String mode = mode();
        SharedPreferences prefs = prefs();
        return prefs.contains(HINT_KEY + mode) && prefs.getInt(HINT_KEY + mode, 0) == mHost.wallpaperHint()
            ? prefs.getInt(KEY + mode, Color.TRANSPARENT) : Color.TRANSPARENT;
    }

    /** Day and night apart: the frames the wallpaper is read from may hold the theme's tint. */
    @NonNull
    private String mode() {
        return NightMode.isNight(mHost.context()) ? "night" : "day";
    }

    @NonNull
    private SharedPreferences prefs() {
        return mHost.context().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
