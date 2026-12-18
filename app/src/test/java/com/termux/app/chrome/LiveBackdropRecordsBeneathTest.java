package com.termux.app.chrome;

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

/**
 * Whether a glass surface's recording draws a view's place, as the Linux windows' own layers ask
 * it: glass in a layer above the pages records a window on them; a pane's slab beneath the window
 * on the same page does not.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class LiveBackdropRecordsBeneathTest {

    private LiveBackdropFrameLayout mRoot;
    private View mSlab;
    private View mWindow;
    private View mSheet;
    private LiveBackdrop mBackdrop;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        mRoot = new LiveBackdropFrameLayout(context);
        LiveBackdropFrameLayout pages = new LiveBackdropFrameLayout(context);
        LiveBackdropFrameLayout tile = new LiveBackdropFrameLayout(context);
        mSlab = new View(context);
        mWindow = new View(context);
        tile.addView(mSlab, full());
        tile.addView(mWindow, full());
        pages.addView(tile, full());
        mRoot.addView(pages, full());
        LiveBackdropFrameLayout sheets = new LiveBackdropFrameLayout(context);
        mSheet = new View(context);
        sheets.addView(mSheet, new ViewGroup.LayoutParams(300, 300));
        mRoot.addView(sheets, full());
        mRoot.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        mRoot.layout(0, 0, 400, 800);
        mBackdrop = new LiveBackdrop(mRoot);
    }

    private static ViewGroup.LayoutParams full() {
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }

    @Test
    public void aSheetAboveThePagesRecordsTheWindow() {
        assertTrue(mBackdrop.recordsBeneath(mSheet, mWindow));
    }

    @Test
    public void thePanesSlabBeneathTheWindowDoesNot() {
        assertFalse(mBackdrop.recordsBeneath(mSlab, mWindow));
    }
}
