package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;

/**
 * Your terminal: the Trmx setup (Fish with its prompt) or the shell the edition comes with, each
 * shown doing the same small thing. It holds the pick only; {@link FirstLaunchJobs} acts on it
 * after the flow. The rules are {@link FirstTimeSetupPlan}'s.
 */
final class TerminalSection implements SetupSection {

    @Override
    public int nameRes() {
        return R.string.first_launch_terminal_name;
    }

    @Override
    public void onSkipped(@NonNull SetupState state) {
        state.picks().shellSkipped = true;
    }

    @Override
    public boolean onContinue(@NonNull SetupState state) {
        state.picks().shellSkipped = false;
        return true;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        FlowPicks picks = state.picks();
        // As on the First time setup card: only a Skip from here drops what the card shows.
        picks.shellSkipped = false;
        FirstTimeSetupPlan.Facts facts = FirstTimeSetupFacts.read(context, state.updater());
        if (!picks.shellSeeded) {
            picks.trmxShell = FirstTimeSetupPlan.startsOnTrmxShell(facts);
            picks.shellSeeded = true;
        }
        boolean available = FirstTimeSetupPlan.unavailable(FirstTimeSetupPlan.RowId.SHELL, facts)
            == FirstTimeSetupPlan.Unavailable.NONE;
        if (!available) picks.trmxShell = false;

        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, R.string.first_setup_shell_heading, 0);
        LinearLayout trmx = card(context, context.getString(R.string.first_setup_shell_trmx_title),
            context.getString(R.string.first_setup_shell_trmx_line));
        sample(trmx, new String[] {"\uf07c ~/Music", "❯ ls",
            "\uf07b live  \uf07b demos  \uf001 set.flac"}, true);
        TextView noteView = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(page));
        noteView.setText(trmxNote(context, facts, available));
        trmx.addView(noteView, SetupUi.matchWrap(SetupUi.dp(context, 10)));

        FirstTimeSetupPlan.OtherShell other = FirstTimeSetupPlan.otherShell(facts);
        LinearLayout stock = card(context,
            context.getString(other == FirstTimeSetupPlan.OtherShell.KEEP
                ? R.string.first_setup_shell_keep_title : R.string.first_setup_shell_stock_title),
            otherLine(context, facts, other));
        if (other != FirstTimeSetupPlan.OtherShell.KEEP)
            sample(stock, new String[] {"~/Music $ ls", "demos  live  set.flac"}, false);

        page.addView(trmx, SetupUi.matchWrap(SetupUi.dp(context, 16)));
        page.addView(stock, SetupUi.matchWrap(SetupUi.dp(context, 10)));
        Runnable dress = () -> {
            SetupUi.dressChoice(trmx, picks.trmxShell);
            SetupUi.dressChoice(stock, !picks.trmxShell);
        };
        if (available) {
            trmx.setOnClickListener(view -> {
                picks.trmxShell = true;
                dress.run();
            });
        } else {
            trmx.setClickable(false);
            trmx.setEnabled(false);
            trmx.setAlpha(0.45f);
        }
        stock.setOnClickListener(view -> {
            picks.trmxShell = false;
            dress.run();
        });
        dress.run();
        return page;
    }

    @NonNull
    private static String trmxNote(@NonNull Context context, @NonNull FirstTimeSetupPlan.Facts facts,
                                   boolean available) {
        if (!available) return context.getString(R.string.first_setup_unavailable_edition);
        if (facts.trmxShell) return context.getString(R.string.first_setup_shell_trmx_in_use);
        String later = context.getString(R.string.first_setup_shell_trmx_later);
        return facts.ownFishConfig
            ? later + " " + context.getString(R.string.first_setup_shell_trmx_keeps_config) : later;
    }

    @NonNull
    private static String otherLine(@NonNull Context context, @NonNull FirstTimeSetupPlan.Facts facts,
                                    @NonNull FirstTimeSetupPlan.OtherShell other) {
        if (other == FirstTimeSetupPlan.OtherShell.KEEP)
            return context.getString(R.string.first_setup_shell_keep_line, facts.loginShell);
        String stock = context.getString(facts.edition == com.termux.app.AppEdition.TERMUX
            ? R.string.first_setup_shell_stock_line : R.string.first_setup_shell_stock_line_edition);
        return other == FirstTimeSetupPlan.OtherShell.BACK_TO_STOCK
            ? stock + " " + context.getString(R.string.first_setup_shell_back_line) : stock;
    }

    @NonNull
    private static LinearLayout card(@NonNull Context context, @NonNull CharSequence title,
                                     @NonNull CharSequence line) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = SetupUi.dp(context, 16);
        card.setPadding(pad, SetupUi.dp(context, 14), pad, SetupUi.dp(context, 14));
        TextView heading = SetupUi.text(context, 16f, true, SetupUi.onSurface(card));
        heading.setText(title);
        card.addView(heading, SetupUi.matchWrap(0));
        TextView sentence = SetupUi.text(context, 13.5f, false, SetupUi.onSurfaceVariant(card));
        sentence.setText(line);
        card.addView(sentence, SetupUi.matchWrap(SetupUi.dp(context, 2)));
        card.setClickable(true);
        card.setFocusable(true);
        return card;
    }

    /** What the shell looks like in a folder; decoration, so a screen reader passes it. */
    private static void sample(@NonNull LinearLayout card, @NonNull String[] lines, boolean colours) {
        Context context = card.getContext();
        TextView view = SetupUi.text(context, 13f, false, SetupUi.onSurface(card));
        view.setTypeface(android.graphics.Typeface.MONOSPACE);
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) text.append('\n');
            int from = text.length();
            text.append(lines[i]);
            // The prompt's folder and its sign wear the palette's accent.
            int to = i == 0 ? text.length() : i == 1 ? from + 1 : from;
            if (colours && to > from) text.setSpan(new android.text.style.ForegroundColorSpan(
                SetupUi.accent(card)), from, to, 0);
        }
        view.setText(com.termux.shared.termux.font.NerdFontSpans.span(context, text));
        view.setLineSpacing(SetupUi.dp(context, 3), 1f);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(view, SetupUi.matchWrap(SetupUi.dp(context, 10)));
    }
}
