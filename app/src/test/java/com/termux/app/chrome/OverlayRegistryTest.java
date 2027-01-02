package com.termux.app.chrome;

import android.app.Application;
import android.os.Build;
import android.view.KeyEvent;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class OverlayRegistryTest {

    /** A Back-only overlay that is open until Back closes it. */
    private static class Pane implements OverlayRegistry.Overlay {
        final String name;
        final List<String> log;
        boolean open;

        Pane(String name, boolean open, List<String> log) {
            this.name = name;
            this.open = open;
            this.log = log;
        }

        @Override public boolean onBack() {
            if (!open) return false;
            open = false;
            log.add(name + ":back");
            return true;
        }

        @Override public void closeImmediately(@NonNull OverlayRegistry.CloseReason reason) {
            open = false;
            log.add(name + ":" + reason);
        }

        @Override public boolean isOpen() {
            return open;
        }
    }

    /** A typed overlay: owns every key while open and handles Back itself through that route. */
    private static final class Editor extends Pane implements OverlayRegistry.TypedOverlay {
        Editor(String name, boolean open, List<String> log) {
            super(name, open, log);
        }

        @Override public boolean onKeyDown(int keyCode, @NonNull KeyEvent event) {
            if (!open) return false;
            log.add(name + ":key" + keyCode);
            if (keyCode == KeyEvent.KEYCODE_BACK) open = false;
            return true;
        }

        @Override public boolean onCodePoint(int codePoint, boolean ctrlDown) {
            if (!open) return false;
            log.add(name + ":cp" + codePoint);
            return true;
        }

        @Override public boolean swallowsKeyUp() {
            return open;
        }
    }

    private static KeyEvent down(int keyCode) {
        return new KeyEvent(KeyEvent.ACTION_DOWN, keyCode);
    }

    /** The signal pages read to leave Back and keys to a layer: asked of the registry, not listed. */
    @Test
    public void aLayerIsOpenWhileAnyOverlayIs() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        Pane help = new Pane("help", false, log);
        Editor drawer = new Editor("drawer", false, log);
        registry.register(help);
        registry.register(drawer);
        assertEquals(false, registry.anyOpen());
        drawer.open = true;
        assertEquals(true, registry.anyOpen());
        drawer.open = false;
        help.open = true;
        assertEquals(true, registry.anyOpen());
        registry.onBackPressed();
        assertEquals(false, registry.anyOpen());
    }

    @Test
    public void backGoesToTheInnermostOpenOverlayOnePressAtATime() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        Pane inner = new Pane("inner", false, log);
        Pane middle = new Pane("middle", true, log);
        Pane outer = new Pane("outer", true, log);
        registry.register(inner);
        registry.register(middle);
        registry.register(outer);

        assertTrue(registry.onBackPressed());
        assertTrue(registry.onBackPressed());
        assertFalse("nothing left to close", registry.onBackPressed());
        assertEquals(List.of("middle:back", "outer:back"), log);
    }

    /** The route Back actually travels on a device, with the release swallowed once. */
    @Test
    public void theKeyChannelClaimsBackForPanesAndSwallowsTheRelease() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        Pane pane = new Pane("pane", true, log);
        registry.register(pane);

        assertFalse("only a Back press is a pane's to claim",
            registry.consumeKeyDown(KeyEvent.KEYCODE_ESCAPE, down(KeyEvent.KEYCODE_ESCAPE)));
        assertTrue(registry.consumeKeyDown(KeyEvent.KEYCODE_BACK, down(KeyEvent.KEYCODE_BACK)));
        assertFalse(pane.open);
        assertTrue(registry.consumeKeyUp(KeyEvent.KEYCODE_BACK));
        assertFalse("the swallow is one-shot", registry.consumeKeyUp(KeyEvent.KEYCODE_BACK));
    }

    @Test
    public void thePhonesOwnKeysAreNeverAnOverlays() {
        // With the app drawer open its search keeps every key and swallows releases; the volume
        // rocker went with them and the volume could not be changed.
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        Editor drawer = new Editor("drawer", true, log);
        registry.register(drawer);

        for (int key : new int[] {KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_CAMERA}) {
            assertFalse("down " + key, registry.consumeKeyDown(key, down(key)));
            assertFalse("up " + key, registry.consumeKeyUp(key));
        }
        assertTrue("the drawer was never asked", log.isEmpty());
        assertTrue("typed keys are still its own",
            registry.consumeKeyDown(KeyEvent.KEYCODE_A, down(KeyEvent.KEYCODE_A)));
    }

    @Test
    public void aTypedOverlayOwnsKeysAndTextAheadOfEverythingBehindIt() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        Editor editor = new Editor("editor", true, log);
        Pane pane = new Pane("pane", true, log);
        registry.register(editor);
        registry.register(pane);

        assertTrue(registry.consumeKeyDown(KeyEvent.KEYCODE_A, down(KeyEvent.KEYCODE_A)));
        assertTrue(registry.consumeCodePoint('x', false));
        assertTrue("a typed overlay swallows releases while up",
            registry.consumeKeyUp(KeyEvent.KEYCODE_A));
        assertTrue(registry.consumeKeyDown(KeyEvent.KEYCODE_BACK, down(KeyEvent.KEYCODE_BACK)));
        assertTrue("the pane behind it was never asked", pane.open);
        assertFalse("a typed overlay's Back leaves no pane claim behind",
            registry.consumeKeyUp(KeyEvent.KEYCODE_BACK));
        assertEquals(List.of("editor:key" + KeyEvent.KEYCODE_A, "editor:cp" + (int) 'x',
            "editor:key" + KeyEvent.KEYCODE_BACK), log);
    }

    /** Edit mode covers a terminal that still has the keys: nothing typed may reach its shell. */
    @Test
    public void whatIsTypedStopsAtAnOverlayThatHoldsIt() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        Editor search = new Editor("search", false, log);
        Pane edit = new Pane("edit", true, log) {
            @Override public boolean holdsTyping() {
                return open;
            }
        };
        Editor drawer = new Editor("drawer", true, log);
        registry.register(search);
        registry.register(edit);
        registry.register(drawer);

        assertTrue(registry.consumeKeyDown(KeyEvent.KEYCODE_A, down(KeyEvent.KEYCODE_A)));
        assertTrue("its release too", registry.consumeKeyUp(KeyEvent.KEYCODE_A));
        assertTrue(registry.consumeKeyDown(KeyEvent.KEYCODE_ENTER, down(KeyEvent.KEYCODE_ENTER)));
        assertTrue("text from the phone's keyboard", registry.consumeCodePoint('x', false));
        assertFalse("the volume stays the phone's",
            registry.consumeKeyDown(KeyEvent.KEYCODE_VOLUME_UP, down(KeyEvent.KEYCODE_VOLUME_UP)));
        assertEquals("nothing behind it was asked", List.of(), log);

        search.open = true;
        assertTrue(registry.consumeCodePoint('y', false));
        assertEquals("a search over it is typed into", List.of("search:cp" + (int) 'y'), log);
        search.open = false;

        assertTrue(registry.consumeKeyDown(KeyEvent.KEYCODE_BACK, down(KeyEvent.KEYCODE_BACK)));
        assertFalse("Back still closes it", edit.open);
        assertTrue(registry.consumeKeyUp(KeyEvent.KEYCODE_BACK));
        drawer.open = false;
        assertFalse("and typing goes on to the page again",
            registry.consumeKeyDown(KeyEvent.KEYCODE_A, down(KeyEvent.KEYCODE_A)));
        assertFalse(registry.consumeKeyUp(KeyEvent.KEYCODE_A));
        assertFalse(registry.consumeCodePoint('z', false));
    }

    @Test
    public void closeAllReachesEveryOverlayInOrderWithTheReason() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        registry.register(new Pane("a", true, log));
        registry.register(new Editor("b", false, log));
        registry.register(new Pane("c", true, log));

        registry.closeAll(OverlayRegistry.CloseReason.HOME);

        assertEquals(List.of("a:HOME", "b:HOME", "c:HOME"), log);
        assertFalse(registry.onBackPressed());
    }

    /** An open overlay whose close leaves it open, as the setup guide stays on Home. */
    private static final class Staying extends Pane {
        Staying(String name, List<String> log) { super(name, true, log); }

        @Override public void closeImmediately(@NonNull OverlayRegistry.CloseReason reason) {
            log.add(name + ":" + reason);
        }
    }

    @Test
    public void closeAllCountsOnlyOverlaysThatWereOpenAndClosed() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        registry.register(new Pane("closes", true, log));
        registry.register(new Staying("stays", log));
        registry.register(new Pane("closed already", false, log));

        assertEquals(1, registry.closeAll(OverlayRegistry.CloseReason.HOME));
        assertEquals("nothing left to close", 0, registry.closeAll(OverlayRegistry.CloseReason.HOME));
    }

    /** An open overlay with a draft; its answer is set by the test. */
    private static final class Draft extends Pane {
        boolean leaves;
        int asked;

        Draft(String name, boolean leaves, List<String> log) {
            super(name, true, log);
            this.leaves = leaves;
        }

        @Override public boolean holdsUnsavedChanges() {
            return true;
        }

        @Override public void askBeforeLeaving(@NonNull Runnable leave, @NonNull Runnable stay) {
            asked++;
            log.add(name + ":ask");
            if (leaves) leave.run(); else stay.run();
        }
    }

    @Test
    public void anOverlayThatSaidNothingHoldsNoDraftAndAsksNothing() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        registry.register(new Pane("a", true, log));
        assertFalse(registry.anyHoldsUnsavedChanges());
        List<String> out = new ArrayList<>();
        registry.askBeforeLeaving(() -> out.add("leave"), () -> out.add("stay"));
        assertEquals(List.of("leave"), out);
    }

    @Test
    public void aClosedOverlayWithADraftIsNotAsked() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        Draft draft = new Draft("d", true, log);
        draft.open = false;
        registry.register(draft);
        assertFalse(registry.anyHoldsUnsavedChanges());
        assertEquals(0, draft.asked);
    }

    @Test
    public void continueLetsGoAndStayStopsTheQuestions() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        Draft first = new Draft("a", true, log);
        Draft second = new Draft("b", false, log);
        Draft third = new Draft("c", true, log);
        registry.register(first);
        registry.register(second);
        registry.register(third);
        assertTrue(registry.anyHoldsUnsavedChanges());
        List<String> out = new ArrayList<>();
        registry.askBeforeLeaving(() -> out.add("leave"), () -> out.add("stay"));
        assertEquals(List.of("a:ask", "b:ask"), log);
        assertEquals(List.of("stay"), out);
        assertEquals(0, third.asked);
        second.leaves = true;
        out.clear();
        registry.askBeforeLeaving(() -> out.add("leave"), () -> out.add("stay"));
        assertEquals(List.of("leave"), out);
    }

    /** An open draft that keeps its question pending until the test answers. */
    private static final class Pending extends Pane {
        Runnable leave;
        Runnable stay;
        int asked;

        Pending(List<String> log) {
            super("p", true, log);
        }

        @Override public boolean holdsUnsavedChanges() {
            return true;
        }

        @Override public void askBeforeLeaving(@NonNull Runnable leave, @NonNull Runnable stay) {
            asked++;
            this.leave = leave;
            this.stay = stay;
        }
    }

    @Test
    public void aSecondAskWhilePendingIsIgnored() {
        OverlayRegistry registry = new OverlayRegistry();
        Pending pending = new Pending(new ArrayList<>());
        registry.register(pending);
        registry.askBeforeLeaving(() -> { }, () -> { });
        registry.askBeforeLeaving(() -> { }, () -> { });
        assertEquals(1, pending.asked);
    }

    @Test
    public void closeAllWhilePendingLetsTheNextAskThrough() {
        OverlayRegistry registry = new OverlayRegistry();
        Pending pending = new Pending(new ArrayList<>());
        registry.register(pending);
        registry.askBeforeLeaving(() -> { }, () -> { });
        registry.closeAll(OverlayRegistry.CloseReason.STOP);
        pending.open = true;
        registry.askBeforeLeaving(() -> { }, () -> { });
        assertEquals(2, pending.asked);
    }

    @Test
    public void stayAndLeaveEachClearThePendingQuestion() {
        OverlayRegistry registry = new OverlayRegistry();
        Pending pending = new Pending(new ArrayList<>());
        registry.register(pending);
        List<String> out = new ArrayList<>();
        registry.askBeforeLeaving(() -> out.add("leave"), () -> out.add("stay"));
        pending.stay.run();
        registry.askBeforeLeaving(() -> out.add("leave"), () -> out.add("stay"));
        assertEquals(2, pending.asked);
        pending.leave.run();
        assertEquals(List.of("stay", "leave"), out);
        registry.askBeforeLeaving(() -> { }, () -> { });
        assertEquals(3, pending.asked);
    }

    /** A member: gives a view to the exit. */
    private static final class Member extends Pane {
        final android.view.View view = new android.view.View(
            androidx.test.core.app.ApplicationProvider.getApplicationContext());

        Member(String name, List<String> log) {
            super(name, true, log);
        }

        final android.view.View second = new android.view.View(
            androidx.test.core.app.ApplicationProvider.getApplicationContext());

        /** The editor gives its host, sheet and bar; the drawer gives its host. */
        @Override public void exitViews(@NonNull List<android.view.View> out) {
            if (!open) return;
            out.add(view);
            out.add(second);
        }
    }

    @Test
    public void anExitClosesNonMembersAtOnceAndMembersAtTheEnd() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        registry.register(new Pane("sheet", true, log));
        registry.register(new Member("drawer", log));
        List<android.view.View> views = new ArrayList<>();
        assertEquals(1, registry.beginExit(views, HomeExit.DURATION_MS));
        assertEquals(2, views.size());
        assertEquals(List.of("sheet:HOME"), log);
        registry.endExit();
        assertEquals(List.of("sheet:HOME", "drawer:HOME"), log);
        registry.endExit();
        assertEquals(2, log.size());
    }

    @Test
    public void anExitWithNoMembersClosesEverythingAndReportsZero() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        registry.register(new Pane("a", true, log));
        assertEquals(0, registry.beginExit(new ArrayList<>(), HomeExit.DURATION_MS));
        assertEquals(List.of("a:HOME"), log);
    }

    /** Back while the Home exit runs ends it at once, and nothing else handles that press. */
    @Test
    public void backDuringTheHomeExitFinishesItAndIsSpentThere() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        Pane sheet = new Pane("sheet", true, log);
        registry.register(sheet);
        registry.setExitFinisher(() -> {
            log.add("finish");
            registry.endExit();
        });
        List<android.view.View> views = new ArrayList<>();
        Pane leaving = new Pane("leaving", true, log) {
            @Override public void exitViews(@NonNull List<android.view.View> out) {
                out.add(null);
            }
        };
        registry.register(leaving);
        assertEquals(1, registry.beginExit(views, HomeExit.DURATION_MS));

        assertTrue(registry.consumeKeyDown(KeyEvent.KEYCODE_BACK, down(KeyEvent.KEYCODE_BACK)));
        assertTrue("the release is swallowed too", registry.consumeKeyUp(KeyEvent.KEYCODE_BACK));
        assertEquals(List.of("sheet:HOME", "finish", "leaving:HOME"), log);

        // Not exiting any more: Back goes to the overlays as it always did.
        assertFalse(registry.onBackPressed());
    }

    @Test
    public void backDuringTheHomeExitOnTheButtonRouteFinishesItToo() {
        List<String> log = new ArrayList<>();
        OverlayRegistry registry = new OverlayRegistry();
        Pane leaving = new Pane("leaving", true, log) {
            @Override public void exitViews(@NonNull List<android.view.View> out) {
                out.add(null);
            }
        };
        registry.register(leaving);
        registry.setExitFinisher(() -> {
            log.add("finish");
            registry.endExit();
        });
        registry.beginExit(new ArrayList<>(), HomeExit.DURATION_MS);
        assertTrue(registry.onBackPressed());
        assertEquals(List.of("finish", "leaving:HOME"), log);
    }
}
