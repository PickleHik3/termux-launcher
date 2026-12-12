package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.AssistantScreen.BackStep;
import com.termux.app.assistant.AssistantScreen.Screen;

import org.junit.Test;

/** The AI page's screen and Back, from facts alone. */
public class AssistantScreenTest {

    private static Screen derive(boolean threadEmpty, boolean focused, boolean dictating) {
        AssistantScreen s = new AssistantScreen();
        s.setThreadEmpty(threadEmpty);
        s.setFieldFocused(focused);
        s.setDictating(dictating);
        return s.state().screen;
    }

    @Test public void theScreenFollowsTheThreadTheFocusAndDictation() {
        assertEquals(Screen.IDLE, derive(true, false, false));
        assertEquals(Screen.COMPOSING, derive(true, true, false));
        assertEquals(Screen.COMPOSING, derive(true, false, true));
        assertEquals(Screen.COMPOSING, derive(true, true, true));
        for (boolean focused : new boolean[] {false, true}) {
            for (boolean dictating : new boolean[] {false, true}) {
                assertEquals(Screen.CONVERSATION, derive(false, focused, dictating));
            }
        }
    }

    @Test public void theStateCarriesWhatTheViewsDerive() {
        AssistantScreen s = new AssistantScreen();
        assertFalse(s.state().composing);
        assertFalse(s.state().chatTitle);
        s.setFieldFocused(true);
        assertTrue(s.state().composing);
        s.setThreadEmpty(false);
        assertFalse(s.state().composing);
        assertTrue(s.state().chatTitle);
        assertSame("a repeat is the same value, for the views' compare", s.state(), s.state());
    }

    @Test public void reverseStatesReturnTheEarlierScreen() {
        AssistantScreen s = new AssistantScreen();
        s.setFieldFocused(true);
        s.setFieldFocused(false);
        assertEquals(Screen.IDLE, s.state().screen);
        s.setDictating(true);
        s.setDictating(false);
        assertEquals(Screen.IDLE, s.state().screen);
        s.setThreadEmpty(false);
        s.setThreadEmpty(true);
        assertEquals(Screen.IDLE, s.state().screen);
    }

    @Test public void backClosesChatsFirstThenLowersTheKeyboardThenGoesHome() {
        AssistantScreen s = new AssistantScreen();
        s.setChatsOpen(true);
        s.setFieldFocused(true);
        s.setKeyboardUp(true);
        assertEquals(BackStep.CLOSE_CHATS, s.nextBack());
        s.setChatsOpen(false);
        assertEquals(BackStep.LOWER_KEYBOARD, s.nextBack());
        s.setFieldFocused(false);
        assertEquals(BackStep.GO_HOME, s.nextBack());
    }

    @Test public void backInAConversationWithTheKeyboardAlreadyDownGoesHomeInOnePress() {
        AssistantScreen s = new AssistantScreen();
        s.setThreadEmpty(false);
        s.setFieldFocused(true);
        s.setKeyboardUp(false);
        assertEquals(BackStep.GO_HOME, s.nextBack());
        s.setKeyboardUp(true);
        assertEquals("with it up, the first press lowers it", BackStep.LOWER_KEYBOARD, s.nextBack());
    }

    @Test public void backWhileComposingWithoutAKeyboardStillSpendsAPressOnTheFocus() {
        AssistantScreen s = new AssistantScreen();
        s.setFieldFocused(true);
        s.setKeyboardUp(false);
        assertEquals(BackStep.LOWER_KEYBOARD, s.nextBack());
    }

    @Test public void theKeyboardGoingDownEndsTheTypingOnce() {
        AssistantScreen s = new AssistantScreen();
        s.setFieldFocused(true);
        assertFalse(s.onKeyboard(true));
        assertTrue("down after seen up ends it", s.onKeyboard(false));
        assertFalse("and only once", s.onKeyboard(false));
    }

    @Test public void aLayoutBeforeTheKeyboardRisesDoesNothing() {
        AssistantScreen s = new AssistantScreen();
        s.setFieldFocused(true);
        assertFalse(s.onKeyboard(false));
        assertFalse(s.onKeyboard(false));
    }

    @Test public void focusLostForgetsTheKeyboardWasSeenAndDictationIsNotWatched() {
        AssistantScreen s = new AssistantScreen();
        s.setFieldFocused(true);
        s.onKeyboard(true);
        s.setFieldFocused(false);
        s.setFieldFocused(true);
        assertFalse("a new focus has not seen it up", s.onKeyboard(false));
        s.onKeyboard(true);
        s.setDictating(true);
        assertFalse(s.watchesKeyboard());
        assertFalse(s.onKeyboard(false));
    }
}
