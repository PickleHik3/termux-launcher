package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.assistant.AssistantEntry;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The AI page's place: what the chrome reads (the wall's answer, not the setting's), and the way
 * in: the page, or the offer to turn it on (ADR 0043).
 */
public class AiPagePlaceTest {

    /** A wall that lays the page out while the setting is on. */
    private static final class FakeHost implements AiPagePlace.Host {
        final List<String> calls = new ArrayList<>();
        boolean settingOn;
        /** Whether the wall lays the page out with the setting on (false: Use as Terminal only). */
        boolean wallShowsWhenOn = true;
        boolean front;
        boolean first;
        Runnable offered;

        FakeHost(boolean settingOn) {
            this.settingOn = settingOn;
        }

        @Override public boolean settingOn() { return settingOn; }
        @Override public void turnSettingOn() { calls.add("turnOn"); settingOn = true; }
        @Override public boolean laidOut() { return settingOn && wallShowsWhenOn; }
        @Override public boolean inFront() { return front; }
        @Override public boolean behind() { return front; }
        @Override public boolean besideWorkspace() { return false; }
        @Override public boolean goToPage(boolean animate) {
            calls.add("goToPage");
            if (!laidOut()) return false;
            front = true;
            return true;
        }
        @Override public boolean opensFirst() { return first; }
        @Override public void offerToTurnOn(@NonNull Runnable turnOn) {
            calls.add("offer");
            offered = turnOn;
        }
    }

    @Test public void withThePageOnItGoesThere() {
        FakeHost host = new FakeHost(true);
        assertEquals(AiPagePlace.Outcome.WENT, new AiPagePlace(host).open());
        assertEquals(Collections.singletonList("goToPage"), host.calls);
    }

    @Test public void withThePageOffItOffersToTurnItOnAndGoesOnlyWhenTheUserAgrees() {
        FakeHost host = new FakeHost(false);
        assertEquals(AiPagePlace.Outcome.OFFERED, new AiPagePlace(host).open());
        assertEquals(Collections.singletonList("offer"), host.calls);
        assertFalse(host.settingOn);
        host.offered.run();
        assertTrue(host.settingOn);
        assertEquals(Arrays.asList("offer", "turnOn", "goToPage"), host.calls);
    }

    /** Who opens the Assistant for the first time has asked for it. */
    @Test public void theFirstTimeThePageComesWithoutAQuestion() {
        FakeHost host = new FakeHost(false);
        host.first = true;
        assertEquals(AiPagePlace.Outcome.WENT, new AiPagePlace(host).open());
        assertEquals(Arrays.asList("turnOn", "goToPage"), host.calls);
    }

    /** The tip's tap: on, then the page. */
    @Test public void turnOnAndShowTurnsTheSettingOnThenGoes() {
        FakeHost host = new FakeHost(false);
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
        FakeHost host = new FakeHost(true);
        host.wallShowsWhenOn = false;
        AiPagePlace place = new AiPagePlace(host);
        assertFalse(place.shows());
        assertFalse(place.inFront());
        assertFalse(place.show());
        assertFalse("the tap did not try", host.calls.contains("goToPage"));
    }

    @Test public void theChromeShowsAndLightsThePageWhileItIsLaidOutAndInFront() {
        AiPagePlace place = new AiPagePlace(new FakeHost(true));
        assertTrue(place.shows());
        assertFalse(place.inFront());
        assertTrue(place.show());
        assertTrue(place.inFront());
    }

    /** Turned off with a Workspace over it: what Home's row stands on is no Assistant page any more. */
    @Test public void aPageTheWallNoLongerLaysOutIsNotBehindEither() {
        FakeHost host = new FakeHost(true);
        AiPagePlace place = new AiPagePlace(host);
        place.show();
        assertTrue(place.behind());
        host.settingOn = false;
        assertFalse(place.behind());
    }

    @Test public void aPageTheWallCannotShowIsAFailedWayIn() {
        FakeHost host = new FakeHost(true);
        host.wallShowsWhenOn = false;
        assertEquals(AiPagePlace.Outcome.FAILED, new AiPagePlace(host).open());
    }

    @Test public void theActionNameCarriesThePackageNotALiteral() {
        assertTrue(AssistantEntry.ACTION_OPEN_ASSISTANT.endsWith(".app.open_assistant"));
        assertTrue(AssistantEntry.ACTION_OPEN_ASSISTANT.startsWith(
            com.termux.shared.termux.TermuxConstants.TERMUX_PACKAGE_NAME));
    }
}
