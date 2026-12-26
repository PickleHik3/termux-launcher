package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.drawer.AppDrawerGestureArbiter.Claim;

import org.junit.Test;

/**
 * Whose a drag on the open drawer is. What these guard is a vertical drag that drifts sideways
 * flipping to the page swipe half way down, and a diagonal flick satisfying both tests at once.
 */
public class AppDrawerGestureArbiterTest {

    private static final float SLOP = 24f;

    @Test
    public void straightDownClaimsTheDrawer() {
        AppDrawerGestureArbiter arbiter = new AppDrawerGestureArbiter();
        arbiter.begin(300f, 900f);
        assertEquals(Claim.PENDING, arbiter.evaluate(300f, 910f, SLOP));
        assertEquals(Claim.DRAWER_DRAG, arbiter.evaluate(300f, 1000f, SLOP));
        assertTrue(arbiter.isDrawerDrag());
    }

    @Test
    public void straightAcrossClaimsThePage() {
        AppDrawerGestureArbiter arbiter = new AppDrawerGestureArbiter();
        arbiter.begin(300f, 900f);
        assertEquals(Claim.PENDING, arbiter.evaluate(310f, 900f, SLOP));
        assertEquals(Claim.PAGE_SWIPE, arbiter.evaluate(400f, 900f, SLOP));
    }

    @Test
    public void diagonalNeutralConeClaimsNeither() {
        // Exactly 45 degrees, far past slop on both axes: 1.2 and 1.1 leave this to no one.
        AppDrawerGestureArbiter arbiter = new AppDrawerGestureArbiter();
        arbiter.begin(300f, 900f);
        assertEquals(Claim.PENDING, arbiter.evaluate(400f, 1000f, SLOP));
        assertEquals(Claim.PENDING, arbiter.evaluate(200f, 1000f, SLOP));
        assertEquals(Claim.PENDING, arbiter.claim());
    }

    @Test
    public void upwardDragNeverClaimsTheDrawer() {
        AppDrawerGestureArbiter arbiter = new AppDrawerGestureArbiter();
        arbiter.begin(300f, 900f);
        assertEquals(Claim.PENDING, arbiter.evaluate(300f, 400f, SLOP));
        // A steep upward drag with a little sideways drift stays unclaimed rather than paging.
        assertEquals(Claim.PENDING, arbiter.evaluate(310f, 400f, SLOP));
        assertEquals(Claim.PENDING, arbiter.claim());
    }

    @Test
    public void latchIsOneWay() {
        AppDrawerGestureArbiter drawer = new AppDrawerGestureArbiter();
        drawer.begin(300f, 900f);
        assertEquals(Claim.DRAWER_DRAG, drawer.evaluate(300f, 1000f, SLOP));
        assertEquals(Claim.DRAWER_DRAG, drawer.evaluate(900f, 1000f, SLOP));

        AppDrawerGestureArbiter page = new AppDrawerGestureArbiter();
        page.begin(300f, 900f);
        assertEquals(Claim.PAGE_SWIPE, page.evaluate(500f, 900f, SLOP));
        assertEquals(Claim.PAGE_SWIPE, page.evaluate(500f, 1600f, SLOP));
    }

    @Test
    public void beginResetsAPreviousLatch() {
        AppDrawerGestureArbiter arbiter = new AppDrawerGestureArbiter();
        arbiter.begin(300f, 900f);
        assertEquals(Claim.DRAWER_DRAG, arbiter.evaluate(300f, 1000f, SLOP));
        arbiter.begin(300f, 900f);
        assertEquals(Claim.PENDING, arbiter.claim());
        arbiter.reset();
        assertEquals(Claim.PENDING, arbiter.claim());
        // With no snapshot, a move before the next begin() can claim nothing.
        assertEquals(Claim.PENDING, arbiter.evaluate(300f, 1600f, SLOP));
    }

    @Test
    public void pagerUsesTheExactAsymmetricThresholdsAndOneWayLatch() {
        AppDrawerGestureArbiter vertical = new AppDrawerGestureArbiter();
        vertical.begin(0f, 0f);
        assertEquals(Claim.PENDING, vertical.evaluate(0f, SLOP * 1.14f, SLOP));
        assertEquals(Claim.DRAWER_DRAG, vertical.evaluate(0f, SLOP * 1.15f, SLOP));
        assertEquals(Claim.DRAWER_DRAG, vertical.evaluate(SLOP * 10f, SLOP * 1.15f, SLOP));

        AppDrawerGestureArbiter horizontal = new AppDrawerGestureArbiter();
        horizontal.begin(0f, 0f);
        assertEquals(Claim.PAGE_SWIPE, horizontal.evaluate(SLOP, 0f, SLOP));
        assertEquals(Claim.PAGE_SWIPE, horizontal.evaluate(SLOP, SLOP * 10f, SLOP));
    }
}
