package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The page's screen reaches the composer one to one. */
public class AssistantPageScreenTest {

    @Test public void eachScreenDressesTheComposerForItself() {
        assertEquals(AssistantComposer.Screen.IDLE,
            AssistantPageView.composerScreen(AssistantPageController.Screen.IDLE));
        assertEquals(AssistantComposer.Screen.COMPOSING,
            AssistantPageView.composerScreen(AssistantPageController.Screen.COMPOSING));
        assertEquals(AssistantComposer.Screen.CONVERSATION,
            AssistantPageView.composerScreen(AssistantPageController.Screen.CONVERSATION));
    }
}
