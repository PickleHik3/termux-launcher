package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantDiffViewTest {
    private static String told(String diff) {
        Context context = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        AssistantDiffView view = new AssistantDiffView(context, 0, 0);
        view.show(diff, AssistantUi.Palette.read(new View(context)));
        return view.told();
    }

    @Test
    public void eachLineHasItsNumber() {
        assertEquals(" 9    nine\n10  - ten\n10  + 10\n11  + 11\n12    twelve", told("@ 9 9\n  nine\n- ten\n+ 10\n+ 11\n  twelve"));
        assertEquals("what comes after \"@\" has none, and stands apart", "1  + a\n\n   + b", told("@ 1 1\n+ a\n@\n+ b"));
    }

    @Test
    public void aChangeWithoutNumbersIsShownAsItIs() {
        assertEquals("- old\n+ new\n+ … 3 more lines", told("- old\n+ new\n+ … 3 more lines"));
        assertEquals("another agent's own words", "@@ -1,3 +1,4 @@\n+ new", told("@@ -1,3 +1,4 @@\n+ new"));
    }
}
