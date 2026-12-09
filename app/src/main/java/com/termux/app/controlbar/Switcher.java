package com.termux.app.controlbar;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.haptics.Haptics;
import com.termux.app.overview.StackOverviewModel;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.tiling.TilingWindow;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Switcher (Terl spec B; it replaces the Workspace list), worked from the bar's four-arrow
 * button as a thumb switcher. A quick flick on the button steps at once ({@link #flick}: up and
 * down a place, left and right a window or, on Home, a page), with a tick and a short hint that
 * fades on its own. A hold brings up the joystick at the thumb with the navigator's map above it
 * (#495, {@link SwitcherView} placed by {@link SwitcherMap}): the places up and down, Home's pages
 * (the Assistant left of Home 1, ADR 0043) and the picked Workspace's windows left and right. Each
 * joystick step moves the pick one place or one stop with a tick, and lifting goes there. A mark dragged up off
 * the bar opens the same pills in carry mode, stepped by the finger's travel
 * ({@link SwitcherGesture}); a tap on the place badge opens them for a tap. Lifting without a step,
 * lifting back on the bar (carry), Back, Esc and a tap outside all close it without going.
 */
public final class Switcher {

    /** The tiling desktop and the launcher, as the Switcher reads and asks them. */
    public interface Host {
        /** A copy of the stack as it stands now. */
        @NonNull TilingStack stack();

        /** Where the Workspaces stand against Home; the joystick's left and right are the places when beside. */
        @NonNull default com.termux.app.tiling.StackAxis stackAxis() {
            return com.termux.app.tiling.StackAxis.BELOW;
        }

        /** Goes to {@code place}. */
        boolean goTo(@NonNull Place place);

        /** Opens a terminal in a new Workspace and goes there (the New Workspace pill). */
        default void openNewWorkspace() {}

        /** Focuses window {@code windowId}, going to its place. */
        boolean focusWindow(long windowId);

        /**
         * Moves the focus one pane {@code dir}, as the keys' pane focus does: to the pane beside it,
         * on to the next window, and past the Workspace's edge to the next place along the
         * Workspaces' line. It never opens a Workspace. False when the host has no such move.
         */
        default boolean stepFocus(@NonNull JoystickSteps.Dir dir) {
            return false;
        }

        /** Window {@code windowId}'s shell title now; null for none. */
        @Nullable default String titleOf(long windowId) {
            return null;
        }

        int accent();

        /** A Linux app's own icon by its app id; null for its kind's glyph. */
        @Nullable Drawable appIcon(@NonNull String appId);

        /** The picked place, as a predicted landing (live window residency); null when none. */
        default void expectLanding(@Nullable Place place) {}

        /** Whether the AI page is on: a page of Home, left of Home 1. */
        default boolean aiPageOn() {
            return false;
        }

        /** Whether the AI page is the page in front (Home's side). */
        default boolean aiPageFront() {
            return false;
        }

        /** Goes to the AI page. */
        default boolean goToAiPage() {
            return false;
        }
    }

    /** How the Switcher was opened. */
    private enum Mode { CARRY, JOYSTICK, HELD }

    /** Where a carried window was let go. */
    public static final class Drop {
        @NonNull public final Place place;
        /** The window it lands after; {@link TilingStack#NO_WINDOW} for none. */
        public final long after;
        /** The window in the slot after {@link #after}; {@link TilingStack#NO_WINDOW} for none (the window goes last). */
        public final long before;

        Drop(@NonNull Place place, long after, long before) {
            this.place = place;
            this.after = after;
            this.before = before;
        }
    }

    /** The room's gutter at the screen's edges, and its gap from the bar, in dp. */
    private static final float FREE_GUTTER_DP = 16f;
    private static final float BAR_GAP_DP = 12f;
    /** How long a flick's hint stays before it fades, and the fade, in ms. */
    static final long HINT_STAY_MS = 600L;
    static final long HINT_FADE_MS = 200L;
    /** The hint's height, in dp. */
    private static final float HINT_H_DP = 36f;

    @NonNull private final Activity mActivity;
    @NonNull private final Host mHost;
    @Nullable private SwitcherView mView;
    @Nullable private SwitcherGesture mGesture;
    @NonNull private List<StackOverviewModel.Row> mRows = Collections.emptyList();
    /** The places as the map reads them, one per row: Home's pages, a Workspace's windows. */
    @NonNull private SwitcherMap.Row[] mMapRows = new SwitcherMap.Row[0];
    @NonNull private Mode mMode = Mode.JOYSTICK;
    @NonNull private JoystickSteps.Dir mKnob = JoystickSteps.Dir.NONE;
    /** The bar's box on screen at the opening, for the cancel band. */
    private final int[] mBarAt = new int[2];
    private int mBarW;
    private int mBarH;
    private boolean mRail;
    private float mOriginRawY;
    private final int[] mViewAt = new int[2];
    /** The free room and the anchor in the layer, px. */
    private final float[] mRoom = new float[4];
    private float mAnchorX;
    private float mAnchorY;
    private final float[] mKnobAt = new float[2];
    @Nullable private View mHint;

    public Switcher(@NonNull Activity activity, @NonNull Host host) {
        mActivity = activity;
        mHost = host;
    }

    public boolean isOpen() {
        return mView != null;
    }

    /** Runs when the Switcher goes up or comes down. */
    public void setOnOpenChanged(@Nullable Runnable onOpenChanged) {
        mOnOpenChanged = onOpenChanged;
    }

    @Nullable private Runnable mOnOpenChanged;

    /** A held mark of window {@code windowId} was carried up off {@code bar}: carry mode. */
    public void raiseToCarry(@NonNull View bar, boolean rail, float rawX, float rawY, long windowId) {
        if (!open(bar, rail, rawX, rawY, Mode.CARRY) || mGesture == null) return;
        mGesture.begin(rawX, rawY, false);
        show();
    }

    /** The four-arrow button was held: the joystick comes up on it with the pills above. */
    public void raiseJoystick(@NonNull View bar, boolean rail, float centerRawX, float centerRawY) {
        if (open(bar, rail, centerRawX, centerRawY, Mode.JOYSTICK) && mGesture != null) {
            mGesture.begin(centerRawX, centerRawY, true);
            show();
        }
    }

    /** Opens with no finger (a tap on the place badge, the bar's accessibility action): it stays until dismissed. */
    public void openHeld(@NonNull View bar, boolean rail) {
        int[] at = new int[2];
        bar.getLocationOnScreen(at);
        if (!open(bar, rail, at[0] + bar.getWidth() / 2f, at[1], Mode.HELD)) return;
        show();
        SwitcherView view = mView;
        if (view != null) {
            view.holdOpen();
            view.announceForAccessibility(mActivity.getString(R.string.control_bar_switcher));
        }
    }

    private boolean open(@NonNull View bar, boolean rail, float rawX, float rawY, @NonNull Mode mode) {
        if (mView != null) return false;
        ViewGroup layer = WindowLayers.host(mActivity, WindowLayer.SHEETS);
        if (layer == null || layer.getWidth() <= 0 || layer.getHeight() <= 0) return false;
        TilingStack stack = mHost.stack();
        StackOverviewModel model = StackOverviewModel.of(stack, mHost::titleOf);
        mRows = byBays(model.rows(), stack);
        if (mRows.isEmpty()) return false;
        bar.getLocationOnScreen(mBarAt);
        mBarW = bar.getWidth();
        mBarH = bar.getHeight();
        mRail = rail;
        mOriginRawY = rawY;
        layer.getLocationOnScreen(mViewAt);
        room(layer, rail);
        mAnchorX = rawX - mViewAt[0];
        mAnchorY = rawY - mViewAt[1];
        boolean ai = ThumbHome.offered(mHost.aiPageOn(), mRows.get(0).isHome());
        int frontRow = 0;
        for (int i = 0; i < mRows.size(); i++) if (mRows.get(i).front) frontRow = i;
        boolean aiFront = ai && mRows.get(frontRow).isHome() && mHost.aiPageFront();
        int places = mRows.size();
        int[] stops = new int[places];
        int[] focused = new int[places];
        int[] pages = new int[places];
        for (int i = 0; i < places; i++) {
            StackOverviewModel.Row row = mRows.get(i);
            if (row.isHome()) {
                // Home's stops are its pages: the Assistant, then Home 1 (its pill) and the rest.
                pages[i] = Math.max(1, stack.homePageCount());
                SwitcherMap.Row home = SwitcherMap.Row.home(0f, ai, pages[i]);
                stops[i] = home.stops;
                focused[i] = home.stopOf(row.front && aiFront ? ThumbHome.AI : row.place.homePage());
            } else {
                stops[i] = row.cards.size();
                focused[i] = focusedIndex(stack, row);
            }
        }
        float density = mActivity.getResources().getDisplayMetrics().density;
        mGesture = new SwitcherGesture(SwitcherGesture.STEP_DP * density, stops, focused, frontRow);
        mMode = mode;
        mKnob = JoystickSteps.Dir.NONE;
        SwitcherView view = new SwitcherView(mActivity, new SwitcherView.Style() {
            @Override public int accent() { return mHost.accent(); }
            @Nullable @Override public Drawable appIcon(@NonNull String appId) { return mHost.appIcon(appId); }
            @Nullable @Override public com.termux.app.tiling.Bays.Shape bayOf(long windowId) {
                return mBayOfCard.get(windowId);
            }
        }, new SwitcherView.Listener() {
            @Override public void onTap(int place, int stop) { tapped(place, stop); }
            @Override public void onDismiss() { close(); }
        });
        // The map's rows: the faces' widths first, from the view that draws them.
        SwitcherMap.Row[] mapRows = new SwitcherMap.Row[places];
        for (int i = 0; i < places; i++) {
            mapRows[i] = mRows.get(i).isHome() ? SwitcherMap.Row.home(0f, ai, pages[i])
                : SwitcherMap.Row.workspace(0f, stops[i]);
        }
        view.setPlaces(mRows, mapRows, frontRow, focused[frontRow]);
        for (int i = 0; i < places; i++) {
            float content = view.contentPx(i);
            mapRows[i] = mRows.get(i).isHome() ? SwitcherMap.Row.home(content, ai, pages[i])
                : SwitcherMap.Row.workspace(content, stops[i]);
        }
        mMapRows = mapRows;
        boolean added = WindowLayers.add(mActivity, WindowLayer.SHEETS, view,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        if (!added) return false;
        mView = view;
        if (mOnOpenChanged != null) mOnOpenChanged.run();
        return true;
    }

    /** The free room in {@code layer}: below the status bar, above the bar and the keyboards, off the rail. */
    private void room(@NonNull ViewGroup layer, boolean rail) {
        float density = mActivity.getResources().getDisplayMetrics().density;
        float barLeft = mBarAt[0] - mViewAt[0];
        float barTop = mBarAt[1] - mViewAt[1];
        Rect insets = new Rect();
        layer.getRootView().getWindowVisibleDisplayFrame(insets);
        float hostW = layer.getWidth();
        float hostH = layer.getHeight();
        float gutter = FREE_GUTTER_DP * density;
        float gap = BAR_GAP_DP * density;
        float freeTop = Math.max(0, insets.top - mViewAt[1]) + gutter;
        float floor = Math.min(hostH, keysTop(layer));
        float freeLeft = gutter;
        float freeRight = hostW - gutter;
        float freeBottom;
        if (rail) {
            boolean railOnRight = barLeft + mBarW / 2f > hostW / 2f;
            if (railOnRight) freeRight = Math.min(freeRight, barLeft - gap);
            else freeLeft = Math.max(freeLeft, barLeft + mBarW + gap);
            freeBottom = Math.min(floor, barTop + mBarH) - gutter;
        } else {
            // Whole pills stand a gutter clear of the bar's gap, never flush with the window's foot.
            freeBottom = Math.min(floor, barTop) - gap - gutter;
        }
        mRoom[0] = freeLeft;
        mRoom[1] = freeTop;
        mRoom[2] = freeRight;
        mRoom[3] = freeBottom;
    }

    /** The keyboards' and extra keys' top in {@code layer}, as the bar's other cards read it. */
    static int keysTop(@NonNull ViewGroup layer) {
        int top = layer.getHeight();
        View root = layer.getRootView();
        int[] hl = new int[2];
        int[] at = new int[2];
        layer.getLocationInWindow(hl);
        for (int id : new int[] {R.id.inapp_keyboard_container, R.id.terminal_toolbar_host}) {
            View keys = root.findViewById(id);
            if (keys == null || !keys.isShown() || keys.getHeight() <= 0) continue;
            keys.getLocationInWindow(at);
            top = Math.min(top, at[1] - hl[1]);
        }
        return top;
    }

    /** The index of {@code row}'s focused window among its cards; -1 for none. */
    private static int focusedIndex(@NonNull TilingStack stack, @NonNull StackOverviewModel.Row row) {
        long id = TilingStack.NO_WINDOW;
        if (row.isHome()) {
            id = row.front ? stack.focusedWindowId() : TilingStack.NO_WINDOW;
        } else {
            TilingWorkspace workspace = stack.workspace(row.place.workspaceNumber());
            TilingWindow focused = workspace == null ? null : workspace.focusedWindow();
            if (focused != null) id = focused.id();
        }
        for (int i = 0; i < row.cards.size(); i++) if (row.cards.get(i).windowId == id) return i;
        return -1;
    }

    /** The bays of each Workspace row as the map draws them, by the window each one's card stands for. */
    @NonNull private final java.util.Map<Long, com.termux.app.tiling.Bays.Shape> mBayOfCard = new java.util.HashMap<>();

    /**
     * {@code rows} with one card per bay on each Workspace (ADR 0048: the Switcher's steps take the
     * bay as their unit): the bay's focused window, else the one focused there last. Its shape is
     * kept by that card's window for the map's tile. Home's row keeps its own cards.
     */
    @NonNull
    private List<StackOverviewModel.Row> byBays(@NonNull List<StackOverviewModel.Row> rows, @NonNull TilingStack stack) {
        mBayOfCard.clear();
        List<StackOverviewModel.Row> out = new ArrayList<>(rows.size());
        for (StackOverviewModel.Row row : rows) {
            TilingWorkspace workspace = row.isHome() ? null : stack.workspace(row.place.workspaceNumber());
            List<com.termux.app.tiling.Bays.Shape> bays = workspace == null
                ? java.util.Collections.<com.termux.app.tiling.Bays.Shape>emptyList() : baysOf(workspace);
            if (bays.isEmpty()) {
                out.add(row);
                continue;
            }
            TilingWindow focused = workspace.focusedWindow();
            List<StackOverviewModel.Card> cards = new ArrayList<>(bays.size());
            for (com.termux.app.tiling.Bays.Shape bay : bays) {
                long lead = focused != null && bay.holds(focused.id()) ? focused.id() : bay.lead;
                for (StackOverviewModel.Card card : row.cards) {
                    if (card.windowId != lead) continue;
                    cards.add(card);
                    mBayOfCard.put(lead, bay);
                    break;
                }
            }
            out.add(cards.isEmpty() ? row : row.withCards(cards));
        }
        return out;
    }

    /** A phone's room, one bay wide: the map's tiles take only their shapes' fractions from it. */
    private static final com.termux.app.tiling.Bays.Metrics MAP_ROOM =
        new com.termux.app.tiling.Bays.Metrics(400f, 800f, 0f, 1f, 0f, 0f);

    /** {@code workspace}'s bays as its saved layout keeps them (the stack copy carries the live ones). */
    @NonNull
    static List<com.termux.app.tiling.Bays.Shape> baysOf(@NonNull TilingWorkspace workspace) {
        com.termux.app.tiling.Bays.State saved = com.termux.app.tiling.Bays.decode(workspace.layoutState());
        if (saved == null) return java.util.Collections.emptyList();
        com.termux.app.tiling.Bays.State state = com.termux.app.tiling.Bays.sync(
            com.termux.app.tiling.Bays.tilesOf(workspace), saved, com.termux.app.tiling.Bays.NONE, MAP_ROOM,
            workspace.autoTile());
        return com.termux.app.tiling.Bays.shapes(state, MAP_ROOM);
    }

    /** Lays the pills out for the pick and applies them to the view. */
    private void show() {
        SwitcherView view = mView;
        SwitcherGesture gesture = mGesture;
        if (view == null || gesture == null) return;
        int place = gesture.place();
        float density = mActivity.getResources().getDisplayMetrics().density;
        SwitcherMap.Layout layout = SwitcherMap.place(mRoom[0], mRoom[1], mRoom[2], mRoom[3],
            mAnchorX, mAnchorY, mMode == Mode.JOYSTICK, mMapRows, place, gesture.window(), density);
        view.bind(layout, place, gesture.window(), mKnob);
        mHost.expectLanding(landing(place, gesture.window()));
    }

    private void tick(@Nullable View view) {
        Haptics.tick(view, HapticFeedbackConstants.CLOCK_TICK);
    }

    /** The carried mark's finger is at ({@code rawX}, {@code rawY}) on screen. */
    public void track(float rawX, float rawY) {
        SwitcherGesture gesture = mGesture;
        if (mView == null || gesture == null || mMode != Mode.CARRY) return;
        if (gesture.move(rawX, rawY)) {
            tick(mView);
            show();
        }
    }

    /** The joystick's finger is at ({@code rawX}, {@code rawY}) on screen: the knob follows it, held on the ring. */
    public void knob(float rawX, float rawY) {
        SwitcherView view = mView;
        if (view == null || mMode != Mode.JOYSTICK) return;
        float density = mActivity.getResources().getDisplayMetrics().density;
        SwitcherMap.knobOffset(rawX - (mAnchorX + mViewAt[0]), rawY - (mAnchorY + mViewAt[1]),
            SwitcherMap.JOY_R_DP * density, mKnobAt);
        view.setKnobOffset(mKnobAt[0], mKnobAt[1]);
    }

    /** The joystick took a step {@code dir}. */
    public void joystick(@NonNull JoystickSteps.Dir dir) {
        SwitcherGesture gesture = mGesture;
        if (mView == null || gesture == null) return;
        boolean changed;
        if (mHost.stackAxis().sideways()) {
            // Beside, the places lie along the sideways axis: left and right walk the windows and
            // go on to the next place at the row's end; up and down have nothing to do.
            switch (dir) {
                case LEFT: changed = gesture.stepAlong(-1); break;
                case RIGHT: changed = gesture.stepAlong(1); break;
                default: changed = false; break;
            }
        } else {
            switch (dir) {
                case UP: changed = gesture.stepPlace(-1); break;
                case DOWN: changed = gesture.stepPlace(1); break;
                case LEFT: changed = gesture.stepWindow(-1); break;
                case RIGHT: changed = gesture.stepWindow(1); break;
                default: changed = false; break;
            }
        }
        // A tick for every step taken, as the decision has it, even at the end of a row.
        tick(mView);
        boolean knob = mKnob != dir;
        mKnob = dir;
        if (changed || knob) show();
    }

    /**
     * A quick flick on the four-arrow button of {@code bar}, whose centre is at ({@code centerRawX},
     * {@code centerRawY}): the focus moves one pane {@code dir} at once ({@link Host#stepFocus}),
     * with a tick and a hint that fades on its own. On Home, sideways turns its pages. At an edge
     * nothing happens, and a flick never opens a Workspace.
     */
    public void flick(@NonNull View bar, boolean rail, @NonNull JoystickSteps.Dir dir,
                      float centerRawX, float centerRawY) {
        if (mView != null) return;
        TilingStack stack = mHost.stack();
        List<StackOverviewModel.Row> rows = byBays(StackOverviewModel.of(stack, mHost::titleOf).rows(), stack);
        if (rows.isEmpty()) return;
        int frontRow = 0;
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).front) frontRow = i;
        StackOverviewModel.Row row = rows.get(frontRow);
        boolean ai = ThumbHome.offered(mHost.aiPageOn(), rows.get(0).isHome());
        boolean aiFront = ai && row.isHome() && mHost.aiPageFront();
        boolean horizontal = dir == JoystickSteps.Dir.LEFT || dir == JoystickSteps.Dir.RIGHT;
        if (horizontal && row.isHome()) {
            // Home's sideways axis is its pages (the AI page, then Home's), not its Floats.
            int page = aiFront ? ThumbHome.AI : row.place.homePage();
            int next = ThumbHome.step(ai, page, stack.homePageCount(), dir == JoystickSteps.Dir.LEFT ? -1 : 1);
            if (next == page) {
                // Beside, Home's last page leads on to Workspace 1 along the strip.
                if (mHost.stackAxis().sideways() && dir == JoystickSteps.Dir.RIGHT && frontRow + 1 < rows.size()) {
                    StackOverviewModel.Row placed = rows.get(frontRow + 1);
                    tick(bar);
                    mHost.goTo(placed.place);
                    showHint(bar, rail, SwitcherView.label(mActivity, placed), centerRawX, centerRawY);
                }
                return;
            }
            tick(bar);
            String pageLabel;
            if (next == ThumbHome.AI) {
                mHost.goToAiPage();
                pageLabel = mActivity.getString(R.string.switcher_ai_page);
            } else {
                mHost.goTo(Place.home(next));
                pageLabel = SwitcherView.label(mActivity, row);
            }
            showHint(bar, rail, pageLabel, centerRawX, centerRawY);
            return;
        }
        // One pane that way, by the shape of the windows, as the keys move the focus: the flick and
        // the keys share one rule. Home's up and down are the places' too.
        Place was = stack.current();
        long focusedWas = stack.focusedWindowId();
        if (!mHost.stepFocus(dir)) return;
        TilingStack now = mHost.stack();
        boolean placeChanged = !now.current().equals(was);
        long focusedNow = now.focusedWindowId();
        if (!placeChanged && focusedNow == focusedWas) return;
        tick(bar);
        StackOverviewModel.Row landed = null;
        for (StackOverviewModel.Row candidate : StackOverviewModel.of(now, mHost::titleOf).rows()) {
            if (candidate.front) landed = candidate;
        }
        if (landed == null) return;
        String label = null;
        if (!placeChanged) {
            for (StackOverviewModel.Card card : landed.cards) {
                if (card.windowId == focusedNow) label = SwitcherView.windowLabel(mActivity, card);
            }
        }
        if (label == null) label = SwitcherView.label(mActivity, landed);
        showHint(bar, rail, label, centerRawX, centerRawY);
    }

    /** A short pill above the button naming where a flick landed; it fades and goes on its own. */
    private void showHint(@NonNull View bar, boolean rail, @NonNull String label, float centerRawX,
                          float centerRawY) {
        dropHint();
        ViewGroup layer = WindowLayers.host(mActivity, WindowLayer.SHEETS);
        if (layer == null || layer.getWidth() <= 0) return;
        float density = mActivity.getResources().getDisplayMetrics().density;
        bar.getLocationOnScreen(mBarAt);
        mBarW = bar.getWidth();
        mBarH = bar.getHeight();
        layer.getLocationOnScreen(mViewAt);
        room(layer, rail);
        // A pill like the map's: the shared physical surface, its shadow inside the view's own bounds.
        PhysicalSurface.Spec spec = PhysicalSurfaceViews.spec(mActivity, PhysicalSurface.Level.RAISED);
        TextView hint = new TextView(mActivity);
        hint.setText(label);
        hint.setSingleLine(true);
        hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hint.setTextColor(spec.ink);
        hint.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, SwitcherView.TEXT_SP);
        hint.setGravity(Gravity.CENTER);
        int h = Math.round(HINT_H_DP * density);
        int pad = Math.round(SwitcherMap.PILL_PAD_DP * density);
        int[] insets = PhysicalSurfaceViews.dress(hint, spec, h / 2f, 0);
        hint.setPadding(insets[0] + pad, insets[1], insets[2] + pad, insets[3]);
        hint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        float maxW = Math.max(h, mRoom[2] - mRoom[0]);
        int outW = insets[0] + insets[2];
        int outH = insets[1] + insets[3];
        hint.measure(View.MeasureSpec.makeMeasureSpec(Math.round(maxW) + outW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(h + outH, View.MeasureSpec.EXACTLY));
        int w = Math.max(h, hint.getMeasuredWidth() - outW);
        float cx = centerRawX - mViewAt[0];
        float left = Math.max(mRoom[0], Math.min(cx - w / 2f, mRoom[2] - w));
        float bottom = Math.min(mRoom[3], centerRawY - mViewAt[1] - SwitcherMap.JOY_GAP_DP * density - h / 2f);
        float top = Math.max(mRoom[1], bottom - h);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(w + outW, h + outH, Gravity.TOP | Gravity.LEFT);
        params.leftMargin = Math.round(left) - insets[0];
        params.topMargin = Math.round(top) - insets[1];
        if (!WindowLayers.add(mActivity, WindowLayer.SHEETS, hint, params)) return;
        mHint = hint;
        hint.announceForAccessibility(label);
        hint.animate().alpha(0f).setStartDelay(HINT_STAY_MS).setDuration(HINT_FADE_MS)
            .withEndAction(() -> {
                if (mHint == hint) mHint = null;
                if (hint.getParent() instanceof ViewGroup) ((ViewGroup) hint.getParent()).removeView(hint);
            });
    }

    private void dropHint() {
        View hint = mHint;
        mHint = null;
        if (hint == null) return;
        hint.animate().cancel();
        if (hint.getParent() instanceof ViewGroup) ((ViewGroup) hint.getParent()).removeView(hint);
    }

    /** Whether a flick's hint is on screen. */
    boolean isHintShown() {
        return mHint != null;
    }

    /** Whether lifting at ({@code rawX}, {@code rawY}) is back on the bar: a cancel. */
    private boolean overBar(float rawX, float rawY) {
        if (mRail) {
            return rawX >= mBarAt[0] && rawX <= mBarAt[0] + mBarW
                && rawY >= mBarAt[1] && rawY <= mBarAt[1] + mBarH;
        }
        // Opened inside the bar, the band starts half a step below where it opened.
        float step = SwitcherGesture.STEP_DP * mActivity.getResources().getDisplayMetrics().density;
        return SwitcherGesture.cancels(rawY, Math.max(mBarAt[1], mOriginRawY + step / 2f));
    }

    /** The joystick's finger lifted: goes to the pick, unless no step was taken. */
    public void release() {
        SwitcherGesture gesture = mGesture;
        if (mView == null || gesture == null || mMode != Mode.JOYSTICK) return;
        boolean go = gesture.moved();
        int place = gesture.place();
        int window = gesture.window();
        close();
        if (go) goTo(place, window);
    }

    /**
     * The carried window was let go at ({@code rawX}, {@code rawY}): the Switcher goes, and where
     * the window lands is returned; null when lifted on the bar or with no step.
     */
    @Nullable
    public Drop drop(float rawX, float rawY) {
        SwitcherGesture gesture = mGesture;
        if (mView == null || gesture == null) return null;
        boolean go = gesture.moved() && !overBar(rawX, rawY);
        int place = gesture.place();
        int window = gesture.window();
        close();
        if (!go || place < 0 || place >= mRows.size()) return null;
        StackOverviewModel.Row picked = mRows.get(place);
        if (picked.isHome()) {
            // Home's stops are pages: the window floats on the picked one; the AI page takes no window.
            int page = mMapRows[place].pageOf(window);
            return page == ThumbHome.AI ? null
                : new Drop(Place.home(page), TilingStack.NO_WINDOW, TilingStack.NO_WINDOW);
        }
        List<StackOverviewModel.Card> cards = picked.cards;
        long after = window >= 0 && window < cards.size() ? cards.get(window).windowId : TilingStack.NO_WINDOW;
        long before = window >= 0 && window < cards.size() - 1 ? cards.get(window + 1).windowId
            : TilingStack.NO_WINDOW;
        return new Drop(picked.place, after, before);
    }

    /** What a deliberate pick does. */
    enum Pick { GO, NEW_WORKSPACE }

    /** The waiting row (it has no windows) opens a new Workspace; anything else goes. */
    static Pick pickOf(@NonNull StackOverviewModel.Row row, int stop) {
        return row.waiting && !row.isHome() ? Pick.NEW_WORKSPACE : Pick.GO;
    }

    /** A tap on place {@code place}'s pill ({@code stop} -1) or on stop {@code stop} of its row. */
    private void tapped(int place, int stop) {
        close();
        goTo(place, stop);
    }

    /**
     * Goes to stop {@code stop} of place {@code place}: on Home a page (the pill, -1, is Home 1;
     * the Assistant is the AI page), on a Workspace a window (-1 for the place itself).
     */
    private void goTo(int place, int stop) {
        if (place < 0 || place >= mRows.size()) return;
        StackOverviewModel.Row picked = mRows.get(place);
        if (pickOf(picked, stop) == Pick.NEW_WORKSPACE) {
            mHost.openNewWorkspace();
            return;
        }
        if (picked.isHome()) {
            SwitcherMap.Row home = mMapRows[place];
            int page = home.pageOf(stop < 0 ? home.pillStop : stop);
            if (page == ThumbHome.AI) mHost.goToAiPage();
            else mHost.goTo(Place.home(page));
            return;
        }
        if (stop >= 0 && stop < picked.cards.size()
            && mHost.focusWindow(picked.cards.get(stop).windowId)) return;
        mHost.goTo(picked.place);
    }

    /** Where picking stop {@code stop} of place {@code place} lands, for live window residency. */
    @Nullable
    private Place landing(int place, int stop) {
        if (place < 0 || place >= mRows.size()) return null;
        StackOverviewModel.Row row = mRows.get(place);
        if (!row.isHome()) return row.place;
        int page = mMapRows[place].pageOf(stop);
        return page == ThumbHome.AI ? row.place : Place.home(page);
    }

    /** The finger was cancelled. */
    public void cancel() {
        if (mView != null && mMode != Mode.HELD) close();
    }

    /** Back or Esc: closes it; false when it was not up. */
    public boolean onBack() {
        if (mView == null) return false;
        close();
        return true;
    }

    /** Takes the Switcher off the screen. */
    public void close() {
        SwitcherView view = mView;
        if (view == null) return;
        mView = null;
        mGesture = null;
        mHost.expectLanding(null);
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        if (mOnOpenChanged != null) mOnOpenChanged.run();
    }
}
