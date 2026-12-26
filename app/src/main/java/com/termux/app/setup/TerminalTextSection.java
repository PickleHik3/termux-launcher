package com.termux.app.setup;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.format.Formatter;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.slider.LabelFormatter;
import com.google.android.material.slider.Slider;
import com.termux.R;
import com.termux.app.fonts.FontCatalog;
import com.termux.app.fonts.TerminalSampleView;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The terminal's font and text size, judged together on a few lines of a terminal at their real size.
 * The picks are the draft's; a font that is not here yet downloads when the flow ends.
 */
final class TerminalTextSection implements SetupSection {

    /** The size control's ends here; Settings goes further both ways. */
    private static final int MIN_DP = 8;
    private static final int MAX_DP = 32;

    @Override
    public int nameRes() {
        return R.string.flow_text_name;
    }

    /** Seeds the font and size once: the recommended ones on a fresh install, else what there is. */
    static void seed(@NonNull Context context, @NonNull SetupState state) {
        FlowPicks picks = state.picks();
        if (picks.textSeeded) return;
        picks.textSeeded = true;
        picks.font = FirstFont.KEEP;
        if (!state.newHome()) {
            picks.textDp = nowDp(context);
            return;
        }
        picks.textDp = FirstFont.FRESH_SIZE_DP;
        for (FontCatalog.Family family : FirstFont.offered(context))
            if (FirstFont.FRESH.equals(family.id)) picks.font = family.id;
    }

    private static int nowDp(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs == null ? FirstFont.FRESH_SIZE_DP
            : Math.round(prefs.getFontSize() / context.getResources().getDisplayMetrics().density);
    }

    /** The font and size as a choice reads: "Maple Mono, 14 dp". */
    @NonNull
    static String value(@NonNull Context context, @NonNull FlowPicks picks) {
        FontCatalog.Family family = picked(context, picks);
        return context.getString(R.string.flow_text_value, family == null ? nowName(context) : family.displayName,
            picks.textDp);
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        FlowPicks picks = state.picks();
        LinearLayout page = FlowRows.page(context);
        SetupUi.headline(page, R.string.flow_text_title, 36f);

        TerminalSampleView sample = new TerminalSampleView(context);
        sample.showCode();
        int side = SetupUi.dp(context, 18);
        sample.setPadding(side, side, side, side);
        GradientDrawable screen = new GradientDrawable();
        screen.setCornerRadius(SetupUi.dp(context, 20));
        screen.setColor(FlowRows.tonal(page));
        sample.setBackground(screen);
        // The page's spare height is the sample's, so a bigger size moves nothing under it.
        sample.setMinHeight(SetupUi.dp(context, 170));
        LinearLayout.LayoutParams room = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        room.topMargin = SetupUi.dp(context, 16);
        page.addView(sample, room);

        TextView note = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(page));
        note.setMinLines(2);
        List<FontCatalog.Family> fonts = new ArrayList<>(FirstFont.offered(context));
        // The one there is stands last: on a new phone it is only Android's own.
        fonts.add(state.newHome() ? fonts.size() : 0, null);
        LinearLayout list = FlowRows.section(page, 0);
        List<FlowRows.Row> rows = new ArrayList<>();
        Runnable show = () -> {
            FontCatalog.Family family = picked(context, picks);
            for (int i = 0; i < rows.size(); i++) {
                FontCatalog.Family at = fonts.get(i);
                boolean on = at == null ? family == null : family != null && at.id.equals(family.id);
                rows.get(i).setTicked(on);
                SetupUi.asRadio(rows.get(i).head, on);
            }
            FirstFont.show(sample, family);
            note.setText(family == null || FirstFont.isInstalled(family) ? "" : context.getString(
                R.string.flow_text_download, Formatter.formatShortFileSize(context, family.downloadBytes),
                nowName(context)));
        };
        for (FontCatalog.Family family : fonts) {
            FlowRows.Row row = FlowRows.row(list, family == null ? nowName(context) : family.displayName, null);
            row.head.setMinimumHeight(SetupUi.dp(context, 48));
            row.withTick(false);
            row.onTap(() -> {
                picks.font = family == null ? FirstFont.KEEP : family.id;
                show.run();
            });
            rows.add(row);
        }
        addSize(context, page, picks, sample);
        page.addView(note, SetupUi.matchWrap(SetupUi.dp(context, 10)));
        show.run();
        return page;
    }

    private static void addSize(@NonNull Context context, @NonNull LinearLayout page, @NonNull FlowPicks picks,
                                @NonNull TerminalSampleView sample) {
        LinearLayout size = new LinearLayout(context);
        size.setGravity(android.view.Gravity.CENTER_VERTICAL);
        size.setPadding(SetupUi.dp(context, 16), SetupUi.dp(context, 4), SetupUi.dp(context, 8), SetupUi.dp(context, 4));
        size.setBackground(FlowRows.container(page));
        TextView value = SetupUi.text(context, 16f, false, SetupUi.onSurface(page));
        size.addView(value);
        Slider slider = new Slider(context);
        slider.setValueFrom(Math.min(MIN_DP, picks.textDp));
        slider.setValueTo(Math.max(MAX_DP, picks.textDp));
        slider.setStepSize(1f);
        slider.setTickVisible(false);
        slider.setLabelBehavior(LabelFormatter.LABEL_GONE);
        slider.setValue(picks.textDp);
        slider.setContentDescription(context.getString(R.string.first_launch_look_text_size));
        float density = context.getResources().getDisplayMetrics().density;
        Runnable show = () -> {
            value.setText(context.getString(R.string.first_launch_look_text_size_value, picks.textDp));
            sample.setTerminalSize(Math.round(picks.textDp * density));
        };
        // The widest value keeps its room, so the slider stands still under the finger.
        value.setText(context.getString(R.string.first_launch_look_text_size_value, MAX_DP));
        value.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        value.setMinWidth(value.getMeasuredWidth());
        slider.addOnChangeListener((view, to, fromUser) -> {
            picks.textDp = Math.round(to);
            show.run();
        });
        size.addView(slider, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(size, SetupUi.matchWrap(SetupUi.dp(context, 10)));
        show.run();
    }

    /** The font there is now, by the name the user knows it by. */
    @NonNull
    static String nowName(@NonNull Context context) {
        FontCatalog.Family inUse = FirstFont.inUse(context);
        if (inUse != null) return inUse.displayName;
        return context.getString(FirstFont.isAndroids() ? R.string.first_launch_look_font_android
            : R.string.first_launch_look_font_now);
    }

    @Nullable
    static FontCatalog.Family picked(@NonNull Context context, @NonNull FlowPicks picks) {
        for (FontCatalog.Family family : FirstFont.offered(context))
            if (family.id.equals(picks.font)) return family;
        return null;
    }

    /** The size to store in px, or 0 when it is the one there is. */
    static int textPx(@NonNull Context context, @NonNull FlowPicks picks) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        float density = context.getResources().getDisplayMetrics().density;
        if (prefs == null || picks.textDp <= 0 || picks.textDp == Math.round(prefs.getFontSize() / density))
            return 0;
        return Math.max(prefs.getMinFontSize(), Math.min(prefs.getMaxFontSize(),
            Math.round(picks.textDp * density)));
    }
}
