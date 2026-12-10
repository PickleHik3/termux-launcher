package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.tiling.StackAxis;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The pinch pages view on a narrow phone: every card and + in reach; cards answer accessibility. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w360dp-h640dp-mdpi")
public class PagesViewTest {

    private static final int WIDTH = 360;
    private static final int HEIGHT = 640;

    private Activity mActivity;
    private final List<String> mAsked = new ArrayList<>();

    private final PagesView.Listener mListener = new PagesView.Listener() {
        @Override public void onGo(@NonNull PagesModel.Item item) { mAsked.add("go " + item.index); }
        @Override public void onHold(@NonNull PagesModel.Item item, @NonNull View card) { mAsked.add("hold " + item.index); }
        @Override public void onMove(@NonNull PagesModel.Item item, int to) { mAsked.add("move " + item.index + " " + to); }
        @Override public void onAdd(boolean home, @NonNull View plus) { mAsked.add("add " + home); }
        @Override public void onDismiss() { mAsked.add("dismiss"); }
    };

    @Before public void setUp() {
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
    }

    private static PagesModel model(int homePages, int workspaces) {
        List<PagesModel.Item> home = new ArrayList<>();
        for (int i = 0; i < homePages; i++) home.add(new PagesModel.Item(true, i, null, i == 0, 0, null));
        List<PagesModel.Item> spaces = new ArrayList<>();
        for (int i = 1; i <= workspaces; i++) spaces.add(new PagesModel.Item(false, i, null, false, 1, null));
        return new PagesModel(home, spaces);
    }

    private PagesView shown(@NonNull PagesModel model, @NonNull StackAxis axis) {
        PagesView view = new PagesView(mActivity, new EditSurfaceLook.Dresser(null), mListener);
        view.apply(model, true, axis);
        // The first pass sizes the view (which builds the cards), the second lays the cards out.
        for (int pass = 0; pass < 2; pass++) {
            // The cards built inside the first layout are measured by the next pass, as a window's next traversal does.
            forceLayout(view);
            view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, WIDTH, HEIGHT);
        }
        return view;
    }

    private static void forceLayout(@NonNull View v) {
        v.forceLayout();
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) forceLayout(((ViewGroup) v).getChildAt(i));
        }
    }

    /** {@code v}'s left and top inside {@code root}, the scroll of everything between counted out. */
    private static int[] at(@NonNull View v, @NonNull View root) {
        int x = 0;
        int y = 0;
        View at = v;
        while (at != root) {
            x += at.getLeft();
            y += at.getTop();
            View parent = (View) at.getParent();
            if (parent != root) {
                x -= parent.getScrollX();
                y -= parent.getScrollY();
            }
            at = parent;
        }
        return new int[] {x, y};
    }

    private static void collect(@NonNull View v, @NonNull List<View> cards, @NonNull List<View> adds,
                                @NonNull String homeAdd, @NonNull String workspaceAdd) {
        if (v.getTag() instanceof PagesModel.Item) cards.add(v);
        CharSequence said = v.getContentDescription();
        if (said != null && (homeAdd.contentEquals(said) || workspaceAdd.contentEquals(said))) adds.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                collect(group.getChildAt(i), cards, adds, homeAdd, workspaceAdd);
            }
        }
    }

    private void assertAllInReach(@NonNull StackAxis axis) {
        PagesView view = shown(model(9, 7), axis);
        List<View> cards = new ArrayList<>();
        List<View> adds = new ArrayList<>();
        collect(view, cards, adds, mActivity.getString(R.string.pages_view_add_home_page),
            mActivity.getString(R.string.pages_view_add_workspace));
        assertEquals(16, cards.size());
        assertEquals(2, adds.size());
        ViewGroup scroller = (ViewGroup) view.getChildAt(0);
        int content = scroller.getChildAt(0).getHeight();
        List<View> all = new ArrayList<>(cards);
        all.addAll(adds);
        for (View v : all) {
            int[] xy = at(v, view);
            assertTrue(axis + ": a card is laid out", v.getWidth() > 0 && v.getHeight() > 0);
            assertTrue(axis + ": left edge in the window at " + xy[0], xy[0] >= 0);
            assertTrue(axis + ": right edge in the window at " + (xy[0] + v.getWidth()),
                xy[0] + v.getWidth() <= WIDTH);
            // Up and down, the sheet scrolls: a card is reachable when it lies within the scroller's content.
            assertTrue(axis + ": inside the scrolling content, top " + xy[1] + " bottom "
                + (xy[1] + v.getHeight()) + " of " + content, xy[1] >= 0 && xy[1] + v.getHeight() <= content);
        }
    }

    @Test public void overflowKeepsLastCardAndAddReachable() {
        assertAllInReach(StackAxis.BELOW);
        assertAllInReach(StackAxis.BESIDE);
    }

    @Test public void pageCardExposesClickAndLongClickActions() {
        PagesView view = shown(model(2, 1), StackAxis.BELOW);
        List<View> cards = new ArrayList<>();
        collect(view, cards, new ArrayList<>(), "-", "-");
        View card = cards.get(1);

        // A clickable and long-clickable view is what puts the two actions on its node.
        assertTrue("a click is offered", card.isClickable());
        assertTrue("a long click is offered", card.isLongClickable());
        assertFalse(mAsked.contains("go 1"));

        assertTrue(card.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null));
        assertTrue(card.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null));
        assertTrue(mAsked.contains("go 1"));
        assertTrue(mAsked.contains("hold 1"));
    }

    private static MotionEvent touch(int action, long down, float x, float y) {
        return MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
    }

    @Test public void dragToOffscreenWrappedRow() {
        // More Home pages than the window shows: the rows wrap and the sheet scrolls.
        PagesView view = new PagesView(mActivity, new EditSurfaceLook.Dresser(null), mListener);
        view.apply(model(60, 0), true, StackAxis.BELOW);
        mActivity.addContentView(view, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        forceLayout(view);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
        ScrollView scroller = (ScrollView) view.getChildAt(0);
        assertTrue("the sheet is taller than the window", scroller.getChildAt(0).getHeight() > HEIGHT);
        List<View> cards = new ArrayList<>();
        collect(view, cards, new ArrayList<>(), "-", "-");
        View card = cards.get(0);
        int[] at = new int[2];
        card.getLocationOnScreen(at);
        float x = at[0] + card.getWidth() / 2f;
        float y = at[1] + card.getHeight() / 2f;
        assertEquals(0, scroller.getScrollY());

        long down = SystemClock.uptimeMillis();
        card.dispatchTouchEvent(touch(MotionEvent.ACTION_DOWN, down, x, y));
        // Past the slop, then to the bottom edge, where the sheet scrolls under the card.
        card.dispatchTouchEvent(touch(MotionEvent.ACTION_MOVE, down, x, y + 40));
        float edge = HEIGHT - 4f;
        for (int i = 0; i < 80; i++) {
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16));
            card.dispatchTouchEvent(touch(MotionEvent.ACTION_MOVE, down, x, edge));
        }
        assertTrue("dragging at the bottom edge scrolled the sheet: " + scroller.getScrollY(),
            scroller.getScrollY() > 0);
        card.dispatchTouchEvent(touch(MotionEvent.ACTION_UP, down, x, edge));

        String moved = null;
        for (String asked : mAsked) if (asked.startsWith("move ")) moved = asked;
        assertTrue("the drop chose a slot that was offscreen: " + moved, moved != null
            && Integer.parseInt(moved.split(" ")[2]) >= 24);
    }

    @Test public void edgeDragStopsTickingAtScrollLimit() {
        PagesView view = new PagesView(mActivity, new EditSurfaceLook.Dresser(null), mListener);
        view.apply(model(60, 0), true, StackAxis.BELOW);
        mActivity.addContentView(view, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        android.os.Looper main = android.os.Looper.getMainLooper();
        Shadows.shadowOf(main).idle();
        forceLayout(view);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
        ScrollView scroller = (ScrollView) view.getChildAt(0);
        List<View> cards = new ArrayList<>();
        collect(view, cards, new ArrayList<>(), "-", "-");
        View card = cards.get(0);
        int[] at = new int[2];
        card.getLocationOnScreen(at);
        float x = at[0] + card.getWidth() / 2f;
        float y = at[1] + card.getHeight() / 2f;
        int limit = scroller.getChildAt(0).getHeight() - scroller.getHeight();

        long down = SystemClock.uptimeMillis();
        card.dispatchTouchEvent(touch(MotionEvent.ACTION_DOWN, down, x, y));
        card.dispatchTouchEvent(touch(MotionEvent.ACTION_MOVE, down, x, y + 40));
        float bottom = HEIGHT - 4f;
        card.dispatchTouchEvent(touch(MotionEvent.ACTION_MOVE, down, x, bottom));
        // The finger rests at the bottom edge: the timer carries the sheet to its end.
        for (int i = 0; i < 600 && scroller.getScrollY() < limit; i++) {
            Shadows.shadowOf(main).idleFor(java.time.Duration.ofMillis(16));
        }
        assertEquals("the sheet reached its end", limit, scroller.getScrollY());
        Shadows.shadowOf(main).idleFor(java.time.Duration.ofMillis(100));
        assertTrue("no tick is left once nothing can scroll",
            Shadows.shadowOf(main).getNextScheduledTaskTime().isZero());

        // The finger moves to the top edge: scrolling starts again.
        card.dispatchTouchEvent(touch(MotionEvent.ACTION_MOVE, down, x, 4f));
        Shadows.shadowOf(main).idleFor(java.time.Duration.ofMillis(160));
        assertTrue("it scrolls back up", scroller.getScrollY() < limit);
        card.dispatchTouchEvent(touch(MotionEvent.ACTION_UP, down, x, 4f));
    }
}
