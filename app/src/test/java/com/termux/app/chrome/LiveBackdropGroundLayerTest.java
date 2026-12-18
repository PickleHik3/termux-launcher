package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;

/**
 * The window's ground layer host is opened by Live blur: a glass above the pages finds the
 * wallpaper and the ground strip themselves beneath it, not the host as one view. Held as one,
 * the host went into the local layer, which draws over a frozen pages layer: Overview's sheet over
 * Home showed the wallpaper where Home's widgets were.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class LiveBackdropGroundLayerTest {

    private LiveBackdropFrameLayout mRoot;
    private GroundLayerLayout mGround;
    private WallpaperBackdropView mWallpaper;
    private GroundStripView mStrip;
    private LiveBackdropFrameLayout mPages;
    private LiveBackdropFrameLayout mSheets;
    private View mSheet;
    private View mStatusGlass;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        mRoot = new LiveBackdropFrameLayout(context);
        mGround = new GroundLayerLayout(context);
        mWallpaper = new WallpaperBackdropView(context);
        mStrip = new GroundStripView(context);
        mStatusGlass = new View(context);
        mPages = new LiveBackdropFrameLayout(context);
        mSheets = new LiveBackdropFrameLayout(context);
        mSheet = new View(context);
        // It hides itself until a wallpaper is loaded; on a phone one is.
        mWallpaper.setVisibility(View.VISIBLE);
        mGround.addView(mWallpaper, full());
        mGround.addView(mStrip, full());
        mGround.addView(mStatusGlass, new ViewGroup.LayoutParams(400, 40));
        mRoot.addView(mGround, full());
        mRoot.addView(mPages, full());
        mPages.addView(new View(context), full());
        mRoot.addView(mSheets, full());
        mSheets.addView(mSheet, new ViewGroup.LayoutParams(380, 500));
        mRoot.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        mRoot.layout(0, 0, 400, 800);
    }

    private static ViewGroup.LayoutParams full() {
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }

    @Test
    public void aSheetFindsTheWallpaperAndTheStripBeneathItNotTheirHost() {
        List<View> beneath = LiveBackdrop.beneathForTest(mRoot, mSheet);
        assertFalse("the host is opened", beneath.contains(mGround));
        assertEquals(Arrays.asList(mWallpaper, mStrip, mStatusGlass, mPages), beneath);
    }

    @Test
    public void aGlassInsideTheGroundLayerStillFindsItsSiblingsBeneathIt() {
        List<View> beneath = LiveBackdrop.beneathForTest(mRoot, mStatusGlass);
        assertTrue(beneath.contains(mWallpaper));
        assertTrue(beneath.contains(mStrip));
        assertFalse("nothing above it", beneath.contains(mPages));
    }
}
