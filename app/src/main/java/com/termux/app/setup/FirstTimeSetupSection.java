package com.termux.app.setup;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;

import com.google.android.material.checkbox.MaterialCheckBox;

import com.termux.R;
import com.termux.ai.FreeAssistantProviders;
import com.termux.app.fragments.settings.termux.GuiAppsSetupGuideFragment;
import com.termux.app.fragments.settings.termux.InstallRunFragment;
import com.termux.app.install.PackageEstimate;
import com.termux.app.install.PackageEstimates;
import com.termux.app.x11.GuiAppsSetup;
import com.termux.app.x11.GuiAppsSetupGuide;

import java.util.ArrayList;
import java.util.List;

/**
 * Extras: what to add to Home, Linux apps, the AI features and more for the terminal, none of it
 * needed to go on. It only holds picks ({@link FlowPicks}); {@link FirstLaunchJobs} runs them after
 * the flow finishes. The rows, their start values and their greying are
 * {@link FirstTimeSetupPlan}'s.
 */
final class FirstTimeSetupSection implements SetupSection {

    @Nullable private FirstTimeSetupPlan.Facts mFacts;
    @NonNull private final List<DemoClipView> mDemos = new ArrayList<>();
    @Nullable private FlowRows.Group mGroup;

    @Override
    public int nameRes() {
        return R.string.flow_extras_name;
    }

    @NonNull private final AccessRows mAccess = new AccessRows();

    /** Seeds the extras once: nothing is added that was not asked for. */
    static void seed(@NonNull FlowPicks picks, @NonNull FirstTimeSetupPlan.Facts facts) {
        if (picks.seeded) return;
        FirstTimeSetupPlan.seed(picks, facts);
        picks.seeded = true;
    }

    /** How many extras are picked. */
    static int picked(@NonNull FlowPicks picks) {
        int count = 0;
        for (boolean on : new boolean[] {picks.guiApps, picks.androidIntegration, picks.voiceDictate,
                picks.readAloud, picks.codingAgents, picks.assistant, picks.fastfetch,
                Boolean.TRUE.equals(picks.doubleTapSleep)}) if (on) count++;
        return count;
    }

    @Nullable private SetupState mState;
    /** The apps' ticks while the row is off: what would be installed, not what will be. */
    private static final float BOX_OFF_ALPHA = 0.5f;
    /** The Linux apps row's size line, while the card is up. */
    @Nullable private TextView mSize;
    @Nullable private FlowRows.Row mLinux;
    private final Runnable mSized = this::showSize;
    private boolean mLeftForGuide;
    private boolean mOpenLinux;

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        mDemos.clear();
        mState = state;
        FlowPicks picks = state.picks();
        FirstTimeSetupPlan.Facts facts = FirstTimeSetupFacts.read(context, state.updater());
        mFacts = facts;
        seed(picks, facts);
        mAccess.begin(state);
        FlowRows.Group group = new FlowRows.Group();
        mGroup = group;
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, R.string.flow_extras_name, R.string.flow_extras_line);

        List<PermissionRows.Id> onHome = AccessRows.home(context, state.useAs());
        if (state.useAs().showsHomePage()) {
            LinearLayout home = FlowRows.section(page, R.string.flow_extras_home);
            sleepRow(context, home, picks);
            for (PermissionRows.Id id : onHome) mAccess.add(context, home, id);
        }

        LinearLayout linux = FlowRows.section(page, R.string.first_setup_gui_title);
        guiRow(linux, group, facts, picks);

        LinearLayout ai = FlowRows.section(page, R.string.first_setup_section_ai);
        voiceRow(ai, group, facts, picks);
        readRow(ai, group, facts, picks);
        agentsRow(ai, group, facts, picks);
        assistantRow(ai, group, facts, picks);

        LinearLayout tools = FlowRows.section(page, R.string.flow_extras_tools);
        itemRow(tools, FirstTimeSetupPlan.RowId.ANDROID, R.string.flow_extras_android,
            R.string.flow_extras_android_line, facts, picks, picks.androidIntegration,
            on -> picks.androidIntegration = on);
        itemRow(tools, FirstTimeSetupPlan.RowId.FASTFETCH, R.string.first_setup_fastfetch_title,
            R.string.first_setup_fastfetch_line, facts, picks, picks.fastfetch,
            on -> picks.fastfetch = on);
        for (PermissionRows.Id id : AccessRows.terminal(context, state.useAs())) mAccess.add(context, tools, id);
        return page;
    }

    @Override
    public void onHidden() {
        PackageEstimates.get().unwatch(mSized);
        mSize = null;
        mLinux = null;
        stopDemos();
        if (mGroup != null) mGroup.closeAll();
    }

    // ---- rows -------------------------------------------------------------------------------

    private static void sleepRow(@NonNull Context context, @NonNull LinearLayout home, @NonNull FlowPicks picks) {
        FlowRows.Row row = FlowRows.row(home, R.string.flow_extras_sleep, R.string.flow_extras_sleep_line);
        row.withSwitch(HomeSleep.on(context, picks), (button, on) -> picks.doubleTapSleep = on);
        row.onTap(() -> {
            if (row.toggle != null) row.toggle.toggle();
        });
    }

    private void guiRow(@NonNull LinearLayout container, @NonNull FlowRows.Group group,
                        @NonNull FirstTimeSetupPlan.Facts facts, @NonNull FlowPicks picks) {
        Context context = container.getContext();
        FirstTimeSetupPlan.RowId id = FirstTimeSetupPlan.RowId.GUI_APPS;
        FlowRows.Row row = FlowRows.row(container, R.string.first_setup_gui_title,
            R.string.first_setup_gui_line);
        if (greyOrTick(row, id, facts, picks)) {
            picks.guiApps = false;
            return;
        }
        // The picks are the Linux guide's own, so its page and this row always agree.
        SharedPreferences guide = GuiAppsSetupGuide.preferences(context);
        if (facts.linuxOnTheWay) {
            row.setLine(context.getString(R.string.first_setup_linux_on_the_way));
            row.onTap(() -> {
                mLeftForGuide = true;
                InstallRunFragment.open(context);
            });
            return;
        }
        if (facts.linuxNeedsAccount) {
            FlowRows.body(row.inside, context.getString(R.string.first_setup_linux_account,
                GuiAppsSetupGuide.systemName(context, GuiAppsSetupGuide.read(guide, facts.edition))), 0);
        } else {
            GuiAppsSetupGuide.Choices choices = GuiAppsSetupGuide.read(guide, facts.edition);
            for (GuiAppsSetup.StarterApp app : GuiAppsSetupGuide.startersOffered(facts.edition, choices.route)) {
                MaterialCheckBox box = new MaterialCheckBox(context);
                box.setText(context.getString(R.string.first_setup_linux_app,
                    context.getString(GuiAppsSetupGuideFragment.starterTitle(app)),
                    GuiAppsSetup.starterAppName(choices.route, choices.distro, app)));
                box.setTextColor(SetupUi.onSurface(row.root));
                box.setMinHeight(SetupUi.dp(context, 48));
                box.setChecked(choices.starters.contains(app));
                box.setAlpha(picks.guiApps ? 1f : BOX_OFF_ALPHA);
                box.setOnCheckedChangeListener((button, on) -> {
                    tick(guide, picks, GuiAppsSetupGuide.KEY_STARTER_PREFIX + app.key, on);
                    // Ticking an app is asking for it.
                    if (on && row.toggle != null) row.toggle.setChecked(true);
                    showSize();
                });
                row.inside.addView(box, SetupUi.matchWrap(0));
            }
            if (choices.desktop != null)
                FlowRows.body(row.inside, context.getString(R.string.first_setup_linux_app,
                    context.getString(R.string.settings_gui_apps_starter_desktop), choices.desktop.name), 6);
            mSize = FlowRows.body(row.inside, "", 6);
            ViewCompat.setAccessibilityLiveRegion(mSize, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE);
        }
        TextView more = SetupUi.text(context, 14f, false, SetupUi.accent(row.root));
        more.setText(R.string.first_setup_linux_more);
        more.setGravity(android.view.Gravity.CENTER_VERTICAL);
        more.setMinHeight(SetupUi.dp(context, 48));
        more.setClickable(true);
        more.setFocusable(true);
        more.setOnClickListener(view -> {
            mLeftForGuide = true;
            context.startActivity(GuiAppsSetupGuideFragment.intent(context));
        });
        row.inside.addView(more, SetupUi.matchWrap(0));
        DemoClipView clip = demo(row, "gui-wayland");
        mLinux = row;
        row.expandable(group, () -> {
            start(clip);
            showSize();
        }, () -> stop(clip));
        row.withSwitch(picks.guiApps, (button, on) -> {
            picks.guiApps = on;
            for (int i = 0; i < row.inside.getChildCount(); i++) {
                View child = row.inside.getChildAt(i);
                if (child instanceof MaterialCheckBox) child.setAlpha(on ? 1f : BOX_OFF_ALPHA);
            }
            // What it would install shows as soon as it is asked for.
            if (on && !row.isOpen()) group.toggle(row);
        });
        // Back from the guide, or from another step: the choices are what the person was at.
        if (mOpenLinux) group.openFirst(row);
        mOpenLinux = false;
    }

    /** What the Linux apps picked would download. Asked only while the row is open: working it out fetches lists. */
    private void showSize() {
        TextView view = mSize;
        if (view == null || mLinux == null || !mLinux.isOpen()) return;
        Context context = view.getContext();
        List<String> packages = GuiAppsSetupGuide.packages(context);
        view.setText(packages == null ? context.getString(R.string.settings_gui_apps_size_unknown)
            : PackageEstimate.text(context, PackageEstimates.get().of(context, packages)));
    }

    @Override
    public void onShown() {
        PackageEstimates.get().watch(mSized);
        showSize();
    }

    /** Back from the guide, whose picks may have changed, or whose install may be running. */
    @Override
    public void onResumed() {
        mAccess.refresh();
        SetupState.Actions actions = mState == null ? null : mState.actions();
        if (!mLeftForGuide || actions == null) {
            // The network may have come back.
            showSize();
            return;
        }
        mLeftForGuide = false;
        mOpenLinux = true;
        PackageEstimates.get().forget();
        actions.refresh();
    }

    private void itemRow(@NonNull LinearLayout container, @NonNull FirstTimeSetupPlan.RowId id,
                         @StringRes int title, @StringRes int line,
                         @NonNull FirstTimeSetupPlan.Facts facts, @NonNull FlowPicks picks,
                         boolean on, @NonNull BoolSink sink) {
        FlowRows.Row row = FlowRows.row(container, title, line);
        if (greyOrTick(row, id, facts, picks)) {
            sink.set(false);
            return;
        }
        row.withSwitch(on, (button, checked) -> sink.set(checked));
        row.onTap(() -> {
            if (row.toggle != null) row.toggle.toggle();
        });
    }

    private void voiceRow(@NonNull LinearLayout container, @NonNull FlowRows.Group group,
                          @NonNull FirstTimeSetupPlan.Facts facts, @NonNull FlowPicks picks) {
        Context context = container.getContext();
        FirstTimeSetupPlan.RowId id = FirstTimeSetupPlan.RowId.VOICE;
        FlowRows.Row row = FlowRows.row(container, R.string.first_setup_voice_title,
            R.string.first_setup_voice_line);
        FirstTimeSetupPlan.Unavailable why = FirstTimeSetupPlan.unavailable(id, facts);
        if (why != FirstTimeSetupPlan.Unavailable.NONE) {
            picks.voiceDictate = false;
            row.setUnavailable(reason(context, why));
            return;
        }
        TextView[] note = new TextView[1];
        Runnable setNote = () -> setModelNote(row, note, facts,
            FirstTimeSetupPlan.voiceModel(facts, picks.voiceEnglishOnly));
        row.withNote("");
        note[0] = (TextView) row.end.getChildAt(0);
        setNote.run();
        View pills = FlowRows.pills(context, new CharSequence[] {
            context.getString(R.string.first_setup_voice_english),
            context.getString(R.string.first_setup_voice_all)},
            picks.voiceEnglishOnly ? 0 : 1, index -> {
                picks.voiceEnglishOnly = index == 0;
                setNote.run();
            });
        row.inside.addView(pills, SetupUi.matchWrap(0));
        DemoClipView clip = demo(row, "dictate");
        row.expandable(group, () -> start(clip), () -> stop(clip));
        row.withSwitch(picks.voiceDictate, (button, on) -> picks.voiceDictate = on);
    }

    private void readRow(@NonNull LinearLayout container, @NonNull FlowRows.Group group,
                         @NonNull FirstTimeSetupPlan.Facts facts, @NonNull FlowPicks picks) {
        Context context = container.getContext();
        FirstTimeSetupPlan.RowId id = FirstTimeSetupPlan.RowId.READ_ALOUD;
        FlowRows.Row row = FlowRows.row(container, R.string.first_setup_read_title,
            R.string.first_setup_read_line);
        FirstTimeSetupPlan.Unavailable why = FirstTimeSetupPlan.unavailable(id, facts);
        if (why != FirstTimeSetupPlan.Unavailable.NONE) {
            picks.readAloud = false;
            row.setUnavailable(reason(context, why));
            return;
        }
        row.withNote("");
        setModelNote(row, new TextView[] {(TextView) row.end.getChildAt(0)}, facts,
            FirstTimeSetupPlan.READ_ALOUD_MODEL);
        DemoClipView clip = demo(row, "read-aloud");
        if (clip != null) clip.setSound(true);
        row.expandable(group, () -> start(clip), () -> stop(clip));
        row.withSwitch(picks.readAloud, (button, on) -> picks.readAloud = on);
    }

    private void agentsRow(@NonNull LinearLayout container, @NonNull FlowRows.Group group,
                           @NonNull FirstTimeSetupPlan.Facts facts, @NonNull FlowPicks picks) {
        Context context = container.getContext();
        FirstTimeSetupPlan.RowId id = FirstTimeSetupPlan.RowId.AGENTS;
        FlowRows.Row row = FlowRows.row(container, R.string.first_setup_agents_title,
            R.string.first_setup_agents_line);
        if (greyOrTick(row, id, facts, picks)) {
            picks.codingAgents = false;
            return;
        }
        FlowRows.body(row.inside, context.getString(R.string.first_setup_agents_hint), 0);
        LinearLayout chips = new LinearLayout(context);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        String[] items = FirstTimeSetupPlan.AGENT_ITEMS;
        int[] names = {R.string.first_setup_agent_claude, R.string.first_setup_agent_codex,
            R.string.first_setup_agent_opencode};
        for (int i = 0; i < items.length; i++) {
            final String item = items[i];
            TextView chip = chip(context, context.getString(names[i]),
                picks.agents.contains(item));
            chip.setOnClickListener(view -> {
                if (!picks.agents.remove(item)) picks.agents.add(item);
                dressChip(chip, chip.getTag() instanceof CharSequence
                    ? (CharSequence) chip.getTag() : "", picks.agents.contains(item));
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) params.leftMargin = SetupUi.dp(context, 6);
            chips.addView(chip, params);
        }
        row.inside.addView(chips, SetupUi.matchWrap(SetupUi.dp(context, 10)));
        row.expandable(group, null, null);
        row.withSwitch(picks.codingAgents, (button, on) -> {
            boolean was = picks.codingAgents;
            FirstTimeSetupPlan.setAgentsOn(picks, on);
            if (was != on) syncChips(chips, items, names, picks);
        });
    }

    private void syncChips(@NonNull LinearLayout chips, @NonNull String[] items, @NonNull int[] names,
                           @NonNull FlowPicks picks) {
        for (int i = 0; i < items.length && i < chips.getChildCount(); i++)
            dressChip((TextView) chips.getChildAt(i),
                chips.getContext().getString(names[i]), picks.agents.contains(items[i]));
    }

    private void assistantRow(@NonNull LinearLayout container, @NonNull FlowRows.Group group,
                              @NonNull FirstTimeSetupPlan.Facts facts, @NonNull FlowPicks picks) {
        Context context = container.getContext();
        FlowRows.Row row = FlowRows.row(container, R.string.first_setup_assistant_title,
            R.string.first_setup_assistant_line);
        boolean canLocal = facts.modelsSupported && facts.assistantModel != null;
        if (!canLocal) picks.assistantLocal = false;
        List<FreeAssistantProviders.Provider> providers = FreeAssistantProviders.load(context);
        TextView[] note = new TextView[1];
        if (canLocal) {
            row.withNote("");
            note[0] = (TextView) row.end.getChildAt(0);
        }
        LinearLayout local = new LinearLayout(context);
        local.setOrientation(LinearLayout.VERTICAL);
        LinearLayout external = new LinearLayout(context);
        external.setOrientation(LinearLayout.VERTICAL);
        Runnable apply = () -> {
            local.setVisibility(picks.assistantLocal ? View.VISIBLE : View.GONE);
            external.setVisibility(picks.assistantLocal ? View.GONE : View.VISIBLE);
            if (note[0] != null) {
                if (picks.assistantLocal) setModelNote(row, note, facts, facts.assistantModel);
                else note[0].setText("");
            }
        };
        if (canLocal) {
            View pills = FlowRows.pills(context, new CharSequence[] {
                context.getString(R.string.first_setup_assistant_local),
                context.getString(R.string.first_setup_assistant_external)},
                picks.assistantLocal ? 0 : 1, index -> {
                    picks.assistantLocal = index == 0;
                    apply.run();
                });
            row.inside.addView(pills, SetupUi.matchWrap(0));
        }
        DemoClipView clip = demo(row, "assistant");
        FlowRows.body(local, context.getString(R.string.first_setup_assistant_local_hint), 10);
        row.inside.addView(local, SetupUi.matchWrap(0));
        externalBody(external, providers, picks);
        row.inside.addView(external, SetupUi.matchWrap(0));
        apply.run();
        row.expandable(group, () -> start(clip), () -> stop(clip));
        row.withSwitch(picks.assistant, (button, on) -> picks.assistant = on);
    }

    /** The outside service: its pills (two lines of two), the key to paste and the key's page. */
    private void externalBody(@NonNull LinearLayout external,
                              @NonNull List<FreeAssistantProviders.Provider> providers,
                              @NonNull FlowPicks picks) {
        Context context = external.getContext();
        if (providers.isEmpty()) return;
        boolean known = false;
        for (FreeAssistantProviders.Provider provider : providers)
            if (provider.id.equals(picks.assistantProvider)) known = true;
        if (!known) picks.assistantProvider = providers.get(0).id;
        LinearLayout strips = new LinearLayout(context);
        strips.setOrientation(LinearLayout.VERTICAL);
        external.addView(strips, SetupUi.matchWrap(SetupUi.dp(context, 10)));
        renderProviders(strips, providers, picks);
        // The key comes from the clipboard at a tap, so no keyboard has to rise over the card.
        TextView key = SetupUi.text(context, 15f, false, SetupUi.accent(external));
        key.setMinHeight(SetupUi.dp(context, 44));
        key.setGravity(android.view.Gravity.CENTER_VERTICAL);
        key.setClickable(true);
        key.setFocusable(true);
        Runnable show = () -> key.setText(picks.assistantKey.isEmpty()
            ? context.getString(R.string.first_setup_key_hint)
            : context.getString(R.string.first_setup_key_pasted, keyTail(picks.assistantKey)));
        key.setOnClickListener(view -> {
            String pasted = clipboardText(context);
            if (!pasted.isEmpty()) picks.assistantKey = pasted;
            show.run();
        });
        show.run();
        external.addView(key, SetupUi.matchWrap(SetupUi.dp(context, 8)));
        TextView page = SetupUi.text(context, 14f, false, SetupUi.accent(external));
        page.setText(R.string.first_setup_key_page);
        page.setMinHeight(SetupUi.dp(context, 44));
        page.setGravity(android.view.Gravity.CENTER_VERTICAL);
        page.setClickable(true);
        page.setOnClickListener(view -> openKeyPage(context, providers, picks.assistantProvider));
        external.addView(page, SetupUi.matchWrap(SetupUi.dp(context, 2)));
    }

    /** The clipboard's text, trimmed; empty when it holds none or cannot be read. */
    @NonNull
    private static String clipboardText(@NonNull Context context) {
        try {
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                context.getSystemService(Context.CLIPBOARD_SERVICE);
            android.content.ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return "";
            CharSequence text = clip.getItemAt(0).coerceToText(context);
            return text == null ? "" : text.toString().trim();
        } catch (RuntimeException unreadable) {
            return "";
        }
    }

    /** The last four characters of a key, enough to tell which one was pasted. */
    @NonNull
    static String keyTail(@NonNull String key) {
        return key.length() <= 4 ? key : key.substring(key.length() - 4);
    }

    private void renderProviders(@NonNull LinearLayout strips,
                                 @NonNull List<FreeAssistantProviders.Provider> providers,
                                 @NonNull FlowPicks picks) {
        Context context = strips.getContext();
        strips.removeAllViews();
        int picked = 0;
        for (int i = 0; i < providers.size(); i++)
            if (providers.get(i).id.equals(picks.assistantProvider)) picked = i;
        for (int start = 0; start < providers.size(); start += 2) {
            int end = Math.min(providers.size(), start + 2);
            CharSequence[] labels = new CharSequence[end - start];
            for (int i = start; i < end; i++) labels[i - start] = shortName(providers.get(i));
            final int base = start;
            int inStrip = picked >= start && picked < end ? picked - start : -1;
            View strip = FlowRows.pills(context, labels, inStrip, index -> {
                picks.assistantProvider = providers.get(base + index).id;
                strips.post(() -> renderProviders(strips, providers, picks));
            });
            strips.addView(strip, SetupUi.matchWrap(start == 0 ? 0 : SetupUi.dp(context, 6)));
        }
    }

    @NonNull
    private static String shortName(@NonNull FreeAssistantProviders.Provider provider) {
        return "google".equals(provider.id) ? "Google" : provider.name;
    }

    private static void openKeyPage(@NonNull Context context,
                                    @NonNull List<FreeAssistantProviders.Provider> providers,
                                    @NonNull String id) {
        for (FreeAssistantProviders.Provider provider : providers) {
            if (!provider.id.equals(id)) continue;
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(provider.keyPage));
                if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } catch (RuntimeException e) {
                // No browser: the page is a convenience.
            }
            return;
        }
    }

    // ---- helpers ----------------------------------------------------------------------------

    private interface BoolSink {
        void set(boolean value);
    }

    /**
     * Greys a row that cannot be picked, or ticks one already in place; true when it did, and the
     * row then takes no pick.
     */
    private boolean greyOrTick(@NonNull FlowRows.Row row, @NonNull FirstTimeSetupPlan.RowId id,
                               @NonNull FirstTimeSetupPlan.Facts facts, @NonNull FlowPicks picks) {
        Context context = row.root.getContext();
        FirstTimeSetupPlan.Unavailable why = FirstTimeSetupPlan.unavailable(id, facts);
        if (why != FirstTimeSetupPlan.Unavailable.NONE) {
            row.setUnavailable(reason(context, why));
            return true;
        }
        if (FirstTimeSetupPlan.done(id, facts, picks)) {
            row.setLine(context.getString(R.string.first_setup_installed));
            row.withTick(true);
            return true;
        }
        return false;
    }

    private static void setModelNote(@NonNull FlowRows.Row row, @NonNull TextView[] note,
                                     @NonNull FirstTimeSetupPlan.Facts facts, @Nullable String modelId) {
        if (note[0] == null || modelId == null) return;
        Context context = row.root.getContext();
        if (facts.installedModels.contains(modelId)) {
            note[0].setText(R.string.first_setup_installed_note);
            return;
        }
        note[0].setText(AiModelRows.formatSize(AiModelDownloads.catalogSizes().bytesOf(modelId)));
    }

    @NonNull
    private static String reason(@NonNull Context context, @NonNull FirstTimeSetupPlan.Unavailable why) {
        switch (why) {
            case EDITION: return context.getString(R.string.first_setup_unavailable_edition);
            case MODELS: return context.getString(R.string.first_setup_unavailable_models);
            case SIXTY_FOUR_BIT: return context.getString(R.string.first_setup_unavailable_64bit);
            default: return "";
        }
    }

    @Nullable
    private DemoClipView demo(@NonNull FlowRows.Row row, @NonNull String name) {
        DemoClipView clip = FlowRows.demo(row.inside, name);
        if (clip != null) mDemos.add(clip);
        return clip;
    }

    private static void start(@Nullable DemoClipView clip) {
        if (clip != null) clip.start();
    }

    private static void stop(@Nullable DemoClipView clip) {
        if (clip != null) clip.stop();
    }

    private void stopDemos() {
        for (DemoClipView clip : mDemos) clip.stop();
    }

    @NonNull
    private static TextView chip(@NonNull Context context, @NonNull CharSequence label, boolean picked) {
        TextView chip = SetupUi.text(context, 13.5f, false, SetupUi.onSurface(new View(context)));
        chip.setGravity(android.view.Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setMinHeight(SetupUi.dp(context, 40));
        int pad = SetupUi.dp(context, 8);
        chip.setPadding(pad, 0, pad, 0);
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setTag(label);
        dressChip(chip, label, picked);
        return chip;
    }

    private static void dressChip(@NonNull TextView chip, @NonNull CharSequence label, boolean picked) {
        Context context = chip.getContext();
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(SetupUi.dp(context, 20));
        int accent = SetupUi.accent(chip);
        shape.setColor(picked ? ColorUtils.setAlphaComponent(accent, 56)
            : ColorUtils.setAlphaComponent(SetupUi.onSurface(chip), 20));
        chip.setBackground(shape);
        chip.setText(picked ? "✓ " + label : label);
        chip.setTextColor(picked ? accent : SetupUi.onSurface(chip));
    }

    /** Ticks {@code key} in the guide, keeping what it was for a flow that is left. */
    static void tick(@NonNull SharedPreferences guide, @NonNull FlowPicks picks, @NonNull String key, boolean on) {
        if (!picks.linuxTicksBefore.containsKey(key))
            picks.linuxTicksBefore.put(key, guide.contains(key) ? (Boolean) guide.getBoolean(key, false) : null);
        guide.edit().putBoolean(key, on).apply();
    }

    /** The flow was left: the guide's ticks go back to what they were before it. */
    static void untick(@NonNull SharedPreferences guide, @NonNull FlowPicks picks) {
        if (picks.linuxTicksBefore.isEmpty()) return;
        SharedPreferences.Editor edit = guide.edit();
        for (java.util.Map.Entry<String, Boolean> before : picks.linuxTicksBefore.entrySet()) {
            if (before.getValue() == null) edit.remove(before.getKey());
            else edit.putBoolean(before.getKey(), before.getValue());
        }
        edit.apply();
        picks.linuxTicksBefore.clear();
    }
}
