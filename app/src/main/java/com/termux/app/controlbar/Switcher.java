package com.termux.app.controlbar;

import android.app.Activity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.haptics.Haptics;
import com.termux.app.overview.StackOverviewModel;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;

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

        /** The screen a swipe on the Dock moves with the finger, {@code watcher} told how it goes; null for none. */
        @Nullable default com.termux.app.tiling.ScreenDrag screenDrag(
                @NonNull com.termux.app.tiling.ScreenDrag.Watcher watcher) {
            return null;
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

    @NonNull private final Activity mActivity;
    @NonNull private final Host mHost;

    public Switcher(@NonNull Activity activity, @NonNull Host host) {
        mActivity = activity;
        mHost = host;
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
     * A quick flick on the four-arrow button of {@code bar}, or a swipe on the Dock that points the way:
     * the focus moves one pane {@code dir} at once ({@link Host#stepFocus}), with a tick. On Home,
     * sideways turns its pages. At an edge nothing happens (false), and it never opens a Workspace.
     * The screen shows where it went; a screen reader is told.
     */
    public boolean flick(@NonNull View bar, @NonNull JoystickSteps.Dir dir) {
        TilingStack stack = mHost.stack();
        List<StackOverviewModel.Row> rows = StackOverviewModel.of(stack, mHost::titleOf).rows();
        if (rows.isEmpty()) return false;
        int frontRow = 0;
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).front) frontRow = i;
        StackOverviewModel.Row row = rows.get(frontRow);
        boolean ai = ThumbHome.offered(mHost.aiPage().shows(), rows.get(0).isHome());
        boolean aiFront = ai && row.isHome() && mHost.aiPage().inFront();
        boolean horizontal = dir == JoystickSteps.Dir.LEFT || dir == JoystickSteps.Dir.RIGHT;
        if (horizontal && row.isHome() && !(aiFront && mHost.aiPage().besideWorkspace())) {
            // Home's sideways axis is its pages (the AI page, then Home's), not its Floats.
            int page = aiFront ? ThumbHome.AI : row.place.homePage();
            int next = ThumbHome.step(ai, page, stack.homePageCount(), dir == JoystickSteps.Dir.LEFT ? -1 : 1);
            if (next == page) {
                // Beside, Home's last page leads on to Workspace 1 along the strip.
                if (mHost.stackAxis().sideways() && dir == JoystickSteps.Dir.RIGHT && frontRow + 1 < rows.size()) {
                    StackOverviewModel.Row placed = rows.get(frontRow + 1);
                    tick(bar);
                    mHost.goTo(placed.place);
                    bar.announceForAccessibility(label(mActivity, placed));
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
            bar.announceForAccessibility(pageLabel);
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
        boolean aiNow = mHost.aiPage().inFront();
        boolean placeChanged = aiNow != aiFront || !now.current().equals(was);
        if (aiNow) {
            if (aiFront) return false;
            tick(bar);
            bar.announceForAccessibility(mActivity.getString(R.string.switcher_ai_page));
            return true;
        }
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
        bar.announceForAccessibility(label);
        return true;
    }

    /** The screen went with a finger and stays where it now is: a screen reader is told where. */
    void sayFront(@NonNull View bar) {
        if (mHost.aiPage().inFront()) {
            bar.announceForAccessibility(mActivity.getString(R.string.switcher_ai_page));
            return;
        }
        for (StackOverviewModel.Row row : StackOverviewModel.of(mHost.stack(), mHost::titleOf).rows()) {
            if (row.front) bar.announceForAccessibility(label(mActivity, row));
        }
    }

    /** A place's name, as Overview reads it. */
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
