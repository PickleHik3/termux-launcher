package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.surfaces.AppearanceSurfaceController;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.function.Consumer;

/** The Terl wallpaper picker over edit mode's Wallpaper card (#8): Done and Back land on the card. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class EditModeWallpaperPickerTest {

    private FrameLayout layer;
    private FakePage page;
    private int closed;
    private EditModeWallpaperPicker picker;

    @Before
    public void setUp() {
        layer = new FrameLayout(RuntimeEnvironment.getApplication());
        page = new FakePage(new FrameLayout(RuntimeEnvironment.getApplication()));
        picker = new EditModeWallpaperPicker(new EditModeWallpaperPicker.Host() {
            @Nullable @Override public ViewGroup layer() {
                return layer;
            }

            @Override public void build(@NonNull AppearanceSurfaceController.Navigator navigator,
                                        @NonNull Consumer<AppearanceSurfaceController.OverviewPage> ready) {
                page.navigator = navigator;
                ready.accept(page);
            }

            @Override public void onClosed() {
                closed++;
            }
        });
    }

    @Test
    public void showStandsThePickerLastInTheEditorLayer() {
        layer.addView(new View(RuntimeEnvironment.getApplication()));
        picker.show();
        assertTrue(picker.isShown());
        assertSame(page.root(), layer.getChildAt(layer.getChildCount() - 1));
        assertEquals(1, page.shown);
    }

    @Test
    public void backGoesToThePagesOwnBackFirstThenPutsThePickerDown() {
        picker.show();
        page.consumesBack = true;
        assertTrue(picker.onBack());
        assertTrue(picker.isShown());

        page.consumesBack = false;
        assertTrue(picker.onBack());

        assertFalse(picker.isShown());
        assertNull(page.root().getParent());
        assertEquals(1, page.released);
        assertEquals(1, closed);
        assertFalse("down, Back is the card's", picker.onBack());
    }

    @Test
    public void doneWithNothingPendingPutsThePickerDown() {
        picker.show();
        page.navigator.done();
        assertFalse(picker.isShown());
        assertEquals(0, page.commits);
        assertEquals(1, closed);
    }

    @Test
    public void doneAppliesThePendingChoiceThenPutsThePickerDown() {
        picker.show();
        page.pending = true;
        page.navigator.done();
        assertEquals(1, page.commits);
        assertTrue("waits for the apply", picker.isShown());
        assertTrue("Back waits too", picker.onBack());
        assertTrue(picker.isShown());

        page.done.run();

        assertFalse(picker.isShown());
        assertEquals(1, page.released);
    }

    @Test
    public void aFailedApplyKeepsThePickerUp() {
        picker.show();
        page.pending = true;
        page.navigator.done();
        page.failed.run();
        assertTrue(picker.isShown());
        assertEquals(0, closed);
    }

    @Test
    public void aPageClosedMidApplyLetsGoOnceTheApplyAnswers() {
        picker.show();
        page.pending = true;
        page.navigator.done();
        picker.close();
        assertEquals("not while the apply runs", 0, page.released);
        page.done.run();
        assertEquals(1, page.released);
    }

    @Test
    public void headerTopPaddingClearsTheBarsAboveThePage() {
        assertEquals(63, EditModeWallpaperPicker.topPadding(63, 0));
        assertEquals(40, EditModeWallpaperPicker.topPadding(63, 23));
        assertEquals(0, EditModeWallpaperPicker.topPadding(63, 100));
    }

    @Test
    public void aDoorFromOutsideEditModeOpensThePickerAlone() {
        assertEquals(EditModeWallpaperPicker.Stand.ALONE, EditModeWallpaperPicker.standFor(true, false));
        assertEquals(EditModeWallpaperPicker.Stand.OVER_EDIT_MODE, EditModeWallpaperPicker.standFor(true, true));
        assertEquals(EditModeWallpaperPicker.Stand.APPEARANCE_EDITOR, EditModeWallpaperPicker.standFor(false, false));
        assertEquals(EditModeWallpaperPicker.Stand.APPEARANCE_EDITOR, EditModeWallpaperPicker.standFor(false, true));
    }

    @Test
    public void thePickerStaysThroughAStopOnlyWhileAStepItLaunchedIsOut() {
        assertFalse(EditModeWallpaperPicker.staysThroughStop(true, false, false, false));
        assertTrue(EditModeWallpaperPicker.staysThroughStop(true, true, false, false));
        assertTrue("a video at its framing step", EditModeWallpaperPicker.staysThroughStop(true, false, true, false));
        assertTrue(EditModeWallpaperPicker.staysThroughStop(true, false, false, true));
        assertFalse("no picker up", EditModeWallpaperPicker.staysThroughStop(false, true, true, true));
    }

    @Test
    public void awaitingFollowsThePageUp() {
        assertFalse(picker.awaitingResult());
        picker.show();
        page.awaiting = true;
        assertTrue(picker.awaitingResult());
        picker.close();
        assertFalse(picker.awaitingResult());
    }

    private static final class FakePage implements AppearanceSurfaceController.OverviewPage {
        private final View root;
        AppearanceSurfaceController.Navigator navigator;
        boolean consumesBack;
        boolean pending;
        boolean awaiting;
        int shown;
        int released;
        int commits;
        Runnable done;
        Runnable failed;

        FakePage(View root) {
            this.root = root;
        }

        @NonNull @Override public View root() { return root; }
        @NonNull @Override public CharSequence title() { return "Wallpaper"; }
        @Override public void onShown() { shown++; }
        @Override public void onHidden() { }
        @Override public void release() { released++; }
        @Override public boolean consumeBack() { return consumesBack; }
        @Override public boolean hasPendingChanges() { return pending; }
        @Override public boolean awaitingResult() { return awaiting; }
        @Override public void commit(@NonNull Runnable done, @NonNull Runnable failed) {
            commits++;
            this.done = done;
            this.failed = failed;
        }
    }
}
