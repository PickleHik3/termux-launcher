package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The Media tab holds the feed's art only while it is in the window, and its paint never keeps it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class StatusMediaPanelTest {

    @Test
    public void detachAfterDrawingArtwork() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        PhysicalSurface.Spec spec = PhysicalSurfaceViews.spec(activity, PhysicalSurface.Level.RAISED);
        StatusMediaPanel panel = new StatusMediaPanel(activity, spec, spec.ink, 8f);
        FrameLayout root = new FrameLayout(activity);
        root.addView(panel, new FrameLayout.LayoutParams(300, ViewGroup.LayoutParams.WRAP_CONTENT));
        activity.setContentView(root, new ViewGroup.LayoutParams(400, 800));
        Bitmap art = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        panel.bind(new TopPaneMediaState("com.music", "Title", "Artist", "Music", art, 0L, 60_000L, true,
            0L, 1, "a", true), null);
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
        root.draw(new Canvas(Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)));
        assertTrue(panel.holdsArt());
        assertTrue(panel.holdsPlayback());
        assertNull(panel.artPaintShader());

        root.removeView(panel);
        assertFalse(panel.holdsArt());
        assertFalse(panel.holdsPlayback());
        assertNull(panel.artPaintShader());
    }

    @Test
    public void artIsKeptAtTileSizeOnly() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        PhysicalSurface.Spec spec = PhysicalSurfaceViews.spec(activity, PhysicalSurface.Level.RAISED);
        StatusMediaPanel panel = new StatusMediaPanel(activity, spec, spec.ink, 8f);
        Bitmap art = Bitmap.createBitmap(3000, 3000, Bitmap.Config.ARGB_8888);
        panel.bind(new TopPaneMediaState("com.music", "Title", "Artist", "Music", art, 0L, 60_000L, true,
            0L, 1, "a", true), null);
        int side = Math.round(StatusMediaPanel.ART_DP * activity.getResources().getDisplayMetrics().density);
        assertEquals(side, panel.heldArtWidth());
        assertEquals(side, panel.heldArtHeight());
        assertTrue(panel.heldArtBytes() <= side * side * 4);
        // The same art again keeps the one copy.
        panel.bind(new TopPaneMediaState("com.music", "Title", "Artist", "Music", art, 5L, 60_000L, true,
            0L, 1, "a", true), null);
        assertEquals(side, panel.heldArtWidth());
        panel.clear();
        assertFalse(panel.holdsArt());
    }

    @Test
    public void headerOpensCurrentPlayer() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        PhysicalSurface.Spec spec = PhysicalSurfaceViews.spec(activity, PhysicalSurface.Level.RAISED);
        StatusMediaPanel panel = new StatusMediaPanel(activity, spec, spec.ink, 8f);
        org.robolectric.shadows.ShadowActivity shadow = org.robolectric.Shadows.shadowOf(activity);
        // Nothing bound, or no launch intent: harmless.
        panel.openPlayer();
        panel.bind(new TopPaneMediaState("com.music", "Title", "Artist", "Music", null, 0L, 60_000L, true,
            0L, 1, "a", true), null);
        panel.openPlayer();
        assertNull(shadow.getNextStartedActivity());

        android.content.Intent query = new android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage("com.music");
        android.content.pm.ResolveInfo info = new android.content.pm.ResolveInfo();
        info.activityInfo = new android.content.pm.ActivityInfo();
        info.activityInfo.packageName = "com.music";
        info.activityInfo.name = "com.music.Main";
        org.robolectric.Shadows.shadowOf(activity.getPackageManager()).addResolveInfoForIntent(query, info);
        // The art tile and the words are the header's tap targets.
        android.view.View head = (android.view.View) panel.getChildAt(0);
        android.widget.LinearLayout row = (android.widget.LinearLayout) head;
        assertTrue(row.getChildAt(0).performClick());
        android.content.Intent started = shadow.getNextStartedActivity();
        assertEquals("com.music", started.getComponent().getPackageName());
        assertTrue(row.getChildAt(1).performClick());
        assertEquals("com.music", shadow.getNextStartedActivity().getComponent().getPackageName());
    }

    private static ReadingCardView card(Activity activity, float fontScale) {
        android.content.res.Configuration config = new android.content.res.Configuration(
            activity.getResources().getConfiguration());
        config.fontScale = fontScale;
        android.content.Context scaled = activity.createConfigurationContext(config);
        TopPaneFeed.setListenerConnected(true);
        ReadingCardView card = new ReadingCardView(scaled, () -> { });
        FrameLayout root = new FrameLayout(activity);
        root.addView(card, new FrameLayout.LayoutParams(400, 800));
        activity.setContentView(root, new ViewGroup.LayoutParams(400, 800));
        return card;
    }

    private static void lay(View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
    }

    @Test
    public void hiddenMediaDoesNotRetainArt() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Bitmap art = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        TopPaneFeed.setListenerConnected(true);
        // A failed open: bound, never attached.
        ReadingCardView unopened = new ReadingCardView(activity, () -> { });
        TopPaneFeed.setMedia(new TopPaneMediaState("com.music", "Title", "Artist", "Music", art, 0L, 60_000L,
            true, 0L, 1, "a", true));
        unopened.bind(new ReadingDetails(), false);
        assertFalse(unopened.mediaPanelHoldsPlayback());

        // A hidden tab: another page chosen while media plays.
        ReadingCardView card = card(activity, 1f);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        lay((View) card.getParent());
        assertFalse(card.mediaPanelHoldsPlayback());
        card.tabAt(4).performClick();
        assertTrue(card.mediaPanelHoldsPlayback());
        card.tabAt(0).performClick();
        assertFalse(card.mediaPanelHoldsPlayback());

        // Open on Media, then close (detach): nothing is held by the kept card.
        card.tabAt(4).performClick();
        assertTrue(card.mediaPanelHoldsPlayback());
        ((ViewGroup) card.getParent()).removeView(card);
        assertFalse(card.mediaPanelHoldsPlayback());
        TopPaneFeed.setMedia(null);
        TopPaneFeed.setListenerConnected(false);
    }

    @Test
    public void stoppingPlaybackClearsMediaPanel() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ReadingCardView card = card(activity, 1f);
        Bitmap art = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        TopPaneFeed.setMedia(new TopPaneMediaState("com.music", "Title", "Artist", "Music", art, 0L, 60_000L,
            true, 0L, 1, "a", true));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        lay((View) card.getParent());
        card.tabAt(4).performClick();
        assertTrue(card.mediaPanelHoldsPlayback());

        // Playback stops: the tab goes, and neither the panel nor its seek bar keeps the track or its art.
        TopPaneFeed.setMedia(null);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertFalse(card.mediaPanelHoldsPlayback());
        TopPaneFeed.setListenerConnected(false);
    }

    /** The bars take the card's free height, but on a short screen never push the buttons out of sight. */
    @Test
    public void theBarsFillTheCardAndTheButtonsStayInSight() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TopPaneFeed.setMedia(new TopPaneMediaState("com.music", "Title", "Artist", "Music", null, 0L, 60_000L,
            true, 0L, 1, "a", true));
        ReadingCardView card = card(activity, 1f);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        lay((View) card.getParent());
        card.tabAt(4).performClick();
        for (int height : new int[] {800, 330}) {
            card.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            card.layout(0, 0, 400, height);
            View bars = find(card, MediaBarsView.class);
            if (height == 800) assertTrue("the bars are " + bars.getHeight(), bars.getHeight() > 1.5f * StatusMediaPanel.BARS_DP);
            java.util.ArrayList<View> next = new java.util.ArrayList<>();
            card.findViewsWithText(next, activity.getString(com.termux.R.string.launcher_media_next),
                View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            android.graphics.Rect at = new android.graphics.Rect(0, 0, next.get(0).getWidth(), next.get(0).getHeight());
            card.offsetDescendantRectToMyCoords(next.get(0), at);
            assertTrue("the buttons end at " + at.bottom + " of " + height, at.bottom <= height);
        }
        TopPaneFeed.setMedia(null);
        TopPaneFeed.setListenerConnected(false);
    }

    private static View find(ViewGroup in, Class<?> kind) {
        for (int i = 0; i < in.getChildCount(); i++) {
            View child = in.getChildAt(i);
            if (kind.isInstance(child)) return child;
            View found = child instanceof ViewGroup ? find((ViewGroup) child, kind) : null;
            if (found != null) return found;
        }
        return null;
    }

    @Test
    public void mediaTabRowFitsAtMaximumFontScale() {
        assertTabRowFits();
    }

    /** Android 8.0 has no platform autosizing: the tab labels must still fit whole. */
    @Test
    @Config(sdk = Build.VERSION_CODES.O)
    public void mediaTabRowFitsAtMaximumFontScaleOnApi26() {
        assertTabRowFits();
    }

    private void assertTabRowFits() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        for (float scale : new float[] {1f, 1.3f, 2f}) {
            ReadingCardView card = card(activity, scale);
            TopPaneFeed.setMedia(new TopPaneMediaState("com.music", "Title", "Artist", "Music", null, 0L,
                60_000L, true, 0L, 1, "a", true));
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            lay((View) card.getParent());
            int cell = card.tabAt(0).getWidth();
            assertTrue("cells have a real width at " + scale, cell > 0);
            for (int i = 0; i < 5; i++) {
                android.widget.TextView tab = card.tabAt(i);
                assertTrue("tab " + i + " is one of five equal cells (to a pixel of rounding)",
                    Math.abs(cell - tab.getWidth()) <= 1);
                assertEquals(0, tab.getMinWidth());
                assertEquals(androidx.core.widget.TextViewCompat.AUTO_SIZE_TEXT_TYPE_UNIFORM,
                    androidx.core.widget.TextViewCompat.getAutoSizeTextType(tab));
                assertTrue("tab " + i + " at " + scale + " is single line", tab.getMaxLines() == 1);
                assertTrue("tab " + i + " at " + scale + " has a layout", tab.getLayout() != null);
                assertEquals("tab " + i + " at font scale " + scale + " is not ellipsized", 0,
                    tab.getLayout().getEllipsisCount(0));
                assertEquals("tab " + i + " is one line", 1, tab.getLayout().getLineCount());
                float room = tab.getWidth() - tab.getTotalPaddingLeft() - tab.getTotalPaddingRight();
                assertTrue("tab " + i + " text " + tab.getLayout().getLineWidth(0) + " fits its cell " + room
                    + " at font scale " + scale, tab.getLayout().getLineWidth(0) <= room);
            }
            TopPaneFeed.setMedia(null);
        }
        TopPaneFeed.setListenerConnected(false);
    }
}
