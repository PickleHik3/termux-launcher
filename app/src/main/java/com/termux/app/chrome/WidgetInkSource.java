package com.termux.app.chrome;

import android.graphics.Rect;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What a Home widget asks the chrome ink engine, through the Look it is fed
 * ({@link LookGlassStyle}): the page's one ink polarity, whether the shared frame its glass is cut
 * from is ready, and its own answer on the {@link GlassBackdropCache.Band#WIDGET} band. Asked on a
 * dress pass, never per frame; every answer is memoised in {@link ChromeInk}.
 */
public interface WidgetInkSource {

    /**
     * This source for what stands on a page that rests {@code acrossPx} into the picture, in front or not: the
     * rects stay those on the screen, and the wallpaper is read where that page shows it.
     */
    @NonNull
    default WidgetInkSource across(int acrossPx) {
        return this;
    }

    /** {@link #across}; 0 for a source that reads where the place in front rests. */
    default int acrossPx() {
        return 0;
    }

    /** The polarity the dock and the bars are drawn in; the widget's card follows it. */
    @NonNull ChromeInk.Polarity widgetPolarity();

    /**
     * Whether the shared blur frame the Look's glass is drawn from is resident. A widget whose
     * frame is not ready wears its solid card until the frame lands.
     */
    boolean widgetFrameReady();

    /** {@link ChromeInk#widget}. */
    @NonNull OnGlass.Resolution widgetInk(@NonNull Rect rootRect, @ColorInt int body,
                                          @ColorInt int veilColor, @ColorInt int textInk,
                                          @ColorInt int graphicInk);

    /**
     * {@link ChromeInk#widgetEvenOutMatrix}: the correction the card's glass is drawn through, as
     * last answered by {@link #widgetInk}; null for none.
     */
    @Nullable
    default android.graphics.ColorMatrix widgetEvenOut(@NonNull Rect rootRect) {
        return null;
    }

    /**
     * How far, in percent, this glass may be thickened for the text on it: none unless Thicker
     * glass behind text is on ({@link com.termux.app.look.TrmxLookStore#floorShare}).
     */
    default int floorShare() {
        return 0;
    }

    /** {@code ground} moved by what this glass's Tint adds to its own colour; its alpha is kept. */
    @ColorInt
    default int tinted(@ColorInt int ground) {
        return ground;
    }

    /** {@link ChromeInk#widgetWallpaper}. */
    @ColorInt int widgetWallpaper(@NonNull Rect rootRect);

    /** {@link ChromeInk#widgetTextWallpaper}. */
    @ColorInt
    default int widgetTextWallpaper(@NonNull Rect rootRect, @ColorInt int foreground) {
        return widgetWallpaper(rootRect);
    }

    /**
     * {@link ChromeInk#wallpaperSample}: the wallpaper under a small rect on the page (a Home
     * label, the page dots), read afresh, {@link android.graphics.Color#TRANSPARENT} while
     * nothing can be read. Not memoised, so the widgets' answers are not crowded out; the caller
     * keeps its own answer against {@link #wallpaperGeneration}.
     */
    @ColorInt
    default int wallpaperSample(@NonNull Rect rootRect) {
        return android.graphics.Color.TRANSPARENT;
    }

    /** {@link ChromeInk#wallpaperFallback}: what to assume where {@link #wallpaperSample} read nothing. */
    @ColorInt
    default int wallpaperFallback() {
        return android.graphics.Color.TRANSPARENT;
    }

    /** {@link ChromeInk#wallpaperGeneration}: moves whenever every sample is stale. */
    default int wallpaperGeneration() {
        return 0;
    }
}
