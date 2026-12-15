package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WidgetPickerListPaddingTest {
    @Test
    public void extraIsTheNavigationBarLessTheDockBand() {
        assertEquals(48, WidgetPickerSheetView.listExtraBottomPx(48, 0));
        assertEquals(0, WidgetPickerSheetView.listExtraBottomPx(48, 48));
        assertEquals(0, WidgetPickerSheetView.listExtraBottomPx(48, 200));
        assertEquals(8, WidgetPickerSheetView.listExtraBottomPx(48, 40));
        assertEquals(0, WidgetPickerSheetView.listExtraBottomPx(-5, 0));
    }
}
