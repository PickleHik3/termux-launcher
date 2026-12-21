package com.termux.app.launcher.folder;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.terminal.ClipboardText;
import com.termux.app.terminal.inappkeyboard.FieldEditor;
import com.termux.app.terminal.inappkeyboard.FieldIntake;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;

import juloo.keyboard2.KeyValue;

/**
 * A folder's rename, typed through its {@link FieldIntake}. The host installs and restores the
 * interceptor.
 */
public final class FolderRenameController implements TerminalKeyEventHandler.KeyValueInterceptor {
    public interface Host {
        @NonNull LauncherConfigRepository.MutationResult commit(long revision,
                                                                 @NonNull String folderId,
                                                                 @NonNull String title);
        void onDraftChanged(@NonNull FolderRenameModel model);
        /** Called exactly once for commit, cancel, dismiss, pause, deletion and stale rejection. */
        void onRenameEnded(boolean committed);
    }

    @Nullable private Host host;
    @Nullable private FolderRenameModel model;
    @Nullable private String folderId;
    private long revision;
    private boolean active;

    public FolderRenameController() {
        this(() -> null);
    }

    public FolderRenameController(@NonNull ClipboardText clipboardSource) {
        this.keys = new FieldIntake(new Keys(), clipboardSource);
    }

    @NonNull private final FieldIntake keys;

    /** The draft, as the in-app keyboard's editing keys see it. */
    private final FieldEditor.Field field = new FieldEditor.Field() {
        @Nullable @Override public String fieldText() { return model == null ? null : model.text(); }

        @Override public void replaceFieldText(@NonNull String text) {
            if (model == null) return;
            model.replaceAll(text);
            changed();
        }

        @Override public void insertFieldText(@NonNull String text) { insert(text); }
    };

    public boolean begin(long revision, @NonNull String folderId, @NonNull String title,
                         @NonNull Host host) {
        if (active) cancel();
        this.revision = revision;
        this.folderId = folderId;
        this.host = host;
        this.model = new FolderRenameModel(title);
        active = true;
        keys.reset();
        host.onDraftChanged(model);
        return true;
    }

    public boolean isActive() { return active; }
    @Nullable public FolderRenameModel model() { return model; }

    public void cancel() { finish(false); }
    public void onPopupDismissed() { finish(false); }
    public void onActivityPaused() { finish(false); }
    public void onFolderDeleted(@NonNull String id) {
        if (active && id.equals(folderId)) finish(false);
    }

    public void commit() {
        if (!active || host == null || model == null || folderId == null) return;
        Host current = host;
        LauncherConfigRepository.MutationResult result = current.commit(revision, folderId,
            model.committedTitle());
        // Stale and missing are terminal outcomes too: the interceptor must never leak.
        finish(result == LauncherConfigRepository.MutationResult.APPLIED
            || result == LauncherConfigRepository.MutationResult.NO_OP);
    }

    private void finish(boolean committed) {
        if (!active) return;
        Host current = host;
        active = false;
        host = null;
        model = null;
        folderId = null;
        revision = 0L;
        if (current != null) current.onRenameEnded(committed);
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
    private void changed() { if (host != null && model != null) host.onDraftChanged(model); }
}
