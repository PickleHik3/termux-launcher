package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;

import android.app.Application;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.ViewGroup;
import android.widget.ImageView;

import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.X11Apps;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The empty Display place's cells show a Linux app's artwork, which the icon store holds, not its entry (ADR 0055). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DisplayPlaceEmptyTest {

    @After
    public void tearDown() {
        LauncherAppDataProvider.resetForTest();
    }

    @Test
    public void aLinuxAppCellShowsTheStoresArtwork() {
        Context context = RuntimeEnvironment.getApplication();
        AppRef ref = X11Apps.ref("org.gimp.GIMP.desktop");
        LauncherAppEntry entry = new LauncherAppEntry(ref, "GIMP", null);
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        provider.icons().prime(ref, new ColorDrawable(0xFF336699));
        Drawable held = provider.icons().peek(entry);
        assertNotNull(held);

        DisplayPlaceEmpty empty = new DisplayPlaceEmpty(context);
        ViewGroup cell = (ViewGroup) empty.cell(entry);
        Drawable shown = ((ImageView) cell.getChildAt(0)).getDrawable();

        assertNotNull(shown);
        assertEquals(held.getClass(), shown.getClass());
        // A copy of its own: the drawer draws the same artwork at other bounds.
        assertNotSame(held, shown);
    }
}
