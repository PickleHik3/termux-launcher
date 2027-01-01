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
    /** Longer than a whole play. */
    private static final long REST_AFTER_MS = 5 * TerminalSampleTile.JUMP_MS;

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

    @Test
    public void aTileStoppedHalfWayRestsOnItTheNextTime() {
        for (CursorTrailStyle style : CursorTrailStyle.values()) {
            TerminalSampleTile tile = tile(style, 16);
            tile.play(false);
            frames(1000, 16);
            tile.play(false);
            frames(REST_AFTER_MS, 16);
            assertTrue(style + " played again", picture(tile).sameAs(rested(style, 16, false)));
        }
    }

    /** Not stronger, nor elsewhere: nothing jumps as it comes to rest. The two are some 5 ms of flight apart. */
    @Test
    public void everyTrailRestsAsItLastFlew() {
        for (CursorTrailStyle style : CursorTrailStyle.values()) {
            for (boolean still : new boolean[] {false, true}) {
                long rests = still ? 2 * TerminalSampleTile.REST_MS
                    : TerminalSampleTile.JUMP_MS * 7 / 2 + TerminalSampleTile.REST_MS;
                TerminalSampleTile tile = tile(style, 5);
                Bitmap none = picture(tile);
                tile.play(still);
                frames(rests - 5, 5);
                tile.getChildAt(tile.getChildCount() - 1).setAlpha(1f);
                Bitmap flying = picture(tile);
                frames(10, 5);
                Bitmap rest = picture(tile);
                String name = style + (still ? " with reduced motion" : "");
                long flew = apart(flying, none);
                assertTrue(name + " is as strong at rest", Math.abs(apart(rest, none) - flew) < flew / 3);
                assertTrue(name + " is where it was", apart(rest, flying) < flew * 3 / 5);
            }
        }
    }

    /** How far two pictures are apart: the sum over their pixels' channels. */
    private static long apart(@NonNull Bitmap a, @NonNull Bitmap b) {
        long sum = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y);
                for (int shift = 0; shift < 24; shift += 8) {
                    sum += Math.abs((p >> shift & 0xFF) - (q >> shift & 0xFF));
                }
            }
        }
        return sum;
    }

    @NonNull
    private static Bitmap rested(@Nullable CursorTrailStyle style, long frameMs, boolean still) {
        TerminalSampleTile tile = tile(style, frameMs);
        tile.play(still);
        frames(REST_AFTER_MS, frameMs);
        return picture(tile);
    }

    @NonNull
    private static TerminalSampleTile tile(@Nullable CursorTrailStyle style, long frameMs) {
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
        return tile;
    }

    private static void frames(long forMs, long frameMs) {
        for (long ms = 0; ms < forMs; ms += frameMs) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(frameMs));
        }
    }

    @NonNull
    private static Bitmap picture(@NonNull TerminalSampleTile tile) {
        Bitmap out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        tile.draw(new Canvas(out));
        return out;
    }
}
