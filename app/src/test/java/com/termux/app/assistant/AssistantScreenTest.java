package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.AssistantScreen.BackStep;

import org.junit.Test;

/** What Back does on the Assistant's page, from facts alone. */
public class AssistantScreenTest {

    @Test
    public void backLetsGoOfTheSelectedChatsThenLeavesHistoryThenTheList() {
        AssistantScreen s = new AssistantScreen();
        s.setChatsOpen(true);
        s.setHistoryOpen(true);
        s.setSelecting(true);
        assertEquals(BackStep.STOP_SELECTING, s.nextBack());
        s.setSelecting(false);
        assertEquals(BackStep.CLOSE_HISTORY, s.nextBack());
        s.setHistoryOpen(false);
        assertEquals(BackStep.CLOSE_CHATS, s.nextBack());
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

    @Test public void inAChatAFocusWithNoKeyboardHasNothingToLower() {
        AssistantScreen s = new AssistantScreen();
        s.setThreadEmpty(false);
        s.setFieldFocused(true);
        s.setKeyboardUp(false);
        assertEquals(BackStep.GO_HOME, s.nextBack());
        s.setKeyboardUp(true);
        assertEquals(BackStep.LOWER_KEYBOARD, s.nextBack());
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
