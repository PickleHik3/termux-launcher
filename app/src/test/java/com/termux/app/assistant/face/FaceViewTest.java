package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class FaceViewTest {

    static final class CountingCanvas extends Canvas {
        int circles;

        CountingCanvas(Bitmap b) {
            super(b);
        }

        @Override
        public void drawCircle(float cx, float cy, float radius, Paint paint) {
            circles++;
        }
    }

    private FaceView layout(int width, float dot, float gap) {
        Context c = ApplicationProvider.getApplicationContext();
        FaceView v = new FaceView(c, width, dot, gap);
        v.measure(android.view.View.MeasureSpec.UNSPECIFIED, android.view.View.MeasureSpec.UNSPECIFIED);
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        return v;
    }

    @Test
    public void drawsOneCirclePerCellForBothSizes() {
        Bitmap bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        FaceView hero = layout(FaceParams.HERO, 5f, 1.5f);
        CountingCanvas canvas = new CountingCanvas(bmp);
        hero.draw(canvas);
        assertEquals(221, canvas.circles);
        FaceView mini = layout(FaceParams.MINI, 2f, 1f);
        canvas = new CountingCanvas(bmp);
        mini.draw(canvas);
        assertEquals(63, canvas.circles);
    }

    @Test
    public void measuresToDotsPlusGaps() {
        FaceView hero = layout(FaceParams.HERO, 5f, 1.5f);
        float d = hero.getResources().getDisplayMetrics().density;
        assertEquals((int) Math.ceil(109 * d), hero.getMeasuredWidth());
        assertEquals((int) Math.ceil(83 * d), hero.getMeasuredHeight());
    }

    private static float[] accentOf(FaceView v) throws Exception {
        Field f = FaceView.class.getDeclaredField("accent");
        f.setAccessible(true);
        return (float[]) f.get(v);
    }

    /** onDraw reuses one Paint and reads the director's arrays in place; it keeps nothing of its own. */
    @Test
    public void onDrawReusesItsPaintAndArrays() throws Exception {
        Bitmap bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        FaceView hero = layout(FaceParams.HERO, 5f, 1.5f);
        float[] a = new float[221];
        float[] w = new float[221];
        a[10] = .5f;
        w[20] = 1f;
        hero.onFrame(a, w);
        Field f = FaceView.class.getDeclaredField("paint");
        f.setAccessible(true);
        Paint paint = (Paint) f.get(hero);
        CountingCanvas canvas = new CountingCanvas(bmp);
        for (int i = 0; i < 20; i++) hero.draw(canvas);
        for (int i = 0; i < 80; i++) hero.draw(canvas);
        assertSame(paint, f.get(hero));
        assertSame(a, accentOf(hero));
    }
}
