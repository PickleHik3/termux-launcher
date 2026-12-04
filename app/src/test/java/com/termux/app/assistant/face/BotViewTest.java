package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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


@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class BotViewTest {

    static final class CountingCanvas extends Canvas {
        int circles;
        int pointCalls;
        int points;

        CountingCanvas(Bitmap b) {
            super(b);
        }

        @Override
        public void drawCircle(float cx, float cy, float radius, Paint paint) {
            circles++;
        }

        @Override
        public void drawPoints(float[] pts, int offset, int count, Paint paint) {
            pointCalls++;
            points += count / 2;
        }

        void reset() {
            circles = pointCalls = points = 0;
        }
    }

    private BotView laidOut(float cellDp) {
        Context c = ApplicationProvider.getApplicationContext();
        BotView v = new BotView(c);
        v.setCellDp(cellDp);
        v.measure(android.view.View.MeasureSpec.UNSPECIFIED, android.view.View.MeasureSpec.UNSPECIFIED);
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        return v;
    }

    @Test
    public void everyDotIsDrawnAsOneUnlitPointOrALitCircleOverItsGlow() {
        Bitmap bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        BotView v = laidOut(4f);
        CountingCanvas canvas = new CountingCanvas(bmp);
        v.draw(canvas);
        assertEquals("no frame yet: all dots unlit, in one call", 1, canvas.pointCalls);
        assertEquals(1080, canvas.points);
        assertEquals(0, canvas.circles);

        float[] cov = new float[BotRaster.CELLS];
        int lit = 0;
        for (int i = 0; i < cov.length; i += 7) {
            cov[i] = i % 14 == 0 ? 1f : 0.04f;
            if (cov[i] > BotView.LIT_MIN) lit++;
        }
        v.onBotFrame(cov, 0.5f);
        canvas.reset();
        v.draw(canvas);
        assertEquals(1, canvas.pointCalls);
        assertEquals("each lit dot: its glow, then the dot", 2 * lit, canvas.circles);
        assertEquals(1080 - lit, canvas.points);
    }

    @Test
    public void measuresToTheGridAtTheCellPitch() {
        BotView v = laidOut(7.75f);
        float d = v.getResources().getDisplayMetrics().density;
        assertEquals((int) Math.ceil(36 * 7.75f * d), v.getMeasuredWidth());
        assertEquals((int) Math.ceil(30 * 7.75f * d), v.getMeasuredHeight());
    }

    @Test
    public void aSamePitchRequestsNoLayout() {
        BotView v = laidOut(4f);
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        assertTrue(!v.isLayoutRequested());
        v.setCellDp(4f);
        assertTrue("same pitch: no layout", !v.isLayoutRequested());
        v.setCellDp(3.75f);
        assertTrue(v.isLayoutRequested());
    }

    @Test
    public void onDrawAllocatesNothing() {
        Bitmap bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        BotView v = laidOut(4f);
        float[] cov = new float[BotRaster.CELLS];
        for (int i = 0; i < cov.length; i += 5) cov[i] = 0.9f;
        v.onBotFrame(cov, 0.4f);
        CountingCanvas canvas = new CountingCanvas(bmp);
        for (int i = 0; i < 200; i++) v.onDraw(canvas);
        long before = AllocProbe.bytes();
        for (int i = 0; i < 100; i++) v.onDraw(canvas);
        long grown = AllocProbe.bytes() - before;
        assertTrue("allocated " + grown, grown < 4096);
    }
}
