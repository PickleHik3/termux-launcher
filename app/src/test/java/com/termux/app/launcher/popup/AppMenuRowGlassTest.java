package com.termux.app.launcher.popup;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AppMenuRowGlassTest {
    @Test
    public void joinCornersGoSquareOnGlass() {
        assertEquals(0f, AppMenuRowDrawable.glassRadius(8f, 9f), 0f);
        assertEquals(0f, AppMenuRowDrawable.glassRadius(0f, 9f), 0f);
    }

    @Test
    public void outerCornersAndPillKeepTheirRadius() {
        assertEquals(36f, AppMenuRowDrawable.glassRadius(36f, 9f), 0f);
        assertEquals(60f, AppMenuRowDrawable.glassRadius(60f, 9f), 0f);
    }
}
