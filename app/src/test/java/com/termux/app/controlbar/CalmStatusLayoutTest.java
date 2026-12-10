package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CalmStatusLayoutTest {

    @Test public void aMeterFillsItsShareAndAnUnknownOneNothing() {
        assertEquals(11f, CalmStatusLayout.fillPx(22f, 50), 0.001f);
        assertEquals(22f, CalmStatusLayout.fillPx(22f, 140), 0.001f);
        assertEquals(0f, CalmStatusLayout.fillPx(22f, ReadingGlyphs.UNKNOWN), 0f);
    }

}
