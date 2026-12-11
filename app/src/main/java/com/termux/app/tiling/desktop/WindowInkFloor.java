package com.termux.app.tiling.desktop;

import android.graphics.Color;

import androidx.annotation.ColorInt;

import com.termux.app.chrome.OnGlass;

/**
 * The contrast floor of a shell window's ground. Where Terl forces pale ink on the windows (the
 * dark theme, {@code TerminalSurfacePolicy#holdsPaleInk}), the Windows Opacity can leave the ground
 * too light over a bright wallpaper for that ink to read. The ground then darkens, in its own
 * colour, just enough for the palette's foreground to reach the body-text target
 * ({@link OnGlass#TARGET_BODY_TEXT}) on what the window stands on: the widgets' veil
 * ({@link OnGlass#resolveWidget}), spent in the ground's alpha. Where pale ink is not forced, or the
 * ink already reads, the Windows Opacity stands as it is. The worn Look owns how far the floor
 * lifts the ground (its floor share): Clear and Prism keep their own Opacity.
 *
 * <p>Asked when the pane is dressed, never per frame; the wallpaper under the window comes from the
 * ink engine's per-rect memo.</p>
 */
public final class WindowInkFloor {

    private WindowInkFloor() { }

    /**
     * The alpha (0 to 255) a shell window's ground wears.
     *
     * @param paleInkForced whether Terl holds the windows to pale ink
     * @param lookAlpha the ground's alpha from the Windows Opacity ({@link WindowLook#glassAlpha})
     * @param backdrop the opaque wallpaper under the window, under the launcher's dim;
     *     {@link Color#TRANSPARENT} while nothing can be read, which leaves {@code lookAlpha}
     * @param ground the ground's colour (the palette's background, Tint mixed in); its alpha is ignored
     * @param foreground the palette's foreground, the ink the terminal's text is drawn in
     */
    public static int groundAlpha(boolean paleInkForced, int lookAlpha, @ColorInt int backdrop,
                                  @ColorInt int ground, @ColorInt int foreground) {
        return groundAlpha(paleInkForced, lookAlpha, backdrop, ground, foreground,
            com.termux.app.look.TerlGlass.FULL_FLOOR);
    }

    /**
     * {@link #groundAlpha(boolean, int, int, int, int)} with the floor lifting the ground only
     * {@code floorShare} percent of the way, as the worn Look owns it
     * ({@link com.termux.app.look.TerlLookStore#floorShare}): 0 leaves {@code lookAlpha}.
     */
    public static int groundAlpha(boolean paleInkForced, int lookAlpha, @ColorInt int backdrop,
                                  @ColorInt int ground, @ColorInt int foreground, int floorShare) {
        if (floorShare <= 0) return lookAlpha;
        int floored = fullGroundAlpha(paleInkForced, lookAlpha, backdrop, ground, foreground);
        return com.termux.app.look.TerlGlass.lift(lookAlpha, floored, floorShare);
    }

    private static int fullGroundAlpha(boolean paleInkForced, int lookAlpha, @ColorInt int backdrop,
                                       @ColorInt int ground, @ColorInt int foreground) {
        if (!paleInkForced || lookAlpha >= 255 || Color.alpha(backdrop) == 0) return lookAlpha;
        int body = OnGlass.withAlpha(ground, Math.max(0, lookAlpha));
        // Body text only: the foreground stands for the graphic ink too, so nothing darkens for it.
        OnGlass.Resolution answer = OnGlass.resolveWidget(backdrop, body, foreground,
            OnGlass.TARGET_BODY_TEXT, foreground, OnGlass.TARGET_LARGE_TEXT, ground);
        if (Color.alpha(answer.veil) == 0) return lookAlpha;
        return Math.max(lookAlpha, Color.alpha(OnGlass.stackAlpha(body, answer.veil)));
    }
}
