package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A cubic-bezier timing curve, as CSS writes it (#485). */
public class CubicCurveTest {

    @Test
    public void endsAreHeld() {
        CubicCurve curve = CubicCurve.EMPHASIZED;
        assertEquals(0f, curve.at(-1f), 0f);
        assertEquals(0f, curve.at(0f), 0f);
        assertEquals(1f, curve.at(1f), 0f);
        assertEquals(1f, curve.at(2f), 0f);
        assertEquals(0f, curve.at(Float.NaN), 0f);
    }

    @Test
    public void straightLineIsLinear() {
        CubicCurve linear = new CubicCurve(1f / 3f, 1f / 3f, 2f / 3f, 2f / 3f);
        for (float t = 0f; t <= 1f; t += 0.125f) assertEquals(t, linear.at(t), 1e-4f);
    }

    @Test
    public void emphasizedIsMaterialsCurve() {
        // cubic-bezier(0.2, 0, 0, 1), against values solved independently: most of the way by the middle.
        CubicCurve curve = CubicCurve.EMPHASIZED;
        assertEquals(0.1562f, curve.at(0.1f), 1e-3f);
        assertEquals(0.8778f, curve.at(0.5f), 1e-3f);
        float last = 0f;
        for (float t = 0f; t <= 1f; t += 0.05f) {
            float y = curve.at(t);
            assertTrue("rises at " + t, y >= last - 1e-6f);
            last = y;
        }
    }

    @Test
    public void emphasizedDecelerateLeavesFast() {
        CubicCurve curve = CubicCurve.EMPHASIZED_DECELERATE;
        assertTrue(curve.at(0.1f) > 0.3f);
        assertEquals(1f, curve.at(1f), 0f);
    }
}
