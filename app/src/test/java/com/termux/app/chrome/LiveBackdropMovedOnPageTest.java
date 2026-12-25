package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Rect;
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

/**
 * Live glass on a page of the wall shows what it stands over now: a Home float dragged about its
 * page takes a new picture of the widgets beneath it as it goes, while a page the wall
 * slides, the float and the widgets on it together, takes none.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class LiveBackdropMovedOnPageTest {

    private LiveBackdropFrameLayout mPage;
    private LiveBackdropFrameLayout mFloats;
    private View mFloat;
    private LiveBackdrop mRecorder;
    private LivePicture mPicture;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LiveBackdropFrameLayout root = new LiveBackdropFrameLayout(activity);
        FakeWall wall = new FakeWall(activity);
        mPage = new LiveBackdropFrameLayout(activity);
        mFloats = new LiveBackdropFrameLayout(activity);
        mFloat = new View(activity);
        mPage.addView(new View(activity), new ViewGroup.LayoutParams(400, 300));
        mFloats.addView(mFloat, new ViewGroup.LayoutParams(200, 100));
        mPage.addView(mFloats, new ViewGroup.LayoutParams(400, 800));
        wall.addView(mPage, new ViewGroup.LayoutParams(400, 800));
        root.addView(wall, new ViewGroup.LayoutParams(400, 800));
        activity.setContentView(root, new ViewGroup.LayoutParams(400, 800));
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);

        mRecorder = new LiveBackdrop(root);
        mRecorder.setWall(wall);
        Bitmap frame = Bitmap.createBitmap(4, 8, Bitmap.Config.ARGB_8888);
        mRecorder.setGroundSource(new LiveBackdrop.GroundSource() {
            @Override public Bitmap storedFrame(float blurRadiusPx, @NonNull Rect out) {
                out.set(0, 0, 400, 800);
                return frame;
            }

            @Override public float parallaxOffsetPx() {
                return 0f;
            }
        });
        mPicture = mRecorder.attach(mFloat, 8f, LiveBackdrop.RANK_FLOAT);
        // A view draws it, as the float's glass does.
        mPicture.drawable().setCallback(mFloat);
        mRecorder.commitLive();
        assertTrue("the first frame records it", mPicture.mRecordHoldsLocal);
    }

    /** Where the picture's local layer was recorded, once a frame drawn now has had its commit. */
    @NonNull
    private Matrix recordedAt() {
        mRecorder.commitLive();
        return new Matrix(mPicture.mLocalMatrix);
    }

    @Test
    public void aFloatDraggedOverItsPageIsRecordedWhereItStands() {
        for (float y : new float[] {120f, 340f, 40f}) {
            mFloat.setTranslationX(y / 2f);
            mFloat.setTranslationY(y);
            Matrix at = recordedAt();
            Matrix stands = new Matrix();
            stands.setTranslate(y / 2f, y);
            assertEquals("dragged to " + y, stands, at);
        }
        // The layer of floats moved over the widgets is the same move.
        Matrix before = recordedAt();
        mFloats.setTranslationY(-60f);
        assertNotEquals(before, recordedAt());
    }

    @Test
    public void aPageTheWallSlidesWithItsFloatRecordsNothing() {
        Matrix before = recordedAt();
        for (float slide : new float[] {-90f, -260f, 0f}) {
            mPage.setTranslationX(slide);
            assertEquals(before, recordedAt());
        }
    }

    private static final class FakeWall extends LiveBackdropFrameLayout implements LiveBackdrop.Wall {
        FakeWall(@NonNull Context context) {
            super(context);
        }

        @Override public boolean isMovingForBackdrop() {
            return false;
        }

        @Override public void drawDecorForBackdrop(@NonNull Canvas canvas) { }

        @Override public void setBackdropContentListener(@Nullable Runnable listener) { }
    }
}
