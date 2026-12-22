package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.wall.UseAs;

import java.util.EnumMap;
import java.util.Map;

/**
 * Where the launcher starts: Home first, Terminal first or Terminal only, each shown as it would
 * look the moment it is tapped. The pick is the draft's; the launcher takes it when the flow ends.
 */
final class LayoutSection implements SetupSection {

    @Override
    public int nameRes() {
        return R.string.first_launch_layout_name;
    }

    @Override
    public boolean onWallpaper() {
        return true;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        LinearLayout page = FlowRows.page(context);
        SetupUi.headline(page, R.string.flow_layout_title, 36f);
        FlowPreview[] preview = {new FlowPreview(context, state, FlowPreview.opensOn(state.useAs()))};
        page.addView(preview[0], WelcomeSection.preview(context));
        int previewAt = page.indexOfChild(preview[0]);
        Map<UseAs, View> cards = new EnumMap<>(UseAs.class);
        for (UseAs useAs : new UseAs[] {UseAs.HOME, UseAs.TERMINAL_HOME, UseAs.TERMINAL}) {
            View card = card(context, page, useAs);
            card.setOnClickListener(view -> {
                if (state.useAs() == useAs) return;
                state.setUseAs(useAs);
                for (Map.Entry<UseAs, View> entry : cards.entrySet())
                    dress(entry.getValue(), entry.getKey() == useAs);
                page.removeView(preview[0]);
                preview[0] = new FlowPreview(context, state, FlowPreview.opensOn(useAs));
                page.addView(preview[0], previewAt, WelcomeSection.preview(context));
            });
            dress(card, state.useAs() == useAs);
            cards.put(useAs, card);
            page.addView(card, SetupUi.matchWrap(SetupUi.dp(context, cards.size() == 1 ? 14 : 8)));
        }
        return page;
    }

    @NonNull
    private static View card(@NonNull Context context, @NonNull View ink, @NonNull UseAs useAs) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(SetupUi.dp(context, 16), SetupUi.dp(context, 9), SetupUi.dp(context, 16), SetupUi.dp(context, 9));
        TextView name = SetupUi.text(context, 16f, true, SetupUi.onSurface(ink));
        name.setText(nameOf(useAs));
        card.addView(name, SetupUi.matchWrap(0));
        TextView line = SetupUi.text(context, 13.5f, false, SetupUi.onSurfaceVariant(ink));
        line.setText(useAs == UseAs.HOME ? R.string.flow_layout_home_line
            : useAs == UseAs.TERMINAL_HOME ? R.string.flow_layout_terminal_home_line
            : R.string.flow_layout_terminal_line);
        card.addView(line, SetupUi.matchWrap(0));
        card.setFocusable(true);
        return card;
    }

    private static void dress(@NonNull View card, boolean chosen) {
        SetupUi.dressChoice(card, chosen);
        SetupUi.asRadio(card, chosen);
    }

    @StringRes
    static int nameOf(@NonNull UseAs useAs) {
        return useAs == UseAs.HOME ? R.string.flow_layout_home
            : useAs == UseAs.TERMINAL_HOME ? R.string.flow_layout_terminal_home : R.string.flow_layout_terminal;
    }
}
