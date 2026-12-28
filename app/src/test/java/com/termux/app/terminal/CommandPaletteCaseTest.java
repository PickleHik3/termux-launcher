package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.chrome.RetroCase;
import com.termux.app.chrome.RetroCaseSkin;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;

/** Under a CRT the palette on a Workspace is made of the case's pieces: the query on its display, the picked chip lit. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CommandPaletteCaseTest {

    @Test
    public void theQueryIsOnTheDisplayAndTheChipsAreKeysOnAWorkspaceOnly() {
        CommandPaletteView view = new CommandPaletteView(ApplicationProvider.getApplicationContext());
        float d = view.getResources().getDisplayMetrics().density;
        RetroCaseSkin skin = new RetroCaseSkin(d);
        RetroCase worn = RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.GRAPHITE, 0);
        skin.setCase(worn);
        view.setOverHostGlass(true);
        view.setRetroCase(skin);
        view.setQuery("", "Search, or > for actions");
        view.setRows(Arrays.asList(CommandPaletteView.Row.entry("All apps", null, "", true),
            CommandPaletteView.Row.entry("Firefox", null, "", true)), 0);
        int width = Math.round(411f * d);
        int height = Math.round(640f * d);
        view.setModalBounds(new RectF(0f, 0f, width, height));
        RectF card = new RectF(14f * d, 200f * d, width - 14f * d, 560f * d);
        view.setFrame(card, 26f * d, 1f, 1f);
        view.layout(0, 0, width, height);

        // Past the words, on the query's line; and in the picked chip's side, clear of its name.
        int[] line = {Math.round(card.centerX() + 60f * d), Math.round(card.bottom - 24f * d)};
        view.refreshPalette();
        skin.setShare(1f);
        Bitmap onWorkspace = drawn(view);
        assertEquals(worn.entry, onWorkspace.getPixel(line[0], line[1]));
        assertEquals("the picked chip is lit", 1, count(onWorkspace, worn.enter));
        assertEquals("the others are keys", 1, count(onWorkspace, worn.key));

        skin.setShare(0f);
        Bitmap onHome = drawn(view);
        assertNotEquals(worn.entry, onHome.getPixel(line[0], line[1]));
        assertEquals("on Home it is glass", 0, count(onHome, worn.key));
    }

    private static Bitmap drawn(CommandPaletteView view) {
        Bitmap on = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(on));
        return on;
    }

    /** 1 where {@code colour} fills more than a chip's worth of the picture, 0 where it does not. */
    private static int count(Bitmap in, int colour) {
        int[] row = new int[in.getWidth()];
        int found = 0;
        for (int y = 0; y < in.getHeight(); y += 4) {
            in.getPixels(row, 0, row.length, 0, y, row.length, 1);
            for (int x = 0; x < row.length; x += 4) if (row[x] == colour) found++;
        }
        return found > 200 ? 1 : 0;
    }
}
