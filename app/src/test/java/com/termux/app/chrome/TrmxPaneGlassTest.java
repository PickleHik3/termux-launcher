package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassEntry;
import com.termux.app.glass.GlassService;
import com.termux.app.window.FramePipeline;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * A Trmx pane's glass (review P3-1, pong 11-28 "no frost under terminal panes"): the pane
 * wears its glass even while the stored frame of its Windows Blur is still baking, and the frame
 * that lands reaches that same drawable. The old pane glass answered null while the frame baked,
 * so a shell's frame wore nothing and nothing ever dressed it again.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class TrmxPaneGlassTest {

    private GlassService glass;
    private TrmxGlassWear wear;
    private FrameLayout pane;
    @Nullable private Object baked;
    private boolean sampleable = true;
    private boolean stillPossible = true;
    private final List<Object> storedWith = new ArrayList<>();
    private final List<Integer> tintedAt = new ArrayList<>();

    private TrmxPaneGlass panes() {
        return new TrmxPaneGlass(wear, new TrmxPaneGlass.Frames() {
            @Override public boolean sampleable() { return sampleable; }
            @Override public boolean stillPossible() { return stillPossible; }
            @Nullable @Override public Object frame(int blurDp) { return baked; }
        }, new TrmxPaneGlass.Dress() {
            @NonNull @Override public Drawable stored(float radiusPx, @NonNull View anchor, int blurDp,
                                                      int tintPercent, @Nullable Object frame) {
                storedWith.add(frame == null ? "none" : frame);
                tintedAt.add(tintPercent);
                return new ColorDrawable(0x40000000);
            }
            @NonNull @Override public Drawable live(float radiusPx, int blurDp, int tintPercent,
                                                    @NonNull LivePicture live) {
                return new ColorDrawable(0x40000000);
            }
        }, 2f);
    }

    @Before
    public void setUp() {
        glass = new GlassService(new FramePipeline());
        wear = new TrmxGlassWear(() -> glass);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        pane = new FrameLayout(activity);
        activity.setContentView(pane);
    }

    private View attached() {
        View view = new View(pane.getContext());
        pane.addView(view);
        return view;
    }

    @Test
    public void aPaneDressedWhileItsFrameBakesWearsTheFrameThatLands() {
        View shell = attached();
        baked = null;
        Drawable worn = panes().glass(28f, shell, 7, 0, 3, false);
        assertNotNull("the window wears its glass before its frame has baked", worn);
        assertNotNull("as an entry of the glass service", glass.entry(TrmxGlassWear.paneElement(3)));
        assertEquals("none", storedWith.get(storedWith.size() - 1));
        // The chrome's frame-ready pass, as ChromeRenderer.onBlurFrameReady runs it.
        baked = new Object();
        wear.refreshStored();
        assertSame("the frame that landed reaches the drawable the window wears", baked,
            storedWith.get(storedWith.size() - 1));
    }

    /** On its way to full screen a Float shows its own glass over a tile's, and at rest there a tile's alone. */
    @Test
    public void aFloatInFullScreenWearsATilesGlassInAFloatsPlace() {
        View pane = attached();
        baked = new Object();
        for (boolean landed : new boolean[] {false, true, false}) {
            storedWith.clear();
            Drawable worn = panes().inFullScreen(28f, pane, 12, 0, 0, 5, landed, null);
            assertEquals(landed ? 1 : 2, storedWith.size());
            assertEquals(!landed, worn instanceof GlassBetween);
            GlassEntry entry = glass.entry(TrmxGlassWear.paneElement(5));
            assertNotNull(entry);
            assertEquals("its place among the Live ones", GlassEntry.PRIORITY_FLOAT, entry.priority);
        }
        // With no picture of its own yet the Float's glass would only tint twice.
        baked = null;
        assertEquals(0f, ((GlassBetween) panes().inFullScreen(28f, pane, 12, 0, 0, 5, false, null)).floats(), 0f);
    }

    /**
     * 2026-12-11, the emulator: Android refused the system wallpaper and Live was off, so a Float's
     * titlebar was its thin tint over the widgets' text. A Float with no still to be had covers.
     */
    @Test
    public void aFloatWithNoStillToBeHadCoversWithItsFill() {
        View floating = attached();
        View tile = attached();
        baked = null;
        stillPossible = false;
        panes().glass(28f, floating, 12, 0, 4, true);
        assertEquals(Integer.valueOf(com.termux.app.look.TrmxGlass.BARE_COVER_OPACITY_PERCENT),
            tintedAt.get(tintedAt.size() - 1));
        panes().glass(28f, tile, 12, 0, 3, false);
        assertEquals("a tile stands on the wallpaper only: its tint as it is", Integer.valueOf(0),
            tintedAt.get(tintedAt.size() - 1));
    }

    @Test
    public void aFloatWithNoWallpaperToSampleStillCoversATileLetsGo() {
        View floating = attached();
        View tile = attached();
        sampleable = false;
        Drawable worn = panes().glass(28f, floating, 12, 0, 4, true);
        assertNotNull("a Float wears its covering fill, so its ground and titlebar hide what is beneath", worn);
        assertEquals(Integer.valueOf(com.termux.app.look.TrmxGlass.BARE_COVER_OPACITY_PERCENT),
            tintedAt.get(tintedAt.size() - 1));
        assertNull("no entry: there is nothing to sample", glass.entry(TrmxGlassWear.paneElement(4)));
        assertNull(panes().glass(28f, tile, 12, 0, 3, false));
    }

    @Test
    public void aFloatIsDressedAgainWhenTheWallpaperIsRefusedLater() {
        View floating = attached();
        baked = null;
        panes().glass(28f, floating, 12, 0, 4, true);
        assertEquals(Integer.valueOf(0), tintedAt.get(tintedAt.size() - 1));
        // Android refuses the picture after the first dress: the frame-ready pass covers it.
        stillPossible = false;
        wear.refreshStored();
        assertEquals(Integer.valueOf(com.termux.app.look.TrmxGlass.BARE_COVER_OPACITY_PERCENT),
            tintedAt.get(tintedAt.size() - 1));
    }

    @Test
    public void aPaneIsATileOrAFloatInTheBudget() {
        View tile = attached();
        View floating = attached();
        panes().glass(28f, tile, 7, 0, 3, false);
        panes().glass(28f, floating, 7, 46, 4, true);
        assertEquals(GlassEntry.PRIORITY_TILE, glass.entry(TrmxGlassWear.paneElement(3)).priority);
        assertEquals(GlassEntry.PRIORITY_FLOAT, glass.entry(TrmxGlassWear.paneElement(4)).priority);
    }

    /** Pong 2027-01-02: a Float put back among the tiles stood on the stored frame until its page was made again. */
    @Test
    public void aFloatPutBackHandsItsGlassToTheTileThatTakesItsPlace() {
        View floating = attached();
        View tile = attached();
        TrmxPaneGlass panes = panes();
        panes.glass(28f, floating, 7, 46, 3, true);
        panes.glass(28f, tile, 7, 0, 3, false);
        assertSame("the tile has the pane's entry", tile, glass.entry(TrmxGlassWear.paneElement(3)).view);
        assertEquals(GlassEntry.PRIORITY_TILE, glass.entry(TrmxGlassWear.paneElement(3)).priority);
        pane.removeView(floating);
        assertSame("the Float leaves it its entry", tile, glass.entry(TrmxGlassWear.paneElement(3)).view);
        pane.removeView(tile);
        assertNull(glass.entry(TrmxGlassWear.paneElement(3)));
    }

    /**
     * Prism (pong 12-13): a Look with no Blur still wears glass on its panes, the sharp picture of
     * what is beneath, as a Home widget card does; the panes stood bare there.
     */
    @Test
    public void aPaneWithNoBlurStillWearsItsGlass() {
        View tile = attached();
        assertNotNull(panes().glass(28f, tile, 0, 0, 3, false));
        assertNotNull("as an entry of the glass service", glass.entry(TrmxGlassWear.paneElement(3)));
    }

    @Test
    public void aCoveringTintOrNoWallpaperLetsTheEntryGo() {
        View tile = attached();
        TrmxPaneGlass panes = panes();
        panes.glass(28f, tile, 7, 0, 3, false);
        assertNull(panes.glass(28f, tile, 0, 100, 3, false));
        assertNull(glass.entry(TrmxGlassWear.paneElement(3)));
        panes.glass(28f, tile, 7, 0, 3, false);
        sampleable = false;
        assertNull(panes.glass(28f, tile, 7, 0, 3, false));
        assertNull(glass.entry(TrmxGlassWear.paneElement(3)));
    }
}
