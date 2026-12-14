package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;

/** The palette's redraws for the caret's blink make no gradient: each is kept until it moves or recolours. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CommandPaletteRedrawTest {

    private float density;

    private CommandPaletteView view() {
        CommandPaletteView view = new CommandPaletteView(ApplicationProvider.getApplicationContext());
        density = view.getResources().getDisplayMetrics().density;
        view.setQuery("fi", "Search, or > for actions");
        CommandPaletteView.Row.Action call = new CommandPaletteView.Row.Action(new ColorDrawable(0xFF336699));
        view.setRows(Arrays.asList(
            CommandPaletteView.Row.entry("Firefox", null, "", true),
            CommandPaletteView.Row.entry("Fiona", "Mobile", "", true, null, call),
            CommandPaletteView.Row.entry("Finn", "Home", "", true, null, call)), 0);
        int width = Math.round(411f * density);
        int height = Math.round(640f * density);
        view.setModalBounds(new RectF(0f, 0f, width, height));
        view.setFrame(new RectF(14f * density, 200f * density, width - 14f * density, 560f * density),
            26f * density, 1f, 1f);
        view.layout(0, 0, width, height);
        return view;
    }

    private static void draw(CommandPaletteView view) {
        view.draw(new Canvas(Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888)));
    }

    @Test public void aRedrawThatMovesNothingMakesNoGradient() {
        CommandPaletteView view = view();
        draw(view);
        int made = view.gradientsMadeForTest();
        assertTrue("the first draw made its gradients", made > 0);
        int cut = view.cutsMadeForTest();
        assertTrue("the first draw cut its rows' words", cut > 0);
        for (int blink = 0; blink < 6; blink++) draw(view);
        assertEquals("the caret's redraws made none", made, view.gradientsMadeForTest());
        assertEquals("and cut no words again", cut, view.cutsMadeForTest());
        // A frame that moves makes them again.
        int width = view.getWidth();
        view.setFrame(new RectF(14f * density, 180f * density, width - 14f * density, 560f * density),
            26f * density, 1f, 1f);
        draw(view);
        assertTrue(view.gradientsMadeForTest() > made);
    }
}
