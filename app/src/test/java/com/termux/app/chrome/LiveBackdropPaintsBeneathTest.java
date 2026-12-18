package com.termux.app.chrome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Before;
import com.termux.app.glass.BackdropRecording;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * A glass off the wall holds its pages frozen only when nothing in its local layer lies beneath
 * them: the local layer draws over a frozen pages layer. A joined Docked frame's glass behind the
 * whole screen does, so over Home it would frost Overview's view of the widgets; the wallpaper,
 * the strip and the chrome above the pages do not count.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class LiveBackdropPaintsBeneathTest {

    private LiveBackdropFrameLayout mRoot;
    private View mFrameGlass;
    private View mStatusStrip;
    private LiveBackdropFrameLayout mPages;
    private View mSheet;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        mRoot = new LiveBackdropFrameLayout(context);
        GroundLayerLayout ground = new GroundLayerLayout(context);
        WallpaperBackdropView wallpaper = new WallpaperBackdropView(context);
        wallpaper.setVisibility(View.VISIBLE);
        mFrameGlass = new View(context);
        mFrameGlass.setVisibility(View.GONE);
        ground.addView(wallpaper, full());
        ground.addView(new GroundStripView(context), full());
        ground.addView(mFrameGlass, full());
        // The status bar's strip: shown along the top, above where the pages stand.
        mStatusStrip = new View(context);
        mStatusStrip.setVisibility(View.GONE);
        ground.addView(mStatusStrip, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        mRoot.addView(ground, full());
        mPages = new LiveBackdropFrameLayout(context);
        mPages.addView(new View(context), full());
        android.widget.FrameLayout.LayoutParams under = new android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 760);
        under.topMargin = 40;
        mRoot.addView(mPages, under);
        // The chrome layer: above the pages, so drawn over them in any case.
        mRoot.addView(new View(context), full());
        LiveBackdropFrameLayout sheets = new LiveBackdropFrameLayout(context);
        mSheet = new View(context);
        sheets.addView(mSheet, new ViewGroup.LayoutParams(380, 500));
        mRoot.addView(sheets, full());
        layout();
    }

    private void layout() {
        mRoot.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        mRoot.layout(0, 0, 400, 800);
    }

    private static ViewGroup.LayoutParams full() {
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private boolean paintsBeneath() {
        return LiveBackdrop.paintsBeneath(LiveBackdrop.beneathForTest(mRoot, mSheet), mPages,
            mPages, new android.graphics.RectF(), new android.graphics.RectF(), mRecording);
    }

    /** The window's recording rule, as the glass service holds one. */
    private final BackdropRecording mRecording = new BackdropRecording();

    @Test
    public void theWallpaperTheStripAndTheChromeAboveLeaveThePagesFrozen() {
        assertFalse(paintsBeneath());
    }

    @Test
    public void aShownFrameGlassBeneathThePagesKeepsThemLive() {
        mFrameGlass.setVisibility(View.VISIBLE);
        layout();
        assertTrue(paintsBeneath());
    }

    @Test
    public void aShownStripAboveThePagesLeavesThemFrozen() {
        mStatusStrip.setVisibility(View.VISIBLE);
        layout();
        assertFalse(paintsBeneath());
    }

    @Test
    public void aClearFrameGlassPaintsNothing() {
        mFrameGlass.setVisibility(View.VISIBLE);
        mFrameGlass.setAlpha(0f);
        layout();
        assertFalse(paintsBeneath());
    }

    @Test
    public void aViewLeftOutOfRecordingsPaintsNothing() {
        mFrameGlass.setVisibility(View.VISIBLE);
        layout();
        mRecording.leaveOut(mFrameGlass);
        try {
            assertFalse(paintsBeneath());
        } finally {
            mRecording.keepIn(mFrameGlass);
        }
    }
}
