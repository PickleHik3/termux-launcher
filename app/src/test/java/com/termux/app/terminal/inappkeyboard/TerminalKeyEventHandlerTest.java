package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.InputDevice;
import android.view.KeyEvent;

import com.termux.view.TerminalView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

import juloo.keyboard2.KeyModifier;
import juloo.keyboard2.KeyValue;
import juloo.keyboard2.Pointers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalKeyEventHandlerTest {

    private FakeTerminalSink mTerminal;
    private FakeHostActions mHost;
    private TerminalKeyEventHandler mHandler;

    @Before
    public void setUp() {
        mTerminal = new FakeTerminalSink();
        mHost = new FakeHostActions();
        mHandler = new TerminalKeyEventHandler(mTerminal, mHost, new Handler(Looper.getMainLooper()));
    }

    /** Night 2026-12-04 (L575): a letter on Home, where no session takes it, reaches the overlays. */
    @Test
    public void aLetterWithNoSessionToTakeItIsOfferedToTheOverlaysFirst() {
        mTerminal.reaches = false;
        mHost.overlayTakes = true;
        mHandler.key_up(KeyValue.makeCharKey('a'), Pointers.Modifiers.EMPTY);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Collections.singletonList((int) 'a'), mHost.overlayCodePoints);
        assertTrue("nothing lands in a terminal", mTerminal.codePoints.isEmpty());
        // Declined, it goes on as before; with a session the view offers it itself.
        mHost.overlayTakes = false;
        mHandler.key_up(KeyValue.makeCharKey('b'), Pointers.Modifiers.EMPTY);
        assertEquals(Collections.singletonList((int) 'b'), mTerminal.codePoints);
        mTerminal.reaches = true;
        mHost.overlayCodePoints.clear();
        mHost.overlayTakes = true;
        mHandler.key_up(KeyValue.makeCharKey('c'), Pointers.Modifiers.EMPTY);
        assertTrue(mHost.overlayCodePoints.isEmpty());
        assertTrue(mTerminal.codePoints.contains((int) 'c'));
    }

    @Test
    public void dispatchesEveryKind() {
        EnumSet<KeyValue.Kind> dispatched = EnumSet.noneOf(KeyValue.Kind.class);
        for (KeyValue.Kind kind : KeyValue.Kind.values()) {
            KeyValue value = valueForKind(kind);
            mHandler.key_up(value, Pointers.Modifiers.EMPTY);
            dispatched.add(kind);
        }
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(EnumSet.allOf(KeyValue.Kind.class), dispatched);
        assertTrue(mTerminal.codePoints.contains((int) 'x'));
        assertTrue(mTerminal.writes.contains("text"));
        assertTrue(mTerminal.keyCodes.contains(KeyEvent.KEYCODE_TAB));
        assertEquals(1, mHost.settings);
        assertTrue(mHost.composeStates.contains(true));
        assertTrue(mHost.composeStates.contains(false));
        assertEquals(Collections.singletonList("app.command_palette"), mHost.launcherTools);
    }

    @Test
    public void charUsesOnlyCtrlAndAltWhileKeyeventPreservesAllMetaState() {
        Pointers.Modifiers modifiers = mods(KeyValue.Modifier.CTRL, KeyValue.Modifier.ALT,
            KeyValue.Modifier.SHIFT, KeyValue.Modifier.META);

        // Ctrl alone is still terminal input, so the code-point path keeps its two-flag contract.
        mHandler.key_up(KeyValue.makeCharKey('a'), mods(KeyValue.Modifier.CTRL,
            KeyValue.Modifier.SHIFT, KeyValue.Modifier.META));
        CodePointCall charCall = mTerminal.codePointCalls.get(0);
        assertEquals(TerminalView.KEY_EVENT_SOURCE_VIRTUAL_KEYBOARD, charCall.eventSource);
        assertTrue(charCall.ctrl);
        assertFalse(charCall.alt);

        mHandler.key_up(KeyValue.keyeventKey("tab", KeyEvent.KEYCODE_TAB, 0), modifiers);
        KeyCall keyCall = mTerminal.keyCalls.get(0);
        assertEquals(KeyEvent.ACTION_DOWN, keyCall.down.getAction());
        assertEquals(KeyEvent.ACTION_UP, keyCall.up.getAction());
        assertTrue(keyCall.down.isCtrlPressed());
        assertTrue(keyCall.down.isAltPressed());
        assertTrue(keyCall.down.isShiftPressed());
        assertTrue(keyCall.down.isMetaPressed());
        assertTrue(keyCall.down.isFromSource(InputDevice.SOURCE_KEYBOARD));
        assertEquals(android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, keyCall.down.getDeviceId());
    }

    @Test
    public void aCharUnderLatchedCtrlAltBecomesAKeyEventForTheBindingResolver() {
        // The hint overlay lights these caps in their action's colour, so pressing one has to reach
        // the same resolver a hardware Ctrl+Alt+R does instead of writing bytes to the shell.
        Pointers.Modifiers modifiers = mods(KeyValue.Modifier.CTRL, KeyValue.Modifier.ALT,
            KeyValue.Modifier.SHIFT);

        mHandler.key_up(KeyValue.makeCharKey('R'), modifiers);

        assertTrue(mTerminal.codePointCalls.isEmpty());
        KeyCall keyCall = mTerminal.keyCalls.get(0);
        assertEquals(KeyEvent.KEYCODE_R, keyCall.down.getKeyCode());
        assertTrue(keyCall.down.isCtrlPressed());
        assertTrue(keyCall.down.isAltPressed());
        assertTrue(keyCall.down.isShiftPressed());
    }

    @Test
    public void aCharWithNoKeyCodeUnderCtrlAltStillReachesTheShell() {
        // Nothing binds a character the key-code table cannot name, so it must not be swallowed.
        mHandler.key_up(KeyValue.makeCharKey('é'),
            mods(KeyValue.Modifier.CTRL, KeyValue.Modifier.ALT));

        assertTrue(mTerminal.keyCalls.isEmpty());
        assertEquals((int) 'é', mTerminal.codePointCalls.get(0).codePoint);
    }

    @Test
    public void metaCharIsNotTreatedAsAlt() {
        mHandler.key_up(KeyValue.makeCharKey('m'), mods(KeyValue.Modifier.META));

        assertFalse(mTerminal.codePointCalls.get(0).alt);
    }

    @Test
    public void stringWritesOnceWithoutTerminalModifiers() {
        mHandler.key_up(KeyValue.makeStringKey("A\ud83d\ude00z"), Pointers.Modifiers.EMPTY);

        assertEquals(Arrays.asList("A\ud83d\ude00z"), mTerminal.writes);
        assertTrue(mTerminal.codePointCalls.isEmpty());
    }

    @Test
    public void stringWithCtrlIteratesUnicodeCodePointsIncludingAstralCharacters() {
        mHandler.key_up(KeyValue.makeStringKey("A\ud83d\ude00z"),
            mods(KeyValue.Modifier.CTRL, KeyValue.Modifier.ALT));

        assertEquals(Arrays.asList((int) 'A', 0x1F600, (int) 'z'), mTerminal.codePoints);
        for (CodePointCall call : mTerminal.codePointCalls) {
            assertTrue(call.ctrl);
            assertTrue(call.alt);
        }
        assertTrue(mTerminal.writes.isEmpty());
    }

    @Test
    public void modsChangedIsSnapshotOnlyAndDrivesImmediateSlider() {
        mHandler.mods_changed(mods(KeyValue.Modifier.CTRL, KeyValue.Modifier.META));
        assertTrue(mTerminal.keyCalls.isEmpty());

        mHandler.key_down(KeyValue.sliderKey(KeyValue.Slider.Cursor_left, 1), false);

        assertEquals(Arrays.asList(KeyEvent.KEYCODE_DPAD_LEFT), mTerminal.keyCodes);
        assertTrue(mTerminal.keyCalls.get(0).down.isCtrlPressed());
        assertTrue(mTerminal.keyCalls.get(0).down.isMetaPressed());
    }

    @Test
    public void compositionModifierPlaceholderAndStateKindsEmitNoTerminalOutput() {
        mHandler.key_up(KeyValue.makeHangulInitial("hangul", 0), Pointers.Modifiers.EMPTY);
        mHandler.key_up(KeyValue.makeHangulMedial(44032, 0), Pointers.Modifiers.EMPTY);
        mHandler.key_up(KeyValue.makeInternalModifier(KeyValue.Modifier.FN), Pointers.Modifiers.EMPTY);
        mHandler.key_up(new KeyValue("removed", KeyValue.Kind.Placeholder,
            KeyValue.Placeholder.REMOVED.ordinal(), 0), Pointers.Modifiers.EMPTY);
        mHandler.key_up(new KeyValue("stateful", KeyValue.Kind.Stateful, 0, 0),
            Pointers.Modifiers.EMPTY);

        assertTrue(mTerminal.codePointCalls.isEmpty());
        assertTrue(mTerminal.keyCalls.isEmpty());
        assertTrue(mTerminal.writes.isEmpty());
    }

    @Test
    public void editingMappingIsExhaustive() {
        EnumSet<KeyValue.Editing> covered = EnumSet.noneOf(KeyValue.Editing.class);
        mTerminal.selecting = true;
        for (KeyValue.Editing editing : KeyValue.Editing.values()) {
            int copies = mHost.copies;
            int pastes = mHost.pastes;
            int clipboardPastes = mHost.clipboardPastes;
            int keys = mTerminal.keyCalls.size();
            int codePoints = mTerminal.codePointCalls.size();
            int logs = mHost.logs.size();
            boolean selectionWasStopped = mTerminal.selectionStops > 0;

            mHandler.key_up(editing(editing), Pointers.Modifiers.EMPTY);
            covered.add(editing);

            switch (editing) {
                case COPY:
                    assertEquals(copies + 1, mHost.copies);
                    break;
                case PASTE:
                    assertEquals(pastes + 1, mHost.pastes);
                    assertEquals(clipboardPastes, mHost.clipboardPastes);
                    break;
                case PASTE_PLAIN:
                    // Plain paste is always the clipboard, never a screenshot the keyboard offers.
                    assertEquals(clipboardPastes + 1, mHost.clipboardPastes);
                    assertEquals(pastes, mHost.pastes);
                    break;
                case CUT:
                    assertEquals(1, mHost.cuts);
                    assertEquals(codePoints + 1, mTerminal.codePointCalls.size());
                    assertEquals((int) 'u', last(mTerminal.codePointCalls).codePoint);
                    assertTrue(last(mTerminal.codePointCalls).ctrl);
                    break;
                case SELECT_ALL:
                    assertEquals(1, mHost.selectAlls);
                    break;
                case UNDO:
                    assertEquals(codePoints + 1, mTerminal.codePointCalls.size());
                    assertEquals((int) '_', last(mTerminal.codePointCalls).codePoint);
                    assertTrue(last(mTerminal.codePointCalls).ctrl);
                    break;
                case REDO:
                case REPLACE:
                case SHARE:
                case ASSIST:
                case AUTOFILL:
                    assertEquals(logs + 1, mHost.logs.size());
                    break;
                case DELETE_WORD:
                    assertEquals(keys + 1, mTerminal.keyCalls.size());
                    assertEquals(KeyEvent.KEYCODE_DEL, last(mTerminal.keyCalls).keyCode);
                    assertTrue(last(mTerminal.keyCalls).down.isCtrlPressed());
                    break;
                case FORWARD_DELETE_WORD:
                    assertEquals(keys + 1, mTerminal.keyCalls.size());
                    assertEquals(KeyEvent.KEYCODE_FORWARD_DEL, last(mTerminal.keyCalls).keyCode);
                    assertTrue(last(mTerminal.keyCalls).down.isCtrlPressed());
                    break;
                case SELECTION_CANCEL:
                    assertFalse(selectionWasStopped);
                    assertEquals(1, mTerminal.selectionStops);
                    break;
                case SPACE_BAR:
                    assertEquals(codePoints + 1, mTerminal.codePointCalls.size());
                    assertEquals((int) ' ', (int) last(mTerminal.codePoints));
                    break;
                case BACKSPACE:
                    assertEquals(keys + 1, mTerminal.keyCalls.size());
                    assertEquals(KeyEvent.KEYCODE_DEL, last(mTerminal.keyCalls).keyCode);
                    break;
            }
        }
        assertEquals(EnumSet.allOf(KeyValue.Editing.class), covered);
    }

    @Test
    public void selectionCancelDoesNothingWhenSelectionIsInactive() {
        mHandler.key_up(editing(KeyValue.Editing.SELECTION_CANCEL), Pointers.Modifiers.EMPTY);

        assertEquals(0, mTerminal.selectionStops);
    }

    @Test
    public void eventMappingIsExhaustive() {
        EnumSet<KeyValue.Event> covered = EnumSet.noneOf(KeyValue.Event.class);
        for (KeyValue.Event event : KeyValue.Event.values()) {
            int hostActions = mHost.totalActions();
            int keys = mTerminal.keyCalls.size();
            int logs = mHost.logs.size();
            mHandler.key_up(event(event), Pointers.Modifiers.EMPTY);
            covered.add(event);

            switch (event) {
                case CONFIG:
                case SWITCH_TEXT:
                case SWITCH_NUMERIC:
                case CHANGE_METHOD_PICKER:
                case CHANGE_METHOD_PREV:
                case CHANGE_METHOD_NEXT:
                case SWITCH_FORWARD:
                case SWITCH_BACKWARD:
                case SWITCH_GREEKMATH:
                case CAPS_LOCK:
                case HIDE_SELF:
                    assertEquals(hostActions + 1, mHost.totalActions());
                    break;
                case SWITCH_EMOJI:
                case SWITCH_BACK_EMOJI:
                    assertEquals(logs + 1, mHost.logs.size());
                    break;
                case SWITCH_CLIPBOARD:
                case SWITCH_BACK_CLIPBOARD:
                    // The clipboard key is the launcher's own panel now, not a stripped pane.
                    assertEquals(logs, mHost.logs.size());
                    assertEquals(hostActions + 1, mHost.totalActions());
                    break;
                case SWITCH_VOICE_TYPING:
                case SWITCH_VOICE_TYPING_CHOOSER:
                    assertEquals(hostActions + 1, mHost.totalActions());
                    break;
                case ACTION:
                    assertEquals(keys + 1, mTerminal.keyCalls.size());
                    assertEquals(KeyEvent.KEYCODE_ENTER, last(mTerminal.keyCalls).keyCode);
                    break;
            }
        }
        assertEquals(EnumSet.allOf(KeyValue.Event.class), covered);
    }

    @Test
    public void sliderDirectionsRepeatsAndSelectionReductionAreMapped() {
        int[] expected = {
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
        };
        int offset = 0;
        for (KeyValue.Slider slider : KeyValue.Slider.values()) {
            mHandler.key_up(KeyValue.sliderKey(slider, 3), Pointers.Modifiers.EMPTY);
            assertEquals(offset + 3, mTerminal.keyCodes.size());
            for (int i = offset; i < offset + 3; i++)
                assertEquals(expected[slider.ordinal()], (int) mTerminal.keyCodes.get(i));
            offset += 3;
        }
        assertEquals(1, countContaining(mHost.logs, "Selection slider"));

        mHandler.key_up(KeyValue.sliderKey(KeyValue.Slider.Cursor_left, -2),
            Pointers.Modifiers.EMPTY);
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, (int) mTerminal.keyCodes.get(offset));
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, (int) mTerminal.keyCodes.get(offset + 1));
    }

    @Test
    public void macroUsesMainHandlerAndDelaysAfterOrderedActions() {
        KeyValue macro = KeyValue.makeMacro("M", new KeyValue[] {
            KeyValue.keyeventKey("tab", KeyEvent.KEYCODE_TAB, 0),
            KeyValue.makeCharKey('x'),
        }, 0);

        mHandler.key_up(macro, Pointers.Modifiers.EMPTY);
        assertTrue(mTerminal.keyCalls.isEmpty());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Arrays.asList(KeyEvent.KEYCODE_TAB), mTerminal.keyCodes);
        assertTrue(mTerminal.codePoints.isEmpty());

        shadowOf(Looper.getMainLooper()).idleFor(
            TerminalKeyEventHandler.MACRO_DELAY_MS - 1, TimeUnit.MILLISECONDS);
        assertTrue(mTerminal.codePoints.isEmpty());
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.MILLISECONDS);
        assertEquals(Arrays.asList((int) 'x'), mTerminal.codePoints);
    }

    @Test
    public void macroAlsoDelaysAfterEditingActions() {
        KeyValue macro = KeyValue.makeMacro("M", new KeyValue[] {
            editing(KeyValue.Editing.PASTE),
            KeyValue.makeCharKey('x'),
        }, 0);

        mHandler.key_up(macro, Pointers.Modifiers.EMPTY);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, mHost.pastes);
        assertTrue(mTerminal.codePoints.isEmpty());

        shadowOf(Looper.getMainLooper()).idleFor(
            TerminalKeyEventHandler.MACRO_DELAY_MS, TimeUnit.MILLISECONDS);
        assertEquals(Arrays.asList((int) 'x'), mTerminal.codePoints);
    }

    @Test
    public void macroSliderDispatchesOnce() {
        KeyValue macro = KeyValue.makeMacro("slider", new KeyValue[] {
            KeyValue.sliderKey(KeyValue.Slider.Cursor_left, 1),
        }, 0);

        mHandler.key_up(macro, Pointers.Modifiers.EMPTY);
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(Arrays.asList(KeyEvent.KEYCODE_DPAD_LEFT), mTerminal.keyCodes);
    }

    @Test
    public void macroAppliesLocalModifiersWithoutReapplyingOutsideModifiers() {
        KeyValue macro = KeyValue.makeMacro("M", new KeyValue[] {
            KeyValue.getKeyByName("ctrl"),
            KeyValue.makeCharKey('a'),
            KeyValue.makeCharKey('b'),
        }, 0);

        mHandler.key_up(macro, mods(KeyValue.Modifier.ALT));
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(KeyEvent.KEYCODE_A, mTerminal.keyCalls.get(0).keyCode);
        assertTrue(mTerminal.keyCalls.get(0).down.isCtrlPressed());
        assertFalse(mTerminal.keyCalls.get(0).down.isAltPressed());
        shadowOf(Looper.getMainLooper()).idleFor(
            TerminalKeyEventHandler.MACRO_DELAY_MS, TimeUnit.MILLISECONDS);
        assertEquals(Arrays.asList((int) 'b'), mTerminal.codePoints);
    }

    @Test
    public void macroCanBeCancelledDuringDelay() {
        mHandler.key_up(delayedMacro(), Pointers.Modifiers.EMPTY);
        shadowOf(Looper.getMainLooper()).idle();

        mHandler.cancelPendingMacros();
        shadowOf(Looper.getMainLooper()).idleFor(
            TerminalKeyEventHandler.MACRO_DELAY_MS, TimeUnit.MILLISECONDS);

        assertTrue(mTerminal.codePoints.isEmpty());
    }

    @Test
    public void macroCancelsWhenSessionIsReplaced() {
        Object original = mTerminal.sessionIdentity;
        mHandler.key_up(delayedMacro(), Pointers.Modifiers.EMPTY);
        shadowOf(Looper.getMainLooper()).idle();

        mTerminal.sessionIdentity = new Object();
        shadowOf(Looper.getMainLooper()).idleFor(
            TerminalKeyEventHandler.MACRO_DELAY_MS, TimeUnit.MILLISECONDS);

        assertFalse(mHost.logs.isEmpty());
        assertTrue(mTerminal.codePoints.isEmpty());
        assertFalse(original == mTerminal.sessionIdentity);
    }

    @Test
    public void macroExpansionIsCapped() {
        KeyValue[] keys = new KeyValue[TerminalKeyEventHandler.MAX_EXPANDED_MACRO_KEYS + 1];
        Arrays.fill(keys, KeyValue.makeCharKey('x'));

        mHandler.key_up(KeyValue.makeMacro("cap", keys, 0), Pointers.Modifiers.EMPTY);
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(TerminalKeyEventHandler.MAX_EXPANDED_MACRO_KEYS, mTerminal.codePoints.size());
        assertEquals(1, countContaining(mHost.logs, "exceeded"));
    }

    @Test
    public void macroNestingIsCapped() {
        KeyValue nested = KeyValue.makeCharKey('x');
        for (int i = 0; i <= TerminalKeyEventHandler.MAX_MACRO_DEPTH; i++)
            nested = KeyValue.makeMacro("nested", new KeyValue[] { nested }, 0);

        mHandler.key_up(nested, Pointers.Modifiers.EMPTY);
        shadowOf(Looper.getMainLooper()).idle();

        assertTrue(mTerminal.codePoints.isEmpty());
        assertEquals(1, countContaining(mHost.logs, "depth"));
    }

    @Test
    public void suggestionAndResetForwardToHostAndCancelMacro() {
        mHandler.suggestion_entered("candidate");
        mHandler.key_up(delayedMacro(), Pointers.Modifiers.EMPTY);
        shadowOf(Looper.getMainLooper()).idle();

        mHandler.resetInputState();
        shadowOf(Looper.getMainLooper()).idleFor(
            TerminalKeyEventHandler.MACRO_DELAY_MS, TimeUnit.MILLISECONDS);

        assertEquals(Arrays.asList("candidate"), mHost.suggestions);
        assertEquals(Boolean.FALSE, last(mHost.composeStates));
        assertSame(TerminalModifiers.NONE, mHandler.currentModifiers());
        assertTrue(mTerminal.codePoints.isEmpty());
    }

    private KeyValue delayedMacro() {
        return KeyValue.makeMacro("M", new KeyValue[] {
            event(KeyValue.Event.ACTION),
            KeyValue.makeCharKey('x'),
        }, 0);
    }

    private static KeyValue valueForKind(KeyValue.Kind kind) {
        switch (kind) {
            case Char:
                return KeyValue.makeCharKey('x');
            case Keyevent:
                return KeyValue.keyeventKey("tab", KeyEvent.KEYCODE_TAB, 0);
            case Event:
                return event(KeyValue.Event.CONFIG);
            case Compose_pending:
                return KeyValue.makeComposePending("compose", 0, 0);
            case Hangul_initial:
                return KeyValue.makeHangulInitial("hangul", 0);
            case Hangul_medial:
                return KeyValue.makeHangulMedial(44032, 0);
            case Modifier:
                return KeyValue.makeInternalModifier(KeyValue.Modifier.CTRL);
            case Editing:
                return editing(KeyValue.Editing.SPACE_BAR);
            case Placeholder:
                return new KeyValue("cancel", KeyValue.Kind.Placeholder,
                    KeyValue.Placeholder.COMPOSE_CANCEL.ordinal(), 0);
            case String:
                return KeyValue.makeStringKey("text");
            case Slider:
                return KeyValue.sliderKey(KeyValue.Slider.Cursor_right, 1);
            case Macro:
                return KeyValue.makeMacro("macro", new KeyValue[] { KeyValue.makeCharKey('m') }, 0);
            case Stateful:
                return new KeyValue("stateful", KeyValue.Kind.Stateful, 0, 0);
            case Launcher_tool:
                return KeyValue.makeLauncherToolKey("app.command_palette", "⌘", 0);
            default:
                throw new AssertionError(kind);
        }
    }

    private static KeyValue editing(KeyValue.Editing editing) {
        return new KeyValue(editing.name(), KeyValue.Kind.Editing, editing.ordinal(), 0);
    }

    /** A key under the Trmx key reaches the leader's bindings and nothing else (ADR 0042). */
    @Test
    public void aKeyUnderTheTrmxKeyGoesOnlyToTheLeader() {
        mHandler.key_up(KeyValue.makeCharKey('q'), mods(KeyValue.Modifier.TRMX));
        mHandler.key_up(KeyValue.makeCharKey('Q'), mods(KeyValue.Modifier.TRMX));
        mHandler.key_up(KeyValue.getKeyByName("space"), mods(KeyValue.Modifier.TRMX));

        assertEquals(3, mHost.leaderKeys.size());
        assertEquals(KeyEvent.KEYCODE_Q, mHost.leaderKeys.get(0).getKeyCode());
        assertFalse(mHost.leaderKeys.get(0).isShiftPressed());
        assertFalse("the leader's own modifiers are left out", mHost.leaderKeys.get(0).isCtrlPressed());
        assertTrue(mHost.leaderKeys.get(1).isShiftPressed());
        assertEquals(KeyEvent.KEYCODE_SPACE, mHost.leaderKeys.get(2).getKeyCode());
        assertTrue("no app receives it", mTerminal.codePoints.isEmpty());
        assertTrue(mTerminal.keyCodes.isEmpty());
        assertTrue(mHost.offeredChords.isEmpty());
    }

    /** ADR 0042: "Trmx takes a leader chord only when it is bound". */
    @Test
    public void anUnboundTrmxKeyChordTypesTheKeyWithoutTheTrmxKey() {
        mHost.leaderBound = false;
        mHandler.key_up(KeyValue.makeCharKey('q'), mods(KeyValue.Modifier.TRMX));
        assertEquals(1, mHost.leaderKeys.size());
        assertTrue(mTerminal.codePoints.contains((int) 'q'));
    }

    /** A pending sequence takes the space bar as the Space stroke (Ctrl+B, Space, P). */
    @Test
    public void aPendingSequenceTakesTheSpaceBarAsSpace() {
        mHost.sequencePending = true;
        mHost.sequenceSecond = KeyEvent.KEYCODE_SPACE;
        mHandler.key_up(KeyValue.getKeyByName("space"), Pointers.Modifiers.EMPTY);
        assertEquals(KeyEvent.KEYCODE_SPACE, last(mHost.offeredChords).getKeyCode());
        assertEquals(1, mHost.bindingsRan);
        assertFalse(mTerminal.codePoints.contains((int) ' '));
    }

    @Test
    public void theKeyboardsTrmxKeyHoldReachesTheHost() {
        mHandler.leader_held(true);
        mHandler.leader_held(false);
        assertEquals(Arrays.asList(true, false), mHost.trmxHolds);
    }

    private static KeyValue event(KeyValue.Event event) {
        return new KeyValue(event.name(), KeyValue.Kind.Event, event.ordinal(), 0);
    }

    private static Pointers.Modifiers mods(KeyValue.Modifier... modifiers) {
        Pointers.Modifiers result = Pointers.Modifiers.EMPTY;
        for (KeyValue.Modifier modifier : modifiers)
            result = result.with_extra_mod(KeyValue.makeInternalModifier(modifier));
        return result;
    }

    private static <T> T last(List<T> values) {
        return values.get(values.size() - 1);
    }

    private static int countContaining(List<String> values, String needle) {
        int count = 0;
        for (String value : values) {
            if (value.contains(needle))
                count++;
        }
        return count;
    }

    private static final class CodePointCall {

        private final int eventSource;
        private final int codePoint;
        private final boolean ctrl;
        private final boolean alt;

        private CodePointCall(int eventSource, int codePoint, boolean ctrl, boolean alt) {
            this.eventSource = eventSource;
            this.codePoint = codePoint;
            this.ctrl = ctrl;
            this.alt = alt;
        }
    }

    @Test
    public void selectAllStartsTerminalSelection() {
        mHandler.key_up(KeyValue.getKeyByName("selectAll"), Pointers.Modifiers.EMPTY);

        assertEquals(1, mHost.selectAlls);
        assertEquals(0, mHost.copies);
    }

    @Test
    public void aDispatchedValueIsOfferedToTheInterceptorFirst() {
        // The extra-keys row's paste key comes in this way, so on the Display place it reaches
        // the display rather than the terminal behind it.
        List<KeyValue> intercepted = new ArrayList<>();
        mHandler.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            intercepted.add(value);
            return true;
        });

        mHandler.dispatchKeyValue(KeyValue.getKeyByName("paste"));

        assertEquals(1, intercepted.size());
        assertEquals(KeyValue.Editing.PASTE, intercepted.get(0).getEditing());
        assertEquals(0, mHost.pastes);
    }

    @Test
    public void aBoundChordFiresAndNeverReachesTheInterceptor() {
        mHost.boundKeyCode = KeyEvent.KEYCODE_K;
        List<KeyValue> intercepted = new ArrayList<>();
        mHandler.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            intercepted.add(value);
            return true;
        });

        mHandler.key_up(KeyValue.makeCharKey('k'), mods(KeyValue.Modifier.CTRL));
        mHandler.key_up(KeyValue.makeCharKey('k'), mods(KeyValue.Modifier.ALT));

        assertEquals(2, mHost.bindingsRan);
        assertEquals(0, intercepted.size());
        assertEquals(0, mTerminal.codePoints.size());
    }

    @Test
    public void anUnboundChordStillReachesTheInterceptor() {
        mHost.boundKeyCode = KeyEvent.KEYCODE_K;
        List<KeyValue> intercepted = new ArrayList<>();
        mHandler.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            intercepted.add(value);
            return true;
        });

        mHandler.key_up(KeyValue.makeCharKey('j'), mods(KeyValue.Modifier.CTRL));

        assertEquals(1, mHost.offeredChords.size());
        assertEquals(1, intercepted.size());
        assertEquals(0, mHost.bindingsRan);
    }

    @Test
    public void aPlainLetterIsNotOfferedToBindings() {
        mHost.boundKeyCode = KeyEvent.KEYCODE_K;
        List<KeyValue> intercepted = new ArrayList<>();
        mHandler.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            intercepted.add(value);
            return true;
        });

        mHandler.key_up(KeyValue.makeCharKey('k'), Pointers.Modifiers.EMPTY);

        assertEquals(0, mHost.offeredChords.size());
        assertEquals(1, intercepted.size());
    }

    @Test
    public void aSurfaceNeedingTheRawChordKeepsFirstRefusal() {
        // Binding capture and the X11 bridge answer false from yieldsToBindings.
        mHost.boundKeyCode = KeyEvent.KEYCODE_K;
        List<KeyValue> intercepted = new ArrayList<>();
        mHandler.setKeyValueInterceptor(new TerminalKeyEventHandler.KeyValueInterceptor() {
            @Override public boolean interceptKeyValue(KeyValue value, boolean ctrl, boolean alt,
                                                       boolean shift) {
                intercepted.add(value);
                return true;
            }

            @Override public boolean yieldsToBindings() {
                return false;
            }
        });

        mHandler.key_up(KeyValue.makeCharKey('k'), mods(KeyValue.Modifier.CTRL));

        assertEquals(0, mHost.offeredChords.size());
        assertEquals(1, intercepted.size());
        assertEquals(0, mHost.bindingsRan);
    }

    /**
     * The space bar's swipe up (the palette's tool key) reaches the launcher whatever window is
     * focused: a terminal (no interceptor), the Display (its real bridge) and the Assistant (its
     * real field keys); a Linux window's interceptor is checked in its controller's test.
     */
    @Test
    public void theSpaceBarsPaletteSwipeRunsWhateverWindowIsFocused() {
        KeyValue palette = KeyValue.makeLauncherToolKey("app.command_palette", "p", 0);
        java.util.List<TerminalKeyEventHandler.KeyValueInterceptor> fronts = Arrays.asList(
            null,
            new com.termux.app.x11.X11KeyboardBridge(() -> null, () -> false),
            new com.termux.app.assistant.AssistantFieldKeys(() -> null, field -> { }, () -> null));
        for (TerminalKeyEventHandler.KeyValueInterceptor front : fronts) {
            mHost.launcherTools.clear();
            mHandler.setKeyValueInterceptor(front);
            mHandler.key_up(palette, Pointers.Modifiers.EMPTY);
            assertEquals(String.valueOf(front), Collections.singletonList("app.command_palette"),
                mHost.launcherTools);
        }
    }

    /**
     * An app window keeps its raw chords but yields the launcher's (a leader chord, one the user
     * bound): the interceptor is asked per chord, with the key event the bindings read.
     */
    @Test
    public void aSurfaceKeepingRawChordsStillYieldsTheLaunchersChord() {
        mHost.boundKeyCode = KeyEvent.KEYCODE_K;
        List<KeyValue> intercepted = new ArrayList<>();
        List<KeyEvent> asked = new ArrayList<>();
        mHandler.setKeyValueInterceptor(new TerminalKeyEventHandler.KeyValueInterceptor() {
            @Override public boolean interceptKeyValue(KeyValue value, boolean ctrl, boolean alt,
                                                       boolean shift) {
                intercepted.add(value);
                return true;
            }

            @Override public boolean yieldsToBindings() {
                return false;
            }

            @Override public boolean yieldsToBindings(KeyEvent chord) {
                asked.add(chord);
                return chord.getKeyCode() == KeyEvent.KEYCODE_K;
            }
        });

        mHandler.key_up(KeyValue.makeCharKey('k'), mods(KeyValue.Modifier.CTRL));
        mHandler.key_up(KeyValue.makeCharKey('j'), mods(KeyValue.Modifier.CTRL));

        assertEquals(2, asked.size());
        assertTrue(asked.get(0).isCtrlPressed());
        assertEquals(1, mHost.bindingsRan);
        assertEquals("the chord the surface keeps reaches it", 1, intercepted.size());
    }

    @Test
    public void aTwoStrokeBindingCompletesAcrossTheInterceptor() {
        mHost.sequenceFirst = KeyEvent.KEYCODE_A;
        mHost.sequenceSecond = KeyEvent.KEYCODE_B;
        List<KeyValue> intercepted = new ArrayList<>();
        mHandler.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            intercepted.add(value);
            return true;
        });

        mHandler.key_up(KeyValue.makeCharKey('a'), mods(KeyValue.Modifier.CTRL));
        // The second stroke is a bare letter, offered only because a sequence is pending.
        mHandler.key_up(KeyValue.makeCharKey('b'), Pointers.Modifiers.EMPTY);
        // With the sequence over, a bare letter types again.
        mHandler.key_up(KeyValue.makeCharKey('b'), Pointers.Modifiers.EMPTY);

        assertEquals(1, mHost.bindingsRan);
        assertEquals(1, intercepted.size());
        assertEquals(2, mHost.offeredChords.size());
    }

    @Test
    public void aSlidersFirstTickIsOfferedToTheInterceptorToo() {
        // A space-bar swipe on the Display place must not leave its first arrow in the shell.
        List<KeyValue> intercepted = new ArrayList<>();
        mHandler.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            intercepted.add(value);
            return true;
        });

        mHandler.key_down(KeyValue.sliderKey(KeyValue.Slider.Cursor_left, 1), false);

        assertEquals(1, intercepted.size());
        assertEquals(KeyValue.Slider.Cursor_left, intercepted.get(0).getSlider());
        assertEquals(1, intercepted.get(0).getSliderRepeat());
        assertEquals(0, mTerminal.keyCodes.size());
    }

    @Test
    public void anOfferedValueNeverReachesTheTerminal() {
        assertFalse(mHandler.offerToInterceptor(KeyValue.getKeyByName("paste"), false, false, false));
        assertEquals(0, mHost.pastes);

        mHandler.setKeyValueInterceptor((value, ctrl, alt, shift) -> true);
        assertTrue(mHandler.offerToInterceptor(KeyValue.getKeyByName("paste"), false, false, false));
        assertEquals(0, mHost.pastes);
    }

    /** The keyboard's own keys act on the keyboard by this route too; no field may swallow them. */
    @Test
    public void anOfferedKeyboardKeyActsOnTheKeyboardNotTheField() {
        List<KeyValue> intercepted = new ArrayList<>();
        mHandler.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            intercepted.add(value);
            return true;
        });

        assertTrue(mHandler.offerToInterceptor(
            event(KeyValue.Event.SWITCH_FORWARD), false, false, false));

        assertTrue(intercepted.isEmpty());
        assertEquals(1, mHost.nextLayouts);
        assertEquals(0, mTerminal.keyCalls.size());
    }

    @Test
    public void pasteMayBeAScreenshotButPlainPasteIsTheClipboard() {
        mHandler.key_up(KeyValue.getKeyByName("paste"), Pointers.Modifiers.EMPTY);
        assertEquals(1, mHost.pastes);
        assertEquals(0, mHost.clipboardPastes);

        mHandler.key_up(KeyValue.getKeyByName("pasteAsPlainText"), Pointers.Modifiers.EMPTY);
        assertEquals(1, mHost.pastes);
        assertEquals(1, mHost.clipboardPastes);
    }

    @Test
    public void aDispatchedValueReachesTheTerminalWhenNothingClaimsIt() {
        mHandler.dispatchKeyValue(KeyValue.getKeyByName("paste"));

        assertEquals(1, mHost.pastes);
    }

    @Test
    public void undoSendsReadlineUndoControlSequence() {
        mHandler.key_up(KeyValue.getKeyByName("undo"), Pointers.Modifiers.EMPTY);

        assertEquals(1, mTerminal.codePointCalls.size());
        CodePointCall call = mTerminal.codePointCalls.get(0);
        assertEquals((int) '_', call.codePoint);
        assertTrue(call.ctrl);
    }

    @Test
    public void dispatchKeyValueUnderCtrlSendsTheControlCharacterLikeTheKeyboardDoes() {
        // A spoken "control c" is the "c" character key with Ctrl added to the held modifiers.
        mHandler.dispatchKeyValue(KeyValue.getKeyByName("c"), true);

        assertEquals(1, mTerminal.codePointCalls.size());
        CodePointCall call = mTerminal.codePointCalls.get(0);
        assertEquals((int) 'c', call.codePoint);
        assertTrue(call.ctrl);
        assertFalse(call.alt);

        // Without Ctrl the same call is plain typing, and a named key is a key event.
        mHandler.dispatchKeyValue(KeyValue.getKeyByName("c"), false);
        assertFalse(mTerminal.codePointCalls.get(1).ctrl);
        mHandler.dispatchKeyValue(KeyValue.getKeyByName("enter"), false);
        assertEquals(Collections.singletonList(KeyEvent.KEYCODE_ENTER), mTerminal.keyCodes);
    }

    @Test
    public void heldEnterOpeningWorkspaceNeverReachesTerminal() {
        mHost.enterOpensTerminal = true;
        KeyValue enter = KeyValue.getKeyByName("enter");
        mHandler.key_down(enter, false);
        // A hold repeats key_up, then the release is one more.
        for (int i = 0; i < 4; i++) {
            mHandler.key_up(enter, Pointers.Modifiers.EMPTY);
            if (i == 0) mHost.enterOpensTerminal = false;
        }
        assertEquals(1, mHost.enterOffers);
        assertTrue(mTerminal.keyCalls.isEmpty());
        assertTrue(mTerminal.codePointCalls.isEmpty());
        // The next finger down gives the key back to the terminal.
        mHandler.key_down(enter, false);
        mHandler.key_up(enter, Pointers.Modifiers.EMPTY);
        assertEquals(1, mTerminal.keyCalls.size());
    }

    @Test
    public void otherTouchDoesNotReleaseClaimedEnter() {
        mHost.enterOpensTerminal = true;
        KeyValue enter = KeyValue.getKeyByName("enter");
        mHandler.key_down(enter, false);
        mHandler.key_up(enter, Pointers.Modifiers.EMPTY);
        mHost.enterOpensTerminal = false;
        // A second finger types a letter while Enter is still held.
        KeyValue a = KeyValue.makeCharKey('a');
        mHandler.key_down(a, false);
        mHandler.key_up(a, Pointers.Modifiers.EMPTY);
        assertEquals(1, mTerminal.codePointCalls.size());
        // The held Enter repeats and releases: none reaches the terminal.
        mHandler.key_up(enter, Pointers.Modifiers.EMPTY);
        mHandler.key_up(enter, Pointers.Modifiers.EMPTY);
        assertTrue(mTerminal.keyCalls.isEmpty());
        assertEquals(1, mHost.enterOffers);
    }

    @Test
    public void dispatchKeyValueUnderCtrlGoesToTheInterceptorFirst() {
        List<Boolean> ctrls = new ArrayList<>();
        mHandler.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            ctrls.add(ctrl);
            return true;
        });
        mHandler.dispatchKeyValue(KeyValue.getKeyByName("c"), true);

        assertEquals(Collections.singletonList(true), ctrls);
        assertTrue(mTerminal.codePointCalls.isEmpty());
    }

    /**
     * Whatever field has the keyboard, the keyboard's own keys act on the keyboard and never reach
     * the field: the interceptor here takes everything it is offered, as every field's does.
     */
    @Test
    public void keyboardOwnedEventsPassAFieldThatTakesEverythingAndTheActionKeyDoesNot() {
        List<KeyValue> offered = new ArrayList<>();
        mHandler.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            offered.add(value);
            return true;
        });
        for (KeyValue.Event event : KeyValue.Event.values()) {
            int hostActions = mHost.totalActions();
            int logs = mHost.logs.size();
            offered.clear();
            mHandler.key_up(event(event), Pointers.Modifiers.EMPTY);
            if (event == KeyValue.Event.ACTION) {
                assertEquals(1, offered.size());
            } else {
                assertTrue(event + " is not the field's", offered.isEmpty());
                assertTrue(event + " acts on the keyboard",
                    mHost.totalActions() + mHost.logs.size() > hostActions + logs);
            }
        }
        assertTrue(mTerminal.keyCodes.isEmpty());
        assertTrue(mTerminal.codePoints.isEmpty());
    }

    @Test
    public void inlineRenameFollowsTheFieldRule() {
        FieldEditorTest.Clip clip = new FieldEditorTest.Clip();
        com.termux.app.terminal.rename.InlineRenameController rename =
            new com.termux.app.terminal.rename.InlineRenameController(clip);
        rename.begin("ab", 40, new com.termux.app.terminal.rename.InlineRenameController.Host() {
            @Override public void onDraftChanged(
                com.termux.app.terminal.rename.InlineRenameModel model) {}
            @Override public void onRenameEnded(boolean committed, String committedName) {}
        });
        assertFieldFollowsTheRule(rename, () -> rename.model().text(), clip, true);
    }

    @Test
    public void folderRenameFollowsTheFieldRule() {
        FieldEditorTest.Clip clip = new FieldEditorTest.Clip();
        com.termux.app.launcher.folder.FolderRenameController rename =
            new com.termux.app.launcher.folder.FolderRenameController(clip);
        rename.begin(1L, "f", "ab", new com.termux.app.launcher.folder.FolderRenameController.Host() {
            @Override public com.termux.app.launcher.data.LauncherConfigRepository.MutationResult
                commit(long revision, String folderId, String title) {
                return com.termux.app.launcher.data.LauncherConfigRepository.MutationResult.APPLIED;
            }
            @Override public void onDraftChanged(com.termux.app.launcher.folder.FolderRenameModel m) {}
            @Override public void onRenameEnded(boolean committed) {}
        });
        assertFieldFollowsTheRule(rename, () -> rename.model().text(), clip, true);
    }

    @Test
    public void dictationEditorFollowsTheFieldRule() {
        FieldEditorTest.Clip clip = new FieldEditorTest.Clip();
        com.termux.app.terminal.inappkeyboard.voice.VoiceEditController edit =
            new com.termux.app.terminal.inappkeyboard.voice.VoiceEditController(clip);
        edit.begin("ab", 2, new com.termux.app.terminal.inappkeyboard.voice.VoiceEditController.Host() {
            @Override public void onDraftChanged(
                com.termux.app.terminal.inappkeyboard.voice.VoiceEditModel model) {}
            @Override public int offsetOnAdjacentLine(int caretUtf16, int direction) { return -1; }
            @Override public void onEditEnded(String text) {}
        });
        assertFieldFollowsTheRule(edit, () -> edit.model().text(), clip, true);
    }

    @Test
    public void drawerSearchFollowsTheFieldRule() {
        FieldEditorTest.Clip clip = new FieldEditorTest.Clip();
        com.termux.app.launcher.drawer.AppDrawerSearchController search =
            new com.termux.app.launcher.drawer.AppDrawerSearchController(clip);
        search.setHost(new com.termux.app.launcher.drawer.AppDrawerSearchController.Host() {
            @Override public boolean isSearchActive() { return true; }
            @Override public void onSearchCommitRequested() {}
            @Override public void onSearchDismissRequested() {}
        });
        search.replaceQuery("ab", 2);
        assertFieldFollowsTheRule(search, search::query, clip, true);
    }

    /** Find keeps its own Ctrl+V (a block selection on the matches); the paste key still pastes. */
    @Test
    public void findFollowsTheFieldRuleAndKeepsItsOwnCtrlV() {
        FieldEditorTest.Clip clip = new FieldEditorTest.Clip();
        com.termux.app.terminal.find.TerminalFindController find =
            new com.termux.app.terminal.find.TerminalFindController(clip);
        find.begin(Arrays.asList(new com.termux.app.terminal.find.TerminalFindModel.Line(0, "ab pq")),
            new com.termux.app.terminal.find.TerminalFindController.Host() {
                @Override public void onFindChanged(
                    com.termux.app.terminal.find.TerminalFindModel model) {}
                @Override public void onFindEnded(String yankedText) {}
            });
        find.handleCodePoint('a', false);
        find.handleCodePoint('b', false);
        assertFieldFollowsTheRule(find, () -> find.model().query(), clip, false);

        ctrl('v');
        assertTrue("Ctrl+V left the query for the copy mode",
            find.model().mode() != com.termux.app.terminal.find.TerminalFindModel.Mode.TYPING);
        assertTrue(mTerminal.codePoints.isEmpty());
    }

    /**
     * One field holding "ab", installed in the keyboard: the keyboard's own keys reach the host,
     * the edit keys and Ctrl chords act on the field's text, an unmapped chord and a tool key do
     * nothing, and nothing at all reaches the terminal.
     */
    private void assertFieldFollowsTheRule(TerminalKeyEventHandler.KeyValueInterceptor field,
                                           java.util.function.Supplier<String> text,
                                           FieldEditorTest.Clip clip, boolean ctrlVPastes) {
        mHandler.setKeyValueInterceptor(field);

        up("config");
        up("switch_clipboard");
        up("switch_forward");
        assertEquals("the settings key opens settings", 1, mHost.settings);
        assertEquals("the clipboard pane opens", 1, mHost.clipboardPanels);
        assertEquals("the layout switches", 1, mHost.nextLayouts);
        assertEquals("ab", text.get());

        up("copy");
        assertEquals("ab", clip.last());
        up("selectAll");
        mHandler.key_up(KeyValue.makeCharKey('n'), Pointers.Modifiers.EMPTY);
        assertEquals("select all, then a letter, replaces the text", "n", text.get());

        ctrl('a');
        ctrl('x');
        assertEquals("", text.get());
        assertEquals("n", clip.last());
        clip.text = "pq";
        if (ctrlVPastes) ctrl('v');
        else up("paste");
        assertEquals("pq", text.get());
        ctrl('z');
        assertEquals("", text.get());
        ctrl('y');
        assertEquals("pq", text.get());
        up("undo");
        assertEquals("", text.get());
        up("redo");
        assertEquals("pq", text.get());
        up("cut");
        assertEquals("", text.get());
        up("pasteAsPlainText");
        assertEquals("pq", text.get());
        ctrl('c');
        assertEquals("pq", clip.last());

        int written = clip.written.size();
        ctrl('q');
        mHandler.key_up(KeyValue.makeLauncherToolKey("app.command_palette", "⌘", 0),
            Pointers.Modifiers.EMPTY);
        assertEquals("pq", text.get());
        assertEquals(written, clip.written.size());
        assertTrue("a tool key does nothing", mHost.launcherTools.isEmpty());

        assertTrue("nothing reaches the shell", mTerminal.codePoints.isEmpty());
        assertTrue(mTerminal.keyCodes.isEmpty());
        assertTrue(mTerminal.writes.isEmpty());
        assertEquals(0, mHost.pastes + mHost.clipboardPastes + mHost.copies + mHost.cuts
            + mHost.selectAlls);
    }

    /**
     * Typed "se", then latched Ctrl + a, then x: the field holds "x", as the developer typed it on
     * pong. Then Ctrl+C, Ctrl+V, Ctrl+X, Ctrl+Z and Ctrl+Shift+Z on that text, each struck the way
     * the keyboard strikes it ({@link #strike}).
     */
    private void assertCtrlChordsEditTypedText(TerminalKeyEventHandler.KeyValueInterceptor field,
                                               java.util.function.Supplier<String> text,
                                               FieldEditorTest.Clip clip) {
        mHandler.setKeyValueInterceptor(field);
        strike('s');
        strike('e');
        assertEquals("se", text.get());
        ctrl('a');
        assertEquals("Ctrl+A types nothing", "se", text.get());
        strike('x');
        assertEquals("Ctrl+A, then a letter, replaces the text", "x", text.get());

        ctrl('c');
        assertEquals("x", clip.last());
        clip.text = clip.last();
        ctrl('v');
        assertEquals("xx", text.get());
        ctrl('x');
        assertEquals("", text.get());
        assertEquals("xx", clip.last());
        ctrl('z');
        assertEquals("xx", text.get());
        strike('z', KeyValue.Modifier.CTRL, KeyValue.Modifier.SHIFT);
        assertEquals("Ctrl+Shift+Z redoes", "", text.get());
        ctrl('z');
        ctrl('y');
        assertEquals("Ctrl+Y redoes", "", text.get());

        assertTrue("nothing reaches the shell", mTerminal.codePoints.isEmpty());
        assertTrue(mTerminal.keyCodes.isEmpty());
        assertTrue(mTerminal.writes.isEmpty());
        assertEquals(0, mHost.pastes + mHost.clipboardPastes + mHost.copies + mHost.cuts
            + mHost.selectAlls);
    }

    @Test
    public void drawerSearchCtrlChordsEditTypedText() {
        FieldEditorTest.Clip clip = new FieldEditorTest.Clip();
        com.termux.app.launcher.drawer.AppDrawerSearchController search =
            new com.termux.app.launcher.drawer.AppDrawerSearchController(clip);
        search.setHost(new com.termux.app.launcher.drawer.AppDrawerSearchController.Host() {
            @Override public boolean isSearchActive() { return true; }
            @Override public void onSearchCommitRequested() {}
            @Override public void onSearchDismissRequested() {}
        });
        assertCtrlChordsEditTypedText(search, search::query, clip);
    }

    @Test
    public void inlineRenameCtrlChordsEditTypedText() {
        FieldEditorTest.Clip clip = new FieldEditorTest.Clip();
        com.termux.app.terminal.rename.InlineRenameController rename =
            new com.termux.app.terminal.rename.InlineRenameController(clip);
        rename.begin("", 40, new com.termux.app.terminal.rename.InlineRenameController.Host() {
            @Override public void onDraftChanged(
                com.termux.app.terminal.rename.InlineRenameModel model) {}
            @Override public void onRenameEnded(boolean committed, String committedName) {}
        });
        assertCtrlChordsEditTypedText(rename, () -> rename.model().text(), clip);
    }

    /** What latched Ctrl + a really delivers: the keyboard has made it a key event. */
    @Test
    public void latchedCtrlOnALetterArrivesAsAKeyEvent() {
        KeyValue struck = KeyModifier.modify(KeyValue.makeCharKey('a'),
            mods(KeyValue.Modifier.CTRL), null);
        assertEquals(KeyValue.Kind.Keyevent, struck.getKind());
        assertEquals(KeyEvent.KEYCODE_A, struck.getKeyevent());
    }

    private void up(String name) {
        mHandler.key_up(KeyValue.getKeyByName(name), Pointers.Modifiers.EMPTY);
    }

    private void ctrl(char c) {
        strike(c, KeyValue.Modifier.CTRL);
    }

    /**
     * A character key tapped under latched modifiers, delivered as the keyboard delivers it:
     * {@code Pointers} stores {@code Keyboard2View.modifyKey} of the key (that is,
     * {@link KeyModifier#modify} with the pointer's modifiers and the layout's modmap, none here),
     * then hands that value and the same modifiers to {@code key_up}.
     */
    private void strike(char c, KeyValue.Modifier... modifiers) {
        Pointers.Modifiers held = mods(modifiers);
        mHandler.key_up(KeyModifier.modify(KeyValue.makeCharKey(c), held, null), held);
    }

    private static final class KeyCall {

        private final int keyCode;
        private final KeyEvent down;
        private final KeyEvent up;

        private KeyCall(int keyCode, KeyEvent down, KeyEvent up) {
            this.keyCode = keyCode;
            this.down = down;
            this.up = up;
        }
    }

    private static final class FakeTerminalSink implements TerminalKeyEventHandler.TerminalSink {

        private final List<CodePointCall> codePointCalls = new ArrayList<>();
        private final List<Integer> codePoints = new ArrayList<>();
        private final List<KeyCall> keyCalls = new ArrayList<>();
        private final List<Integer> keyCodes = new ArrayList<>();
        private final List<String> writes = new ArrayList<>();
        private boolean selecting;
        private int selectionStops;
        private Object sessionIdentity = new Object();
        private boolean reaches = true;

        @Override
        public boolean reachesClient() {
            return reaches;
        }

        @Override
        public void inputCodePoint(int eventSource, int codePoint, boolean ctrl, boolean alt) {
            codePointCalls.add(new CodePointCall(eventSource, codePoint, ctrl, alt));
            codePoints.add(codePoint);
        }

        @Override
        public void dispatchKeyEvent(int keyCode, KeyEvent down, KeyEvent up) {
            keyCalls.add(new KeyCall(keyCode, down, up));
            keyCodes.add(keyCode);
        }

        @Override
        public void write(String text) {
            writes.add(text);
        }

        @Override
        public boolean isSelectingText() {
            return selecting;
        }

        @Override
        public void stopTextSelectionMode() {
            selectionStops++;
            selecting = false;
        }

        @Override
        public Object currentSessionIdentity() {
            return sessionIdentity;
        }
    }

    private static final class FakeHostActions implements HostActions {

        private boolean overlayTakes;
        private boolean enterOpensTerminal;
        private int enterOffers;

        @Override
        public boolean offerEnterToEmptyWorkspace(KeyEvent event) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) enterOffers++;
            return enterOpensTerminal;
        }
        private final List<Integer> overlayCodePoints = new ArrayList<>();

        @Override
        public boolean offerCodePointToOverlays(int codePoint, boolean ctrl) {
            overlayCodePoints.add(codePoint);
            return overlayTakes;
        }

        private int pastes;
        private int clipboardPastes;
        private int copies;
        private int selectAlls;
        private int cuts;
        private int textLayouts;
        private int numericLayouts;
        private int greekLayouts;
        private int nextLayouts;
        private int previousLayouts;
        private int settings;
        private int hides;
        private int clipboardPanels;
        private int capsLocks;
        private int voiceRequests;
        private final List<Boolean> composeStates = new ArrayList<>();
        private final List<String> suggestions = new ArrayList<>();
        private final List<String> logs = new ArrayList<>();
        private final List<String> launcherTools = new ArrayList<>();
        private final List<KeyEvent> offeredChords = new ArrayList<>();
        private final List<KeyEvent> leaderKeys = new ArrayList<>();
        private final List<Boolean> trmxHolds = new ArrayList<>();

        /** Whether the leader has a binding for every key offered to it. */
        private boolean leaderBound = true;

        @Override
        public boolean offerLeaderKey(android.view.KeyEvent down) {
            leaderKeys.add(down);
            return leaderBound;
        }

        @Override
        public void onTrmxKeyHeld(boolean held) {
            trmxHolds.add(held);
        }
        /** Key codes that count as bound under Ctrl or Alt; A then B is a two-stroke binding. */
        private int boundKeyCode = -1;
        private int sequenceFirst = -1;
        private int sequenceSecond = -1;
        private boolean sequencePending;
        private int bindingsRan;

        @Override
        public boolean offerBindingChord(android.view.KeyEvent down) {
            offeredChords.add(down);
            int code = down.getKeyCode();
            if (sequencePending) {
                sequencePending = false;
                if (code == sequenceSecond) {
                    bindingsRan++;
                    return true;
                }
                return true;
            }
            if (code == sequenceFirst && down.isCtrlPressed()) {
                sequencePending = true;
                return true;
            }
            if (code == boundKeyCode && (down.isCtrlPressed() || down.isAltPressed())) {
                bindingsRan++;
                return true;
            }
            return false;
        }

        @Override
        public boolean isBindingSequencePending() {
            return sequencePending;
        }

        @Override
        public void runLauncherTool(String toolId) {
            launcherTools.add(toolId);
        }

        @Override
        public void paste() {
            pastes++;
        }

        @Override
        public void pasteClipboard() {
            clipboardPastes++;
        }

        @Override
        public void copySelection() {
            copies++;
        }

        @Override
        public void selectAll() {
            selectAlls++;
        }

        @Override
        public boolean prepareCut() {
            cuts++;
            return true;
        }

        @Override
        public void requestTextLayout() {
            textLayouts++;
        }

        @Override
        public void requestNumericLayout() {
            numericLayouts++;
        }

        @Override
        public void requestGreekMathLayout() {
            greekLayouts++;
        }

        @Override
        public void requestForwardLayout() {
            nextLayouts++;
        }

        @Override
        public void requestBackwardLayout() {
            previousLayouts++;
        }

        @Override
        public void openLauncherSettings() {
            settings++;
        }

        @Override
        public void hideKeyboard() {
            hides++;
        }

        @Override
        public void showClipboardPanel() {
            clipboardPanels++;
        }

        @Override
        public void hideClipboardPanel() {
            clipboardPanels++;
        }

        @Override
        public void requestVoiceTyping(boolean chooser) {
            voiceRequests++;
        }

        @Override
        public void setComposePending(boolean pending) {
            composeStates.add(pending);
        }

        @Override
        public void toggleCapsLock() {
            capsLocks++;
        }

        @Override
        public void onSuggestionEntered(String text) {
            suggestions.add(text);
        }

        @Override
        public void debugLog(String message) {
            logs.add(message);
        }

        private int totalActions() {
            return pastes + clipboardPastes + copies + textLayouts + numericLayouts + greekLayouts + nextLayouts +
                previousLayouts + settings + hides + clipboardPanels + capsLocks + voiceRequests;
        }
    }
}
