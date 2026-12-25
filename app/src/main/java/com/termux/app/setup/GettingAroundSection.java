package com.termux.app.setup;

import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.launcher.home.HomeGestures;
import com.termux.app.leader.Leader;
import com.termux.app.terminal.TerminalKeyBindingResolver;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Getting around: three moves to try on a practice launcher, then where the everyday things are.
 * Opened from Settings it also holds the guide: demos in rows that open one at a time. A clip
 * plays only while its row is open; a row without a clip in this build shows its lines alone.
 */
final class GettingAroundSection implements SetupSection {

    /** The rows currently built, so every clip can be stopped when the step goes. */
    private final List<RowView> mRows = new ArrayList<>();
    @Nullable private FlowRows.Group mGroup;
    private final boolean mGuide;
    @Nullable private GesturePracticeView mPractice;
    /** The exercise the page is on, kept while the page is built again. */
    private int mAt;

    /**
     * @param guide opened from Settings: the whole guide follows the practice, which has its own
     *              button to the next move; else Continue takes the moves one by one, Skip beside it
     */
    GettingAroundSection(boolean guide) {
        mGuide = guide;
    }

    @Override
    public int nameRes() {
        return R.string.first_launch_getting_around_name;
    }

    @Override
    public boolean onWallpaper() {
        return !mGuide;
    }

    @Nullable
    @Override
    public CharSequence secondary(@NonNull Context context, @NonNull SetupState state) {
        return mGuide ? null : context.getString(R.string.setup_skip);
    }

    @Nullable
    @Override
    public CharSequence primary(@NonNull Context context, @NonNull SetupState state) {
        return mGuide ? null : context.getString(mPractice != null && !mPractice.isLast()
            ? R.string.practice_next : R.string.setup_continue);
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        stopAll();
        mRows.clear();
        FlowRows.Group group = new FlowRows.Group();
        mGroup = group;
        LinearLayout page = FlowRows.page(context);
        if (!mGuide) {
            // One move at a time, the page all its own. Everything else is in Getting around, in Settings.
            addPractice(context, page, state);
            return page;
        }
        FlowRows.heading(page, R.string.first_launch_getting_around_name, R.string.practice_line);
        addPractice(context, page, state);
        addEveryday(context, page, state);
        for (GettingAroundRows.Section section : GettingAroundRows.forLayout(state.useAs())) {
            LinearLayout container = FlowRows.section(page, section.name);
            for (GettingAroundRows.Row spec : section.rows) {
                RowView view = new RowView(context, spec);
                FlowRows.Row row = FlowRows.row(container, spec.title, spec.line);
                view.attach(row, group);
                mRows.add(view);
            }
        }
        return page;
    }

    private void addPractice(@NonNull Context context, @NonNull LinearLayout page,
                             @NonNull SetupState state) {
        TerminalKeyBindingResolver bindings = TerminalKeyBindingResolver.getInstance();
        String paneKey = paneKey();
        DockLayout workspace = FlowDock.layout(context, state.useAs(), DockLayoutKind.TERMINAL);
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        DockRow number = numberRow(workspace);
        List<DockAct> buttons = buttons(workspace);
        GesturePractice practice = new GesturePractice(GettingAroundRows.hasHome(state.useAs()),
            prefs == null || prefs.isTrmxDockSwipeNavigates(),
            prefs == null || prefs.isTrmxDockSwipeFollows(), bindings.leader(), paneKey != null,
            number != null || buttons.contains(GesturePracticeView.OVERVIEW));
        // A Dock and keys changed until none of the moves is left: nothing to practise.
        if (practice.exercises().isEmpty()) {
            mPractice = null;
            if (!mGuide) {
                FlowRows.heading(page, R.string.first_launch_getting_around_name, 0);
                addEveryday(context, page, state);
            }
            return;
        }
        while (practice.at() < mAt && practice.next()) { /* back where the page was left */ }
        mPractice = new GesturePracticeView(context, practice, paneKey == null ? "" : paneKey,
            number != null && number.isTop(), buttons, mGuide);
        LinearLayout.LayoutParams params = SetupUi.matchWrap(mGuide ? SetupUi.dp(context, 14) : 0);
        if (!mGuide) {
            params.height = 0;
            params.weight = 1f;
        }
        page.addView(mPractice, params);
    }

    /** The row that holds the Workspace number, or null when this layout shows it nowhere. */
    @Nullable
    static DockRow numberRow(@NonNull DockLayout workspace) {
        return rowWith(workspace, true, item -> item.isBlock() && item.block() == DockBlock.PLACE);
    }

    /**
     * The launcher's actions on the Dock's row that has the most of them, as many as the practice draws.
     * The two it is tried with are there wherever the Dock has them.
     */
    @NonNull
    static List<DockAct> buttons(@NonNull DockLayout workspace) {
        List<DockAct> most = new ArrayList<>();
        for (DockRow row : workspace.rows()) {
            if (row.isTop()) continue;
            List<DockAct> here = new ArrayList<>();
            for (DockItem item : row.itemsOf(0))
                if (!item.isBlock() && item.button().tap().kind() == DockAct.Kind.ACTION)
                    here.add(item.button().tap());
            if (here.size() > most.size()) most = here;
        }
        List<DockAct> tried = new ArrayList<>();
        for (DockAct act : new DockAct[] {GesturePracticeView.NEW_TERMINAL, GesturePracticeView.OVERVIEW})
            if (rowWith(workspace, false, act) != null) tried.add(act);
        List<DockAct> drawn = new ArrayList<>();
        int room = GesturePracticeView.MOST_BUTTONS - tried.size();
        for (DockAct act : most) {
            boolean keep = tried.remove(act);
            if (!keep && room <= 0) continue;
            if (!keep) room--;
            drawn.add(act);
        }
        drawn.addAll(tried);
        return drawn;
    }

    /** Whether a tap somewhere on this Dock is {@code tool}. */
    static boolean hasTool(@NonNull DockLayout workspace, @NonNull ControlBarTool tool) {
        return has(workspace, DockAct.action(ControlBarToolOrder.id(tool)));
    }

    private static boolean has(@NonNull DockLayout workspace, @NonNull DockAct act) {
        return rowWith(workspace, true, act) != null;
    }

    /** The row with a button for {@code act}, the top bar's too when {@code top}. */
    @Nullable
    private static DockRow rowWith(@NonNull DockLayout workspace, boolean top, @NonNull DockAct act) {
        return rowWith(workspace, top, item -> !item.isBlock() && item.button().tap().equals(act));
    }

    @Nullable
    private static DockRow rowWith(@NonNull DockLayout layout, boolean top, @NonNull Predicate<DockItem> wanted) {
        for (DockRow row : layout.rows())
            if (top || !row.isTop()) for (int page = 0; page < row.pageCount(); page++)
                for (DockItem item : row.itemsOf(page)) if (wanted.test(item)) return row;
        return null;
    }

    @Nullable
    private static String paneKey() {
        return paneKey(TerminalKeyBindingResolver.getInstance().holdersByStoredStroke());
    }

    /**
     * New pane's key after the leader, from the bindings as stored: there every leader is spelled
     * alike. Null when nothing is one key after it.
     */
    @Nullable
    static String paneKey(@NonNull Map<String, TerminalKeyBindingResolver.Hint> stored) {
        for (Map.Entry<String, TerminalKeyBindingResolver.Hint> entry : stored.entrySet()) {
            String stroke = entry.getKey();
            if (!"pane.new".equals(entry.getValue().toolName)
                || !stroke.startsWith(Leader.CANONICAL_PREFIX)) continue;
            String key = stroke.substring(Leader.CANONICAL_PREFIX.length());
            // Shift is all the Trmx key takes beside its key.
            if ((key.startsWith("shift+") ? key.substring(6) : key).indexOf('+') < 0) return key;
        }
        return null;
    }

    @NonNull
    private static String leaderLine(@NonNull Context context, @NonNull String paneKey) {
        Leader leader = TerminalKeyBindingResolver.getInstance().leader();
        String key = TerminalKeyBindingResolver.displaySequence(paneKey);
        if (leader.kind == Leader.Kind.TRMX_KEY)
            return context.getString(R.string.everyday_terminal_line_key, key);
        return context.getString(R.string.practice_leader_keys, TerminalKeyBindingResolver
            .displaySequence(leader.chord == null ? "ctrl+alt" : leader.chord.spec()), key);
    }

    /** Where the everyday things are, for this layout. */
    private static void addEveryday(@NonNull Context context, @NonNull LinearLayout page,
                                    @NonNull SetupState state) {
        LinearLayout rows = FlowRows.section(page, R.string.everyday_section);
        boolean home = GettingAroundRows.hasHome(state.useAs());
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        HomeGestures.Gesture up = HomeGestures.Gesture.SWIPE_UP;
        if (home && prefs != null && HomeGestures.parse(up,
                prefs.getSharedPreferences().getString(up.key, null)) == HomeGestures.Action.DRAWER)
            FlowRows.row(rows, R.string.everyday_apps, R.string.everyday_apps_line);
        DockLayout workspace = FlowDock.layout(context, state.useAs(), DockLayoutKind.TERMINAL);
        if (hasTool(workspace, ControlBarTool.KEYBOARD))
            FlowRows.row(rows, R.string.fl_around_keyboard_title, R.string.everyday_keyboard_line);
        String paneKey = paneKey();
        if (hasTool(workspace, ControlBarTool.NEW_TERMINAL))
            FlowRows.row(rows, R.string.everyday_terminal, R.string.everyday_terminal_line);
        else if (paneKey != null)
            FlowRows.row(rows, context.getString(R.string.everyday_terminal),
                leaderLine(context, paneKey));
        if (home || hasTool(workspace, ControlBarTool.SEARCH))
            FlowRows.row(rows, R.string.everyday_settings, home ? R.string.everyday_settings_line
                : R.string.everyday_settings_line_terminal);
    }

    /** Back is the move before this one, then the step before. */
    @Override
    public boolean onBack(@NonNull SetupState state) {
        if (mGuide || mAt == 0 || state.actions() == null) return false;
        mAt--;
        state.actions().refresh();
        return true;
    }

    @Override
    public boolean onContinue(@NonNull SetupState state) {
        if (mGuide || mPractice == null || !mPractice.next()) return true;
        mAt++;
        SetupState.Actions actions = state.actions();
        // The button's words follow the exercise.
        if (actions != null) actions.buttons();
        return false;
    }

    /** Anything held with Ctrl or Alt, and the key a leader of one's own waits for, stays here. */
    @Override
    public boolean onKey(@NonNull KeyEvent event) {
        GesturePracticeView practice = mPractice;
        // With Super held the launcher counts what is pressed beside it: all of that is its own.
        if (practice == null || event.isSystem() || event.isMetaPressed()) return false;
        boolean took = event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
            && practice.stroke(TerminalKeyBindingResolver.strokeFor(event));
        return took || event.isCtrlPressed() || event.isAltPressed();
    }

    @Override
    public void onHidden() {
        if (mPractice != null) mPractice.stop();
        stopAll();
    }

    private void stopAll() {
        if (mGroup != null) mGroup.closeAll();
        for (RowView row : mRows) row.release();
    }

    /** One row's inside: pills, the one clip alive, and the lines of the clip shown. */
    private static final class RowView {
        private final Context mContext;
        private final GettingAroundRows.Row mSpec;
        @Nullable private LinearLayout mClipHolder;
        @Nullable private LinearLayout mLines;
        @Nullable private DemoClipView mClip;
        private int mPicked;
        private boolean mOpen;

        RowView(@NonNull Context context, @NonNull GettingAroundRows.Row spec) {
            mContext = context;
            mSpec = spec;
        }

        void attach(@NonNull FlowRows.Row row, @NonNull FlowRows.Group group) {
            List<GettingAroundRows.Clip> available = new ArrayList<>();
            for (GettingAroundRows.Clip clip : mSpec.clips)
                if (DemoClipView.exists(mContext, DemoClipView.DEMOS + clip.name + ".mp4"))
                    available.add(clip);
            boolean pills = available.size() > 1;
            if (pills) {
                CharSequence[] labels = new CharSequence[available.size()];
                for (int i = 0; i < labels.length; i++)
                    labels[i] = mContext.getString(available.get(i).pill);
                row.inside.addView(FlowRows.pills(mContext, labels, 0, index -> {
                    mPicked = index;
                    show(available);
                }), SetupUi.matchWrap(SetupUi.dp(mContext, 2)));
            }
            mClipHolder = new LinearLayout(mContext);
            mClipHolder.setOrientation(LinearLayout.VERTICAL);
            row.inside.addView(mClipHolder, SetupUi.matchWrap(SetupUi.dp(mContext, pills ? 10 : 2)));
            mLines = new LinearLayout(mContext);
            mLines.setOrientation(LinearLayout.VERTICAL);
            row.inside.addView(mLines, SetupUi.matchWrap(0));
            if (available.isEmpty()) {
                // No clip in this build: every line of the row, read as one.
                for (GettingAroundRows.Clip clip : mSpec.clips) addLines(clip, 8);
            }
            row.expandable(group, () -> {
                // The pills keep their pick while the row is closed, so the clip does too.
                mOpen = true;
                show(available);
            }, () -> {
                mOpen = false;
                release();
            });
        }

        private void show(@NonNull List<GettingAroundRows.Clip> available) {
            if (!mOpen || mClipHolder == null || mLines == null || available.isEmpty()) return;
            release();
            GettingAroundRows.Clip clip = available.get(Math.min(mPicked, available.size() - 1));
            mClip = FlowRows.demo(mClipHolder, clip.name);
            if (mClip != null) mClip.start();
            mLines.removeAllViews();
            addLines(clip, 0);
        }

        private void addLines(@NonNull GettingAroundRows.Clip clip, int firstTopDp) {
            if (mLines == null) return;
            boolean first = true;
            for (int line : clip.lines) {
                FlowRows.body(mLines, mContext.getString(line),
                    first && mLines.getChildCount() == 0 ? firstTopDp : 6);
                first = false;
            }
        }

        /** Stops the clip and gives the decoder back. */
        void release() {
            DemoClipView clip = mClip;
            mClip = null;
            if (clip != null) clip.stop();
            if (mClipHolder != null) mClipHolder.removeAllViews();
        }
    }
}
