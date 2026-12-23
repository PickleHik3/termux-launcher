package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A rim moved down inside its bounds stays there through the stacks and swaps glass is built of. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class GlassTopTest {

    private static float drawnTop(@NonNull Drawable rim) {
        float[] top = {Float.NaN};
        rim.draw(new Canvas() {
            @Override public void drawRoundRect(@NonNull RectF rect, float rx, float ry, @NonNull Paint paint) {
                top[0] = rect.top;
            }
        });
        return top[0];
    }

    @Test
    public void theRimIsDrawnAtTheTopItWasGivenAndKeepsItWhenTheGlassIsSwapped() {
        TrmxGlassWear.SwappingGlass worn = new TrmxGlassWear.SwappingGlass();
        worn.setBounds(0, 0, 200, 300);
        GradientRimDrawable first = new GradientRimDrawable(20f, 2f, 0xFFFFFFFF, 0x20FFFFFF);
        worn.show(new LayerDrawable(new Drawable[] {new ColorDrawable(0), first}));
        assertEquals("inside its bounds by half its stroke", 1f, drawnTop(first), 0f);

        GlassTop.apply(new LayerDrawable(new Drawable[] {worn}), 80);
        assertEquals(81f, drawnTop(first), 0f);

        GradientRimDrawable landed = new GradientRimDrawable(20f, 2f, 0xFFFFFFFF, 0x20FFFFFF);
        worn.show(new LayerDrawable(new Drawable[] {new ColorDrawable(0), landed}));
        assertEquals("a frame landing mid-change", 81f, drawnTop(landed), 0f);

        GlassTop.apply(worn, 0);
        assertEquals(1f, drawnTop(landed), 0f);
    }
}
