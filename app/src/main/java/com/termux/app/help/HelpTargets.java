package com.termux.app.help;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import com.termux.R;
import com.termux.app.AzScrubRowView;
import com.termux.app.launcher.widget.WidgetCellRect;
import com.termux.app.launcher.widget.WidgetGridMetrics;
import com.termux.app.launcher.widget.WidgetGridView;
import com.termux.app.page.PageKind;
import com.termux.app.x11.DisplayScaleRailView;
import com.termux.app.x11.DisplayTouchpadView;
import java.util.ArrayList;
import java.util.List;

/** Reacquires visible controls on each layout; never retains a chrome view across passes. */
public final class HelpTargets {
    public interface ViewFinder {
        View findHelpView(int id);
        View activePane();
        int paneCount();
        boolean keyRectOnScreen(String name, Rect out);
        boolean keyCornerRectOnScreen(String name, Rect out);
    }
    public static final class Target {
        public final String id;
        public final Rect rect;
        public final float radius;
        Target(String id, Rect rect, float radius) {
            this.id = id; this.rect = rect; this.radius = radius;
        }
    }
    /** One extra key: the cap it sits on, what it does, and what a swipe up on it does. */
    public static final class KeyLabel {
        public final Rect rect;
        /** What the key does. */
        public final String primary;
        /** What a swipe up on it does, already arrowed, or null when the key has no second one. */
        public final String secondary;
        /** Both lines, for the measurement signature. */
        public final String text;
        KeyLabel(Rect rect, String primary, String secondary) {
            this.rect = rect;
            this.primary = primary;
            this.secondary = secondary;
            this.text = secondary == null ? primary : primary + "\n" + secondary;
        }
    }
    public static final class Snapshot {
        public final Rect wall;
        /**
         * The measured controls. One id may come more than once, and then its first target is the
         * one its card is seated against.
         */
        public final List<Target> targets = new ArrayList<>();
        public final List<KeyLabel> keys = new ArrayList<>();
        Snapshot(Rect wall) { this.wall = wall; }
        public String signature() {
            StringBuilder s = new StringBuilder(wall.toShortString());
            for (Target t : targets) s.append(t.id).append(t.rect.toShortString()).append(t.radius);
            for (KeyLabel k : keys) s.append(k.rect.toShortString()).append(k.text);
            return s.toString();
        }
    }
    /** The keyboard value the launcher's own settings hang off; the cog is how it is drawn. */
    private static final String SETTINGS_KEY = "config";
    private final ViewFinder finder;
    private final View overlay;
    private final Context context;

    public HelpTargets(ViewFinder finder, View overlay) {
        this.finder = finder; this.overlay = overlay; this.context = overlay.getContext();
    }
    public Snapshot measure(PageKind place) {
        Rect wall = rect(finder.findHelpView(R.id.terminal_pane_wall));
        if (wall == null) wall = new Rect(0, 0, overlay.getWidth(), overlay.getHeight());
        Snapshot s = new Snapshot(wall);
        View root = finder.findHelpView(android.R.id.content);
        // The Dock is one bar at the bottom of every place, and its view has an id of its own.
        add(s, "dock", finder.findHelpView(R.id.control_bar));
        // Launcher settings live on a keyboard corner rather than in the chrome, so the places
        // that carry the keyboard point at the cog itself: the box is the glyph, which is the
        // thing the user swipes off. The Widgets page keeps its keyboard down, so it has no cog.
        if (place != PageKind.HOME) add(s, "settings", keyCornerRect(SETTINGS_KEY), 0);
        if (place == PageKind.TERMINAL) {
            if (finder.paneCount() > 1) {
                View divider = tagged(root);
                add(s, "divider", divider);
            }
            add(s, "az", firstOfType(root, AzScrubRowView.class));
            // Two keyboard controls of their own: Ctrl, whose up-right swipe is the Trmx key that
            // starts every shortcut, and the space bar with its swipes. Each is measured on the key
            // it is about.
            add(s, "prefix", keyRect("ctrl"), 0);
            add(s, "space", keyRect("space"), 0);
        } else if (place == PageKind.ASSISTANT) {
            // The Assistant page has no controls of its own to point at yet (ADR 0022).
        } else if (place == PageKind.DISPLAY) {
            DisplayScaleRailView rail = firstOfType(root, DisplayScaleRailView.class);
            if (rail != null && rail.isRailShown()) add(s, "scale", localRect(rail, rail.helpBounds()),
                radius(rail));
            add(s, "touchpad", firstOfType(root, DisplayTouchpadView.class));
        } else {
            WidgetGridView grid = firstOfType(root, WidgetGridView.class);
            if (grid != null) {
                for (int i = 0; i < grid.getChildCount(); i++) {
                    View child = grid.getChildAt(i);
                    if (rect(child) == null) continue;
                    add(s, "widget", child);
                    break;
                }
                add(s, "empty", localRect(grid, largestEmptyRegion(grid)), radius(grid));
            }
        }
        return s;
    }
    /** Largest rectangle of unoccupied cells; ties stay at the first reading-order cell. */
    static Rect largestEmptyRegion(WidgetGridView grid) {
        WidgetGridMetrics metrics = grid.metrics();
        int rows = metrics.definition().rows, columns = metrics.definition().columns;
        int[][] occupied = new int[rows+1][columns+1];
        for (int y = 0; y < rows; y++) for (int x = 0; x < columns; x++) {
            Rect cell = metrics.boundsFor(new WidgetCellRect(x,y,x+1,y+1));
            boolean filled = false;
            for (int i = 0; i < grid.getChildCount(); i++) {
                View child = grid.getChildAt(i);
                if (child.getVisibility() == View.VISIBLE && Rect.intersects(cell,
                    new Rect(child.getLeft(), child.getTop(), child.getRight(), child.getBottom()))) {
                    filled = true; break;
                }
            }
            occupied[y+1][x+1] = (filled ? 1 : 0) + occupied[y][x+1] + occupied[y+1][x] - occupied[y][x];
        }
        Rect best = null;
        long area = 0;
        for (int top=0; top<rows; top++) for (int left=0; left<columns; left++)
            for (int bottom=top+1; bottom<=rows; bottom++) for (int right=left+1; right<=columns; right++) {
                if (occupied[bottom][right]-occupied[top][right]-occupied[bottom][left]+occupied[top][left] != 0) continue;
                Rect r = metrics.boundsFor(new WidgetCellRect(left,top,right,bottom));
                long size = (long) r.width()*r.height();
                if (size > area) { area = size; best = r; }
            }
        return best;
    }
    private void add(Snapshot s, String id, View view) { add(s, id, rect(view), radius(view)); }
    private void add(Snapshot s, String id, Rect rect, float radius) {
        if (rect == null || rect.isEmpty()) { HelpLog.d("omit " + id + ": not visible"); return; }
        s.targets.add(new Target(id, rect, radius));
    }
    private View firstShown(int... ids) {
        for (int id : ids) { View view = finder.findHelpView(id); if (rect(view) != null) return view; }
        return null;
    }
    public <T extends View> T firstOfType(View view, Class<T> type) {
        if (view == overlay || rect(view) == null) return null;
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            T found = firstOfType(((ViewGroup) view).getChildAt(i),type);
            if (found != null) return found;
        }
        return null;
    }
    private View tagged(View view) {
        if (view == overlay || rect(view) == null) return null;
        if (Boolean.TRUE.equals(view.getTag(R.id.help_split_divider))) return view;
        if (view instanceof ViewGroup) for (int i=0; i<((ViewGroup)view).getChildCount(); i++) {
            View found = tagged(((ViewGroup)view).getChildAt(i)); if (found != null) return found;
        }
        return null;
    }
    /**
     * Where a view is on the overlay, clipped to every ancestor's bounds and to the overlay. Built
     * from {@link View#getLocationOnScreen} and the view's size rather than from
     * {@link View#getLocalVisibleRect}: on the phone the caps of the extra keys row answered the
     * latter with a rectangle half a million pixels to the right while drawing exactly where the
     * former says, which is how the row and its seven key cards went missing from the guide.
     */
    Rect rect(View view) {
        if (view == null || !view.isShown() || view.getAlpha() <= 0 || view.getWidth() <= 0 || view.getHeight() <= 0) return null;
        int[] source = new int[2], origin = new int[2];
        view.getLocationOnScreen(source); overlay.getLocationOnScreen(origin);
        Rect r = new Rect(source[0] - origin[0], source[1] - origin[1],
            source[0] - origin[0] + view.getWidth(), source[1] - origin[1] + view.getHeight());
        // A child scrolled or slid out of an ancestor is not on screen even though it is laid out.
        for (android.view.ViewParent p = view.getParent(); p instanceof View; p = p.getParent()) {
            View ancestor = (View) p;
            if (ancestor == overlay) break;
            ancestor.getLocationOnScreen(source);
            Rect bounds = new Rect(source[0] - origin[0], source[1] - origin[1],
                source[0] - origin[0] + ancestor.getWidth(), source[1] - origin[1] + ancestor.getHeight());
            if (!r.intersect(bounds)) return null;
        }
        return r.intersect(0, 0, overlay.getWidth(), overlay.getHeight()) && !r.isEmpty() ? r : null;
    }
    private Rect localRect(View view, Rect local) {
        if (view == null || local == null || local.isEmpty() || !view.isShown()) return null;
        int[] source = new int[2], origin = new int[2];
        view.getLocationOnScreen(source); overlay.getLocationOnScreen(origin);
        Rect r = new Rect(local); r.offset(source[0]-origin[0],source[1]-origin[1]);
        return r.intersect(0,0,overlay.getWidth(),overlay.getHeight()) ? r : null;
    }
    /** A corner glyph, with room round it: a box drawn tight on a cog reads as part of the cog. */
    private Rect keyCornerRect(String name) {
        Rect r = new Rect();
        if (!finder.keyCornerRectOnScreen(name, r) || r.isEmpty()) return null;
        int[] origin = new int[2]; overlay.getLocationOnScreen(origin); r.offset(-origin[0],-origin[1]);
        int breathing = Math.round(4 * context.getResources().getDisplayMetrics().density);
        r.inset(-breathing, -breathing);
        return r.intersect(0,0,overlay.getWidth(),overlay.getHeight()) ? r : null;
    }
    private Rect keyRect(String name) {
        Rect r = new Rect();
        if (!finder.keyRectOnScreen(name,r) || r.isEmpty()) return null;
        int[] origin = new int[2]; overlay.getLocationOnScreen(origin); r.offset(-origin[0],-origin[1]);
        return r.intersect(0,0,overlay.getWidth(),overlay.getHeight()) ? r : null;
    }
    private static Rect union(Rect a, Rect b) {
        if (a == null) return b == null ? null : new Rect(b);
        if (b != null) a.union(b);
        return a;
    }
    private static float radius(View view) {
        if (view == null || view.getOutlineProvider() == null) return 0;
        Outline outline = new Outline(); view.getOutlineProvider().getOutline(view,outline);
        return Math.max(0,outline.getRadius());
    }
}
