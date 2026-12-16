package com.termux.app.chrome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The glass motion profiles: classic is today's numbers, mist is Obsidian's, springs settle. */
public class GlassMotionTest {

    @Test
    public void anIdIsResolvedAndAnUnknownOneIsClassic() {
        assertSame(GlassMotion.MIST, GlassMotion.forId("mist"));
        assertSame(GlassMotion.CLASSIC, GlassMotion.forId("classic"));
        assertSame(GlassMotion.CLASSIC, GlassMotion.forId("from-a-newer-build"));
        assertSame(GlassMotion.CLASSIC, GlassMotion.forId(null));
    }

    @Test
    public void aSpringStartsAtZeroSettlesOnOneAndOvershootsWhenUnderDamped() {
        GlassMotion.Spring spring = GlassMotion.MIST.enterScaleSpring;
        assertEquals(0f, spring.valueAt(0f), 0f);
        long settle = spring.settleMillis();
        assertTrue("settles in a fraction of a second, not never: " + settle,
            settle > 100L && settle < 1500L);
        assertEquals(1f, spring.valueAt(settle / 1000f + 0.5f), 0.002f);
        float peak = 0f;
        for (float t = 0f; t < 1f; t += 0.005f) peak = Math.max(peak, spring.valueAt(t));
        assertTrue("0.8 damping overshoots a little", peak > 1f && peak < 1.05f);
    }

    @Test
    public void aCriticallyDampedSpringNeverOvershoots() {
        GlassMotion.Spring spring = new GlassMotion.Spring(1f, 400f);
        for (float t = 0f; t < 1f; t += 0.005f)
            assertTrue(spring.valueAt(t) <= 1.0001f);
    }

    @Test
    public void classicHasNoPressFeedbackSoAPressLeavesTheTileAlone() {
        GlassMotion classic = GlassMotion.CLASSIC;
        assertFalse(classic.pressable());
        assertEquals(1f, classic.pressTarget(true), 0f);
        assertEquals(1f, classic.pressTarget(false), 0f);
    }

    @Test
    public void mistPressesTo092OnThePressSpringAndReleasesOnTheReleaseSpring() {
        GlassMotion mist = GlassMotion.MIST;
        assertTrue(mist.pressable());
        assertEquals(0.92f, mist.pressTarget(true), 0f);
        assertEquals(1f, mist.pressTarget(false), 0f);
        assertEquals(new GlassMotion.Spring(0.75f, 400f), mist.pressSpringFor(true));
        assertEquals(new GlassMotion.Spring(0.55f, 300f), mist.pressSpringFor(false));
    }

    @Test
    public void noPreferencesIsClassic() {
        assertSame(GlassMotion.CLASSIC, GlassMotion.of(null));
    }
}
