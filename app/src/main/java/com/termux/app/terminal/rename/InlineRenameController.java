package com.termux.app.terminal.rename;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.ClipboardText;
import com.termux.app.terminal.inappkeyboard.FieldEditor;
import com.termux.app.terminal.inappkeyboard.FieldIntake;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;

import juloo.keyboard2.KeyValue;

/**
 * The keys of an inline rename, through its {@link FieldIntake}.
 *
 * <p>The host owns installing and restoring the in-app keyboard's interceptor slot; this class only
 * decides what a value means. Every terminating path funnels through one {@code finish}, so the
 * interceptor can never leak past the end of a rename.
 */
public final class InlineRenameController
    implements TerminalKeyEventHandler.KeyValueInterceptor {

    public interface Host {
        /** Redraw the editor for the new draft. */
        void onDraftChanged(@NonNull InlineRenameModel model);

        /** Called exactly once per rename, for commit, cancel, dismissal and pause alike. */
        void onRenameEnded(boolean committed, @Nullable String committedName);
    }

    @Nullable private Host host;
    @Nullable private InlineRenameModel model;
    private boolean active;

    public InlineRenameController() {
        this(() -> null);
    }

    public InlineRenameController(@NonNull ClipboardText clipboardSource) {
        keys = new FieldIntake(new Keys(), clipboardSource);
    }

    @NonNull private final FieldIntake keys;

    public boolean begin(@Nullable String initial, int maxCodePoints, @NonNull Host host) {
        if (active) cancel();
        this.host = host;
        this.model = new InlineRenameModel(initial, maxCodePoints);
        active = true;
        keys.reset();
        host.onDraftChanged(model);
        return true;
    }

    /** The draft, as the in-app keyboard's editing keys see it. */
    private final FieldEditor.Field field = new FieldEditor.Field() {
        @Nullable @Override public String fieldText() { return model == null ? null : model.text(); }
        @Override public void replaceFieldText(@NonNull String text) { setDraft(text); }
        @Override public void insertFieldText(@NonNull String text) { insert(text); }
    };

    public boolean isActive() { return active; }

    @Nullable public InlineRenameModel model() { return model; }

    public void cancel() { finish(false); }

    public void commit() {
        if (!active || model == null) return;
        finish(true);
    }

    /** Replaces the draft from outside the keyboard channels, e.g. with a suggested name. */
    public void setDraft(@Nullable String value) {
        if (!active || model == null) return;
        model.replaceAll(value);
        changed();
    }

    private void finish(boolean committed) {
        if (!active) return;
        Host current = host;
        String name = committed && model != null ? model.committedName() : null;
        active = false;
        host = null;
        model = null;
        if (current != null) current.onRenameEnded(committed, name);
    }

    @Override
    public boolean interceptKeyValue(@NonNull KeyValue value, boolean ctrl, boolean alt,
                                     boolean shift) {
        return keys.interceptKeyValue(value, ctrl, alt, shift);
    }

    public boolean handleKeyDown(int keyCode, @NonNull KeyEvent event) {
        return keys.handleKeyDown(keyCode, event);
    }

    public boolean handleCodePoint(int codePoint, boolean ctrlDown) {
        return keys.handleCodePoint(codePoint, ctrlDown);
    }

    /** What the rename's keys do to the draft. */
    private final class Keys implements FieldIntake.Editor {
        @Override public boolean isActive() { return active; }
        @Nullable @Override public FieldEditor.Field editableField() { return field; }
        @Override public void onText(@NonNull String text, boolean ctrl, boolean alt) { insert(text); }
        @Override public void onBackspace() { backspace(); }
        @Override public void onCommit() { commit(); }
        @Override public void onCursor(int delta) { move(delta); }
        @Override public boolean onKeyCode(int keyCode) { return handleKeyCode(keyCode); }
    }

    private boolean handleKeyCode(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT: move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: move(1); return true;
            case KeyEvent.KEYCODE_MOVE_HOME: toStart(); return true;
            case KeyEvent.KEYCODE_MOVE_END: toEnd(); return true;
            case KeyEvent.KEYCODE_DEL: backspace(); return true;
            case KeyEvent.KEYCODE_FORWARD_DEL: delete(); return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER: commit(); return true;
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BACK: cancel(); return true;
            default: return false;
        }
    }

    private void insert(@NonNull String value) {
        if (model == null) return;
        model.insert(value);
        changed();
    }

    private void backspace() { if (model != null) { model.backspace(); changed(); } }
    private void delete() { if (model != null) { model.delete(); changed(); } }
    private void move(int delta) { if (model != null) { model.moveCaret(delta); changed(); } }
    private void toStart() { if (model != null) { model.moveCaretToStart(); changed(); } }
    private void toEnd() { if (model != null) { model.moveCaretToEnd(); changed(); } }
    private void changed() { if (host != null && model != null) host.onDraftChanged(model); }
}
