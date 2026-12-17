package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LinuxLayerBudgetTest {

    @Test
    public void theBudgetIsAShareOfMemoryBetweenItsBounds() {
        assertEquals(32L << 20, LinuxLayerBudget.bytesFor(1L << 30));
        assertEquals(64L << 20, LinuxLayerBudget.bytesFor(4L << 30));
        assertEquals(128L << 20, LinuxLayerBudget.bytesFor(12L << 30));
    }
}
