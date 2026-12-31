package com.termux.app.terminal;

import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Color;
import android.os.Build;

import com.termux.app.chrome.ChromeInk;
import com.termux.app.look.TrmxLookSource;
import com.termux.app.look.TrmxLooks;
import com.termux.app.tiling.desktop.PaneInkFloor;
import com.termux.app.tiling.desktop.PaneLook;
import com.termux.app.tiling.desktop.WindowTextGround;
import com.termux.shared.termux.settings.preferences.TerminalContrastLevel;
import com.termux.terminal.TerminalColorScheme;
import com.termux.terminal.TextStyle;
import com.termux.view.ContrastFloor;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Properties;

/**
 * A window's text reads on what is behind it in every Look, by day and at night, at every Contrast and over every
 * wallpaper of one colour, as far as an ink can. Over a wallpaper that is bright and dark behind one window no ink
 * may read on both: with each window measuring its own ("Keep text readable") all text reads on the part where
 * plain text reads worst, and nothing is promised for the others.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalTextReadsOnGlassTest {

    private static final MaterialTerminalColorScheme.Seeds NIGHT = new MaterialTerminalColorScheme.Seeds(
        0xFF0C141B, 0xFFDCE3ED, 0xFF93CCFF, 0xFFF2B8B5);
    private static final MaterialTerminalColorScheme.Seeds DAY = new MaterialTerminalColorScheme.Seeds(
        0xFFF8F9FF, 0xFF191C20, 0xFF3A608F, 0xFFBA1A1A);

    /** The parts of each wallpaper a window can stand on. */
    private static final int[][] WALLPAPERS = {
        {Color.BLACK}, {0xFF202226}, {0xFF5A5F66}, {0xFF808080}, {0xFF569CC3}, {0xFFF0EEE6}, {Color.WHITE},
        {0xFFF0EEE6, 0xFF14181C}, {0xFF9CC4E4, 0xFF808080, 0xFF101812},
    };

    @Test
    public void everyTextColourReadsInEveryLookByDayAndAtNight() {
        for (TrmxLookSource.Look look : TrmxLooks.shipped().looks()) {
            for (boolean night : new boolean[] {false, true}) {
                for (int[] wallpaper : WALLPAPERS) {
                    for (TerminalContrastLevel level : TerminalContrastLevel.values()) {
                        reads(look, night, wallpaper, level);
                    }
                }
            }
        }
    }

    private static void reads(TrmxLookSource.Look look, boolean night, int[] wallpaper, TerminalContrastLevel level) {
        MaterialTerminalColorScheme.Seeds seeds = night ? NIGHT : DAY;
        int alpha = PaneLook.glassAlpha(look.opacity);
        int mean = mean(wallpaper);
        // The palette, on the one mean, as TermuxActivity#windowTextGround and TerminalPalette build it.
        WindowTextGround ground = WindowTextGround.of(MaterialTerminalColorScheme.overlayBase(seeds.surface),
            seeds.onSurface, mean, alpha, look.floorShare);
        ChromeInk.Polarity ink = TerminalSurfacePolicy.trmxWindowInk(night, null);
        Properties palette = MaterialTerminalColorScheme.build(seeds, level, ground.surface, ink, ink != null);
        TerminalColorScheme scheme = new TerminalColorScheme();
        scheme.updateWith(palette);
        int[] colours = scheme.mDefaultColors;
        int background = colours[TextStyle.COLOR_INDEX_BACKGROUND];
        int foreground = colours[TextStyle.COLOR_INDEX_FOREGROUND];
        boolean heldPale = TerminalSurfacePolicy.holdsPaleInk(night);

        // The window's own ground, and the text held to it, as HostedFloatContainer#wearGround does.
        int worn = PaneInkFloor.groundAlpha(heldPale, alpha, mean, background, foreground, look.floorShare) << 24
            | background & 0xFFFFFF;
        int worst = wallpaper[0];
        for (int part : wallpaper)
            if (ContrastFloor.contrast(part, foreground) < ContrastFloor.contrast(worst, foreground)) worst = part;
        int stands = ContrastFloor.composite(worn, worst);
        ContrastFloor.Memo own = new ContrastFloor.Memo();
        own.setTextFloor(level.bodyTarget);
        own.setHeldPale(heldPale);
        own.setBackdrop(stands);

        // Ink held pale is white at most, and other ink black or white.
        double best = ContrastFloor.contrast(Color.WHITE, stands);
        if (!heldPale) best = Math.max(best, ContrastFloor.contrast(Color.BLACK, stands));
        double least = Math.min(level.bodyTarget, best) - 0.1;
        for (int i = 0; i <= 16; i++) {
            // Black and white are what a program fills a panel with, not what it writes in.
            if (i == 0 || i == 7 || i == 15) continue;
            int colour = i == 16 ? foreground : colours[i];
            String what = look.id + (night ? " night " : " day ") + level.value
                + String.format(" wallpaper %08X colour %d %08X", worst, i, colour);
            double reads = ContrastFloor.contrast(own.text(colour), stands);
            assertTrue(what + String.format(" drawn %08X on %08X: %.2f, not %.2f", own.text(colour), stands, reads,
                least), reads >= least);
        }
    }

    private static int mean(int[] parts) {
        int red = 0, green = 0, blue = 0;
        for (int part : parts) {
            red += Color.red(part);
            green += Color.green(part);
            blue += Color.blue(part);
        }
        return Color.rgb(red / parts.length, green / parts.length, blue / parts.length);
    }
}
