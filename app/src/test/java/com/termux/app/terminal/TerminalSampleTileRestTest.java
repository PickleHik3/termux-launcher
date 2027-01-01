package com.termux.app.terminal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowChoreographer;

import java.time.Duration;

/**
 * A trail's tile rests on one picture, whatever frames the phone drew on the way there. It used to keep the
 * frame that showed when its time was up, so the same page looked a little different each time it opened
 * and two pictures of one build could not be compared ({@code scripts/app-driver.sh compare}).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TerminalSampleTileRestTest {

    private static final int WIDTH = 252;
    private static final int HEIGHT = 180;

    @Test
    public void everyTrailRestsOnTheSamePictureWhateverTheFramesWere() {
        Bitmap none = rested(null, 16, false);
        for (CursorTrailStyle style : CursorTrailStyle.values()) {
            Bitmap even = rested(style, 16, false);
            assertFalse(style + " shows its trail at rest", even.sameAs(none));
            assertTrue(style + " at another frame rate", even.sameAs(rested(style, 11, false)));
            assertTrue(style + " at a slow one", even.sameAs(rested(style, 37, false)));
            assertTrue(style + " with reduced motion", rested(style, 16, true).sameAs(rested(style, 37, true)));
        }
    }

    @NonNull
    private static Bitmap rested(@Nullable CursorTrailStyle style, long frameMs, boolean still) {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(frameMs));
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        activity.setTheme(R.style.Theme_Material3_DayNight_NoActionBar);
        controller.setup();
        TerminalSampleTile tile = new TerminalSampleTile(activity);
        FrameLayout root = new FrameLayout(activity);
        root.addView(tile, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, WIDTH, HEIGHT);
        tile.trail(style);
        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, WIDTH, HEIGHT);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        tile.play(still);
        // A frame at a time, until after the last jump.
        for (long ms = 0; ms < 5 * TerminalSampleTile.JUMP_MS; ms += frameMs) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(frameMs));
        }
        Bitmap out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        tile.draw(new Canvas(out));
        return out;
    }
}
