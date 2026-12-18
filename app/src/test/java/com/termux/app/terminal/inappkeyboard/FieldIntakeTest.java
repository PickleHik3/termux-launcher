package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.ClipboardText;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import juloo.keyboard2.KeyValue;

/** Every launcher text field takes its keys here: the three routes, reduced to one set of edits. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class FieldIntakeTest {

    private static final int CTRL = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
    private static final int SHIFT = KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;

    @Test
    public void nothingIsClaimedWhileInactive() {
        Recorder field = new Recorder();
        FieldIntake intake = field.intake();
        assertFalse(intake.interceptKeyValue(KeyValue.makeCharKey('a'), false, false, false));
        assertFalse(intake.handleKeyDown(KeyEvent.KEYCODE_A, down(KeyEvent.KEYCODE_A, 0)));
        assertFalse(intake.handleCodePoint('a', false));
        assertTrue(field.edits.isEmpty());
    }

    @Test
    public void inAppKeysReduceToEdits() {
        Recorder field = new Recorder().active();
        FieldIntake intake = field.intake();
        assertTrue(intake.interceptKeyValue(KeyValue.makeCharKey('a'), false, false, false));
        assertTrue(intake.interceptKeyValue(KeyValue.makeStringKey("bc"), false, false, false));
        assertTrue(intake.interceptKeyValue(KeyValue.getKeyByName("space"), false, false, false));
        assertTrue(intake.interceptKeyValue(KeyValue.getKeyByName("backspace"), false, false, false));
        assertTrue(intake.interceptKeyValue(KeyValue.getKeyByName("action"), false, false, false));
        assertTrue(intake.interceptKeyValue(
            KeyValue.sliderKey(KeyValue.Slider.Cursor_left, 3), false, false, false));
        assertTrue(intake.interceptKeyValue(
            KeyValue.sliderKey(KeyValue.Slider.Cursor_right, 0), false, false, false));
        assertTrue(intake.interceptKeyValue(
            KeyValue.sliderKey(KeyValue.Slider.Cursor_up, 1), false, false, false));
        assertTrue(intake.interceptKeyValue(
            KeyValue.keyeventKey("home", KeyEvent.KEYCODE_MOVE_HOME, 0), false, false, false));
        // A value the field has no use for is still swallowed rather than typed into the shell.
        assertTrue(intake.interceptKeyValue(
            KeyValue.makeInternalModifier(KeyValue.Modifier.FN), false, false, false));
        // A chord no editing shortcut maps is swallowed, not handed on as text.
        assertTrue(intake.interceptKeyValue(KeyValue.makeCharKey('q'), true, false, false));
        assertEquals(List.of("text a", "text bc", "text  ", "backspace", "commit",
            "cursor -3", "cursor 1", "line -1", "key " + KeyEvent.KEYCODE_MOVE_HOME), field.edits);
    }

    @Test
    public void hardwareKeysTypeAndActOnTheField() {
        Recorder field = new Recorder().active();
        FieldIntake intake = field.intake();
        assertTrue(intake.handleKeyDown(KeyEvent.KEYCODE_V, down(KeyEvent.KEYCODE_V, SHIFT)));
        assertTrue(intake.handleKeyDown(KeyEvent.KEYCODE_DEL, down(KeyEvent.KEYCODE_DEL, 0)));
        assertTrue(intake.handleKeyDown(KeyEvent.KEYCODE_ENTER, down(KeyEvent.KEYCODE_ENTER, 0)));
        // Key-ups are claimed without becoming edits.
        assertTrue(intake.handleKeyDown(KeyEvent.KEYCODE_A,
            new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A)));
        assertEquals(List.of("text V", "key " + KeyEvent.KEYCODE_DEL,
            "key " + KeyEvent.KEYCODE_ENTER), field.edits);
    }

    /** Ctrl+A, C, X, V and Z do the same whichever keyboard struck them. */
    @Test
    public void everyRoutesChordsEditTheField() {
        Recorder inApp = new Recorder().active().holding("draft");
        inApp.intake().interceptKeyValue(KeyValue.makeCharKey('c'), true, false, false);
        assertEquals("draft", inApp.clipboard);

        Recorder hardware = new Recorder().active().holding("draft");
        hardware.clipboard = "pasted";
        assertTrue(hardware.intake().handleKeyDown(KeyEvent.KEYCODE_V,
            down(KeyEvent.KEYCODE_V, CTRL)));
        assertEquals("draftpasted", hardware.text);

        Recorder ime = new Recorder().active().holding("draft");
        assertTrue(ime.intake().handleCodePoint('x', true));
        assertEquals("draft", ime.clipboard);
        assertEquals("", ime.text);

        Recorder undo = new Recorder().active().holding("draft");
        undo.intake().handleKeyDown(KeyEvent.KEYCODE_A, down(KeyEvent.KEYCODE_A, 0));
        assertEquals("drafta", undo.text);
        undo.intake().handleKeyDown(KeyEvent.KEYCODE_Z, down(KeyEvent.KEYCODE_Z, CTRL));
        assertEquals("draft", undo.text);
        assertTrue(undo.edits.contains("text a"));
    }

    /** Select all, then a hardware Delete, empties the field as the in-app keyboard's does. */
    @Test
    public void selectAllCoversHardwareKeys() {
        Recorder field = new Recorder().active().holding("draft");
        field.intake().handleKeyDown(KeyEvent.KEYCODE_A, down(KeyEvent.KEYCODE_A, CTRL));
        field.intake().handleKeyDown(KeyEvent.KEYCODE_DEL, down(KeyEvent.KEYCODE_DEL, 0));
        assertEquals("", field.text);
        assertFalse("the delete was spent on the selection", field.edits.contains(
            "key " + KeyEvent.KEYCODE_DEL));
    }

    @Test
    public void aChordTheFieldOwnsReachesItFromEveryRoute() {
        Recorder field = new Recorder().active().holding("draft");
        field.ownedChord = "v";
        field.clipboard = "never pasted";
        field.intake().interceptKeyValue(KeyValue.makeCharKey('v'), true, false, false);
        field.intake().handleKeyDown(KeyEvent.KEYCODE_V, down(KeyEvent.KEYCODE_V, CTRL));
        field.intake().handleCodePoint('v', true);
        assertEquals(List.of("text v ctrl", "text v ctrl", "text v ctrl"), field.edits);
        assertEquals("draft", field.text);
    }

    @Test
    public void systemKeyboardTextReducesToTheSameEdits() {
        Recorder field = new Recorder().active();
        FieldIntake intake = field.intake();
        assertTrue(intake.handleCodePoint('a', false));
        assertTrue(intake.handleCodePoint(0x1F600, false));
        assertTrue(intake.handleCodePoint('\b', false));
        assertTrue(intake.handleCodePoint(127, false));
        assertTrue(intake.handleCodePoint('\n', false));
        assertTrue(intake.handleCodePoint(27, false));
        // A control character no route means anything by is still swallowed.
        assertTrue(intake.handleCodePoint(3, false));
        assertEquals(List.of("text a", "text \uD83D\uDE00", "backspace", "backspace", "commit",
            "key " + KeyEvent.KEYCODE_ESCAPE), field.edits);
    }

    @Test
    public void pasteInsertsTheClipboardTextSanitizedToOneLine() {
        Recorder field = new Recorder().active().holding("");
        field.clipboard = "line one\r\nline two";
        assertTrue(field.intake().interceptKeyValue(
            KeyValue.getKeyByName("paste"), false, false, false));
        assertEquals("line one line two", field.text);
    }

    /** A field that shows no text to the edit keys: they do nothing, and are still swallowed. */
    @Test
    public void editKeysWithoutAFieldAreSwallowedWithoutEffect() {
        Recorder field = new Recorder().active();
        field.clipboard = "should never be read";
        FieldIntake intake = field.intake();
        for (String key : new String[]{"copy", "cut", "paste", "selectAll", "undo", "redo"})
            assertTrue(intake.interceptKeyValue(KeyValue.getKeyByName(key), false, false, false));
        assertTrue(field.edits.isEmpty());
    }

    private static KeyEvent down(int keyCode, int metaState) {
        return new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, 0, metaState);
    }

    /** A field that records its edits; with {@link #holding} it also shows its text to edits. */
    private static final class Recorder implements FieldIntake.Editor {
        boolean active;
        @Nullable String text;
        @Nullable String clipboard;
        @Nullable String ownedChord;
        final List<String> edits = new ArrayList<>();
        @Nullable private FieldIntake intake;

        Recorder active() { active = true; return this; }
        Recorder holding(@NonNull String value) { text = value; return this; }

        FieldIntake intake() {
            if (intake == null) intake = new FieldIntake(this, new ClipboardText() {
                @Nullable @Override public String read() { return clipboard; }
                @Override public void write(@NonNull String value) { clipboard = value; }
            });
            return intake;
        }

        @Override public boolean isActive() { return active; }

        @Nullable
        @Override
        public FieldEditor.Field editableField() {
            if (text == null) return null;
            return new FieldEditor.Field() {
                @Nullable @Override public String fieldText() { return text; }
                @Override public void replaceFieldText(@NonNull String value) { text = value; }
                @Override public void insertFieldText(@NonNull String value) { text += value; }
            };
        }

        @Override
        public boolean ownsChord(@NonNull String chord, boolean ctrl, boolean alt) {
            return chord.equals(ownedChord);
        }

        @Override public void onText(@NonNull String value, boolean ctrl, boolean alt) {
            edits.add("text " + value + (ctrl ? " ctrl" : "") + (alt ? " alt" : ""));
            if (text != null && !ctrl && !alt) text += value;
        }

        @Override public void onBackspace() { edits.add("backspace"); }
        @Override public void onCommit() { edits.add("commit"); }
        @Override public void onCursor(int delta) { edits.add("cursor " + delta); }
        @Override public void onLine(int delta) { edits.add("line " + delta); }

        @Override public boolean onKeyCode(int keyCode) {
            edits.add("key " + keyCode);
            return true;
        }
    }
}
