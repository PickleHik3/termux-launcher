package com.termux.app.page;

/**
 * The AI page as the chrome reaches it: the Dock's pages pill, the Switcher and Overview ask
 * whether it shows, whether it is in front, and go to it. "Shows" is the wall's own answer (it
 * lays the page out), never the setting alone.
 */
public interface AiPageReach {

    /** Whether the wall lays the AI page out now. */
    boolean shows();

    /** Whether the AI page is in front, with no Workspace over it. */
    boolean inFront();

    /** Whether Home's row stands on the AI page, in front or behind a Workspace. */
    boolean behind();

    /** Whether it is in front beside a Workspace, whose place the screen goes on from; not beside Home. */
    default boolean besideWorkspace() { return false; }

    /** Goes to the AI page; false when it does not show. */
    boolean show();

    /** No AI page: nothing shows, nothing goes. */
    AiPageReach NONE = new AiPageReach() {
        @Override public boolean shows() { return false; }
        @Override public boolean inFront() { return false; }
        @Override public boolean behind() { return false; }
        @Override public boolean show() { return false; }
    };
}
