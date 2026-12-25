package com.termux.app.chrome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.PaneRetroStyle;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The veil holds a screen-sized wallpaper frame only while it draws with it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class RetroVeilViewTest {

    @Nullable private Bitmap wallpaper = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888);
    private RetroVeilView veil;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        veil = new RetroVeilView(activity);
        root.addView(veil, new FrameLayout.LayoutParams(1080, 2400));
        veil.layout(0, 0, 1080, 2400);
        veil.setBehind(new RetroVeilView.Behind() {
            @Override public Bitmap frame() { return wallpaper; }
            @NonNull @Override public Rect frameRect() { return new Rect(0, 0, 1080, 2400); }
            @NonNull @Override public WallpaperParallax parallax() { return new WallpaperParallax(); }
            @Override public int surfaces(@NonNull float[] into) { return 0; }
        });
        veil.setLook(PaneRetroStyle.CRT_GREEN, 1f);
        veil.setShare(1f);
        veil.followBehind();
    }

    @Test public void homeInFrontLetsTheWallpaperGo() {
        assertSame(wallpaper, veil.heldFrame());
        veil.setShare(0f);
        assertNull(veil.heldFrame());
    }

    @Test public void aWallpaperNoLongerResidentIsLetGo() {
        wallpaper = null;
        veil.followBehind();
        assertNull(veil.heldFrame());
    }

    /** Lines doubled over a lone pane, or stood still while it moved, if it were not followed. */
    @Test public void aVeilUnderThePanesFollowsThemUnderAnUntintedTube() {
        veil.setLook(PaneRetroStyle.CRT, 1f);
        veil.followBehind();
        assertFalse("nothing over the panes to follow", veil.followsBehind());

        veil.setUnderPanes(true);
        veil.followBehind();
        assertTrue(veil.followsBehind());
        assertNull("no tint, so no wallpaper is held for it", veil.heldFrame());
    }
}
