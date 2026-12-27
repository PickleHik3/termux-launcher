package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Two dark notches stood under the keyboard's peek card for the last frames of the keyboard's way
 * down with the palette open (12-24): the card and the keyboard shared the rows between them, but the
 * keyboard's top corners are round, and nothing drew what they leave open.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, application = Application.class)
public class KeyboardPeekCornersTest {

    private static final int W = 400;
    private static final int LINE = 60;
    private static final int BAND = 32;
    private static final int H = LINE + BAND;
    private static final float ROUND = 26f;

    @Test public void theCardAndTheKeyboardCoverEveryPixelOnceAsTheKeyboardGoes() {
        KeyboardPeekView card = new KeyboardPeekView(RuntimeEnvironment.getApplication(), KeyboardHandle.Listener.NONE);
        card.setGlass(new ColorDrawable(Color.RED));
        card.setFoot(LINE, BAND, LINE, 0);
        card.layout(0, 0, W, H);
        for (int above = H; above > 0; above -= 4) {
            boolean owns = KeyboardHandle.peekOwnsStrip(true, true, KeyboardHandle.peekRideTyPx(above, H));
            int foot = KeyboardHandle.peekFootDrawnPx(true, above, 0f, LINE);
            card.setDrawnRows(foot, KeyboardHandle.peekBandFromPx(owns, above, 0f, foot, LINE, H), owns);
            card.setKeyboardCorners(KeyboardHandle.peekCornersTopPx(owns, above, 0f, ROUND, LINE), ROUND);
            Bitmap drawn = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            card.draw(new Canvas(drawn));
            int cut = KeyboardHandle.glassCutPx(owns, above, LINE, BAND);
            for (int y = 0; y < H; y++) {
                for (int x : new int[] {0, 1, 5, 40, W - 6, W - 1}) {
                    float inside = insideKeyboard(x + 0.5f, y + 0.5f, H - above);
                    // Its edge itself is both's, each in part.
                    if (Math.abs(inside) < 1f) continue;
                    boolean keyboard = inside > 0f && y >= H - above + cut;
                    assertEquals("keyboard " + above + " up, at " + x + "," + y, keyboard ? 0 : 255,
                        Color.alpha(drawn.getPixel(x, y)), 2);
                }
            }
        }
    }

    /** How far inside the keyboard's glass a point is, px: its top at {@code top}, both corners round. */
    private static float insideKeyboard(float x, float y, float top) {
        float fromSide = Math.min(x, W - x);
        float down = y - top;
        if (fromSide >= ROUND || down >= ROUND) return Math.min(fromSide + 1f, down);
        return ROUND - (float) Math.hypot(ROUND - fromSide, ROUND - down);
    }
}
