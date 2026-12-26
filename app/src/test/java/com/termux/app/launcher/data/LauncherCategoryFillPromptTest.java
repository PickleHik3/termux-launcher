package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.data.LauncherCategorySortPrompt.AppEntry;
import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

public class LauncherCategoryFillPromptTest {

    private static final List<AppEntry> ASKED = Arrays.asList(
        new AppEntry("com.fiio.control", "FiiO Control"),
        new AppEntry("com.fiio.control.lite", "FiiO Lite"),
        new AppEntry("com.whatsapp", "WhatsApp"),
        new AppEntry("me.timschneeberger.rootlessjamesdsp", "JamesDSP"));

    @Test public void theAppsTheReplyNamesAreMembersAndNothingElse() {
        String reply = "Here you go:\n- com.fiio.control\n2. `me.timschneeberger.rootlessjamesdsp`\n"
            + "com.example.invented\nWhatsApp is not audio.";

        assertEquals(new LinkedHashSet<>(Arrays.asList("com.fiio.control",
            "me.timschneeberger.rootlessjamesdsp")), LauncherCategoryFillPrompt.parse(reply, ASKED));
    }

    @Test public void aLineThatIsOnlyTheLabelCountsAndNoneIsNoApp() {
        assertEquals(Collections.singleton("com.fiio.control.lite"),
            LauncherCategoryFillPrompt.parse("FiiO Lite", ASKED));
        assertTrue(LauncherCategoryFillPrompt.parse("none", ASKED).isEmpty());
    }

    @Test public void theOnDeviceBatchesFitTheWindowAndKeepEveryApp() {
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults().withCategory("Audio", null, null).list;
        AppDrawerCategory audio = list.fromSlug("audio");
        List<AppEntry> apps = new ArrayList<>();
        for (int i = 0; i < 110; i++) apps.add(new AppEntry("com.example.app" + i, "App number " + i));

        List<List<AppEntry>> batches = LauncherCategoryFillPrompt.batches(list, audio, apps, false);

        int total = 0;
        for (List<AppEntry> batch : batches) {
            assertTrue(LauncherCategoryFillPrompt.fitsWindow(list, audio, batch));
            total += batch.size();
        }
        assertEquals(110, total);
        assertEquals(2, LauncherCategoryFillPrompt.batches(list, audio, apps, true).size());
    }
}
