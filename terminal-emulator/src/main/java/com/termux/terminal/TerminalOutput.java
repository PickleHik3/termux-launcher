package com.termux.terminal;

import androidx.annotation.NonNull;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * A client which receives callbacks from events triggered by feeding input to a {@link TerminalEmulator}.
 */
public abstract class TerminalOutput {

    /**
     * Write a string using the UTF-8 encoding to the terminal client.
     */
    public final void write(String data) {
        if (data == null)
            return;
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        write(bytes, 0, bytes.length);
    }

    /**
     * Write bytes to the terminal client.
     */
    public abstract void write(byte[] data, int offset, int count);

    /**
     * The TERM value the session exports, which the Fast engine answers an XTGETTCAP TN query
     * with; null when there is none.
     */
    public String getTerminfoName() {
        return null;
    }

    /**
     * Notify the terminal client that the terminal title has changed.
     */
    public abstract void titleChanged(String oldTitle, String newTitle);

    /**
     * Notify the terminal client that text should be copied to clipboard.
     */
    public abstract void onCopyTextToClipboard(String text);

    /**
     * Notify the terminal client that text should be pasted from clipboard.
     */
    public abstract void onPasteTextFromClipboard();

    /**
     * Ask the terminal client for the text on the clipboard, for an OSC 52 query
     * ({@code ESC ] 52 ; c ; ? BEL}). The default has no client to ask, so it answers as if the
     * clipboard were empty rather than leaving the query unanswered.
     */
    public String onReadTextFromClipboard() {
        return null;
    }

    /**
     * The Fast engine's clipboard read ({@code OSC 52 ?} or an {@code OSC 5522} read), to be
     * answered once through {@code request}, now or later. The default answers with
     * {@link #onReadTextFromClipboard()} at once.
     */
    public void onClipboardReadRequest(@NonNull ClipboardReadRequest request) {
        request.allow(onReadTextFromClipboard());
    }

    /**
     * Read the clipboard for an {@code OSC 5522} read and answer {@code callback} exactly once,
     * with what it holds or null when the read is refused; see {@link KittyClipboard.Handler#read}
     * for {@code pasted} and the threading. The default offers the text
     * {@link #onReadTextFromClipboard()} answers, at once.
     */
    public void onReadClipboard(boolean pasted, KittyClipboard.ReadCallback callback) {
        String text = onReadTextFromClipboard();
        callback.onOffer(text == null ? null : ClipboardOffer.ofText(text));
    }

    /**
     * Put the pictures of a finished {@code OSC 5522} write on the clipboard, by MIME type, with
     * the write's text or null. The default has nowhere to put a picture and keeps the text.
     */
    public void onWriteClipboard(Map<String, byte[]> images, String text) {
        if (text != null) onCopyTextToClipboard(text);
    }

    /**
     * Notify the terminal client that a bell character (ASCII 7, bell, BEL, \a, ^G)) has been received.
     */
    public abstract void onBell();

    public abstract void onColorsChanged();

    /**
     * Notify the terminal client that the program asked for the user's attention with a message —
     * an iTerm2-style {@code OSC 9 ; body} or an rxvt-style {@code OSC 777 ; notify ; title ; body}.
     * Agents emit these when a turn ends or an approval is needed. The default drops it.
     */
    public void onNotification(String title, String body) {
    }

    /**
     * Notify the terminal client of a whole desktop-notification request — {@code OSC 99} — with
     * everything the program said about it: a name to close or replace it by, how urgent it is,
     * whether it wants to be told the user tapped it.
     *
     * <p>The default passes the words along the older, plainer path, so a client that only knows
     * how to show a title and a body keeps working.
     */
    public void onKittyNotification(KittyNotification notification) {
        onNotification(notification.getTitle(), notification.getBody());
    }

    /**
     * The OSC 7501 program-status records changed during one turn of output (or at process exit or
     * when seen). {@code raised} holds the records that entered blocked, done or error in the turn,
     * one per id; it is empty when only the picture changed. Called once per turn, never per report.
     */
    public void onProgramStatusChanged(@NonNull List<ProgramStatus> raised) {
    }

    /**
     * The shell reported a command's end (OSC 133;D), with its exit status or
     * {@link TerminalEmulator#COMMAND_EXIT_CODE_UNKNOWN}. Called while its output is still being
     * parsed: what reads the screen waits for the turn to end.
     */
    public void onCommandFinished(int exitCode) {
    }

    /** Take down the notification the program named, if it is still up. */
    public void onKittyNotificationClose(String id) {
    }

    /**
     * The running program asked for a mouse pointer shape — {@code OSC 22} — or, with null, for
     * the terminal's own again. The default has no pointer to change.
     */
    public void onPointerShapeChanged(String shape) {
    }

    /**
     * Ask the terminal client to redraw, for a change to what is on screen that it has no other
     * way to notice — the pixels behind a kitty animation's cells, which move without a single
     * cell or byte of the screen buffer changing. Everything the emulator parses already reaches
     * the client through the screen-update path; this is the one thing that does not. The default
     * has no client to tell.
     */
    public void onScreenChanged() {
    }

    /**
     * Return work produced off-thread to the terminal's serialized update thread. Test outputs that do not own a
     * looper may use this default; a live {@link TerminalSession} overrides it and posts to its main-thread handler.
     */
    public void postTerminalUpdate(Runnable update) {
        update.run();
    }

    /**
     * Run work on the terminal's serialized update thread after a delay, used to drive
     * terminal-side kitty graphics animation. The delayed work asks for a redraw itself, through
     * {@link #onScreenChanged}, if it changed anything visible — the animation scheduler wakes at
     * the next frame deadline, and a tick that finds nothing to flip must not cost a frame. The
     * default drops the request — an environment without a looper has no way to wait, and running
     * it synchronously would spin the animation scheduler — so tests drive frame advancement
     * explicitly instead.
     */
    public void postTerminalUpdateDelayed(Runnable update, long delayMillis) {
    }

    /**
     * Withdraw a pending {@link #postTerminalUpdateDelayed} of exactly this runnable. A delayed
     * animation tick keeps its whole terminal — emulator, buffers, every stored frame — alive on
     * the looper queue and re-arms itself when it runs, so suspending or tearing one down has to
     * be able to take it back off the queue. The default has nothing scheduled to withdraw.
     */
    public void cancelTerminalUpdateDelayed(Runnable update) {
    }
}
