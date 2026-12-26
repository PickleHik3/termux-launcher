package com.termux.app.launcher.drawer;

import static org.junit.Assert.*;
import org.junit.Test;

public class AppDrawerCategoryDragExclusionTest {
    @Test public void categorySourceIsEligibleOnlyWhenInteractive() {
        for (boolean interactive : new boolean[]{false, true})
            assertEquals(interactive,
                new AppDrawerDragPolicy.FrozenDown(AppDrawerViewType.CATEGORIES,
                    interactive, true, "app").dragEligible());
    }
}
