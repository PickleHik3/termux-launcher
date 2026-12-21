package com.termux.app.launcher.home;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassRoute;
import com.termux.app.glass.GlassRoutePolicy;
import com.termux.app.glass.GlassService;
import com.termux.app.launcher.widget.WidgetPaneController;
import com.termux.app.page.PageKind;
import com.termux.app.page.PageHost;
import com.termux.app.page.Pages;
import com.termux.app.wall.WidgetPaneFrame;
import com.termux.app.window.FramePipeline;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;

/**
 * Over a still wallpaper with Live blur on, a Home widget's card with nothing beneath it draws the
 * stored frame; a Home Float stays live, over whatever the page holds (ADR 0067).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, qualifiers = "w800dp-h800dp-mdpi")
public class HomeGlassRouteTest {

    private FrameLayout root;
    private GlassService glass;
    private HomeGlass home;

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
        Pages pages = new Pages(PageHost.NONE, () -> { });
        pages.setGlass(glass);
        home = new HomeGlass(glass, pages::declareGlass, () -> 8);
        pages.put(1, new HomePage(1, new Host(), home));
    }

    private static final class Host implements HomePageHost {
        @Nullable @Override public WidgetPaneController widgets() { return null; }
        @Nullable @Override public WidgetPaneFrame frame() { return null; }
        @Override public void batchBarRefresh(@NonNull Runnable work) { work.run(); }
        @Override public void releaseHomeFloatFocus() { }
        @Override public boolean homeFloatFocused() { return false; }
        @Override public boolean homeHoldsKeyboardUp() { return false; }
        @Override public boolean lowerKeyboard() { return false; }
        @Nullable @Override public PageKind committedKind() { return null; }
        @NonNull @Override public View view() { throw new UnsupportedOperationException(); }
    }

    private View slab(int top) {
        View slab = new View(root.getContext());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(300, 200);
        lp.topMargin = top;
        root.addView(slab, lp);
        return slab;
    }

    private void rest() {
        root.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 800, 800);
        root.getViewTreeObserver().dispatchOnGlobalLayout();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(GlassRoutePolicy.QUIET_MS));
    }

    @Test
    public void aWidgetsCardOnThePageBesideIsStoredBeforeItSlidesIn() {
        // The Home page beside the one in front is kept hidden until a turn shows it: its cards
        // are stored before the slide, so they glide in on the stored frame instead of arriving Live.
        View widget = slab(0);
        home.wearWidget(widget, 12, null);
        widget.setVisibility(View.GONE);
        rest();
        assertEquals(GlassRoute.PARITY, glass.route(glass.entryOf(widget).element));
    }

    @Test
    public void aWidgetsCardOverTheWallpaperIsStoredAndAFloatStaysLive() {
        View widget = slab(0);
        View pane = slab(400);
        home.wearWidget(widget, 12, null);
        home.wearFloat(pane, null);
        rest();
        assertEquals(GlassRoute.PARITY, glass.route(glass.entryOf(widget).element));
        assertEquals(GlassRoute.EFFECT, glass.route(glass.entryOf(pane).element));
    }
}
