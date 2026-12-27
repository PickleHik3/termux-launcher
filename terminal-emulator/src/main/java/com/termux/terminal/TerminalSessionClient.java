package com.termux.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Map;

/**
 * The interface for communication between {@link TerminalSession} and its client. It is used to
 * send callbacks to the client when {@link TerminalSession} changes or for sending other
 * back data to the client like logs.
 */
public interface TerminalSessionClient {

    void onTextChanged(@NonNull TerminalSession changedSession);

    void onTitleChanged(@NonNull TerminalSession changedSession);

    void onSessionFinished(@NonNull TerminalSession finishedSession);

    /**
     * Whether {@code session}, whose process has just ended, writes the line that says so and asks for
     * Enter; no for one that {@link #onSessionFinished} takes away.
     */
    default boolean showsExitLine(@NonNull TerminalSession session) {
        return true;
    }

    /**
     * What that line says in place of "Process completed … - press Enter", without its brackets; null
     * for that.
     */
    @Nullable
    default String exitLine(@NonNull TerminalSession session) {
        return null;
    }

    void onCopyTextToClipboard(@NonNull TerminalSession session, String text);

    void onPasteTextFromClipboard(@Nullable TerminalSession session);

    /**
     * Answer an OSC 52 clipboard read query. The default has nothing to offer, so it answers as
     * if the clipboard were empty rather than leaving the query unanswered.
     */
    default String onReadTextFromClipboard(@NonNull TerminalSession session) {
        return null;
    }

    /**
     * A clipboard read on the Fast engine (OSC 52 {@code ?} or an OSC 5522 read): answer it with
     * {@link ClipboardReadRequest#allow} or {@link ClipboardReadRequest#deny}, now or later. The
     * default allows it with {@link #onReadTextFromClipboard}.
     */
    default void onClipboardReadRequest(@NonNull TerminalSession session, @NonNull ClipboardReadRequest request) {
        request.allow(onReadTextFromClipboard(session));
    }

    /**
     * Answer an OSC 5522 clipboard read: call {@code callback} exactly once with what the
     * clipboard holds, or null when the read is refused. {@code pasted} is true when the read
     * fetches a paste the user just made. The callback may run later and on another thread; see
     * {@link KittyClipboard.Handler#read}. The default offers the text
     * {@link #onReadTextFromClipboard} answers, at once.
     */
    default void onReadClipboard(@NonNull TerminalSession session, boolean pasted,
                                 @NonNull KittyClipboard.ReadCallback callback) {
        String text = onReadTextFromClipboard(session);
        callback.onOffer(text == null ? null : ClipboardOffer.ofText(text));
    }

    /**
     * Put the pictures of a finished OSC 5522 write on the clipboard, by MIME type, with the
     * write's text or null. The default has nowhere to put a picture and keeps the text.
     */
    default void onWriteClipboard(@NonNull TerminalSession session, @NonNull Map<String, byte[]> images,
                                  @Nullable String text) {
        if (text != null) onCopyTextToClipboard(session, text);
    }

    void onBell(@NonNull TerminalSession session);

    /**
     * The program asked for the user with a message (a terminal notification escape). Like a bell
     * with words: the default ignores it, so clients that only care about bells need not change.
     */
    default void onNotification(@NonNull TerminalSession session, String title, String body) {
    }

    /**
     * The program asked for the user with a whole notification request — a name to close or
     * replace it by, how urgent it is, whether it wants to hear that the user tapped it.
     *
     * <p>The default passes the words on to {@link #onNotification}, so a client that only knows
     * how to show a title and a body needs no change.
     */
    default void onKittyNotification(@NonNull TerminalSession session,
                                     @NonNull KittyNotification notification) {
        onNotification(session, notification.getTitle(), notification.getBody());
    }

    /**
     * The OSC 7501 program-status records changed. {@code raised} holds the records that entered
     * blocked, done or error in this turn, one per id; empty when only the picture changed.
     * Once per turn of output, not once per report.
     */
    default void onProgramStatusChanged(@NonNull TerminalSession session, @NonNull List<ProgramStatus> raised) {
    }

    /** As {@link TerminalOutput#onCommandFinished}. */
    default void onCommandFinished(@NonNull TerminalSession session, int exitCode) {
    }

    /** The program asked for the notification it named earlier to be taken down. */
    default void onKittyNotificationClose(@NonNull TerminalSession session, @NonNull String id) {
    }

    /**
     * The program asked for a mouse pointer shape, by its CSS/X11 name, or with null for the
     * terminal's own again. The default has no pointer to change.
     */
    default void onPointerShapeChanged(@NonNull TerminalSession session, @Nullable String shape) {
    }

    /** Whether the Terminal engine setting asks for Ghostty. Read once per new session. */
    default boolean prefersGhosttyEngine() {
        return false;
    }

    void onColorsChanged(@NonNull TerminalSession session);

    void onTerminalCursorStateChange(boolean state);

    void setTerminalShellPid(@NonNull TerminalSession session, int pid);

    Integer getTerminalCursorStyle();

    void logError(String tag, String message);

    void logWarn(String tag, String message);

    void logInfo(String tag, String message);

    void logDebug(String tag, String message);

    void logVerbose(String tag, String message);

    void logStackTraceWithMessage(String tag, String message, Exception e);

    void logStackTrace(String tag, Exception e);
}
