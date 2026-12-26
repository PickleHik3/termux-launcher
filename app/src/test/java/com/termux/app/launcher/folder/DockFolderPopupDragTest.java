package com.termux.app.launcher.folder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.launcher.folder.DockFolderDeck;
import com.termux.app.launcher.folder.DockFolderPopupDrag;
import com.termux.app.launcher.folder.LauncherFolderPopupController;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** An app dragged in a dock folder's popup on Trmx: reordered inside it, carried out onto the deck. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class DockFolderPopupDragTest {

    private static final int CELL = 60;
    private static final int COLUMNS = 3;
    private final List<String> heard = new ArrayList<>();
    private final List<LauncherAppEntry> entries = new ArrayList<>();
    private RecyclerView grid;
    private FrameLayout panel;
    private DockFolderPopupDrag drag;
    /** The popup is dismissed while the deck takes the app. */
    private boolean goesAsItIsTaken;
    private long t;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        for (int i = 0; i < 5; i++) {
            entries.add(new LauncherAppEntry(new AppRef("pkg." + i, "pkg." + i + ".Main"), "App " + i,
                null));
        }
        grid = new RecyclerView(activity);
        grid.setLayoutManager(new GridLayoutManager(activity, COLUMNS));
        grid.setItemAnimator(null);
        grid.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(
                    @NonNull ViewGroup parent, int viewType) {
                FrameLayout cell = new FrameLayout(parent.getContext());
                cell.setLayoutParams(new RecyclerView.LayoutParams(CELL, CELL));
                ImageView icon = new ImageView(parent.getContext());
                icon.setImageDrawable(new ColorDrawable(0xFF336699));
                cell.addView(icon, new FrameLayout.LayoutParams(CELL, CELL));
                return new RecyclerView.ViewHolder(cell) { };
            }

            @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            }

            @Override public int getItemCount() {
                return entries.size();
            }
        });
        panel = new FrameLayout(activity);
        panel.addView(grid, new FrameLayout.LayoutParams(COLUMNS * CELL, 2 * CELL));
        activity.setContentView(panel, new ViewGroup.LayoutParams(COLUMNS * CELL, 2 * CELL));
        panel.measure(View.MeasureSpec.makeMeasureSpec(COLUMNS * CELL, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2 * CELL, View.MeasureSpec.EXACTLY));
        panel.layout(0, 0, COLUMNS * CELL, 2 * CELL);
        drag = new DockFolderPopupDrag(new DockFolderDeck() {
            @Override public void reorder(@NonNull String folderId, @NonNull AppRef app,
                                          @NonNull List<AppRef> shown) {
                StringBuilder order = new StringBuilder("reorder " + app.packageName + ":");
                for (AppRef ref : shown) order.append(' ').append(ref.packageName);
                heard.add(order.toString());
            }

            @Override public void delete(@NonNull String folderId) {
                heard.add("delete");
            }

            @Override public boolean liftOut(@NonNull String folderId, @NonNull AppRef app,
                                             @NonNull String label, @NonNull Drawable picture,
                                             int sizePx, float dx, float dy, float rawX, float rawY) {
                heard.add("out " + app.packageName);
                if (goesAsItIsTaken) {
                    drag.abandon();
                    // Only now does the deck carry it: a drop before this ended nothing.
                    heard.add("taken");
                }
                return true;
            }

            @Override public void carry(float rawX, float rawY) {
                heard.add("carry");
            }

            @Override public void drop(float rawX, float rawY, boolean canceled) {
                heard.add(canceled ? "drop cancel" : "drop");
            }
        }, "f", grid, entries, COLUMNS, panel, new LauncherFolderPopupController(), true);
        t = SystemClock.uptimeMillis();
    }

    private View icon(int position) {
        RecyclerView.ViewHolder holder = grid.findViewHolderForAdapterPosition(position);
        return ((ViewGroup) holder.itemView).getChildAt(0);
    }

    /** Slot {@code slot}'s centre on screen. */
    private float[] centre(int slot) {
        int[] at = new int[2];
        grid.getLocationOnScreen(at);
        return new float[] {at[0] + (slot % COLUMNS) * CELL + CELL / 2f,
            at[1] + (slot / COLUMNS) * CELL + CELL / 2f};
    }

    private MotionEvent event(int action, float rawX, float rawY) {
        // The drag reads only the raw place, which is the point given here.
        return MotionEvent.obtain(t, t + 10, action, rawX, rawY, 0);
    }

    @Test public void letGoOverAnotherSlotThatIsTheFoldersOrder() {
        float[] from = centre(0);
        View held = icon(0);
        assertTrue(drag.begin(held, entries.get(0), from[0], from[1]));
        assertTrue(drag.holds(held));
        float[] to = centre(2);
        drag.onTouch(event(MotionEvent.ACTION_MOVE, to[0], to[1]));
        // The apps between stepped back a slot to make room.
        assertEquals(-CELL, grid.findViewHolderForAdapterPosition(1).itemView.getTranslationX(), 0.5f);
        drag.onTouch(event(MotionEvent.ACTION_UP, to[0], to[1]));
        assertEquals(Arrays.asList("reorder pkg.0: pkg.1 pkg.2 pkg.0 pkg.3 pkg.4"), heard);
        assertEquals("App 0", entries.get(2).label);
        assertFalse(drag.holds(held));
    }

    @Test public void letGoOverItsOwnSlotChangesNothing() {
        float[] from = centre(1);
        drag.begin(icon(1), entries.get(1), from[0], from[1]);
        drag.onTouch(event(MotionEvent.ACTION_MOVE, from[0] + 5f, from[1]));
        drag.onTouch(event(MotionEvent.ACTION_UP, from[0] + 5f, from[1]));
        assertEquals(new ArrayList<String>(), heard);
    }

    @Test public void draggedPastThePopupItCarriesOnOnTheDeck() {
        float[] from = centre(4);
        drag.begin(icon(4), entries.get(4), from[0], from[1]);
        drag.onTouch(event(MotionEvent.ACTION_MOVE, from[0], 3 * CELL));
        drag.onTouch(event(MotionEvent.ACTION_MOVE, from[0], 4 * CELL));
        drag.onTouch(event(MotionEvent.ACTION_UP, from[0], 4 * CELL));
        assertEquals(Arrays.asList("out pkg.4", "carry", "drop"), heard);
        assertEquals("App 4", entries.get(4).label);
    }

    @Test public void thePopupGoingMidCarryEndsTheCarryAsCancelled() {
        float[] from = centre(0);
        drag.begin(icon(0), entries.get(0), from[0], from[1]);
        drag.onTouch(event(MotionEvent.ACTION_MOVE, from[0], 3 * CELL));
        drag.abandon();
        assertEquals(Arrays.asList("out pkg.0", "drop cancel"), heard);
    }

    @Test public void thePopupGoingAsTheDeckTakesTheAppLeavesNoCarryBehind() {
        goesAsItIsTaken = true;
        float[] from = centre(0);
        drag.begin(icon(0), entries.get(0), from[0], from[1]);
        drag.onTouch(event(MotionEvent.ACTION_MOVE, from[0], 3 * CELL));
        assertEquals("the carry the deck took is ended",
            Arrays.asList("taken", "drop cancel"), heard.subList(heard.size() - 2, heard.size()));
        assertFalse(drag.holds(icon(0)));
    }
}
