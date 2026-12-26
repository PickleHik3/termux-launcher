package com.termux.app.overview;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.tiling.PaneKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * What a window's card shows of its picture (#515): a new terminal has text only on its top line,
 * so its card shows the top of the pane; a centre crop showed an empty tile.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WindowCardPictureTest {
    private static final int PROMPT = Color.RED;
    private static final int MIDDLE = Color.BLUE;

    /** A tall pane's picture: its top line the prompt, its middle third a band of its own. */
    private static Bitmap pane() {
        Bitmap picture = Bitmap.createBitmap(100, 300, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < 300; y++) {
            for (int x = 0; x < 100; x++) {
                if (y < 10) picture.setPixel(x, y, PROMPT);
                else if (y >= 100 && y < 200) picture.setPixel(x, y, MIDDLE);
            }
        }
        return picture;
    }

    /** The colour at the middle of the card's top tenth, as drawn. */
    private static int topOf(PaneKind kind) {
        WindowCard card = new WindowCard(ApplicationProvider.getApplicationContext(), Color.BLACK,
            Color.GREEN, true);
        card.setCornerRadius(0f);
        card.bind(kind, null, null, null, false);
        card.setPicture(pane());
        return drawn(card, 100).getPixel(50, 4);
    }

    private static Bitmap drawn(WindowCard card, int size) {
        card.measure(View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY));
        card.layout(0, 0, size, size);
        Bitmap drawn = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        card.draw(new Canvas(drawn));
        return drawn;
    }

    /** The card in front was ringed only beside its title: its picture covered the rest. */
    @Test
    public void theLitBorderRunsRoundThePictureToo() {
        WindowCard card = new WindowCard(ApplicationProvider.getApplicationContext(), Color.BLACK,
            Color.GREEN, false);
        card.setCornerRadius(0f);
        card.bind(PaneKind.SHELL, null, null, null, true);
        card.setTitleBar("~");
        Bitmap picture = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        picture.eraseColor(MIDDLE);
        card.setPicture(picture);
        Bitmap drawn = drawn(card, 100);
        assertEquals(Color.GREEN, drawn.getPixel(0, 70));
        assertEquals(Color.GREEN, drawn.getPixel(50, 99));
        assertEquals(MIDDLE, drawn.getPixel(50, 70));
    }

    @Test
    public void aTerminalsCardShowsItsTopLine() {
        assertEquals(PROMPT, topOf(PaneKind.SHELL));
    }

    @Test
    public void aLinuxWindowsCardStillShowsItsMiddle() {
        assertEquals(MIDDLE, topOf(PaneKind.LINUX_APP));
    }
}
