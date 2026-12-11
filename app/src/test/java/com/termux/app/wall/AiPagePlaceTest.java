package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.AssistantEntry;
import com.termux.app.look.WallPagesMigration;
import com.termux.app.page.PageKind;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The AI page's place: what the chrome reads (the wall's answer, not the setting's), and every
 * way in on either desktop: under Terl the page or the offer to turn it on (ADR 0043); with
 * Terl off v1's page, added after Home 1 with Undo when there is none (ADR 0022).
 */
public class AiPagePlaceTest {

    /** A wall the place edits for real; only the view and the asks are faked. */
    private static final class FakeHost implements AiPagePlace.Host {
        final List<String> calls = new ArrayList<>();
        boolean terl;
        boolean settingOn;
        /** Whether the wall lays the page out with the setting on (false: Use as Terminal only). */
        boolean wallShowsWhenOn = true;
        WallPages pages;
        int current;
        int wentTo = -2;
        boolean animated;
        Runnable undo;
        Runnable offered;
        int shown;
        boolean refuseAdd;

        FakeHost(@NonNull WallPages pages, int current) {
            this.pages = pages;
            this.current = current;
        }

        @Override public boolean terl() { return terl; }
        @Override public boolean settingOn() { return settingOn; }
        @Override public void turnSettingOn() { calls.add("turnOn"); settingOn = true; }
        @Override public boolean laidOut() { return assistantId() >= 0; }
        @Override public boolean inFront() { return laidOut() && current == assistantId(); }
        @Override public boolean goToPage(boolean animate) {
            calls.add("goToPage");
            if (!laidOut()) return false;
            wentTo = assistantId();
            animated = animate;
            current = wentTo;
            return true;
        }
        /** Under Terl a kind id the wall's pages need not hold; v1's stored page otherwise. */
        private int assistantId() {
            if (terl) return settingOn && wallShowsWhenOn ? 99 : -1;
            WallPages.Page page = pages.assistant();
            return page == null ? -1 : page.id;
        }
        @Nullable @Override public WallPages pages() { return pages; }
        @Override public int currentPageId() { return current; }
        @Override public int addPage(int afterId) {
            if (refuseAdd) return -1;
            WallPages.Result added = pages.add(PageKind.ASSISTANT,
                pages.page(afterId) != null ? afterId : WallPages.END, null);
            if (!added.ok()) return -1;
            pages = added.pages;
            return added.page.id;
        }
        @Override public void removePage(int id) {
            WallPages.Result removed = pages.remove(id, 0, true);
            if (removed.ok()) pages = removed.pages.commitRemoval(id).pages;
        }
        @Override public void goToPageId(int id, boolean animate) {
            current = id;
            wentTo = id;
        }
        @Override public void offerToTurnOn(@NonNull Runnable turnOn) {
            calls.add("offer");
            offered = turnOn;
        }
        @Override public void showAdded(@NonNull Runnable undo) {
            shown++;
            this.undo = undo;
        }
    }

    private static List<Integer> ids(WallPages pages) {
        List<Integer> out = new ArrayList<>();
        for (WallPages.Page p : pages.pages()) out.add(p.id);
        return out;
    }

    /** Home 1, Home 2, Terminal (ids 1, 2, 3). */
    private static WallPages wall() {
        return WallPagesMigration.seed("home", 0, "home", 2);
    }

    private static FakeHost terl(boolean on) {
        FakeHost host = new FakeHost(wall(), 1);
        host.terl = true;
        host.settingOn = on;
        return host;
    }

    // ---- under Terl --------------------------------------------------------------------------

    @Test public void underTerlWithThePageOnItGoesThere() {
        FakeHost host = terl(true);
        assertEquals(AiPagePlace.Outcome.WENT, new AiPagePlace(host).open());
        assertEquals(Collections.singletonList("goToPage"), host.calls);
    }

    @Test public void underTerlWithThePageOffItOffersToTurnItOnAndGoesOnlyWhenTheUserAgrees() {
        FakeHost host = terl(false);
        assertEquals(AiPagePlace.Outcome.OFFERED, new AiPagePlace(host).open());
        assertEquals(Collections.singletonList("offer"), host.calls);
        assertFalse(host.settingOn);
        host.offered.run();
        assertTrue(host.settingOn);
        assertEquals(Arrays.asList("offer", "turnOn", "goToPage"), host.calls);
    }

    /** The tip's tap: on, then the page. */
    @Test public void turnOnAndShowTurnsTheSettingOnThenGoes() {
        FakeHost host = terl(false);
        AiPagePlace place = new AiPagePlace(host);
        place.turnOnAndShow();
        assertEquals(Arrays.asList("turnOn", "goToPage"), host.calls);
        assertTrue(place.inFront());
    }

    /**
     * The chrome reads the wall's answer: with the setting on but the page not laid out (Use as
     * Terminal only), the pill, the Switcher and Overview offer no AI page and a tap goes nowhere.
     */
    @Test public void theChromeOffersThePageOnlyWhileTheWallLaysItOut() {
        FakeHost host = terl(true);
        host.wallShowsWhenOn = false;
        AiPagePlace place = new AiPagePlace(host);
        assertTrue("the setting asks for it", place.wanted());
        assertFalse(place.shows());
        assertFalse(place.inFront());
        assertFalse(place.show());
        assertFalse("the tap did not try", host.calls.contains("goToPage"));
    }

    @Test public void theChromeShowsAndLightsThePageWhileItIsLaidOutAndInFront() {
        AiPagePlace place = new AiPagePlace(terl(true));
        assertTrue(place.shows());
        assertFalse(place.inFront());
        assertTrue(place.show());
        assertTrue(place.inFront());
    }

    @Test public void theWallWantsThePageOnlyUnderTerlWithTheSettingOn() {
        assertTrue(new AiPagePlace(terl(true)).wanted());
        assertFalse(new AiPagePlace(terl(false)).wanted());
        FakeHost v1 = new FakeHost(wall(), 1);
        v1.settingOn = true;
        assertFalse("v1 reads its stored page, not the setting", new AiPagePlace(v1).wanted());
    }

    @Test public void theTipIsDueOnceOnHomeUnderTerlWhileThePageIsOff() {
        assertTrue(AiPagePlace.nudgeDue(true, true, true, false, false));
        assertFalse("already shown", AiPagePlace.nudgeDue(true, true, true, false, true));
        assertFalse("already on", AiPagePlace.nudgeDue(true, true, true, true, false));
        assertFalse("on a Workspace", AiPagePlace.nudgeDue(true, false, true, false, false));
        assertFalse("v1", AiPagePlace.nudgeDue(false, true, true, false, false));
    }

    /** Left before the tip's time, or under a sheet: it is not used up unseen. */
    @Test public void aTipThatCouldNotBeSeenIsNotDue() {
        assertFalse(AiPagePlace.nudgeDue(true, true, false, false, false));
    }

    /** The tip's post is taken back on pause, so it never fires behind another app. */
    @Test public void theLauncherTakesTheTipBackOnPause() throws Exception {
        java.io.File file = new java.io.File("src/main/java/com/termux/app/TermuxActivity.java");
        if (!file.isFile()) file = new java.io.File("app/src/main/java/com/termux/app/TermuxActivity.java");
        String text = new String(java.nio.file.Files.readAllBytes(file.toPath()),
            java.nio.charset.StandardCharsets.UTF_8);
        int pause = text.indexOf("protected void onPause() {");
        assertTrue(pause >= 0);
        int end = text.indexOf("\n    }\n", pause);
        assertTrue(text.substring(pause, end).contains("removeCallbacks(mAiPageNudge)"));
    }

    // ---- with Terl off: v1's page ------------------------------------------------------------

    @Test public void withThePageOnTheWallItGoesThereAnimatedAndAddsNothing() {
        WallPages.Result added = wall().add(PageKind.ASSISTANT, 1, null);
        FakeHost host = new FakeHost(added.pages, 3);

        assertEquals(AiPagePlace.Outcome.WENT, new AiPagePlace(host).open());

        assertEquals(added.page.id, host.wentTo);
        assertTrue(host.animated);
        assertEquals(0, host.shown);
        assertSame(added.pages, host.pages);
    }

    @Test public void withoutOneItIsAddedAfterHomeOneLandedOnAndOffersUndo() {
        WallPages start = wall();
        int terminal = start.terminal().id;
        FakeHost host = new FakeHost(start, terminal);
        int homeOne = start.homePages().get(0).id;

        assertEquals(AiPagePlace.Outcome.ADDED, new AiPagePlace(host).open());

        WallPages.Page assistant = host.pages.assistant();
        assertNotNull(assistant);
        assertEquals(ids(host.pages).indexOf(homeOne) + 1, ids(host.pages).indexOf(assistant.id));
        assertEquals(assistant.id, host.current);
        assertEquals(1, host.shown);
        assertNotNull(host.undo);
    }

    @Test public void undoTakesThePageOffAndReturnsToWhereThePersonWas() {
        WallPages start = wall();
        int terminal = start.terminal().id;
        FakeHost host = new FakeHost(start, terminal);
        new AiPagePlace(host).open();

        host.undo.run();

        assertNull(host.pages.assistant());
        assertEquals(terminal, host.current);
        assertEquals(ids(start), ids(host.pages));
    }

    @Test public void withNoHomePageItGoesAfterThePageInFront() {
        WallPages start = WallPagesMigration.seed("home", 0, "home", 0);
        assertTrue("a wall with no Home page", start.homePages().isEmpty());
        int front = start.terminal().id;
        FakeHost host = new FakeHost(start, front);

        assertEquals(AiPagePlace.Outcome.ADDED, new AiPagePlace(host).open());

        assertEquals(ids(host.pages).indexOf(front) + 1,
            ids(host.pages).indexOf(host.pages.assistant().id));
    }

    @Test public void aRefusedAddShowsNoNoticeAndDoesNotMove() {
        FakeHost host = new FakeHost(wall(), 3);
        host.refuseAdd = true;

        assertEquals(AiPagePlace.Outcome.FAILED, new AiPagePlace(host).open());

        assertEquals(0, host.shown);
        assertFalse(host.animated);
        assertNull(host.pages.assistant());
    }

    @Test public void beforeTheWallIsBuiltNothingIsAdded() {
        FakeHost host = new FakeHost(wall(), 3);
        WallPages before = host.pages;
        host.pages = null;
        assertEquals(AiPagePlace.Outcome.FAILED, new AiPagePlace(host).open());
        assertEquals(0, host.shown);
        host.pages = before;
        assertNull(host.pages.assistant());
    }

    @Test public void theActionNameCarriesThePackageNotALiteral() {
        assertTrue(AssistantEntry.ACTION_OPEN_ASSISTANT.endsWith(".app.open_assistant"));
        assertTrue(AssistantEntry.ACTION_OPEN_ASSISTANT.startsWith(
            com.termux.shared.termux.TermuxConstants.TERMUX_PACKAGE_NAME));
    }
}
