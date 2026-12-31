package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;

import com.termux.app.terminal.PaneRetroStyle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The keyboard's colour over its own glass, and what a page crossing may blend from while it is worn. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KeyboardBedTest {

    private final ColorDrawable mTint = new ColorDrawable(Color.RED);
    private final Drawable mGlass =
        new GlassWash.Layers(new Drawable[] {mTint, new ColorDrawable(Color.TRANSPARENT)});

    private static void drawn(Drawable drawable) {
        drawable.setBounds(0, 0, 8, 8);
        drawable.draw(new Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)));
    }

    /**
     * What the host shows is the bed; a blend of that put back into the bed held itself, and leaving a page in a
     * screen effect ran out of stack (seen on the HTC, 2026-12-31).
     */
    @Test
    public void aBlendAcrossACrossingStartsFromTheGlassUnderTheBedAndIsDrawn() {
        KeyboardBed bed = new KeyboardBed(1f);
        bed.set(0x80102030, 0, 1f);
        Drawable shown = bed.dress(mGlass);
        Drawable from = KeyboardMaterialHost.blendsFrom(false, mGlass);
        assertSame(mGlass, from);
        Drawable again = bed.dress(new CrossfadeDrawable(from, new ColorDrawable(Color.TRANSPARENT), 0.5f));
        assertSame("the one bed", shown, again);
        drawn(again);
        assertNull("a floating keyboard's keys wear nothing", KeyboardMaterialHost.blendsFrom(true, mGlass));
    }

    @Test
    public void underACaseTheGlassGivesUpItsTintAndHasItBackWithoutTheBed() {
        KeyboardBed bed = new KeyboardBed(1f);
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        skin.setCase(RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.INK, 0));
        bed.setFinish(skin);
        bed.set(0x80102030, 0, 1f);
        drawn(bed.dress(mGlass));
        assertEquals("under a case", 0, mTint.getAlpha());
        bed.set(0x80102030, 0, 0.5f);
        drawn(bed.dress(new CrossfadeDrawable(mGlass, null, 0f)));
        assertEquals("half gone, in a crossing", 128, mTint.getAlpha(), 1);
        bed.set(0x80102030, 0, 0f);
        bed.dress(mGlass);
        assertEquals("gone", 255, mTint.getAlpha());
    }

    @Test
    public void underAWindowsColourTheGlassKeepsItsTint() {
        KeyboardBed bed = new KeyboardBed(1f);
        bed.set(0xFF102030, 0, 0.5f);
        drawn(bed.dress(mGlass));
        assertEquals(255, mTint.getAlpha());
    }
}
