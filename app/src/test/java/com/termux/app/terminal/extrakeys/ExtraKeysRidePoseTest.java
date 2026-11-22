package com.termux.app.terminal.extrakeys;

import static org.junit.Assert.assertEquals;

import com.termux.app.launcher.home.HomePageTransition;
import com.termux.app.page.PageKind;

import org.junit.Test;

public class ExtraKeysRidePoseTest {

    private static final int W = 1000;
    private static final float EPS = 0.001f;

    private final ExtraKeysRidePose pose = new ExtraKeysRidePose();

    private void assertPose(float leavingTx, float leavingAlpha, float arrivingTx,
                            float arrivingAlpha) {
        assertEquals(leavingTx, pose.leavingTx, EPS);
        assertEquals(leavingAlpha, pose.leavingAlpha, EPS);
        assertEquals(arrivingTx, pose.arrivingTx, EPS);
        assertEquals(arrivingAlpha, pose.arrivingAlpha, EPS);
    }

    @Test
    public void slideMovesBothRowsWithTheirPagesFromEitherSide() {
        pose.at(HomePageTransition.SLIDE, PageKind.TERMINAL, PageKind.ASSISTANT, 0.25f, true, W);
        assertPose(-250f, 1f, 750f, 1f);
        pose.at(HomePageTransition.SLIDE, PageKind.ASSISTANT, PageKind.TERMINAL, 0.25f, false, W);
        assertPose(250f, 1f, -750f, 1f);
    }

    @Test
    public void theEndsAreTheLeavingRowAtRestAndTheArrivingRowAtRest() {
        pose.at(HomePageTransition.DEPTH, PageKind.TERMINAL, PageKind.ASSISTANT, 0f, true, W);
        assertPose(0f, 1f, 1000f, 1f);
        pose.at(HomePageTransition.DEPTH, PageKind.TERMINAL, PageKind.ASSISTANT, 1f, true, W);
        assertPose(-1000f, 1f, 0f, 1f);
    }

    @Test
    public void depthSinksThePageOnTheLeftInPlaceAndSlidesTheOneFromTheRightOver() {
        pose.at(HomePageTransition.DEPTH, PageKind.TERMINAL, PageKind.ASSISTANT, 0.25f, true, W);
        assertPose(0f, 0.75f, 750f, 1f);
        pose.at(HomePageTransition.DEPTH, PageKind.ASSISTANT, PageKind.TERMINAL, 0.25f, false, W);
        assertPose(250f, 1f, 0f, 0.25f);
    }

    @Test
    public void fadeDriftsAndCrossFades() {
        pose.at(HomePageTransition.FADE, PageKind.TERMINAL, PageKind.ASSISTANT, 0.25f, true, W);
        assertPose(-50f, 0.75f, 150f, 0.25f);
    }

    @Test
    public void theDisplaysLiveSurfaceOnlySlides() {
        pose.at(HomePageTransition.DEPTH, PageKind.TERMINAL, PageKind.DISPLAY, 0.25f, true, W);
        assertPose(0f, 0.75f, 750f, 1f);
        pose.at(HomePageTransition.FADE, PageKind.DISPLAY, PageKind.ASSISTANT, 0.25f, true, W);
        assertPose(-250f, 1f, 150f, 0.25f);
    }

    @Test
    public void aShareOutsideTheSlideIsClamped() {
        pose.at(HomePageTransition.SLIDE, PageKind.TERMINAL, PageKind.ASSISTANT, 1.5f, true, W);
        assertPose(-1000f, 1f, 0f, 1f);
    }
}
