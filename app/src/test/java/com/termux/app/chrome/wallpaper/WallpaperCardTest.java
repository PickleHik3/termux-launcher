package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.surfaces.AppearanceSurfaceController;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.util.function.Consumer;

/**
 * The Wallpaper card over a fake host: the Depth effects row Depth effects hands over is in the
 * card and its switch reaches the depth provider, the picker is built only once the card shows
 * (edit mode is open then), a page answering late for a released visit lets go, Done commits a
 * previewed scene and Back goes to the page.
 */
@RunWith(RobolectricTestRunner.class)
public class WallpaperCardTest {

    private final class FakeHost implements WallpaperCard.Host {
        int built;
        @Nullable AppearanceSurfaceController.Navigator navigator;
        @Nullable Consumer<AppearanceSurfaceController.OverviewPage> ready;
        @Nullable View mounted;

        @Override public void buildPicker(@NonNull AppearanceSurfaceController.Navigator navigator,
                                          @NonNull Consumer<AppearanceSurfaceController.OverviewPage> ready) {
            built++;
            this.navigator = navigator;
            this.ready = ready;
        }

        @Override public void mount(@Nullable View view) {
            mounted = view;
        }

        @Override public boolean pageLeftOfHome() {
            return false;
        }

        @NonNull @Override public File framedOutput() {
            return new File("framed.png");
        }

        @Override public void framed(boolean ok) {
        }
    }

    private static final class FakePage implements AppearanceSurfaceController.OverviewPage {
        final View root;
        boolean pending;
        boolean consumesBack;
        int shown;
        int released;
        int committed;

        FakePage(Context context) {
            root = new View(context);
        }

        @NonNull @Override public View root() {
            return root;
        }

        @NonNull @Override public CharSequence title() {
            return "Wallpaper";
        }

        @Override public void onShown() {
            shown++;
        }

        @Override public void onHidden() {
        }

        @Override public void release() {
            released++;
        }

        @Override public boolean consumeBack() {
            return consumesBack;
        }

        @Override public boolean hasPendingChanges() {
            return pending;
        }

        @Override public void commit(@NonNull Runnable done, @NonNull Runnable failed) {
            committed++;
            done.run();
        }
    }

    private Context mContext;
    private EditWallpaper mWallpaper;
    private FakeHost mHost;
    private WallpaperCard mCard;
    private final Thing mThing = new Thing(ThingIds.WALLPAPER, ThingIds.WALLPAPER, null, "Wallpaper", null);

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mWallpaper = new EditWallpaper(mContext, () -> { });
        mHost = new FakeHost();
        mCard = new WallpaperCard(mContext, mHost, mWallpaper, c -> new View(c));
    }

    @Test
    public void wallpaperCardExposesDepthSwitch() {
        DepthEffectsRow row = new DepthEffectsRow(mContext);
        final boolean[] switched = {false};
        row.setActions(new DepthEffectsRow.Actions() {
            @Override public void onSwitch(boolean on) {
                switched[0] = on;
            }

            @Override public void onDownload() {
            }

            @Override public void onRetry() {
            }
        });
        row.show(DepthRow.of(false, true, null));
        mWallpaper.setDepthRow(row);

        ViewGroup card = (ViewGroup) mCard.build(mContext, mThing);
        assertTrue("the row is in the card", isInside(card, row));
        Switch toggle = firstSwitch(row);
        assertNotNull(toggle);
        toggle.setChecked(true);
        assertTrue("switching it on reaches the depth provider", switched[0]);
    }

    @Test
    public void aDepthRowThatRegistersAfterTheCardIsBuiltJoinsWhenTheCardShows() {
        ViewGroup card = (ViewGroup) mCard.build(mContext, mThing);
        DepthEffectsRow row = new DepthEffectsRow(mContext);
        assertFalse(isInside(card, row));
        mWallpaper.setDepthRow(row);
        mCard.shown(mThing);
        assertTrue(isInside(card, row));
        mWallpaper.setDepthRow(null);
        mCard.shown(mThing);
        assertFalse("a row taken back leaves the card", isInside(card, row));
    }

    @Test
    public void thePickerIsBuiltOnlyWhenTheCardShowsAndOnce() {
        mCard.build(mContext, mThing);
        assertEquals("building the card is not showing it", 0, mHost.built);
        mCard.shown(mThing);
        mCard.shown(mThing);
        assertEquals("a card shown twice asks once while it loads", 1, mHost.built);
        assertTrue(mCard.loading());
        assertTrue(mHost.navigator.isLive());
    }

    @Test
    public void theBuiltPageStandsInTheCardAndLetsGoWithIt() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        FakePage page = new FakePage(mContext);
        mHost.ready.accept(page);
        assertSame(page, mCard.page());
        assertEquals(1, page.shown);
        assertNotNull(page.root.getParent());
        mCard.shown(mThing);
        assertEquals("a page already up is not built again", 1, mHost.built);

        mCard.released();
        assertEquals(1, page.released);
        assertNull(page.root.getParent());
        assertNull(mCard.page());
    }

    @Test
    public void aPageThatAnswersAfterTheCardWasReleasedLetsGoAtOnce() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        AppearanceSurfaceController.Navigator navigator = mHost.navigator;
        Consumer<AppearanceSurfaceController.OverviewPage> ready = mHost.ready;
        mCard.released();
        assertFalse("a navigator of an older visit is not live", navigator.isLive());
        FakePage late = new FakePage(mContext);
        ready.accept(late);
        assertEquals(1, late.released);
        assertNull(mCard.page());
    }

    @Test
    public void doneCommitsAPreviewedScenePageAndAnyOtherLeavingDoesNot() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        FakePage page = new FakePage(mContext);
        mHost.ready.accept(page);
        page.pending = true;
        mCard.leaving(false);
        assertEquals(0, page.committed);
        mCard.leaving(true);
        assertEquals(1, page.committed);
        page.pending = false;
        mCard.leaving(true);
        assertEquals("nothing pending, nothing to commit", 1, page.committed);
    }

    @Test
    public void backGoesToThePagesOwnBackFirst() {
        mCard.build(mContext, mThing);
        mCard.shown(mThing);
        FakePage page = new FakePage(mContext);
        mHost.ready.accept(page);
        assertFalse(mCard.back());
        page.consumesBack = true;
        assertTrue(mCard.back());
    }

    @Test
    public void editModeStaysThroughAStopOnlyWhileAStepTheCardLaunchedIsOut() {
        assertFalse(WallpaperCard.staysThroughStop(true, false, false, false));
        assertTrue(WallpaperCard.staysThroughStop(true, true, false, false));
        assertTrue("a video at its framing step", WallpaperCard.staysThroughStop(true, false, true, false));
        assertTrue(WallpaperCard.staysThroughStop(true, false, false, true));
        assertFalse("no picker up", WallpaperCard.staysThroughStop(false, true, true, true));
    }

    private static boolean isInside(@NonNull ViewGroup parent, @NonNull View view) {
        for (View up = view; up != null; ) {
            if (up == parent) return true;
            if (!(up.getParent() instanceof View)) return false;
            up = (View) up.getParent();
        }
        return false;
    }

    @Nullable
    private static Switch firstSwitch(@NonNull ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof Switch) return (Switch) child;
            if (child instanceof ViewGroup) {
                Switch found = firstSwitch((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }
}
