package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FaceTimelineTest {
    private final FaceTimeline timeline = new FaceTimeline();
    private final FaceParams p = new FaceParams();

    /** Runs the loop through the LED filter; returns the biggest cell step into the third cycle's first frame. */
    private double wrapStep(FaceState state) {
        FaceRaster raster = new FaceRaster(FaceParams.HERO);
        int frames = (int) Math.round(FacePoses.period(state) * 60);
        int n = raster.cells;
        float[] a = new float[n], w = new float[n], ta = new float[n], tw = new float[n];
        float[] prevA = new float[n], prevW = new float[n];
        double worst = 0;
        for (int i = 0; i <= frames * 2; i++) {
            double t = i / 60.;
            timeline.stateAt(state, t, 0., FaceParams.HERO, p);
            raster.render(p, t, ta, tw);
            if (i == 0) {
                System.arraycopy(ta, 0, a, 0, n);
                System.arraycopy(tw, 0, w, 0, n);
            } else {
                FaceLeds.respond(a, w, ta, tw, 1 / 60.);
            }
            if (i == frames * 2) {
                for (int c = 0; c < n; c++) {
                    worst = Math.max(worst, Math.max(Math.abs(a[c] - prevA[c]), Math.abs(w[c] - prevW[c])));
                }
            }
            System.arraycopy(a, 0, prevA, 0, n);
            System.arraycopy(w, 0, prevW, 0, n);
        }
        return worst;
    }

    @Test
    public void loopsWrapWithoutAStep() {
        for (FaceState s : new FaceState[] {FaceState.LISTENING, FaceState.THINKING,
                FaceState.ANSWERING, FaceState.ASLEEP}) {
            double step = wrapStep(s);
            assertTrue(s + " wrap step " + step, step < .04);
        }
    }

    @Test
    public void paramsAreContinuousAcrossTheWrap() {
        for (FaceState s : new FaceState[] {FaceState.LISTENING, FaceState.THINKING, FaceState.ANSWERING}) {
            double period = FacePoses.period(s);
            FaceParams before = new FaceParams();
            timeline.stateAt(s, period - 1e-6, 0., FaceParams.HERO, before);
            timeline.stateAt(s, period + 1e-6, 0., FaceParams.HERO, p);
            assertEquals(s + " gazeX", before.gazeX, p.gazeX, 1e-3);
            assertEquals(s + " jaw", before.jaw, p.jaw, 1e-3);
            for (int i = 0; i < FaceParams.BAR_COUNT; i++) {
                assertEquals(s + " bar " + i, before.bars[i], p.bars[i], 1e-3);
            }
        }
    }

    @Test
    public void blinkClosesInFortyMilliseconds() {
        timeline.gesture(FaceGesture.BLINK, .024, FaceParams.HERO, p);
        assertEquals(0, p.lidL, 1e-12);
        timeline.gesture(FaceGesture.BLINK, .024 + .0399, FaceParams.HERO, p);
        assertEquals(1, p.lidL, 1e-3);
        timeline.gesture(FaceGesture.BLINK, .024 + .190, FaceParams.HERO, p);
        assertEquals(0, p.lidL, 1e-12);
        // The right lid is 8 ms behind.
        timeline.gesture(FaceGesture.BLINK, .024 + .004, FaceParams.HERO, p);
        assertTrue(p.lidL > p.lidR);
    }

    @Test
    public void doubleBlinkOnsetsAreTwoHundredFortySevenMillisecondsApart() {
        double first = -1, second = -1;
        for (int ms = 0; ms < 600; ms++) {
            double t = ms / 1000.;
            timeline.gesture(FaceGesture.DOUBLE_BLINK, t, FaceParams.HERO, p);
            if (p.lidL > 1e-6) {
                if (first < 0) first = t;
                else if (t > .2 && second < 0 && prevLid(t - .001) <= 1e-6) second = t;
            }
        }
        assertTrue(first > 0 && second > 0);
        assertEquals(.247, second - first, .0015);
    }

    private double prevLid(double t) {
        FaceParams q = new FaceParams();
        timeline.gesture(FaceGesture.DOUBLE_BLINK, t, FaceParams.HERO, q);
        return q.lidL;
    }
}
