package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.graphics.Color;
import android.icu.text.DisplayContext;
import android.icu.text.LocaleDisplayNames;
import android.icu.util.ULocale;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.view.WindowCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.ai.FirstUse;
import com.termux.ai.ModelSize;
import com.termux.ai.TaiFailureText;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiSpeechModels;
import com.termux.ai.TinyAsrLanguages;
import com.termux.ai.TinyAsrPacks;
import com.termux.app.notice.AppNotice;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Which languages TinyASR should hear, one or more: each is a download of its own, and the button says
 * what the ticked ones come to. It stands for the question a first dictation asks, for Install in the
 * Model centre, and for changing the languages later.
 */
public final class TaiSpeechLanguagesSheet {
    private static final float LIST_SHARE = 0.42f;
    private static final int ROW_DP = 48;

    private TaiSpeechLanguagesSheet() {}

    /**
     * A first dictation, with no model on the phone: download TinyASR in the ticked languages, or
     * {@code other} (the phone's own recognizer, or Not now). {@code context} must be an activity.
     */
    public static void askToDictate(@NonNull Context context, @NonNull String other, @NonNull Runnable onOther) {
        show(context, context.getString(R.string.first_use_dictation_title), R.string.speech_languages_hint_first, other, onOther, tags -> {
            TinyAsrLanguages.choose(context, tags);
            FirstUse.download(context, TaiFunction.VOICE_TYPING);
        });
    }

    /** Install in the Model centre: {@code onInstall} runs once the languages are chosen. */
    static void install(@NonNull Context context, @NonNull Runnable onInstall) {
        show(context, context.getString(R.string.tai_centre_sheet_title,
            TaiSpeechModels.engineLabel(TinyAsrPacks.MODEL_ID, null)), R.string.speech_languages_hint, null, null, tags -> {
                TinyAsrLanguages.choose(context, tags);
                onInstall.run();
            });
    }

    /** The languages of the TinyASR on this phone; {@code onChanged} runs when they were changed or a download began. */
    static void change(@NonNull Context context, @NonNull TaiModelSpec installed, @NonNull Runnable onChanged) {
        show(context, context.getString(R.string.speech_languages_title), R.string.speech_languages_hint, null, null, tags -> {
            JSONObject result = null;
            try {
                result = TaiSpeechModels.changeLanguages(context, installed, tags);
            } catch (JSONException ignored) {
            }
            if (result == null || !result.optBoolean("ok", false)) {
                AppNotice.show(context, TaiFailureText.of(context, result, R.string.termux_ai_model_action_failed), true);
            }
            onChanged.run();
        });
    }

    /** The languages {@code tags} name, as one line. */
    @NonNull
    static String names(@NonNull Context context, @NonNull Collection<String> tags) {
        Function<String, String> name = nameIn(locale(context));
        List<String> out = new ArrayList<>();
        for (String tag : tags) out.add(name.apply(tag));
        return String.join(", ", out);
    }

    private static void show(@NonNull Context context, @NonNull String title, @StringRes int line, @Nullable String other,
                             @Nullable Runnable onOther, @NonNull Consumer<List<String>> onPicked) {
        float density = context.getResources().getDisplayMetrics().density;
        BottomSheetDialog sheet = new BottomSheetDialog(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int side = Math.round(20 * density);
        content.setPadding(0, Math.round(18 * density), 0, Math.round(16 * density));

        TextView heading = text(context, com.google.android.material.R.attr.textAppearanceTitleLarge,
            com.google.android.material.R.attr.colorOnSurface);
        heading.setText(title);
        heading.setPadding(side, 0, side, 0);
        content.addView(heading);
        TextView hint = text(context, com.google.android.material.R.attr.textAppearanceBodyMedium,
            com.google.android.material.R.attr.colorOnSurfaceVariant);
        hint.setText(context.getString(line) + (FirstUse.onMobileData(context)
            ? " " + context.getString(R.string.first_use_mobile_data) : ""));
        hint.setPadding(side, Math.round(6 * density), side, Math.round(6 * density));
        content.addView(hint);

        Set<String> ticked = new LinkedHashSet<>(TinyAsrLanguages.chosen(context));
        MaterialButton pick = new MaterialButton(context);
        Runnable refresh = () -> {
            long bytes = TinyAsrLanguages.downloadBytes(context, ticked);
            pick.setEnabled(!ticked.isEmpty());
            pick.setText(bytes > 0L ? context.getString(R.string.speech_languages_download, ModelSize.text(bytes))
                : context.getString(ticked.isEmpty() ? R.string.assistant_download : R.string.speech_languages_done));
        };
        Locale locale = locale(context);
        Function<String, String> name = nameIn(locale);
        RecyclerView list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setAdapter(new Languages(order(TinyAsrPacks.languages(), ticked, name, Collator.getInstance(locale)),
            name, ticked, refresh));
        int most = Math.round(context.getResources().getDisplayMetrics().heightPixels * LIST_SHARE);
        content.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, most));

        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        wide.setMargins(side, Math.round(12 * density), side, 0);
        content.addView(pick, wide);
        pick.setOnClickListener(view -> {
            TaiMotion.tick(view);
            sheet.dismiss();
            onPicked.accept(new ArrayList<>(ticked));
        });
        if (other != null) {
            MaterialButton second = new MaterialButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle);
            second.setText(other);
            second.setOnClickListener(view -> {
                sheet.dismiss();
                if (onOther != null) onOther.run();
            });
            LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(wide);
            under.topMargin = Math.round(2 * density);
            content.addView(second, under);
        }
        refresh.run();

        sheet.setContentView(content);
        // The button is what the sheet is for: it stands open at its full height.
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
        // The phone's own buttons stand on the sheet: dark ones on a light sheet.
        if (sheet.getWindow() != null) {
            WindowCompat.getInsetsController(sheet.getWindow(), content).setAppearanceLightNavigationBars(MaterialColors.isColorLight(
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, Color.BLACK)));
        }
    }

    /** The ticked languages first, then the others, both by name. */
    @NonNull
    static List<String> order(@NonNull Collection<String> tags, @NonNull Set<String> ticked,
                              @NonNull Function<String, String> name, @NonNull Collator collator) {
        List<String> out = new ArrayList<>(tags);
        out.sort((a, b) -> ticked.contains(a) != ticked.contains(b) ? (ticked.contains(a) ? -1 : 1)
            : collator.compare(name.apply(a), name.apply(b)));
        return out;
    }

    /** A language's name in {@code locale}, as a list writes it: "Serbian (Latin)", "Norwegian Bokmål". */
    @NonNull
    static Function<String, String> nameIn(@NonNull Locale locale) {
        LocaleDisplayNames names = LocaleDisplayNames.getInstance(ULocale.forLocale(locale),
            DisplayContext.DIALECT_NAMES, DisplayContext.CAPITALIZATION_FOR_UI_LIST_OR_MENU);
        return tag -> names.localeDisplayName(ULocale.forLanguageTag(tag));
    }

    @NonNull
    private static Locale locale(@NonNull Context context) {
        return context.getResources().getConfiguration().getLocales().get(0);
    }

    @NonNull
    private static TextView text(@NonNull Context context, int appearance, int colour) {
        TextView view = new TextView(context);
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(appearance, value, true)) view.setTextAppearance(value.resourceId);
        if (context.getTheme().resolveAttribute(colour, value, true)) view.setTextColor(value.data);
        return view;
    }

    /** One check box per language. */
    private static final class Languages extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<String> tags;
        private final Function<String, String> name;
        private final Set<String> ticked;
        private final Runnable onTicked;

        Languages(@NonNull List<String> tags, @NonNull Function<String, String> name, @NonNull Set<String> ticked,
                  @NonNull Runnable onTicked) {
            this.tags = tags;
            this.name = name;
            this.ticked = ticked;
            this.onTicked = onTicked;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Context context = parent.getContext();
            float density = context.getResources().getDisplayMetrics().density;
            MaterialCheckBox box = new MaterialCheckBox(context);
            box.setMinHeight(Math.round(ROW_DP * density));
            TypedValue value = new TypedValue();
            if (context.getTheme().resolveAttribute(com.google.android.material.R.attr.textAppearanceBodyLarge, value, true)) {
                box.setTextAppearance(value.resourceId);
            }
            if (context.getTheme().resolveAttribute(com.google.android.material.R.attr.colorOnSurface, value, true)) {
                box.setTextColor(value.data);
            }
            box.setPaddingRelative(Math.round(8 * density), 0, Math.round(20 * density), 0);
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            // The box itself, not its touch area, lines up with the title.
            params.setMarginStart(Math.round(13 * density));
            box.setLayoutParams(params);
            return new RecyclerView.ViewHolder(box) {};
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            MaterialCheckBox box = (MaterialCheckBox) holder.itemView;
            String tag = tags.get(position);
            box.setOnCheckedChangeListener(null);
            box.setText(name.apply(tag));
            box.setChecked(ticked.contains(tag));
            box.setOnCheckedChangeListener((view, on) -> {
                if (on) ticked.add(tag);
                else ticked.remove(tag);
                onTicked.run();
            });
        }

        @Override
        public int getItemCount() {
            return tags.size();
        }
    }
}
