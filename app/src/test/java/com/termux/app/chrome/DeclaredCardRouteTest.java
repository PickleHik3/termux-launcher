package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.glass.GlassEntry;
import com.termux.app.glass.GlassRoute;
import com.termux.app.glass.GlassRoutePolicy;
import com.termux.app.glass.GlassService;
import com.termux.app.page.Page;
import com.termux.app.page.PageHost;
import com.termux.app.page.PageKind;
import com.termux.app.page.Pages;
import com.termux.app.page.Rest;
import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.app.window.FramePipeline;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.List;

/**
 * Over a still wallpaper with Live blur on, a card worn through a page's own door (the AI page's
 * pane) draws the stored frame, as a Home widget's card does (ADR 0067, decision 6).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, qualifiers = "w800dp-h800dp-mdpi")
public class DeclaredCardRouteTest {

    private FrameLayout root;
    private GlassService glass;
    private Pages pages;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        glass = new GlassService(new FramePipeline());
        GlassService.install(activity.getWindow().getDecorView(), glass);
        glass.setLiveOn(true);
        glass.setGroundStill(true);
        glass.setLiveCore(new GlassService.LiveCore() {
            @Override public boolean commitLive() {
                return false;
            }

            @Override public boolean recordsBeneath(@NonNull View surface, @NonNull View view) {
                return false;
            }
        });
        pages = new Pages(PageHost.NONE, () -> { });
        pages.setGlass(glass);
    }

    /** A page that declares {@code slabs}' glass, as the AI page does. */
    private static Page declaring(@NonNull DeclaredSlabs slabs) {
        return new Page() {
            @NonNull @Override public PageKind kind() { return PageKind.ASSISTANT; }
            @NonNull @Override public View view() { throw new UnsupportedOperationException(); }
            @NonNull @Override public Rest rest(@NonNull Rest.Inputs in) { throw new UnsupportedOperationException(); }
            @Override public void onFront() { }
            @Override public void offFront() { }
            @Override public boolean onBack() { return false; }
            @Override public void declareGlass(@NonNull List<GlassEntry> out) { slabs.declare(out); }
        };
    }

    @Test
    public void aPagesOwnCardOverTheWallpaperIsStored() {
        DeclaredSlabs slabs = new DeclaredSlabs(glass, pages::declareGlass);
        pages.put(2, declaring(slabs));
        PaneGlassBackdropView card = new PaneGlassBackdropView(root.getContext());
        card.wearAs(com.termux.app.look.Wearer.HOME_WIDGET);
        root.addView(card, new FrameLayout.LayoutParams(600, 700));
        HomeCardSkin.declaredDoor(slabs).wear(card, 12, null);
        root.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 800, 800);
        root.getViewTreeObserver().dispatchOnGlobalLayout();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(GlassRoutePolicy.QUIET_MS));

        // The card's Live place (its aim follows the frame under a place of its own).
        final GlassRoute[] route = new GlassRoute[1];
        slabs.each((slab, handle) -> route[0] = handle.route());
        assertEquals(GlassRoute.PARITY, route[0]);
    }
}
