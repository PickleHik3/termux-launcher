package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Shader;
import android.os.Build;
import android.os.Looper;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.chrome.scene.LiveSceneFrame;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The Home Dock's Live glass over a moving wallpaper changed for a second and then stood still:
 * a Live picture re-records only in a frame something else draws, and nothing asked for one at
 * each new scene frame. A picture standing on the scene has its surface redrawn at the next
 * publish, as a pane's Live slab already had.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LivePictureSceneRedrawTest {

    static final class Counting extends View {
        int invalidations;

        Counting(Context context) {
            super(context);
        }

        @Override
        public void invalidate() {
            invalidations++;
            super.invalidate();
        }
    }

    @After
    public void tearDown() {
        LiveSceneFrame.clear();
    }

    private static void publish() {
        Bitmap frame = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        LiveSceneFrame.publish(frame, new BitmapShader(frame, Shader.TileMode.CLAMP,
            Shader.TileMode.CLAMP));
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void aPictureOnTheSceneIsRedrawnAtTheNextFrame() {
        Counting surface = new Counting(ApplicationProvider.getApplicationContext());
        LivePicture picture = new LivePicture(surface, 8f);
        publish();
        int before = surface.invalidations;
        picture.followScene();
        publish();
        assertEquals(before + 1, surface.invalidations);
    }

    @Test
    public void aPictureThatStoppedStandingOnTheSceneIsLeftAlone() {
        // The list is refilled by each draw: one that no longer plans on the scene is not redrawn.
        Counting surface = new Counting(ApplicationProvider.getApplicationContext());
        LivePicture picture = new LivePicture(surface, 8f);
        publish();
        picture.followScene();
        publish();
        int after = surface.invalidations;
        publish();
        assertEquals(after, surface.invalidations);
    }
}
