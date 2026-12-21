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

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.haptics.Haptics;
import com.termux.app.overview.StackOverviewModel;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.util.List;

/**
 * The bar's four-arrow button worked as a thumb switcher (Trmx spec B): a quick flick steps at
 * once ({@link #flick}: the focus one pane any way, by the keys' rule; on Home, sideways its pages),
 * with a tick and a short hint that fades on its own. The button's hold is its hint, and Overview is a
 * tap on the place badge: there is no map of its own (workspace-navigation 2026-12-09). It also says what
 * a pressed button just did, over that button ({@link #say}).
 */
public final class Switcher {

    /** The tiling desktop and the launcher, as the Switcher reads and asks them. */
    public interface Host {
        /** A copy of the stack as it stands now. */
        @NonNull TilingStack stack();

        /** Where the Workspaces stand against Home; a flick's left and right are the places when beside. */
        @NonNull default com.termux.app.tiling.StackAxis stackAxis() {
            return com.termux.app.tiling.StackAxis.BELOW;
        }

        /** Goes to {@code place}. */
        boolean goTo(@NonNull Place place);

        /**
         * Home is in front already and the wall turns to page {@code page} at once, with no slide of
         * its own: the step that brought Home in is the one motion the user sees.
         */
        default boolean settleHomePage(int page) {
            return goTo(Place.home(page));
        }

        /**
         * Moves the focus one pane {@code dir}, as the keys' pane focus does: to the pane beside it,
         * on to the next pane, and past the Workspace's edge to the next place along the
         * Workspaces' line. It never opens a Workspace. False when the host has no such move.
         */
        default boolean stepFocus(@NonNull JoystickSteps.Dir dir) {
            return false;
        }

        /** Pane {@code paneId}'s shell title now; null for none. */
        @Nullable default String titleOf(long paneId) {
            return null;
        }

        /** The AI page: a page of Home, left of Home 1, while it shows. */
        @NonNull
        default com.termux.app.page.AiPageReach aiPage() {
            return com.termux.app.page.AiPageReach.NONE;
        }
    }

    /** How long a flick's hint stays before it fades, and the fade, in ms. */
    static final long HINT_STAY_MS = 600L;
    static final long HINT_FADE_MS = 200L;
    /** The hint's height, its side padding and its gap above the button's centre line, in dp. */
    private static final float HINT_H_DP = 36f;
    private static final float HINT_PAD_DP = 14f;
    private static final float HINT_GAP_DP = 12f;
    /** The hint's text size, in sp. */
    private static final float HINT_TEXT_SP = 13f;
    /** The room's gutter at the screen's edges, and its gap from the bar, in dp. */
    private static final float FREE_GUTTER_DP = 16f;
    private static final float BAR_GAP_DP = 12f;

    @NonNull private final Activity mActivity;
    @NonNull private final Host mHost;
    /** The bar's box on screen and the layer's, at the last flick, px. */
    private final int[] mBarAt = new int[2];
    private int mBarW;
    private int mBarH;
    private final int[] mViewAt = new int[2];
    /** The free room in the layer, px: left, top, right, bottom. */
    private final float[] mRoom = new float[4];
    @Nullable private View mHint;

    public Switcher(@NonNull Activity activity, @NonNull Host host) {
        mActivity = activity;
        mHost = host;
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
            // The hint stands a gutter clear of the bar's gap, never flush with the pane's foot.
            freeBottom = Math.min(floor, barTop) - gap - gutter;
            if (barTop + mBarH / 2f < hostH / 2f) {
                // A bar at the top: the room is under it, and the hint hangs there.
                freeTop = Math.max(freeTop, barTop + mBarH + gap);
                freeBottom = floor - gutter;
            }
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
        for (int id : new int[] {R.id.inapp_keyboard_container}) {
            View keys = root.findViewById(id);
            if (keys == null || !keys.isShown() || keys.getHeight() <= 0) continue;
            keys.getLocationInWindow(at);
            top = Math.min(top, at[1] - hl[1]);
        }
        return top;
    }

    private void tick(@Nullable View view) {
        Haptics.tick(view, HapticFeedbackConstants.CLOCK_TICK);
    }

    /**
     * A quick flick on the four-arrow button of {@code bar}, whose centre is at ({@code centerRawX},
     * {@code centerRawY}): the focus moves one pane {@code dir} at once ({@link Host#stepFocus}),
     * with a tick and a hint that fades on its own. On Home, sideways turns its pages. At an edge
     * nothing happens (false), and a flick never opens a Workspace.
     */
    public boolean flick(@NonNull View bar, boolean rail, @NonNull JoystickSteps.Dir dir,
                      float centerRawX, float centerRawY) {
        TilingStack stack = mHost.stack();
        List<StackOverviewModel.Row> rows = StackOverviewModel.of(stack, mHost::titleOf).rows();
        if (rows.isEmpty()) return false;
        int frontRow = 0;
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).front) frontRow = i;
        StackOverviewModel.Row row = rows.get(frontRow);
        boolean ai = ThumbHome.offered(mHost.aiPage().shows(), rows.get(0).isHome());
        boolean aiFront = ai && row.isHome() && mHost.aiPage().inFront();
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
                    showHint(bar, rail, label(mActivity, placed), centerRawX, centerRawY);
                    return true;
                }
                return false;
            }
            tick(bar);
            String pageLabel;
            if (next == ThumbHome.AI) {
                mHost.aiPage().show();
                pageLabel = mActivity.getString(R.string.switcher_ai_page);
            } else {
                mHost.goTo(Place.home(next));
                pageLabel = label(mActivity, row);
            }
            showHint(bar, rail, pageLabel, centerRawX, centerRawY);
            return true;
        }
        // One pane that way, by the shape of the windows, as the keys move the focus: the flick and
        // the keys share one rule. Home's up and down are the places' too.
        Place was = stack.current();
        long focusedWas = stack.focusedPaneId();
        android.os.Trace.beginSection("Switcher.stepFocus");
        boolean stepped;
        try {
            stepped = mHost.stepFocus(dir);
        } finally {
            android.os.Trace.endSection();
        }
        if (!stepped) return false;
        TilingStack now = mHost.stack();
        boolean placeChanged = !now.current().equals(was);
        if (placeChanged && !was.isHome() && now.current().isHome() && mHost.stackAxis().sideways()) {
            // Beside, the Workspaces follow Home's last page on the strip: stepping back off
            // Workspace 1 lands there, not on the page Home was left on.
            Place last = Place.home(Math.max(0, now.homePageCount() - 1));
            if (!last.equals(now.current())) {
                mHost.settleHomePage(last.homePage());
                now = mHost.stack();
            }
        }
        long focusedNow = now.focusedPaneId();
        if (!placeChanged && focusedNow == focusedWas) return false;
        tick(bar);
        StackOverviewModel.Row landed = null;
        for (StackOverviewModel.Row candidate : StackOverviewModel.of(now, mHost::titleOf).rows()) {
            if (candidate.front) landed = candidate;
        }
        if (landed == null) return true;
        String label = null;
        if (!placeChanged) {
            for (StackOverviewModel.Card card : landed.cards) {
                if (card.paneId == focusedNow) label = paneLabel(mActivity, card);
            }
        }
        if (label == null) label = label(mActivity, landed);
        android.os.Trace.beginSection("Switcher.hint");
        try {
            showHint(bar, rail, label, centerRawX, centerRawY);
        } finally {
            android.os.Trace.endSection();
        }
        return true;
    }

    /** How long the word on what a button did stays before it fades, in ms. */
    static final long SAY_STAY_MS = 1000L;
    private static final float SAY_ICON_DP = 18f;

    /**
     * Says what a Dock button just did, on the pill a flick's hint wears, over the button whose
     * centre is at ({@code centerRawX}, {@code centerRawY}); {@code icon} 0 for none.
     */
    boolean say(@NonNull View bar, boolean rail, @DrawableRes int icon, @NonNull CharSequence label,
                float centerRawX, float centerRawY) {
        showHint(bar, rail, icon, label, centerRawX, centerRawY, SAY_STAY_MS);
        return mHint != null;
    }

    /** A short pill above the button naming where a flick landed; it fades and goes on its own. */
    private void showHint(@NonNull View bar, boolean rail, @NonNull String label, float centerRawX,
                          float centerRawY) {
        showHint(bar, rail, 0, label, centerRawX, centerRawY, HINT_STAY_MS);
    }

    private void showHint(@NonNull View bar, boolean rail, @DrawableRes int icon, @NonNull CharSequence label,
                          float centerRawX, float centerRawY, long stayMs) {
        dropHint();
        ViewGroup layer = WindowLayers.host(mActivity, WindowLayer.SHEETS);
        if (layer == null || layer.getWidth() <= 0) return;
        float density = mActivity.getResources().getDisplayMetrics().density;
        bar.getLocationOnScreen(mBarAt);
        mBarW = bar.getWidth();
        mBarH = bar.getHeight();
        layer.getLocationOnScreen(mViewAt);
        room(layer, rail);
        // A pill: the shared physical surface, its shadow inside the view's own bounds.
        PhysicalSurface.Spec spec = PhysicalSurfaceViews.spec(mActivity, PhysicalSurface.Level.RAISED);
        TextView hint = new TextView(mActivity);
        hint.setText(label);
        hint.setSingleLine(true);
        hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hint.setTextColor(spec.ink);
        hint.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, HINT_TEXT_SP);
        hint.setGravity(Gravity.CENTER);
        int h = Math.round(HINT_H_DP * density);
        int pad = Math.round(HINT_PAD_DP * density);
        int[] insets = PhysicalSurfaceViews.dress(hint, spec, h / 2f, 0);
        hint.setPadding(insets[0] + pad, insets[1], insets[2] + pad, insets[3]);
        hint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Drawable glyph = icon == 0 ? null : ContextCompat.getDrawable(mActivity, icon);
        if (glyph != null) {
            int size = Math.round(SAY_ICON_DP * density);
            glyph = glyph.mutate();
            glyph.setTint(spec.ink);
            glyph.setBounds(0, 0, size, size);
            hint.setCompoundDrawablePadding(pad / 2);
            hint.setCompoundDrawables(glyph, null, null, null);
        }
        float maxW = Math.max(h, mRoom[2] - mRoom[0]);
        int outW = insets[0] + insets[2];
        int outH = insets[1] + insets[3];
        hint.measure(View.MeasureSpec.makeMeasureSpec(Math.round(maxW) + outW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(h + outH, View.MeasureSpec.EXACTLY));
        int w = Math.max(h, hint.getMeasuredWidth() - outW);
        float cx = centerRawX - mViewAt[0];
        float left = Math.max(mRoom[0], Math.min(cx - w / 2f, mRoom[2] - w));
        float bottom = Math.min(mRoom[3], centerRawY - mViewAt[1] - HINT_GAP_DP * density - h / 2f);
        float top = Math.max(mRoom[1], bottom - h);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(w + outW, h + outH, Gravity.TOP | Gravity.LEFT);
        params.leftMargin = Math.round(left) - insets[0];
        params.topMargin = Math.round(top) - insets[1];
        if (!WindowLayers.add(mActivity, WindowLayer.SHEETS, hint, params)) return;
        mHint = hint;
        hint.announceForAccessibility(label);
        hint.animate().alpha(0f).setStartDelay(stayMs).setDuration(HINT_FADE_MS)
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

    /** A place's name, as Overview reads it: a flick's hint names where it landed. */
    @NonNull
    static String label(@NonNull android.content.Context context, @NonNull StackOverviewModel.Row row) {
        if (row.isHome()) return context.getString(R.string.overview_stack_home);
        if (row.waiting) return context.getString(R.string.overview_stack_new_workspace);
        if (row.display) return context.getString(R.string.display_place_name);
        int number = row.shownNumber;
        return row.name != null
            ? context.getString(R.string.overview_stack_workspace_named, number, row.name)
            : context.getString(R.string.overview_stack_workspace, number);
    }

    /** A pane's short title, or its kind's name when it has none. */
    @NonNull
    static String paneLabel(@NonNull android.content.Context context, @NonNull StackOverviewModel.Card card) {
        return PaneMenuView.paneName(context, card.name, card.kind);
    }
}
