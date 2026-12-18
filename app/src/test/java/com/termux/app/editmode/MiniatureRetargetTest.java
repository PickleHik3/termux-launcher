package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;

import com.termux.app.place.BottomInsetFrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

/**
 * A pose that arrives while the miniature glides (the Dock reports the board's rect a frame after
 * Arrange's glide began) is where the glide ends: it is not cut short by a jump.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class MiniatureRetargetTest {

    private static MiniatureGeometry.Room room() {
        return new MiniatureGeometry.Room(1080, 2400, 63, 63, 0, 63, 1080, 2274, 120, 160, 2.625f);
    }

    @Test
    public void aNewTargetMidGlideKeepsTheGlideAndEndsThere() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        BottomInsetFrameLayout shell = new BottomInsetFrameLayout(activity);
        shell.layout(0, 63, 1080, 2337);
        final MiniatureGeometry.Pose[] last = new MiniatureGeometry.Pose[1];
        Miniature miniature = new Miniature(shell, (from, to, t) -> last[0] = to,
            new BottomInsetFrameLayout.MiniaturePresses() {
                @Override public boolean holds() { return false; }
                @Override public void tapped(float rawX, float rawY) { }
            });
        MiniatureGeometry.Pose rest = MiniatureGeometry.pose(room(), false);
        // Arrange's pose for the Dock before it grew, then for the taller Dock it reports a frame later.
        MiniatureGeometry.Pose raised = MiniatureGeometry.board(room(), 40, 1900, 1040, 2200, 120);
        MiniatureGeometry.Pose board = MiniatureGeometry.board(room(), 40, 1700, 1040, 2200, 120);
        org.junit.Assert.assertFalse(rest.sameAs(raised));
        org.junit.Assert.assertFalse(raised.sameAs(board));
        miniature.show(rest, 0f, 63f, false);
        miniature.show(raised, 0f, 63f, true);
        assertTrue("the glide is under way", miniature.gliding());
        float before = miniature.progress();

        miniature.show(board, 0f, 63f, false);

        assertTrue("the glide still runs", miniature.gliding());
        assertEquals("it has not started over", before, miniature.progress(), 0f);
        assertSame(board, miniature.target());
        assertSame("where it came from is kept", rest, miniature.from());
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(1f, miniature.progress(), 0f);
        assertSame("it ends at the new pose", board, last[0]);
    }
}
