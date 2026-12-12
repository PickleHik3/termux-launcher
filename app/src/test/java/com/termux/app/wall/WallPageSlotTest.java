package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.Page;
import com.termux.app.page.PageHost;
import com.termux.app.page.PageKind;
import com.termux.app.page.Pages;
import com.termux.app.page.Rest;
import com.termux.app.terminal.PaneSurfaceStyle;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The slot builds a page once, registers it under its cell id, and drops it in one order. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WallPageSlotTest {

    private final List<String> log = new ArrayList<>();
    private Context context;
    private Pages pages;
    private final WallPageSlot slot = new WallPageSlot();
    private final WallPageSlot.Stage stage = new WallPageSlot.Stage() {
        @Override public void show(@NonNull View view) { log.add("show"); }

        @Override public void hide(@NonNull View view) { log.add("hide"); }
    };

    private final class DressedView extends FrameLayout implements DressedPage {
        DressedView() { super(context); }

        @Override public void applyStyle(@Nullable PaneSurfaceStyle style) { }

        @Override public void setOutlineTravelAlpha(float alpha) { }

        @Override public void release() { log.add("release"); }
    }

    private final class FakePage implements Page {
        final View view = new DressedView();

        @NonNull @Override public PageKind kind() { return PageKind.ASSISTANT; }
        @NonNull @Override public View view() { return view; }
        @NonNull @Override public Rest rest(@NonNull Rest.Inputs in) { throw new UnsupportedOperationException(); }
        @Override public void onFront() { }
        @Override public void offFront() { }
        @Override public boolean onBack() { return false; }
    }

    @Before
    public void setUp() {
        context = Robolectric.buildActivity(Activity.class).setup().get();
        pages = new Pages(PageHost.NONE, () -> { });
    }

    @Test
    public void buildThenRegisterThenMoveKeepsOneEntry() {
        FakePage page = new FakePage();
        slot.build(page, stage);
        assertTrue(slot.isBuilt());
        assertSame(page.view, slot.view());
        slot.register(pages, 3);
        assertSame(page, pages.page(3));
        slot.register(pages, 5);
        assertNull(pages.page(3));
        assertSame(page, pages.page(5));
    }

    @Test
    public void dropReleasesBeforeItLeavesTheRegistryAndTheStage() {
        FakePage page = new FakePage();
        slot.build(page, stage);
        slot.register(pages, 3);
        log.clear();
        slot.drop(pages, stage);
        assertEquals(List.of("release", "hide"), log);
        assertNull(pages.page(3));
        assertNull(slot.view());
        assertTrue(!slot.isBuilt());
    }

    @Test
    public void detachForANewRegistryDoesNotRelease() {
        FakePage page = new FakePage();
        slot.build(page, stage);
        slot.register(pages, 3);
        log.clear();
        slot.unregister(pages);
        slot.detach(stage);
        assertEquals(List.of("hide"), log);
        assertNull(pages.page(3));
        assertNull(slot.page());
        // Built again on the next registry, under a new id.
        slot.build(new FakePage(), stage);
        slot.register(pages, 4);
        assertTrue(pages.page(4) != null);
    }

    @Test
    public void dropOfAnEmptySlotDoesNothing() {
        slot.drop(pages, stage);
        assertEquals(0, log.size());
    }
}
