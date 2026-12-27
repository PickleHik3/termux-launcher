package com.termux.app.setup;

/**
 * The order of the launcher's one-time notices on Home: the Appearance reset card first, then the
 * Glass nudge, the Trmx edition's card and the extra-keys notice, and never one of the last two over
 * edit mode the reset card's Open chose.
 * Pure: the activity feeds it what is due and open and does what it answers.
 */
public final class NoticeSequence {

    /** What Home's arrival shows. */
    public enum Next {
        NONE,
        RESET_CARD,
        GLASS_NUDGE,
        TRMX_EDITION,
        EXTRA_KEYS_NOTICE
    }

    private boolean mHeldForEditor;
    private boolean mEditorSeen;
    private boolean mHeldForDockEditor;

    /** What to show when Home comes to the front: the first that is due, in the order above. */
    public static Next onHomeArrival(boolean resetCardDue, boolean glassNudgeDue, boolean trmxEditionDue,
                                     boolean extraKeysNoticeDue) {
        if (resetCardDue) return Next.RESET_CARD;
        if (glassNudgeDue) return Next.GLASS_NUDGE;
        if (trmxEditionDue) return Next.TRMX_EDITION;
        return extraKeysNoticeDue ? Next.EXTRA_KEYS_NOTICE : Next.NONE;
    }

    /** The reset card's Open was taken: the notice waits until the editor it opens has closed. */
    public void resetCardOpened() {
        mHeldForEditor = true;
        mEditorSeen = false;
    }

    /**
     * Whether the extra-keys notice must wait: the editor was chosen and has not come and gone
     * ({@code editorOpen}: edit mode is up now).
     */
    public boolean extraKeysBlocked(boolean editorOpen) {
        if (!mHeldForEditor) return false;
        if (editorOpen) {
            mEditorSeen = true;
            return true;
        }
        if (!mEditorSeen) return true;
        mHeldForEditor = false;
        mEditorSeen = false;
        return false;
    }

    /**
     * Whether the extra-keys notice must wait for the Dock editor: it is up now
     * ({@code dockEditorOpen}), however it was opened. A wait is remembered so its close can ask
     * again.
     */
    public boolean extraKeysBlockedByDockEditor(boolean dockEditorOpen) {
        if (dockEditorOpen) mHeldForDockEditor = true;
        return dockEditorOpen;
    }

    /** The Dock editor closed: whether a notice waited for it and should be asked again now. */
    public boolean onDockEditorClosed() {
        boolean was = mHeldForDockEditor;
        mHeldForDockEditor = false;
        return was;
    }

    /**
     * Edit mode was left: the Dock is edited there now, so a wait for the Dock editor ends with it,
     * as a wait for the editor the reset card opened does. Whether the notice should be asked again.
     */
    public boolean onEditModeLeft() {
        boolean dock = onDockEditorClosed();
        boolean editor = onEditorClosed();
        return dock || editor;
    }

    /** The editor closed: whether the notice should be asked again now. */
    public boolean onEditorClosed() {
        boolean was = mHeldForEditor;
        mHeldForEditor = false;
        mEditorSeen = false;
        return was;
    }

    /**
     * The launcher resumed: a hold lasts while its editor is up ({@code editorOpen}); one whose
     * editor never came, or has gone, is let go.
     */
    public void onResume(boolean editorOpen) {
        if (editorOpen) return;
        mHeldForEditor = false;
        mEditorSeen = false;
    }
}
