package com.termux.app.terminal.find;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.ClipboardText;
import com.termux.app.terminal.inappkeyboard.FieldEditor;
import com.termux.app.terminal.inappkeyboard.FieldIntake;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;

import java.util.List;
import java.util.function.Supplier;

import juloo.keyboard2.KeyValue;

/**
 * The keys of a find session, through its {@link FieldIntake}.
 *
 * <p>The controller decides what a key means; {@link TerminalFindModel} decides what it does and
 * the host paints the result.</p>
 */
public final class TerminalFindController
    implements TerminalKeyEventHandler.KeyValueInterceptor {

    public interface Host {
        /** Repaint the bar and the transcript overlay for the model's new state. */
        void onFindChanged(@NonNull TerminalFindModel model);

        /** Called exactly once per session, for yank, escape, dismissal and pause alike. */
        void onFindEnded(@Nullable String yankedText);
    }

    public TerminalFindController() {
        this(() -> null);
    }

    public TerminalFindController(@NonNull ClipboardText clipboardSource) {
        keys = new FieldIntake(new Keys(), clipboardSource);
    }

    @NonNull private final FieldIntake keys;

    @Nullable private Host host;
    @Nullable private TerminalFindModel model;
    private boolean active;

    /** Opens a session over what {@code rows} reads, once a key needs it. */
    public boolean begin(@NonNull Supplier<List<TerminalFindModel.Line>> rows, @NonNull Host host) {
        if (active) end(null);
        this.host = host;
        this.model = new TerminalFindModel(rows);
        active = true;
        keys.reset();
        host.onFindChanged(model);
        return true;
    }

    /** The searched terminal took another size: {@code rows} reads where its rows lie now. */
    public void rowsMoved(@NonNull Supplier<List<TerminalFindModel.Line>> rows) {
        TerminalFindModel current = model;
        if (current == null || host == null) return;
        current.rowsMoved(rows);
        host.onFindChanged(current);
    }

    /** The query while it is typed; once committed there is no text to edit, only the copy mode. */
    private final FieldEditor.Field queryField = new FieldEditor.Field() {
        @Nullable @Override public String fieldText() { return model == null ? null : model.query(); }

        @Override public void replaceFieldText(@NonNull String text) {
            TerminalFindModel current = model;
            if (current != null) settle(current.replaceQuery(text));
        }

        @Override public void insertFieldText(@NonNull String text) {
            TerminalFindModel current = model;
            if (current != null) settle(current.typeText(text));
        }
    };

    public boolean isActive() { return active; }

    @Nullable public TerminalFindModel model() { return model; }

    public void cancel() { end(null); }

    private void end(@Nullable String yankedText) {
        if (!active) return;
        Host current = host;
        active = false;
        host = null;
        model = null;
        if (current != null) current.onFindEnded(yankedText);
    }

    /** Applies one model result: repaint, or finish the session. */
    private void settle(@NonNull TerminalFindModel.Result result) {
        TerminalFindModel current = model;
        switch (result) {
            case CLOSED:
                end(null);
                break;
            case YANKED:
                end(current == null ? null : current.yankedText());
                break;
            case HANDLED:
                if (host != null && current != null) host.onFindChanged(current);
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------------------------ keys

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

    /** What find's keys mean; {@link TerminalFindModel} decides what they do. */
    private final class Keys implements FieldIntake.Editor {

        @Override public boolean isActive() { return active; }

        /** The query while it is typed; once committed there is no text to edit. */
        @Nullable
        @Override
        public FieldEditor.Field editableField() {
            TerminalFindModel current = model;
            return current != null && current.mode() == TerminalFindModel.Mode.TYPING
                ? queryField : null;
        }

        /**
         * Find's own chords: every chord once the query is committed (the copy mode's commands),
         * and Ctrl+V while typing, which starts a block selection on what is matched.
         */
        @Override
        public boolean ownsChord(@NonNull String text, boolean ctrl, boolean alt) {
            TerminalFindModel current = model;
            if (current == null) return false;
            if (current.mode() != TerminalFindModel.Mode.TYPING) return true;
            return ctrl && !alt && (text.equals("v") || text.equals("V"));
        }

        @Override
        public void onText(@NonNull String text, boolean ctrl, boolean alt) {
            TerminalFindModel current = model;
            if (current == null || text.isEmpty()) return;
            if (current.mode() == TerminalFindModel.Mode.TYPING) {
                // Ctrl+V is the one stroke that leaves the query: it starts a block selection on
                // what is already matched, which is the whole point of typing a query first.
                if (ctrl && (text.charAt(0) == 'v' || text.charAt(0) == 'V')) {
                    settle(current.commitQuery());
                    settle(current.command('v', true));
                    return;
                }
                settle(current.typeText(text));
                return;
            }
            settle(current.command(text.charAt(0), ctrl));
        }

        @Override public void onBackspace() { settle(backspace()); }
        @Override public void onCommit() { settle(commit()); }

        /** A slider only nudges the copy-mode cursor; while typing it has nothing to move. */
        @Override
        public void onCursor(int delta) {
            TerminalFindModel current = model;
            if (current == null) return;
            if (current.mode() == TerminalFindModel.Mode.TYPING) return;
            settle(current.command(delta < 0 ? 'h' : 'l', false));
        }

        @Override
        public boolean onKeyCode(int keyCode) {
            return handleKeyCode(keyCode);
        }
    }

    private TerminalFindModel.Result backspace() {
        TerminalFindModel current = model;
        return current == null ? TerminalFindModel.Result.IGNORED : current.backspace();
    }

    private TerminalFindModel.Result commit() {
        TerminalFindModel current = model;
        return current == null ? TerminalFindModel.Result.IGNORED : current.commitQuery();
    }

    private TerminalFindModel.Result escape() {
        TerminalFindModel current = model;
        return current == null ? TerminalFindModel.Result.CLOSED : current.escape();
    }

    /**
     * Named keys, which every channel shares. Arrows walk matches while the query is being typed —
     * n and N are still characters there — and move the copy-mode cursor once it is committed.
     */
    private boolean handleKeyCode(int keyCode) {
        TerminalFindModel current = model;
        if (current == null) return false;
        boolean typing = current.mode() == TerminalFindModel.Mode.TYPING;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                settle(typing ? current.step(-1) : current.command('k', false));
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                settle(typing ? current.step(1) : current.command('j', false));
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                settle(typing ? current.step(-1) : current.command('h', false));
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                settle(typing ? current.step(1) : current.command('l', false));
                return true;
            case KeyEvent.KEYCODE_DEL:
                settle(backspace());
                return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                settle(typing ? current.commitQuery() : current.yank());
                return true;
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BACK:
                settle(escape());
                return true;
            default:
                return false;
        }
    }
}
