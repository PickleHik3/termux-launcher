package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Classic's readings in the top row are one line: the glyph with its number beside it. Memory at
 * 63% drew its glyph over the number in a two-line stack on pong (12-10), as the weather had
 * before it.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w412dp-h800dp-mdpi")
public class TopStatusItemOneLineTest {

    private static final int BAR_W = 388;

    /** Each value text drawn, with where its middle stands. */
    private static final class Recording extends Canvas {
        final List<String> texts = new ArrayList<>();
        final List<Float> middles = new ArrayList<>();

        Recording(Bitmap bitmap) {
            super(bitmap);
        }

        @Override public void drawText(@NonNull String text, float x, float y, @NonNull Paint paint) {
            Paint.FontMetrics metrics = paint.getFontMetrics();
            texts.add(text);
            middles.add(y + (metrics.ascent + metrics.descent) / 2f);
            super.drawText(text, x, y, paint);
        }

        @Override public void drawText(@NonNull String text, int start, int end, float x, float y,
                                       @NonNull Paint paint) {
            Paint.FontMetrics metrics = paint.getFontMetrics();
            texts.add(text.substring(start, end));
            middles.add(y + (metrics.ascent + metrics.descent) / 2f);
            super.drawText(text, start, end, x, y, paint);
        }
    }

    @After public void plainFontScale() {
        RuntimeEnvironment.setFontScale(1f);
    }

    private TopStatusBarView laidOut(@NonNull Activity activity) {
        TopStatusBarView bar = new TopStatusBarView(activity, new TopStatusBarView.Listener() {
            @Override public void onTopPage(int index) {}

            @Override public void onTopPlace() {}

            @Override public void onTopItem(@NonNull DockBlock block, @NonNull Rect cell) {}
        });
        int height = Math.round(StatusPlacement.TOP_BAR_DP * activity.getResources().getDisplayMetrics().density);
        bar.measure(View.MeasureSpec.makeMeasureSpec(BAR_W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, BAR_W, height);
        return bar;
    }

    @Test public void classicReadingsStandOnOneLineAtEveryValue() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        int cells = DockLayout.DEFAULT_CELLS;
        // The shipped top row: the processor, memory and weather, a cell each at the row's end.
        bar.setItems(Arrays.asList(
            DockItem.block(DockBlock.CPU, cells - 3, 1),
            DockItem.block(DockBlock.MEMORY, cells - 2, 1),
            DockItem.block(DockBlock.WEATHER, cells - 1, 1)), cells);
        bar.setStatusStyle(false);
        float middle = bar.getHeight() / 2f;
        List<String> stacked = new ArrayList<>();
        for (int value : new int[] {5, 63, 88, 100}) {
            ReadingGlyphs glyphs = new ReadingGlyphs();
            glyphs.update(value, value, value, false, "31°");
            bar.setReadingGlyphs(glyphs);
            Recording canvas = new Recording(Bitmap.createBitmap(BAR_W, bar.getHeight(), Bitmap.Config.ARGB_8888));
            bar.draw(canvas);
            assertEquals("each reading drew its whole number at " + value,
                Arrays.asList(value + "%", value + "%", "31°"), canvas.texts);
            for (int i = 0; i < canvas.texts.size(); i++) {
                float off = canvas.middles.get(i) - middle;
                if (Math.abs(off) > 1.5f) stacked.add(canvas.texts.get(i) + " (" + off + "px off the line)");
            }
        }
        assertEquals("every number stands beside its glyph", "[]", stacked.toString());
    }

    /**
     * In a cramped cell a full reading loses its "%" before its number: in the shipped ten cells at
     * a font scale of 1.15 "100%" does not fit beside its glyph even at the least size, "100" does.
     */
    @Test public void aCrampedReadingDropsItsUnitBeforeItsNumber() {
        RuntimeEnvironment.setFontScale(1.15f);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopStatusBarView bar = laidOut(activity);
        int cells = DockLayout.DEFAULT_CELLS;
        bar.setItems(Arrays.asList(
            DockItem.block(DockBlock.CPU, cells - 2, 1),
            DockItem.block(DockBlock.MEMORY, cells - 1, 1)), cells);
        bar.setStatusStyle(false);
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(100, 63, 100, false, null);
        bar.setReadingGlyphs(glyphs);
        Recording canvas = new Recording(Bitmap.createBitmap(BAR_W, bar.getHeight(), Bitmap.Config.ARGB_8888));
        bar.draw(canvas);
        assertEquals("the full reading keeps its number, the one that fits keeps its unit",
            "[100, 63%]", canvas.texts.toString());
        float middle = bar.getHeight() / 2f;
        for (float m : canvas.middles) assertEquals("beside its glyph", middle, m, 1.5f);
    }
}
