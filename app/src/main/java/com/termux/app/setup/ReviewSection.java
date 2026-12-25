package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.app.fonts.FontCatalog;
import com.termux.app.install.PackageEstimate;
import com.termux.app.install.PackageEstimates;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.setup.progress.SetupProgress;
import com.termux.app.setup.progress.SetupStatus;
import com.termux.app.wall.UseAs;
import com.termux.app.x11.GuiAppsSetupGuide;

import java.util.ArrayList;
import java.util.List;

/**
 * The flow's last step: whether the terminal is ready, the choices made, each a tap from its page,
 * what installs once the flow ends, and what those choices still need from the person. The main
 * button says where it leads ({@link FlowLanding}), so nothing is called ready before
 * it is. It is read afresh whenever it is shown and whenever the work under way changes; what installs is {@link FirstTimeSetupPlan#jobs}, the same
 * answer the flow's end acts on, so nothing under way is offered a second time.
 */
final class ReviewSection implements SetupSection {

    @Nullable private SetupState mState;
    @NonNull private final AccessRows mAccess = new AccessRows();
    @Nullable private View mPage;
    /** The work under way as the page says it. */
    @NonNull private String mSaid = "";
    private final Runnable mWatcher = () -> {
        View page = mPage;
        // The word comes in the middle of whatever changed; the page is made again after it.
        if (page != null) page.post(() -> {
            if (page == mPage && !said(page.getContext()).equals(mSaid)) onResumed();
        });
    };

    /** A size came in: the page is made again with it. */
    private final Runnable mSized = this::onResumed;

    @Override
    public int nameRes() {
        return R.string.first_launch_review_name;
    }

    @NonNull
    @Override
    public CharSequence primary(@NonNull Context context, @NonNull SetupState state) {
        switch (FlowLanding.of(state.useAs(), state.terminal())) {
            case HOME: return context.getString(R.string.flow_review_open_home);
            case TERMINAL: return context.getString(R.string.flow_review_open_terminal);
            case AS_IT_IS: return context.getString(R.string.flow_review_open_anyway);
            case RETRY: return context.getString(R.string.flow_try_again);
            default: return context.getString(R.string.flow_terminal_preparing);
        }
    }

    @Override
    public boolean primaryEnabled(@NonNull SetupState state) {
        return FlowLanding.of(state.useAs(), state.terminal()) != FlowLanding.WAIT;
    }

    /** With no Home and no terminal, the launcher can still be opened: nobody is held here. */
    @Nullable
    @Override
    public CharSequence secondary(@NonNull Context context, @NonNull SetupState state) {
        return FlowLanding.of(state.useAs(), state.terminal()).ends() ? null
            : context.getString(R.string.flow_review_open_anyway);
    }

    @Override
    public boolean onContinue(@NonNull SetupState state) {
        if (FlowLanding.of(state.useAs(), state.terminal()).ends()) return true;
        if (state.actions() != null) state.actions().retryTerminal();
        return false;
    }

    @Override
    public void onShown() {
        if (mPage != null) SetupProgress.get(mPage.getContext()).watch(mWatcher);
        PackageEstimates.get().watch(mSized);
    }

    @Override
    public void onHidden() {
        if (mPage != null) SetupProgress.get(mPage.getContext()).unwatch(mWatcher);
        PackageEstimates.get().unwatch(mSized);
        mPage = null;
    }

    @Override
    public void onResumed() {
        SetupState.Actions actions = mState == null ? null : mState.actions();
        if (actions != null) actions.refresh();
    }

    @NonNull
    private static String said(@NonNull Context context) {
        StringBuilder said = new StringBuilder();
        for (SetupStatus status : SetupProgress.get(context).allOutstanding())
            said.append(status.kind).append(SetupProgress.text(context, status)).append('\n');
        return said.toString();
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        mState = state;
        mSaid = said(context);
        FirstTimeSetupPlan.Facts facts = FirstTimeSetupFacts.read(context, state.updater());
        TerminalState terminal = state.terminal();
        facts.noTerminal = terminal == TerminalState.UNSUPPORTED;
        FirstTimeSetupPlan.Jobs jobs = FirstTimeSetupPlan.jobs(state.picks(), facts);
        List<SetupStatus> outstanding = SetupProgress.get(context).allOutstanding();
        LinearLayout page = FlowRows.page(context);
        mPage = page;
        mAccess.begin(state);
        SetupUi.headline(page, terminal == TerminalState.READY ? R.string.flow_review_title
            : terminal == TerminalState.FAILED ? R.string.flow_review_title_failed
            : terminal == TerminalState.UNSUPPORTED ? R.string.flow_review_title_unsupported
            : R.string.flow_review_title_preparing, 36f);
        addTerminal(context, page, state, terminal);
        // Without it the phone's Home button leaves for the old launcher, so it is never below the fold.
        if (PermissionRows.homeApp(state.useAs()))
            mAccess.addHomeApp(context, FlowRows.section(page, 0));
        addAttention(context, page, state, facts, outstanding);
        LinearLayout choices = FlowRows.section(page, R.string.first_launch_review_choices);
        SetupState.Actions actions = state.actions();
        if (actions != null)
            FlowRows.choice(FlowRows.row(choices, R.string.flow_review_starts, 0),
                context.getString(LayoutSection.nameOf(state.useAs())), () -> actions.change(LayoutSection.class));
        addChoices(context, choices, state, facts);
        addUnderWay(context, page, outstanding);
        addInstalls(context, page, state, facts, jobs);
        addAccess(context, page, state, facts, jobs);
        return page;
    }

    /** The choices with what they are set to, each opening its page. */
    private static void addChoices(@NonNull Context context, @NonNull LinearLayout rows, @NonNull SetupState state,
                                   @NonNull FirstTimeSetupPlan.Facts facts) {
        SetupState.Actions actions = state.actions();
        if (actions == null) return;
        FlowPicks picks = state.picks();
        FlowRows.choice(FlowRows.row(rows, R.string.first_launch_terminal_name, 0),
            TerminalSection.value(context, picks, facts), () -> actions.change(TerminalSection.class));
        FlowRows.choice(FlowRows.row(rows, R.string.first_launch_look_name, 0),
            LookSection.value(context, state), () -> actions.change(LookSection.class));
        FlowRows.choice(FlowRows.row(rows, R.string.first_launch_look_picture, 0),
            FlowWallpaper.value(context, picks), () -> actions.change(LookSection.class));
        if (FlowDock.holdsPins(context, state.useAs()))
            FlowRows.choice(FlowRows.row(rows, R.string.flow_dock_name, 0), pinned(context, picks.pins),
                () -> actions.change(DockSection.class));
        int extras = FirstTimeSetupSection.picked(picks);
        FlowRows.choice(FlowRows.row(rows, R.string.flow_extras_name, 0), extras == 0
            ? context.getString(R.string.flow_extras_none)
            : context.getResources().getQuantityString(R.plurals.flow_extras_count, extras, extras),
            () -> actions.change(FirstTimeSetupSection.class));
    }

    @NonNull
    private static String pinned(@NonNull Context context, @Nullable List<PinnedItem> pins) {
        int count = pins == null ? 0 : pins.size();
        return count == 0 ? context.getString(R.string.flow_dock_none)
            : context.getResources().getQuantityString(R.plurals.flow_dock_count, count, count);
    }

    /** The terminal apart from everything optional: it is the one thing that has to be there. */
    private static void addTerminal(@NonNull Context context, @NonNull LinearLayout page,
                                    @NonNull SetupState state, @NonNull TerminalState terminal) {
        boolean home = state.useAs() != UseAs.TERMINAL;
        if (terminal == TerminalState.READY) return;
        LinearLayout rows = FlowRows.section(page, 0);
        SetupState.Actions actions = state.actions();
        boolean failed = terminal != TerminalState.PREPARING;
        boolean retry = terminal == TerminalState.FAILED;
        FlowRows.Row row = FlowRows.row(rows, R.string.first_launch_terminal_name, failed && !retry
            ? R.string.flow_review_unsupported : failed
            ? (home ? R.string.flow_review_failed_home : R.string.flow_review_failed)
            : home ? R.string.flow_review_preparing_home : R.string.flow_review_preparing);
        if (!failed || actions == null) return;
        // What it said is behind Details, never on the page.
        row.inside.setVisibility(View.VISIBLE);
        String details = context.getString(R.string.flow_details);
        row.inside.addView(FlowRows.actionPills(context, retry
            ? new CharSequence[] {context.getString(R.string.flow_try_again), details}
            : new CharSequence[] {details}, index -> {
                if (retry && index == 0) actions.retryTerminal();
                else actions.explainTerminal();
            }), SetupUi.matchWrap(0));
    }

    private static void addAttention(@NonNull Context context, @NonNull LinearLayout page,
                                     @NonNull SetupState state, @NonNull FirstTimeSetupPlan.Facts facts,
                                     @NonNull List<SetupStatus> outstanding) {
        List<SetupStatus> failed = new ArrayList<>();
        for (SetupStatus status : outstanding)
            if (status.kind == SetupStatus.Kind.ATTENTION && status.about != SetupStatus.About.TERMINAL)
                failed.add(status);
        boolean key = FirstTimeSetupPlan.assistantLacksKey(state.picks());
        boolean linux = FirstTimeSetupPlan.linuxLacksAccount(state.picks(), facts);
        if (failed.isEmpty() && !key && !linux) return;
        LinearLayout rows = FlowRows.section(page, R.string.first_launch_review_attention);
        for (SetupStatus status : failed) addStatus(context, rows, status);
        if (key)
            change(state, FlowRows.row(rows, R.string.first_setup_assistant_title,
                R.string.first_launch_review_key), FirstTimeSetupSection.class);
        if (linux)
            change(state, FlowRows.row(rows, R.string.first_setup_gui_title,
                R.string.first_launch_review_linux_account), FirstTimeSetupSection.class);
    }

    /** What the choices made need from Android, and nothing else. Declining is fine. */
    private void addAccess(@NonNull Context context, @NonNull LinearLayout page, @NonNull SetupState state,
                           @NonNull FirstTimeSetupPlan.Facts facts, @NonNull FirstTimeSetupPlan.Jobs jobs) {
        List<PermissionRows.Id> ids = PermissionRows.chosen(state.useAs(), offersBlur(state),
            jobs.linuxApps || !jobs.storeItems.isEmpty() || !jobs.models.isEmpty(),
            state.picks().voiceDictate, HomeSleep.on(context, state.picks()));
        if (ids.isEmpty()) return;
        LinearLayout rows = FlowRows.section(page, R.string.flow_review_access);
        for (PermissionRows.Id id : ids) mAccess.add(context, rows, id);
        FlowRows.body(page, context.getString(R.string.first_launch_permissions_line), 10);
    }

    /** The Look blurs the phone's wallpaper and Android has kept it back: offered here once, and not again on Home. */
    private static boolean offersBlur(@NonNull SetupState state) {
        FlowPicks picks = state.picks();
        SetupState.Actions actions = state.actions();
        if (picks.lookId == null || !LookSection.blursWallpaper(picks.lookId)
            || !FlowWallpaper.isPhones(picks)) return false;
        if (actions != null && actions.wallpaperRefused()) picks.wallpaperOffered = true;
        return picks.wallpaperOffered;
    }

    private static void addUnderWay(@NonNull Context context, @NonNull LinearLayout page,
                                    @NonNull List<SetupStatus> outstanding) {
        LinearLayout rows = null;
        for (SetupStatus status : outstanding) {
            // The terminal has its own row at the top.
            if (status.kind == SetupStatus.Kind.ATTENTION || status.about == SetupStatus.About.TERMINAL) continue;
            if (rows == null) rows = FlowRows.section(page, R.string.first_launch_review_under_way);
            addStatus(context, rows, status);
        }
    }

    private static void addStatus(@NonNull Context context, @NonNull LinearLayout rows,
                                  @NonNull SetupStatus status) {
        FlowRows.row(rows, SetupProgress.text(context, status), null)
            .onTap(() -> SetupProgress.open(context, status));
    }

    private static void addInstalls(@NonNull Context context, @NonNull LinearLayout page,
                                    @NonNull SetupState state, @NonNull FirstTimeSetupPlan.Facts facts,
                                    @NonNull FirstTimeSetupPlan.Jobs jobs) {
        LinearLayout rows = FlowRows.section(page, R.string.first_launch_review_installs);
        boolean unsized = false;
        int sized = 0;
        long bytes = 0;
        for (String item : jobs.storeItems) {
            boolean shell = FirstTimeSetupPlan.ITEM_FISH.equals(item);
            FlowRows.Row row = FlowRows.row(rows, itemTitle(item),
                shell ? R.string.first_launch_review_shell_installs : 0);
            change(state, row, shell ? TerminalSection.class : FirstTimeSetupSection.class);
            List<String> packages = FirstTimeSetupPlan.packagesOf(item);
            if (packages != null && packages.isEmpty()) continue;
            PackageEstimate size = packages == null ? null : PackageEstimates.get().of(context, packages);
            if (size != null && size.state == PackageEstimate.State.SIZED) {
                sized++;
                bytes += size.downloadBytes;
                row.withNote(AiModelRows.formatSize(size.downloadBytes));
            } else if (size == null || size.state != PackageEstimate.State.INSTALLED) {
                unsized = true;
            }
        }
        if (jobs.linuxApps) {
            List<String> packages = GuiAppsSetupGuide.packages(context);
            PackageEstimate size = packages == null ? null : PackageEstimates.get().of(context, packages);
            String names = String.join(", ", GuiAppsSetupGuide.names(GuiAppsSetupGuide.read(
                GuiAppsSetupGuide.preferences(context), AppEdition.of(context.getPackageName()))));
            String cost = packages == null ? context.getString(R.string.settings_gui_apps_size_unknown)
                : PackageEstimate.text(context, size);
            change(state, FlowRows.row(rows, context.getString(R.string.first_setup_gui_title),
                names.isEmpty() ? cost : names + "\n" + cost), FirstTimeSetupSection.class);
            if (size != null && size.state == PackageEstimate.State.SIZED) {
                sized++;
                bytes += size.downloadBytes;
            } else if (size == null || size.state != PackageEstimate.State.INSTALLED) {
                unsized = true;
            }
        }
        for (String model : jobs.models) {
            sized++;
            bytes += AiModelDownloads.catalogSizes().bytesOf(model);
            change(state, FlowRows.row(rows, modelTitle(model), 0).withNote(AiModelRows.formatSize(
                AiModelDownloads.catalogSizes().bytesOf(model))), FirstTimeSetupSection.class);
        }
        FontCatalog.Family font = LookSection.picked(context, state.picks());
        if (font != null && !FirstFont.isInstalled(font)) {
            sized++;
            bytes += font.downloadBytes;
            change(state, FlowRows.row(rows, font.displayName, null)
                .withNote(AiModelRows.formatSize(font.downloadBytes)), LookSection.class);
        }
        if (rows.getChildCount() == 0) {
            FlowRows.row(rows, R.string.first_launch_review_installs_none, 0);
            return;
        }
        // One size alone is on its own row already.
        if (sized > 1 || sized == 1 && unsized)
            FlowRows.row(rows, context.getString(unsized ? R.string.first_launch_review_total_at_least
                : R.string.first_launch_review_total,
                android.text.format.Formatter.formatShortFileSize(context, bytes)), null);
        FlowRows.body(page, context.getString(R.string.first_launch_review_follow_line), 10);
    }

    private static void change(@NonNull SetupState state, @NonNull FlowRows.Row row,
                               @NonNull Class<? extends SetupSection> step) {
        SetupState.Actions actions = state.actions();
        if (actions != null) row.onTap(() -> actions.change(step));
    }

    private static int itemTitle(@NonNull String item) {
        switch (item) {
            case FirstTimeSetupPlan.ITEM_FISH: return R.string.first_setup_shell_trmx_title;
            case FirstTimeSetupPlan.ITEM_ANDROID: return R.string.first_setup_android_title;
            case FirstTimeSetupPlan.ITEM_CLAUDE: return R.string.first_setup_agent_claude;
            case FirstTimeSetupPlan.ITEM_CODEX: return R.string.first_setup_agent_codex;
            case FirstTimeSetupPlan.ITEM_OPENCODE: return R.string.first_setup_agent_opencode;
            default: return R.string.first_setup_fastfetch_title;
        }
    }

    private static int modelTitle(@NonNull String model) {
        if (FirstTimeSetupPlan.READ_ALOUD_MODEL.equals(model)) return R.string.first_setup_read_title;
        return model.startsWith("whisper-") ? R.string.first_setup_voice_title
            : R.string.first_setup_assistant_title;
    }
}
