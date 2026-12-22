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
import com.termux.app.setup.progress.SetupProgress;
import com.termux.app.setup.progress.SetupStatus;
import com.termux.app.wall.UseAs;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The flow's last step: what works already, what still needs the user, what installs once the flow
 * ends, and the choices made, each a tap from its step. It is read afresh whenever it is shown and
 * whenever the work under way changes; what installs is {@link FirstTimeSetupPlan#jobs}, the same
 * answer the flow's end acts on, so nothing under way is offered a second time.
 */
final class ReviewSection implements SetupSection {

    @Nullable private SetupState mState;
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

    @Override
    public boolean canSkip() {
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
        FirstTimeSetupPlan.Jobs jobs = FirstTimeSetupPlan.jobs(state.picks(), facts);
        List<SetupStatus> outstanding = SetupProgress.get(context).allOutstanding();
        LinearLayout page = FlowRows.page(context);
        mPage = page;
        FlowRows.heading(page, R.string.first_launch_review_title, R.string.first_launch_review_line);
        addReady(context, page, state, outstanding);
        addAttention(context, page, state, facts, outstanding);
        addUnderWay(context, page, outstanding);
        addInstalls(context, page, state, jobs);
        addChoices(context, page, state, facts, jobs);
        return page;
    }

    private static void addReady(@NonNull Context context, @NonNull LinearLayout page,
                                 @NonNull SetupState state, @NonNull List<SetupStatus> outstanding) {
        boolean apps = state.useAs() != UseAs.TERMINAL;
        // A failed terminal stands under what needs attention, where a tap explains it.
        boolean failed = false;
        for (SetupStatus status : outstanding) failed |= status.about == SetupStatus.About.TERMINAL;
        if (!apps && failed) return;
        LinearLayout rows = FlowRows.section(page, R.string.first_launch_review_ready);
        if (apps)
            FlowRows.row(rows, R.string.first_launch_review_apps, 0).withTick(true);
        boolean here = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "login").isFile();
        if (failed) return;
        FlowRows.row(rows, R.string.first_launch_terminal_name, here
            ? R.string.first_launch_review_terminal_ready
            : R.string.first_launch_review_terminal_preparing).withTick(here);
    }

    private static void addAttention(@NonNull Context context, @NonNull LinearLayout page,
                                     @NonNull SetupState state, @NonNull FirstTimeSetupPlan.Facts facts,
                                     @NonNull List<SetupStatus> outstanding) {
        List<SetupStatus> failed = new ArrayList<>();
        for (SetupStatus status : outstanding)
            if (status.kind == SetupStatus.Kind.ATTENTION) failed.add(status);
        boolean key = FirstTimeSetupPlan.assistantLacksKey(state.picks());
        boolean voice = !state.picks().skipped && state.picks().voiceDictate
            && !PermissionsSection.granted(context, PermissionRows.Id.MICROPHONE);
        boolean linux = FirstTimeSetupPlan.linuxLacksAccount(state.picks(), facts);
        if (failed.isEmpty() && !key && !voice && !linux) return;
        LinearLayout rows = FlowRows.section(page, R.string.first_launch_review_attention);
        for (SetupStatus status : failed) addStatus(context, rows, status);
        if (key)
            change(state, FlowRows.row(rows, R.string.first_setup_assistant_title,
                R.string.first_launch_review_key), FirstTimeSetupSection.class);
        if (linux)
            change(state, FlowRows.row(rows, R.string.first_setup_gui_title,
                R.string.first_launch_review_linux_account), FirstTimeSetupSection.class);
        if (voice)
            change(state, FlowRows.row(rows, R.string.first_setup_voice_title,
                R.string.first_launch_review_microphone), PermissionsSection.class);
    }

    /** What the phone keeps closed for now. Declining is fine, so it is a choice like the others. */
    @NonNull
    private static String accessLine(@NonNull Context context, @NonNull SetupState state) {
        List<String> closed = new ArrayList<>();
        for (PermissionRows.Id id : PermissionsSection.rows(context, state))
            // Shizuku and root are for the few who have them.
            if (id != PermissionRows.Id.PRIVILEGED && !PermissionsSection.granted(context, id))
                closed.add(context.getString(PermissionsSection.titleOf(id)));
        return closed.isEmpty() ? context.getString(R.string.first_launch_review_access_all)
            : context.getString(R.string.first_launch_review_access_line, String.join(", ", closed));
    }

    private static void addUnderWay(@NonNull Context context, @NonNull LinearLayout page,
                                    @NonNull List<SetupStatus> outstanding) {
        LinearLayout rows = null;
        for (SetupStatus status : outstanding) {
            if (status.kind == SetupStatus.Kind.ATTENTION) continue;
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
                                    @NonNull SetupState state, @NonNull FirstTimeSetupPlan.Jobs jobs) {
        LinearLayout rows = FlowRows.section(page, R.string.first_launch_review_installs);
        for (String item : jobs.storeItems)
            change(state, FlowRows.row(rows, itemTitle(item), 0),
                FirstTimeSetupPlan.ITEM_FISH.equals(item) ? TerminalSection.class
                    : FirstTimeSetupSection.class);
        boolean unsized = !jobs.storeItems.isEmpty();
        int sized = 0;
        long bytes = 0;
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
        SetupState.Actions actions = state.actions();
        if (actions != null)
            FlowRows.row(rows, R.string.first_launch_review_follow,
                R.string.first_launch_review_follow_line).onTap(actions::finishAndFollow);
    }

    private static void addChoices(@NonNull Context context, @NonNull LinearLayout page,
                                   @NonNull SetupState state, @NonNull FirstTimeSetupPlan.Facts facts,
                                   @NonNull FirstTimeSetupPlan.Jobs jobs) {
        LinearLayout rows = FlowRows.section(page, R.string.first_launch_review_choices);
        change(state, FlowRows.row(rows, R.string.first_launch_layout_name,
            state.useAs() == UseAs.HOME ? R.string.setup_home_choice
                : state.useAs() == UseAs.TERMINAL_HOME ? R.string.setup_terminal_home_choice
                : R.string.setup_terminal_choice), LayoutSection.class);
        change(state, FlowRows.row(rows, context.getString(R.string.first_launch_terminal_name),
            shellLine(context, facts, jobs)), TerminalSection.class);
        FlowPicks picks = state.picks();
        // The Look step was up, so its choices count.
        if (picks.lookId != null) {
            FontCatalog.Family font = LookSection.picked(context, picks);
            change(state, FlowRows.row(rows, context.getString(R.string.first_launch_look_name),
                context.getString(R.string.first_launch_review_look_line,
                    LookSection.lookName(context, picks.lookId),
                    font == null ? LookSection.nowName(context) : font.displayName, picks.textDp)),
                LookSection.class);
        }
        SetupState.Actions actions = state.actions();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        FlowRows.Row wallpaper = FlowRows.row(rows, R.string.first_launch_look_picture,
            prefs == null || prefs.isUseSystemWallpaperEnabled()
                ? R.string.first_launch_review_wallpaper : R.string.first_launch_review_wallpaper_off);
        if (actions != null) wallpaper.onTap(actions::pickWallpaper);
        change(state, FlowRows.row(rows, context.getString(R.string.first_launch_permissions_name),
            accessLine(context, state)), PermissionsSection.class);
    }

    /** What new terminals open in, and that the open one stays as it is while Fish installs. */
    @NonNull
    static String shellLine(@NonNull Context context, @NonNull FirstTimeSetupPlan.Facts facts,
                            @NonNull FirstTimeSetupPlan.Jobs jobs) {
        if (jobs.storeItems.contains(FirstTimeSetupPlan.ITEM_FISH))
            return context.getString(R.string.first_launch_review_shell_installs);
        if (!jobs.stockShell && facts.onTheWay.contains(FirstTimeSetupPlan.ITEM_FISH))
            return context.getString(R.string.first_launch_review_shell_installing);
        String shell = jobs.stockShell ? LoginShell.STOCK : facts.loginShell;
        return context.getString(R.string.first_launch_review_shell_now,
            shell.isEmpty() ? shell : shell.substring(0, 1).toUpperCase(Locale.ROOT) + shell.substring(1));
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
