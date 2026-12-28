package com.termux.app.assistant;

import androidx.annotation.NonNull;

/**
 * Which screen the AI page shows and what Back does next: the page's facts in, one answer out.
 * Pure (no views, no Android), so the rules are a table in a unit test. The controller is its
 * adapter: it feeds the facts as they happen (the composer's focus listener is the only source of
 * the focus fact), applies {@link #state()} to the views and runs the effect {@link #nextBack()}
 * names.
 */
final class AssistantScreen {

    /** Idle (empty thread, nothing typed), Composing (empty thread, typing or dictating), Conversation. */
    enum Screen { IDLE, COMPOSING, CONVERSATION }

    /** What the views read: the screen, and the two things they derive from it. */
    static final class State {
        final Screen screen;
        /** The chat steps its empty block aside and drops New chat. */
        final boolean composing;
        /** The header shows the chat's title; otherwise the page's. */
        final boolean chatTitle;

        private State(@NonNull Screen screen) {
            this.screen = screen;
            this.composing = screen == Screen.COMPOSING;
            this.chatTitle = screen == Screen.CONVERSATION;
        }
    }

    private static final State IDLE = new State(Screen.IDLE);
    private static final State COMPOSING = new State(Screen.COMPOSING);
    private static final State CONVERSATION = new State(Screen.CONVERSATION);

    /** One press of Back: let go of the selected chats, leave the History page, close the Chats list, lower the keyboard (dropping the field's focus), or let the chain go Home. */
    enum BackStep { STOP_SELECTING, CLOSE_HISTORY, CLOSE_CHATS, LOWER_KEYBOARD, GO_HOME }

    private boolean threadEmpty = true;
    private boolean fieldFocused;
    private boolean dictating;
    private boolean chatsOpen;
    /** The Chats list shows its History page. */
    private boolean historyOpen;
    /** Chats are selected in the list, as last read, for Back. */
    private boolean selecting;
    /** The keyboard as last read, for Back. */
    private boolean keyboardUp;
    /** The keyboard was seen up while the field held focus: its going down then ends the typing. */
    private boolean keyboardSeenUp;

    void setThreadEmpty(boolean empty) { threadEmpty = empty; }

    /** The composer's focus listener's answer; losing focus forgets that the keyboard was seen. */
    void setFieldFocused(boolean focused) {
        fieldFocused = focused;
        if (!focused) keyboardSeenUp = false;
    }

    void setDictating(boolean dictating) { this.dictating = dictating; }

    /** The list opens on its newest chats, whatever it showed last. */
    void setChatsOpen(boolean open) {
        chatsOpen = open;
        historyOpen = false;
        selecting = false;
    }

    void setHistoryOpen(boolean open) { historyOpen = open; }

    /** Whether chats are selected now, read just before Back asks {@link #nextBack()}. */
    void setSelecting(boolean selecting) { this.selecting = selecting; }

    /** The keyboard as it is now, read just before Back asks {@link #nextBack()}. */
    void setKeyboardUp(boolean up) { keyboardUp = up; }

    boolean fieldFocused() { return fieldFocused; }

    boolean chatsOpen() { return chatsOpen; }

    boolean historyOpen() { return historyOpen; }

    /** The screen's answer for the facts held. */
    @NonNull
    State state() {
        if (!threadEmpty) return CONVERSATION;
        return fieldFocused || dictating ? COMPOSING : IDLE;
    }

    /** Whether the keyboard is worth asking about: a focused field, and no dictation holding the page. */
    boolean watchesKeyboard() {
        return fieldFocused && !dictating;
    }

    /**
     * The keyboard was read as {@code up}. True once when it went down under a focused field that
     * had seen it up: the typing is over and the caller drops the focus. Never before the keyboard
     * was seen up, so a layout between the focus and the keyboard's rise does nothing.
     */
    boolean onKeyboard(boolean up) {
        keyboardUp = up;
        if (!watchesKeyboard()) return false;
        if (up) {
            keyboardSeenUp = true;
            return false;
        }
        if (!keyboardSeenUp) return false;
        keyboardSeenUp = false;
        return true;
    }

    /**
     * Back's next step: the Chats list closes first, a step for what is open in it; then a focused field lowers the keyboard,
     * except in a conversation whose keyboard is already down, where Back has nothing left to
     * lower and goes Home at once.
     */
    @NonNull
    BackStep nextBack() {
        if (chatsOpen) {
            return selecting ? BackStep.STOP_SELECTING : historyOpen ? BackStep.CLOSE_HISTORY : BackStep.CLOSE_CHATS;
        }
        if (!fieldFocused) return BackStep.GO_HOME;
        if (state().screen == Screen.CONVERSATION && !keyboardUp) return BackStep.GO_HOME;
        return BackStep.LOWER_KEYBOARD;
    }
}
