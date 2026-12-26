package com.termux.app.setup;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.ai.FreeAssistantProviders;
import com.termux.ai.ModelSize;
import com.termux.app.setup.FirstTimeSetupPlan.Ai;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The one question about AI: on this phone, with a key for a free service, or not now. Each feature
 * with a small model of its own asks for that the first time it is used.
 */
final class AiSection implements SetupSection {

    @Override
    public int nameRes() {
        return R.string.flow_ai_name;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        FirstTimeSetupPlan.Facts facts = FirstTimeSetupFacts.read(context, state.updater());
        FlowPicks picks = state.picks();
        LinearLayout page = FlowRows.page(context);
        SetupUi.headline(page, R.string.flow_ai_title, 36f);
        SetupUi.lead(page, context.getString(R.string.flow_ai_line));
        Map<Ai, LinearLayout> cards = new EnumMap<>(Ai.class);
        LinearLayout key = FlowRows.page(context);
        addKey(context, key, picks);
        Runnable show = () -> {
            for (Map.Entry<Ai, LinearLayout> card : cards.entrySet())
                UseAsSection.dress(card.getValue(), card.getKey() == picks.ai);
            key.setVisibility(picks.ai == Ai.KEY ? View.VISIBLE : View.GONE);
        };
        for (Ai way : FirstTimeSetupPlan.ways(facts)) {
            LinearLayout card = UseAsSection.card(context, page, name(context, way), line(context, way, facts));
            if (way == Ai.KEY) card.addView(key, SetupUi.matchWrap(0));
            cards.put(way, card);
            page.addView(card, SetupUi.matchWrap(SetupUi.dp(context, cards.size() == 1 ? 20 : 10)));
            if (way == Ai.PHONE && !FirstTimeSetupPlan.phoneRunsAi(facts)) {
                card.setEnabled(false);
                card.setAlpha(0.5f);
                continue;
            }
            card.setOnClickListener(view -> {
                picks.ai = way;
                show.run();
            });
        }
        show.run();
        if (facts.modelsSupported) FlowRows.body(page, context.getString(R.string.flow_ai_foot), 16);
        return page;
    }

    /** How AI runs in the draft, as a choice reads: the service by its name. */
    @NonNull
    static String value(@NonNull Context context, @NonNull FlowPicks picks) {
        if (picks.ai == Ai.KEY && picks.keptService != null && FirstTimeSetupPlan.keepsService(picks))
            return picks.keptService;
        if (picks.ai == Ai.KEY)
            for (FreeAssistantProviders.Provider provider : FreeAssistantProviders.load(context))
                if (provider.id.equals(picks.assistantProvider)) return shortName(provider);
        return name(context, picks.ai);
    }

    @NonNull
    private static String name(@NonNull Context context, @NonNull Ai way) {
        return context.getString(way == Ai.PHONE ? R.string.flow_ai_phone
            : way == Ai.KEY ? R.string.flow_ai_key : R.string.flow_ai_none);
    }

    @NonNull
    private static String line(@NonNull Context context, @NonNull Ai way, @NonNull FirstTimeSetupPlan.Facts facts) {
        if (way == Ai.KEY) return context.getString(R.string.flow_ai_key_line);
        // A download is only something to skip where this phone would make one.
        if (way == Ai.NOT_NOW) return context.getString(
            FirstTimeSetupPlan.phoneRunsAi(facts) && !FirstTimeSetupPlan.assistantHere(facts)
                && !facts.onTheWay.contains(facts.assistantModel)
                ? R.string.flow_ai_none_line_download : R.string.flow_ai_none_line);
        if (!FirstTimeSetupPlan.phoneRunsAi(facts)) return context.getString(facts.modelsSupported
            ? R.string.flow_ai_phone_memory : R.string.first_setup_unavailable_models);
        if (FirstTimeSetupPlan.assistantHere(facts)) return context.getString(R.string.flow_ai_phone_here);
        return context.getString(R.string.flow_ai_phone_line,
            ModelSize.text(ModelSize.catalog().bytesOf(facts.assistantModel)));
    }

    // ---- the key ------------------------------------------------------------------------------

    /** The services, the key to paste and the page that gives one. */
    private static void addKey(@NonNull Context context, @NonNull LinearLayout into, @NonNull FlowPicks picks) {
        List<FreeAssistantProviders.Provider> providers = FreeAssistantProviders.load(context);
        if (providers.isEmpty()) return;
        boolean known = false;
        for (FreeAssistantProviders.Provider provider : providers)
            known |= provider.id.equals(picks.assistantProvider);
        if (!known && !FirstTimeSetupPlan.keepsService(picks)) picks.assistantProvider = providers.get(0).id;
        LinearLayout strips = FlowRows.page(context);
        into.addView(strips, SetupUi.matchWrap(SetupUi.dp(context, 12)));
        // The key comes from the clipboard at a tap, so no keyboard has to rise over the page.
        TextView key = link(context, into);
        int plain = key.getCurrentTextColor();
        Runnable show = () -> {
            boolean pasted = !picks.assistantKey.isEmpty();
            // The service in use has its key: a tap must not write whatever was copied last over it.
            boolean kept = !pasted && FirstTimeSetupPlan.keepsService(picks);
            key.setText(pasted ? context.getString(R.string.first_setup_key_pasted, keyTail(picks.assistantKey))
                : context.getString(kept ? R.string.first_setup_installed : R.string.flow_ai_key_paste));
            key.setClickable(!kept);
            key.setFocusable(!kept);
            key.setTextColor(kept ? SetupUi.onSurfaceVariant(into) : plain);
        };
        key.setOnClickListener(view -> {
            String pasted = clipboardText(context);
            if (!pasted.isEmpty()) picks.assistantKey = pasted;
            show.run();
        });
        show.run();
        renderProviders(strips, providers, picks, show);
        TextView page = link(context, into);
        page.setText(R.string.first_setup_key_page);
        page.setOnClickListener(view -> openKeyPage(context, providers, picks.assistantProvider));
    }

    @NonNull
    private static TextView link(@NonNull Context context, @NonNull LinearLayout into) {
        TextView link = SetupUi.text(context, 15f, false, SetupUi.accent(into));
        link.setMinHeight(SetupUi.dp(context, 48));
        link.setGravity(Gravity.CENTER_VERTICAL);
        link.setFocusable(true);
        into.addView(link, SetupUi.matchWrap(into.getChildCount() == 1 ? SetupUi.dp(context, 4) : 0));
        return link;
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

    /** The services, two to a line. */
    private static void renderProviders(@NonNull LinearLayout strips,
                                        @NonNull List<FreeAssistantProviders.Provider> providers,
                                        @NonNull FlowPicks picks, @NonNull Runnable changed) {
        Context context = strips.getContext();
        strips.removeAllViews();
        int picked = -1;
        for (int i = 0; i < providers.size(); i++)
            if (providers.get(i).id.equals(picks.assistantProvider)) picked = i;
        for (int start = 0; start < providers.size(); start += 2) {
            int end = Math.min(providers.size(), start + 2);
            CharSequence[] labels = new CharSequence[end - start];
            for (int i = start; i < end; i++) labels[i - start] = shortName(providers.get(i));
            final int base = start;
            View strip = FlowRows.pills(context, labels, picked >= start && picked < end ? picked - start : -1,
                index -> {
                    picks.assistantProvider = providers.get(base + index).id;
                    // A key pasted for another service is not this one's.
                    if (FirstTimeSetupPlan.keepsService(picks)) picks.assistantKey = "";
                    changed.run();
                    strips.post(() -> renderProviders(strips, providers, picks, changed));
                });
            strips.addView(strip, SetupUi.matchWrap(start == 0 ? 0 : SetupUi.dp(context, 6)));
        }
    }

    @NonNull
    static String shortName(@NonNull FreeAssistantProviders.Provider provider) {
        return "google".equals(provider.id) ? "Google" : provider.name;
    }

    private static void openKeyPage(@NonNull Context context,
                                    @NonNull List<FreeAssistantProviders.Provider> providers, @NonNull String id) {
        for (FreeAssistantProviders.Provider provider : providers) {
            if (!provider.id.equals(id)) continue;
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(provider.keyPage));
                if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } catch (RuntimeException noBrowser) {
                // The page is a convenience.
            }
            return;
        }
    }
}
