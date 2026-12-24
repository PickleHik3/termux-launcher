package com.termux.app;

import android.graphics.drawable.GradientDrawable;

import org.junit.Assert;
import org.junit.Test;

public class TermuxActivityTest {

    @Test
    public void testRecentAppsVisibilityPolicy() {
        Assert.assertTrue(TermuxActivity.shouldShowInRecents(true, false));
        Assert.assertFalse(TermuxActivity.shouldShowInRecents(true, true));
        Assert.assertFalse(TermuxActivity.shouldShowInRecents(false, false));
        Assert.assertFalse(TermuxActivity.shouldShowInRecents(false, true));
    }

    @Test
    public void keyboardMaterialBackgroundDoesNotContributeToLayoutSize() {
        GradientDrawable capturedBackdrop = new GradientDrawable();
        TermuxActivity.LayoutNeutralDrawable background =
            new TermuxActivity.LayoutNeutralDrawable(capturedBackdrop);

        Assert.assertEquals(0, background.getIntrinsicWidth());
        Assert.assertEquals(0, background.getIntrinsicHeight());
        Assert.assertEquals(0, background.getMinimumWidth());
        Assert.assertEquals(0, background.getMinimumHeight());
    }

}
