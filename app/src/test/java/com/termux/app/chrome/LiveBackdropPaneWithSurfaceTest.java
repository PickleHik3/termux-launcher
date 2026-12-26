package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.os.Build;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * A pane that holds a SurfaceView (the Display, a Linux app) is drawn into a glass over it piece by
 * piece. The glass shows it as it stands on the screen all the same: as faded, as cut and where it
 * is now, on the way to full screen and back too.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LiveBackdropPaneWithSurfaceTest {

    private FrameLayout mPane;
    private SurfaceView mSurface;
    private CountingView mCard;
    private View mGlass;
    private LiveBackdrop mRecorder;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LiveBackdropFrameLayout root = new LiveBackdropFrameLayout(activity);
        root.setBackgroundColor(Color.WHITE);
        LiveBackdropFrameLayout strip = new LiveBackdropFrameLayout(activity);
        mPane = new FrameLayout(activity);
        mPane.setBackgroundColor(Color.RED);
        mSurface = new SurfaceView(activity);
        mCard = new CountingView(activity);
        mPane.addView(mSurface, new ViewGroup.LayoutParams(40, 40));
        mPane.addView(mCard, new ViewGroup.LayoutParams(10, 10));
        strip.addView(mPane, new ViewGroup.LayoutParams(40, 40));
        root.addView(strip, new ViewGroup.LayoutParams(40, 40));
        mGlass = new View(activity);
        root.addView(mGlass, new ViewGroup.LayoutParams(40, 40));
        activity.setContentView(root, new ViewGroup.LayoutParams(40, 40));
        root.measure(View.MeasureSpec.makeMeasureSpec(40, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(40, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 40, 40);
        // One frame first, as on a phone: a view sizes its background as it draws.
        root.draw(new Canvas(Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)));
        mRecorder = new LiveBackdrop(root);
        mRecorder.recording().register(mSurface);
    }

    private int beneathGlassAt(int x, int y) {
        Bitmap bitmap = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
        mRecorder.drawBelow(mGlass, new Canvas(bitmap), 0);
        return bitmap.getPixel(x, y);
    }

    @Test
    public void aPaneFadingInShowsThroughAGlassAsFadedAsItIs() {
        assertEquals(Color.RED, beneathGlassAt(20, 20));
        mPane.setAlpha(0f);
        assertEquals("not in sight yet", Color.WHITE, beneathGlassAt(20, 20));
        mPane.setAlpha(0.5f);
        assertEquals("half way", 128, Color.green(beneathGlassAt(20, 20)), 2);
        // What holds the panes fades as one of them does.
        mPane.setAlpha(1f);
        ((View) mPane.getParent()).setAlpha(0.5f);
        assertEquals("with its strip", 128, Color.green(beneathGlassAt(20, 20)), 2);
    }

    @Test
    public void aPaneCutOnItsWayIsCutUnderTheGlassToo() {
        mPane.setClipBounds(new Rect(0, 0, 40, 15));
        assertEquals(Color.RED, beneathGlassAt(20, 10));
        assertEquals("below its clip", Color.WHITE, beneathGlassAt(20, 25));
        mPane.setClipBounds(null);
        mPane.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, 40, 15, 4f);
            }
        });
        mPane.setClipToOutline(true);
        assertEquals(Color.RED, beneathGlassAt(20, 10));
        assertEquals("below its box", Color.WHITE, beneathGlassAt(20, 25));
    }

    @Test
    public void aGlassThatStandsStillFollowsThePaneThatMovesBeneathIt() {
        LivePicture picture = mRecorder.attach(mGlass, 8f, LiveBackdrop.RANK_FLOAT);
        picture.drawable().setCallback(mGlass);
        mRecorder.commitLive();
        int drawn = mCard.draws;
        assertNotEquals("the first frame records the pane", 0, drawn);
        mRecorder.commitLive();
        assertEquals("nothing moved, nothing is recorded", drawn, mCard.draws);

        mPane.setTranslationY(6f);
        drawn = recordedAgain("the pane slides", drawn);
        mPane.setAlpha(0.4f);
        drawn = recordedAgain("it fades", drawn);
        mCard.setTranslationY(3f);
        drawn = recordedAgain("its card keeps the middle of a box that grows", drawn);
        mPane.setClipBounds(new Rect(0, 0, 40, 15));
        drawn = recordedAgain("it is cut", drawn);
        mPane.setBottom(30);
        recordedAgain("it is laid out shorter", drawn);
    }

    private int recordedAgain(@NonNull String why, int drawn) {
        mRecorder.commitLive();
        assertNotEquals(why, drawn, mCard.draws);
        int now = mCard.draws;
        mRecorder.commitLive();
        assertEquals("once: " + why, now, mCard.draws);
        return now;
    }

    @Test
    public void aPaneThatMovesWithTheGlassOverItStandsStillToIt() {
        // The strip carries both: what lies beneath the glass stays where it was to it.
        LiveBackdropFrameLayout strip = (LiveBackdropFrameLayout) mPane.getParent();
        View over = new View(strip.getContext());
        strip.addView(over, new ViewGroup.LayoutParams(20, 20));
        over.layout(0, 0, 20, 20);
        LivePicture picture = mRecorder.attach(over, 8f, LiveBackdrop.RANK_FLOAT);
        picture.drawable().setCallback(over);
        mRecorder.commitLive();
        long standing = picture.mLocalStanding;
        strip.setTranslationY(12f);
        mRecorder.commitLive();
        assertEquals(standing, picture.mLocalStanding);
    }

    private static final class CountingView extends View {
        int draws;

        CountingView(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        @Override public void draw(@NonNull Canvas canvas) {
            draws++;
            super.draw(canvas);
        }
    }
}
