package com.termux.app.terminal.inappkeyboard;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.ClipboardText;

import juloo.keyboard2.KeyValue;

/**
 * The one place a launcher text field takes keys: the drawer search, the command palette, find,
 * the inline and folder renames, the dictation editor and the sheets' fields. These fields have no
 * focus and no {@code InputConnection}, so typing reaches them by three routes, and a field that
 * wires fewer looks dead on somebody's keyboard:
 *
 * <ul>
 *   <li>the in-app keyboard, as resolved key values ({@link #interceptKeyValue});
 *   <li>hardware and external keyboards, as key events ({@link #handleKeyDown});
 *   <li>system IMEs, as committed text ({@link #handleCodePoint}); those send no key events at all
 *       for ordinary characters.
 * </ul>
 *
 * <p>All three are reduced to the same few edits on the field's {@link Editor}, by one rule:
 * {@link FieldKeys}. The edit keys and the Ctrl chords (A, C, X, V, Z, Y) act on the field's text
 * whichever keyboard struck them ({@link FieldEditor}); a chord the field claims for itself
 * ({@link Editor#ownsChord}) goes to it first. The keyboard's own keys (layout switches, hide, …)
 * never get here: {@link TerminalKeyEventHandler} hands them to the keyboard first.
 *
 * <p>Everything is swallowed while the field is active, strokes it ignores included: a key that
 * fell through would type into the terminal behind it.
 */
public final class FieldIntake implements TerminalKeyEventHandler.KeyValueInterceptor {

    /** What a field does with the edits its keys reduce to. */
    public interface Editor {

        /** Whether the field has the keys now; nothing is claimed while it does not. */
        boolean isActive();

        /**
         * The text the edit keys and chords act on (copy, cut, paste, select all, undo, redo), or
         * null when they do nothing.
         */
        @Nullable
        default FieldEditor.Field editableField() {
            return null;
        }

        /**
         * A Ctrl or Alt chord this field gives a meaning of its own, ahead of the editing chords.
         * {@code text} is the key it was struck on.
         */
        default boolean ownsChord(@NonNull String text, boolean ctrl, boolean alt) {
            return false;
        }

        /**
         * Text to type at the caret. {@code ctrl} and {@code alt} are only ever set for a chord
         * {@link #ownsChord} claimed.
         */
        void onText(@NonNull String text, boolean ctrl, boolean alt);

        void onBackspace();

        /** Enter or the action key. */
        void onCommit();

        /** A horizontal cursor swipe: negative for left, positive for right. */
        void onCursor(int delta);

        /** A vertical cursor swipe: negative for up, positive for down. Nothing by default. */
        default void onLine(int delta) {}

        /**
         * A named key (arrows, Delete, Enter, Esc, Back, …), from whichever route. Esc committed by
         * a system IME comes here as {@link KeyEvent#KEYCODE_ESCAPE}.
         *
         * @return true when the field claimed it
         */
        boolean onKeyCode(int keyCode);
    }

    @NonNull private final Editor mEditor;
    @NonNull private final FieldEditor mFieldEditor;

    public FieldIntake(@NonNull Editor editor, @NonNull ClipboardText clipboard) {
        mEditor = editor;
        mFieldEditor = new FieldEditor(clipboard);
    }

    public boolean isActive() {
        return mEditor.isActive();
    }

    /** A new edit begins (a rename, a find, the palette opening): undo history and select all go. */
    public void reset() {
        mFieldEditor.reset();
    }

    @Override
    public boolean interceptKeyValue(@NonNull KeyValue value, boolean ctrl, boolean alt,
                                     boolean shift) {
        if (!mEditor.isActive()) return false;
        take(value, ctrl, alt, shift);
        return true;
    }

    /**
     * A hardware or external-keyboard stroke. Characters and chords take the in-app keyboard's
     * route, so a chord edits and select all covers them; named keys go to the field.
     *
     * @return true when the field claimed the stroke
     */
    public boolean handleKeyDown(int keyCode, @NonNull KeyEvent event) {
        if (!mEditor.isActive()) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        // Ctrl and Alt are reported beside the character rather than folded into it, so a chord
        // like Ctrl+V still names the letter it was struck on.
        int unicode = event.getUnicodeChar(event.getMetaState()
            & ~(KeyEvent.META_CTRL_MASK | KeyEvent.META_ALT_MASK | KeyEvent.META_META_MASK));
        // Meta+letter is a system or app shortcut (Cmd+V on a Mac layout), never text or a field
        // edit: spent, not typed.
        if (unicode >= ' ' && event.isMetaPressed()) return true;
        KeyValue value = unicode >= ' '
            ? textValue(unicode)
            : KeyValue.keyeventKey("", keyCode, 0);
        take(value, event.isCtrlPressed(), event.isAltPressed(), event.isShiftPressed());
        return true;
    }

    /**
     * Text committed by a system IME. {@code ctrlDown} is a latched or held Ctrl; the code point
     * is the character it was struck on, not yet a control character.
     *
     * @return true when the field claimed the code point
     */
    public boolean handleCodePoint(int codePoint, boolean ctrlDown) {
        if (!mEditor.isActive()) return false;
        if (codePoint == '\r' || codePoint == '\n') {
            // The AOSP keyboard and its descendants send Enter as text, not as KEYCODE_ENTER.
            take(KeyValue.getKeyByName("action"), false, false, false);
        } else if (codePoint == '\b' || codePoint == 127) {
            // Most IMEs delete through deleteSurroundingText, which arrives as KEYCODE_DEL; a few
            // commit the character instead.
            take(KeyValue.getKeyByName("backspace"), false, false, false);
        } else if (codePoint == 27) {
            mEditor.onKeyCode(KeyEvent.KEYCODE_ESCAPE);
        } else if (codePoint >= ' ') {
            take(textValue(codePoint), ctrlDown, false, false);
        }
        return true;
    }

    /** One value, by the field rule: the field's own chords, then the edits, then content. */
    private void take(@NonNull KeyValue value, boolean ctrl, boolean alt, boolean shift) {
        if (FieldKeys.classify(value, ctrl, alt) == FieldKeys.Kind.CHORD) {
            String text = FieldKeys.chordText(value);
            if (mEditor.ownsChord(text, ctrl, alt)) {
                mEditor.onText(text, ctrl, alt);
                return;
            }
        }
        if (mFieldEditor.handle(mEditor.editableField(), value, ctrl, alt, shift)) return;
        switch (value.getKind()) {
            case Char:
                mEditor.onText(String.valueOf(value.getChar()), false, false);
                break;
            case String:
                mEditor.onText(value.getString(), false, false);
                break;
            case Editing:
                switch (value.getEditing()) {
                    case SPACE_BAR: mEditor.onText(" ", false, false); break;
                    case BACKSPACE: mEditor.onBackspace(); break;
                    default: break;
                }
                break;
            case Keyevent:
                mEditor.onKeyCode(value.getKeyevent());
                break;
            case Event:
                if (value.getEvent() == KeyValue.Event.ACTION) mEditor.onCommit();
                break;
            case Slider: {
                int steps = Math.max(1, value.getSliderRepeat());
                switch (value.getSlider()) {
                    case Cursor_left: mEditor.onCursor(-steps); break;
                    case Cursor_right: mEditor.onCursor(steps); break;
                    case Cursor_up: mEditor.onLine(-steps); break;
                    case Cursor_down: mEditor.onLine(steps); break;
                    default: break;
                }
                break;
            }
            default:
                break;
        }
    }

    @NonNull
    private static KeyValue textValue(int codePoint) {
        return Character.isBmpCodePoint(codePoint)
            ? KeyValue.makeCharKey((char) codePoint)
            : KeyValue.makeStringKey(new String(Character.toChars(codePoint)));
    }
}
