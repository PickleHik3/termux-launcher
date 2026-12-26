package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WidgetTokensTest {
    @Test public void theInsetIsSixteenOnTwoRowsAndTwelveOnOneRowAndAtOneByOne() {
        assertEquals(12, WidgetTokens.insetDp(BuiltinWidgetSpan.ONE_BY_ONE));
        assertEquals(12, WidgetTokens.insetDp(BuiltinWidgetSpan.TWO_BY_ONE));
        assertEquals(12, WidgetTokens.insetDp(BuiltinWidgetSpan.FOUR_BY_ONE));
        assertEquals(16, WidgetTokens.insetDp(BuiltinWidgetSpan.TWO_BY_TWO));
        assertEquals(16, WidgetTokens.insetDp(BuiltinWidgetSpan.FOUR_BY_TWO));
    }

    @Test public void theInnerRadiusIsConcentricAndNeverNegative() {
        assertEquals(8f, WidgetTokens.innerRadius(24f, 16f), 0f);
        assertEquals(12f, WidgetTokens.innerRadius(24f, 12f), 0f);
        assertEquals(0f, WidgetTokens.innerRadius(8f, 16f), 0f);
    }

    @Test public void theRolesFollowTheScaleAndNoneIsUnderTheFloor() {
        for (WidgetTokens.Role role : WidgetTokens.Role.values()) {
            if (role == WidgetTokens.Role.HERO) continue;
            assertTrue(role.name(), role.sp >= WidgetTokens.TEXT_FLOOR_SP);
        }
        assertEquals(28f, WidgetTokens.sizeDp(WidgetTokens.Role.BODY, 2f), 0.001f);
    }

    @Test public void theHeroIsFitBetweenItsSmallestAndLargestAndHoldsTheFloor() {
        assertEquals(24f, WidgetTokens.heroMinDp(BuiltinWidgetSpan.TWO_BY_ONE, 1f), 0f);
        assertEquals(36f, WidgetTokens.heroMinDp(BuiltinWidgetSpan.TWO_BY_TWO, 1f), 0f);
        assertEquals(33f, WidgetTokens.heroMinDp(BuiltinWidgetSpan.ONE_BY_ONE, 3f), 0.001f);
        assertEquals(57f, WidgetTokens.heroMaxDp(), 0f);
    }

    @Test public void aRolesTextIsItsOwnSpAndTheSystemScalesIt() {
        assertEquals(WidgetTokens.Role.BODY.sp, WidgetTokens.textSp(WidgetTokens.Role.BODY), 0f);
    }
}
