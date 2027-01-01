package com.termux.app.assistant;

import androidx.annotation.NonNull;

/**
 * What Back does next on the Assistant's page: the page's facts in, one answer out. Pure (no views, no Android), so the
 * rules are a table in a unit test. The controller is its adapter: it feeds the facts as they happen (the composer's
 * focus listener is the only source of the focus fact) and runs the effect {@link #nextBack()} names.
 */
final class AssistantScreen {

    /** One press of Back: lower the keyboard (dropping the field's focus), go from the changes back to the chat, or let the chain go Home. */
    enum BackStep { LOWER_KEYBOARD, TO_CHAT, GO_HOME }

    private boolean threadEmpty = true;
    private boolean fieldFocused;
    private boolean dictating;
    /** All that an answer changed stands in the chat's place. */
    private boolean reviewing;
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

    void setReviewing(boolean reviewing) { this.reviewing = reviewing; }

    void setDictating(boolean dictating) { this.dictating = dictating; }

    /** The keyboard as it is now, read just before Back asks {@link #nextBack()}. */
    void setKeyboardUp(boolean up) { keyboardUp = up; }

    boolean fieldFocused() { return fieldFocused; }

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
     * Back's next step: a focused field lowers the keyboard, except in a conversation whose keyboard is already down, where Back has nothing left to
     * lower and goes Home at once.
     */
    @NonNull
    BackStep nextBack() {
        if (reviewing && !(fieldFocused && keyboardUp)) return BackStep.TO_CHAT;
        if (!fieldFocused) return BackStep.GO_HOME;
        if (!threadEmpty && !keyboardUp) return BackStep.GO_HOME;
        return BackStep.LOWER_KEYBOARD;
    }
}
