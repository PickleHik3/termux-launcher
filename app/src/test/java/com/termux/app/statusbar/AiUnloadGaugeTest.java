package com.termux.app.statusbar;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** The robot as a gauge of the idle window left before the model unloads. */
public class AiUnloadGaugeTest {

    private static final long MINUTE = 60_000L;

    @Test public void theFillLineRunsOverTheInkInWholeRows() {
        assertEquals(40, AiUnloadGauge.fillTopRow(0f, 4, 40));
        assertEquals(4, AiUnloadGauge.fillTopRow(1f, 4, 40));
        assertEquals(22, AiUnloadGauge.fillTopRow(0.5f, 4, 40));
        assertEquals(40, AiUnloadGauge.fillTopRow(-1f, 4, 40));
    }

}
