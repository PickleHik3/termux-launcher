package com.termux.app.setup;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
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

import com.termux.R;
import com.termux.ai.FreeAssistantProviders;

import java.util.ArrayList;
import java.util.List;

/**
 * The First time setup card: the terminal engine, then what to download and install, in the
 * settings look. It only holds picks ({@link FlowPicks}); {@link FirstLaunchJobs} runs them after
 * the flow finishes. The rows, their start values and their greying are
 * {@link FirstTimeSetupPlan}'s.
 */
final class FirstTimeSetupSection implements SetupSection {

    @Nullable private FirstTimeSetupPlan.Facts mFacts;
    @NonNull private final List<DemoClipView> mDemos = new ArrayList<>();
    @Nullable private FlowRows.Group mGroup;

    @Override
    public int nameRes() {
        return R.string.first_launch_first_time_setup_name;
    }

    @Override
    public void onSkipped(@NonNull SetupState state) {
        state.picks().skipped = true;
    }

    @Override
    public boolean onContinue(@NonNull SetupState state) {
        state.picks().skipped = false;
        return true;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        mDemos.clear();
        FlowPicks picks = state.picks();
        // The card is up again: what it shows is what the flow's end starts, however it is left
        // (Continue, Back or a step dot). Only a Skip from here drops it.
        picks.skipped = false;
        FirstTimeSetupPlan.Facts facts = FirstTimeSetupFacts.read(context, state.updater());
        mFacts = facts;
        if (!picks.seeded) {
            FirstTimeSetupPlan.seed(picks, facts);
            picks.seeded = true;
        }
        FlowRows.Group group = new FlowRows.Group();
        mGroup = group;
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, R.string.first_launch_first_time_setup_name, 0);

        LinearLayout engine = FlowRows.section(page, 0);
        engineRow(engine, facts, picks);

        LinearLayout recommended = FlowRows.section(page, R.string.first_setup_section_recommended);
        guiRow(recommended, group, facts, picks);
        itemRow(recommended, FirstTimeSetupPlan.RowId.ANDROID, R.string.first_setup_android_title,
            R.string.first_setup_android_line, facts, picks, picks.androidIntegration,
            on -> picks.androidIntegration = on);

        LinearLayout ai = FlowRows.section(page, R.string.first_setup_section_ai);
        voiceRow(ai, group, facts, picks);
        readRow(ai, group, facts, picks);
        agentsRow(ai, group, facts, picks);
        assistantRow(ai, group, facts, picks);

        LinearLayout quick = FlowRows.section(page, R.string.first_setup_section_quick);
        itemRow(quick, FirstTimeSetupPlan.RowId.SHELL_TOOLS, R.string.first_setup_shell_title,
            R.string.first_setup_shell_line, facts, picks, picks.shellTools,
            on -> picks.shellTools = on);
        itemRow(quick, FirstTimeSetupPlan.RowId.FASTFETCH, R.string.first_setup_fastfetch_title,
            R.string.first_setup_fastfetch_line, facts, picks, picks.fastfetch,
            on -> picks.fastfetch = on);
        return page;
    }

    @Override
    public void onHidden() {
        stopDemos();
        if (mGroup != null) mGroup.closeAll();
    }

    // ---- rows -------------------------------------------------------------------------------

    private void engineRow(@NonNull LinearLayout container, @NonNull FirstTimeSetupPlan.Facts facts,
                           @NonNull FlowPicks picks) {
        Context context = container.getContext();
        FlowRows.Row row = FlowRows.row(container, R.string.first_setup_engine_title, 0);
        FirstTimeSetupPlan.Unavailable why =
            FirstTimeSetupPlan.unavailable(FirstTimeSetupPlan.RowId.ENGINE, facts);
        if (why != FirstTimeSetupPlan.Unavailable.NONE) {
            picks.fastEngine = false;
            row.setUnavailable(reason(context, why));
            return;
        }
        View pills = FlowRows.pills(context, new CharSequence[] {
            context.getString(R.string.first_setup_engine_termux),
            context.getString(R.string.first_setup_engine_libghostty)},
            picks.fastEngine ? 1 : 0, index -> picks.fastEngine = index == 1);
        row.end.addView(pills, new LinearLayout.LayoutParams(SetupUi.dp(context, 210),
            ViewGroup.LayoutParams.WRAP_CONTENT));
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
        DemoClipView[] clips = new DemoClipView[2];
        Runnable showPicked = () -> {
            boolean wayland = picks.wayland && facts.waylandBuilt;
            for (int i = 0; i < clips.length; i++) {
                if (clips[i] == null) continue;
                boolean mine = (i == 0) == wayland;
                clips[i].setVisibility(mine ? View.VISIBLE : View.GONE);
                if (!mine) clips[i].stop();
                else if (row.isOpen()) clips[i].start();
            }
        };
        if (facts.waylandBuilt) {
            View pills = FlowRows.pills(context, new CharSequence[] {
                context.getString(R.string.first_setup_display_wayland),
                context.getString(R.string.first_setup_display_x11)},
                picks.wayland ? 0 : 1, index -> {
                    picks.wayland = index == 0;
                    showPicked.run();
                });
            row.inside.addView(pills, SetupUi.matchWrap(0));
        }
        clips[0] = demo(row, "gui-wayland");
        clips[1] = demo(row, "gui-x11");
        showPicked.run();
        row.expandable(group, () -> {
            for (DemoClipView clip : clips)
                if (clip != null && clip.getVisibility() == View.VISIBLE) clip.start();
        }, () -> {
            for (DemoClipView clip : clips) if (clip != null) clip.stop();
        });
        row.withSwitch(picks.guiApps, (button, on) -> picks.guiApps = on);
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
            case ENGINE: return context.getString(R.string.first_setup_unavailable_engine);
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
}
