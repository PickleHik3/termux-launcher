package com.termux.app;

import com.termux.app.assistant.AssistantTools;
import com.termux.app.models.LauncherToolRegistry;

/** Gives every place in the list of tools the feature that fills it. */
public final class AppTools {

    private AppTools() {}

    /** At the application's start; a test that needs a feature's tools calls it too. */
    public static void fill() {
        LauncherToolRegistry.fill(LauncherToolRegistry.Place.ASSISTANT, AssistantTools::tools);
    }
}
