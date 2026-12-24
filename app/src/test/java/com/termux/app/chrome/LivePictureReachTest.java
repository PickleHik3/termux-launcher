package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.robolectric.Shadows.shadowOf;

/**
 * Review of pong round 4: a window grown by a gap drag is drawn past its bounds by translation and
 * outline alone, and its Live glass recorded only its laid-out size and a blur radius, so the room
 * it grew into had no picture. A surface that asks to be drawn past its bounds ({@link
 * LivePicture.Reach}) has its picture record that much more of what is beneath.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LivePictureReachTest {

    /** A pane frame, as the tiling desktop's: drawn up to {@code reach} past its bounds while a gap drags. */
    static final class Growing extends View implements LivePicture.Reach {
        int reach;

        Growing(Context context) {
            super(context);
        }

        @Override public int liveReachPx() {
            return reach;
        }

        int over;

        @Override public int liveReachTopPx() {
            return over;
        }
    }

    /** A title line under the top bar bends in at its corner what lies under the bar: the picture starts above it. */
    @Test
    public void aSurfaceThatReachesOverItsTopIsRecordedFromThere() {
        Growing surface = new Growing(org.robolectric.RuntimeEnvironment.getApplication());
        LivePicture picture = new LivePicture(surface, 4f);
        assertEquals(0, picture.reachTopPx());
        surface.over = 30;
        assertEquals(30, picture.reachTopPx());
        picture.setReachTop(50);
        assertEquals("a second glass over it reaches further", 50, picture.reachTopPx());
        assertEquals("the sides as before", 4, picture.marginPx());
    }

    @Test
    public void aSurfaceGrownByADragHasItsPictureReachTheRoomItGrewInto() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).create();
        Activity activity = controller.get();
        LiveBackdropFrameLayout root = new LiveBackdropFrameLayout(activity);
        View beneath = new View(activity);
        beneath.setBackgroundColor(Color.RED);
        root.addView(beneath, new FrameLayout.LayoutParams(400, 400));
        Growing surface = new Growing(activity);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(40, 40);
        params.leftMargin = 100;
        params.topMargin = 100;
        root.addView(surface, params);
        activity.setContentView(root);
        LiveBackdrop recorder = new LiveBackdrop(root);
        controller.start().resume().visible();
        shadowOf(Looper.getMainLooper()).idle();
        LivePicture picture = new LivePicture(surface, 4f);
        assertEquals("one blur radius at rest", 4, picture.marginPx());

        // The drag begins: the window may grow 30 px past its bounds.
        surface.reach = 30;
        int margin = picture.marginPx();
        assertEquals(34, margin);
        int side = 40 + 2 * margin;
        Bitmap recording = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        assertTrue(recorder.drawBelow(surface, new Canvas(recording), margin));
        // 20 px past the window's laid-out right edge, where the grown frame now stands.
        assertEquals("the grown room holds what is beneath", Color.RED, recording.getPixel(margin + 40 + 20, margin + 20));
    }
}
