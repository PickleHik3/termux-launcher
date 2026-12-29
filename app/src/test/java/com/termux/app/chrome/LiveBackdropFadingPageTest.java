package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Collections;

/**
 * The app drawer fades Home's page while the pages stand still. A glass over it keeps the picture it
 * holds of the page and composites it at the page's alpha: a page refused for its alpha would have
 * every glass over Home drop its picture and blur Home anew on each frame of the pull (12-29).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class LiveBackdropFadingPageTest {

    private static final class Pages extends LiveBackdropFrameLayout implements LiveBackdrop.Wall {
        @Nullable View parked;

        Pages(Context context) { super(context); }
        @Override public boolean isMovingForBackdrop() { return false; }
        @Override public boolean isParkedForBackdrop(@NonNull View child) { return child == parked; }
        @Override public void drawDecorForBackdrop(@NonNull Canvas canvas) { }
        @Override public void setBackdropContentListener(@Nullable Runnable listener) { }
    }

    private Pages mWall;
    private View mHome;
    private View mGlass;
    private LiveBackdrop mRecorder;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LiveBackdropFrameLayout root = new LiveBackdropFrameLayout(activity);
        mWall = new Pages(activity);
        mHome = new View(activity);
        mWall.addView(mHome, full());
        root.addView(mWall, full());
        LiveBackdropFrameLayout sheets = new LiveBackdropFrameLayout(activity);
        mGlass = new View(activity);
        sheets.addView(mGlass, new ViewGroup.LayoutParams(300, 500));
        root.addView(sheets, full());
        activity.setContentView(root, new ViewGroup.LayoutParams(400, 800));
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
        mRecorder = new LiveBackdrop(root);
        mRecorder.setWall(mWall);
    }

    private static ViewGroup.LayoutParams full() {
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }

    @Test
    public void aPageFadingUnderTheDrawerStaysInTheGlassesPicture() {
        for (float alpha : new float[] {1f, 0.5f, 0f, 0.5f, 1f}) {
            mHome.setAlpha(alpha);
            assertEquals("at alpha " + alpha, Collections.singletonList(mHome),
                mRecorder.pagesHeldForTest(mGlass));
        }
    }

    @Test
    public void aHostParkedOutOfSightTakesNoRoomInThePicture() {
        View parked = new View(mWall.getContext());
        mWall.addView(parked, full());
        parked.layout(0, 0, 400, 800);
        parked.setAlpha(0f);
        mWall.parked = parked;
        assertEquals(Collections.singletonList(mHome), mRecorder.pagesHeldForTest(mGlass));
    }
}
