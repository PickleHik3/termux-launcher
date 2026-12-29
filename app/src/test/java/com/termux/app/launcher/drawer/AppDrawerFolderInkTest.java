package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

/** The launcher's own entries in a drawer folder wear the drawer's ink, not white on a light card. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppDrawerFolderInkTest {

    private static final int INK = 0xFF202124;

    @Before public void setUp() {
        LauncherAppDataProvider.resetForTest();
    }

    @Test public void theFoldersPreviewWearsTheDrawersInk() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppShelf shelf = new AppShelf(new View(activity));
        shelf.setDrawerCardInk(0xFFF5F5F5, INK, INK);
        AppDrawerFolderCellView cell = new AppDrawerFolderCellView(activity);

        cell.bindFolder(shelf, folder(), AppDrawerGridMetrics.resolve(400f, 1f, 11f, 4),
            AppDrawerAppCellView.ALLOW_CLICKS, null);

        Drawable mini = ((ImageView) ((ViewGroup) cell.mosaicView()).getChildAt(0)).getDrawable();
        assertNotNull(mini);
        assertEquals(INK, firstOpaque(mini));
    }

    private static PinnedFolderItem folder() {
        PinnedFolderItem folder = new PinnedFolderItem("f", "Shells");
        folder.apps.add(new PinnedAppItem(LauncherEntries.terminal()));
        return folder;
    }

    private static int firstOpaque(Drawable icon) {
        Bitmap drawn = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, 48, 48);
        icon.draw(new Canvas(drawn));
        for (int y = 0; y < 48; y++) for (int x = 0; x < 48; x++)
            if (drawn.getPixel(x, y) >>> 24 == 0xFF) return drawn.getPixel(x, y);
        return 0;
    }
}
