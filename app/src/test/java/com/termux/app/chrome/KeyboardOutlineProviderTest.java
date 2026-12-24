package com.termux.app.chrome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;

/**
 * A view that draws no background of its own is not asked for a new outline when a layout pass
 * resizes it, so the provider has to follow the size.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class KeyboardOutlineProviderTest {

    /** A view that counts the outline rebuilds it is asked for. */
    private static final class CountingView extends View {
        int rebuilds;

        CountingView(Context context) {
            super(context);
        }

        @Override
        public void invalidateOutline() {
            rebuilds++;
            super.invalidateOutline();
        }
    }

    private static CountingView view() {
        return new CountingView(ApplicationProvider.getApplicationContext());
    }

    @Test
    public void aResizeRebuildsTheOutlineOfAFollowedView() {
        KeyboardOutlineProvider provider = new KeyboardOutlineProvider();
        CountingView host = view();
        host.setOutlineProvider(provider);
        provider.follow(host);

        host.layout(13, 0, 1067, 96);
        int afterFirst = host.rebuilds;
        assertTrue("the first layout sizes the view", afterFirst > 0);

        host.layout(0, 0, 1080, 96);
        assertTrue("the Docked width is a new size: the outline is built again for it",
            host.rebuilds > afterFirst);
    }

    @Test
    public void aLayoutThatKeepsTheSizeLeavesTheOutlineAlone() {
        KeyboardOutlineProvider provider = new KeyboardOutlineProvider();
        CountingView host = view();
        provider.follow(host);
        host.layout(0, 0, 1080, 96);
        int sized = host.rebuilds;

        host.layout(0, 40, 1080, 136);
        assertEquals("a move is not a resize", sized, host.rebuilds);
    }

    @Test
    public void followingTwiceListensOnce() {
        KeyboardOutlineProvider provider = new KeyboardOutlineProvider();
        CountingView host = view();
        provider.follow(host);
        provider.follow(host);
        host.layout(0, 0, 1080, 96);
        assertEquals(1, host.rebuilds);
    }

    @Test
    public void dockedsSquareBottomIsCutByTheViewsBounds() {
        int[] rect = new int[4];
        assertEquals(26f, KeyboardOutlineProvider.roundRect(
            KeyboardShape.docked(26f, false), 1080, 700, rect), 0f);
        assertArrayEquals("one radius, so the round bottom corners stand past the view's bottom",
            new int[] {0, 0, 1080, 726}, rect);
        KeyboardOutlineProvider.roundRect(KeyboardShape.card(26f), 1054, 700, rect);
        assertArrayEquals(new int[] {0, 0, 1054, 700}, rect);
        assertEquals(0f, KeyboardOutlineProvider.roundRect(null, 1080, 700, rect), 0f);
    }
}
