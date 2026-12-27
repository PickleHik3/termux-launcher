package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.os.Bundle;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.textfield.TextInputEditText;
import com.termux.R;
import com.termux.app.chrome.wallpaper.CardRows;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A built-in widget's own settings as rows on its edit mode card: a switch, choices on their
 * label's line, and a value that opens a small dialog where it is typed. Each change is written at
 * once, unlike the sheet's ({@link BuiltinWidgetConfigSheet}), whose fields these are.
 */
public final class BuiltinWidgetRows {

    /** The widget the rows are of. */
    public interface Widget {
        /** Its settings as stored now. */
        @NonNull Bundle settings();
        /** Stores one setting ({@code value} empty for none) as a step Undo takes back. */
        void set(@NonNull String key, @NonNull String value);
        /** A dialog with a text field is about to open, and has closed. */
        void onSystemImeRequested();
        void onSystemImeReleased();
    }

    /** Every setting a card changes: what Undo compares and puts back. The Opacity is WidgetOwnGlass's. */
    private static final String[] KEYS = {BuiltinWidgetGlass.CONFIG_KEY, ClockWidgetSettings.KEY_FACE,
        ClockWidgetSettings.KEY_WEIGHT, ClockWidgetSettings.KEY_SECONDS, ClockWidgetSettings.KEY_SHOW_DATE,
        ClockWidgetSettings.KEY_SHOW_ALARM, ClockWidgetSettings.KEY_24_HOUR, ClockWidgetSettings.KEY_ZONE1,
        ClockWidgetSettings.KEY_ZONE2, CalendarDesign.KEY_SQUARE, CalendarDesign.KEY_WIDE,
        NotesWidgetView.KEY_PATH, NotesWidgetView.KEY_FILES, TerminalWidgetView.KEY_EFFECT,
        TerminalWidgetView.KEY_OUTLINE, NotificationsWidgetView.KEY_ICON_PACK};

    @NonNull private final CardRows mKit;
    @NonNull private final Widget mWidget;
    /** What each row does when the settings may have changed. */
    @NonNull private final List<Runnable> mShow = new ArrayList<>();

    private BuiltinWidgetRows(@NonNull CardRows kit, @NonNull Widget widget) {
        mKit = kit;
        mWidget = widget;
    }

    /** Whether {@code a} and {@code b} differ in a setting a card changes. */
    public static boolean differ(@NonNull Bundle a, @NonNull Bundle b) {
        for (String key : KEYS) if (!Objects.equals(a.getString(key), b.getString(key))) return true;
        return false;
    }

    /** {@code now} with the settings a card changes as {@code was} has them; the rest stay. A copy. */
    @NonNull
    public static Bundle restored(@NonNull Bundle now, @NonNull Bundle was) {
        Bundle out = new Bundle(now);
        for (String key : KEYS) {
            String value = was.getString(key);
            if (value == null) out.remove(key);
            else out.putString(key, value);
        }
        return out;
    }

    /** {@code settings} with {@code key} set to {@code value}; an empty one is dropped, but for a clock's zone. */
    @NonNull
    public static Bundle with(@NonNull Bundle settings, @NonNull String key, @NonNull String value) {
        Bundle out = new Bundle(settings);
        // An empty zone says "no extra clock" where a missing one may mean an older widget's own.
        if (value.isEmpty() && !ClockWidgetSettings.KEY_ZONE1.equals(key)
            && !ClockWidgetSettings.KEY_ZONE2.equals(key)) out.remove(key);
        else out.putString(key, value);
        return out;
    }

    /** Adds a row of {@code kit} for each of {@code fields} to {@code group}. */
    @NonNull
    public static BuiltinWidgetRows add(@NonNull Context context, @NonNull CardRows kit, @NonNull LinearLayout group,
                                        @NonNull List<BuiltinWidgetView.ConfigField> fields,
                                        @NonNull Widget widget) {
        BuiltinWidgetRows rows = new BuiltinWidgetRows(kit, widget);
        for (BuiltinWidgetView.ConfigField field : fields) {
            int before = group.getChildCount();
            switch (field.type) {
                case SWITCH:
                    rows.addSwitch(context, group, field);
                    break;
                case CHOICE:
                    rows.addChoice(context, group, field);
                    break;
                case ZONES:
                    rows.addZone(context, group, field.key, R.string.bw_clocks_zone1_label);
                    if (field.secondKey != null) {
                        rows.addZone(context, group, field.secondKey, R.string.bw_clocks_zone2_label);
                    }
                    break;
                case LIST:
                    rows.addList(context, group, field);
                    break;
                default:
                    rows.addText(context, group, field);
                    break;
            }
            if (field.shownWhenKey == null) continue;
            // Shown only while another field holds a value: Minimal's weight.
            android.view.View row = group.getChildAt(before);
            BuiltinWidgetView.ConfigField other = null;
            for (BuiltinWidgetView.ConfigField f : fields) if (f.key.equals(field.shownWhenKey)) other = f;
            final BuiltinWidgetView.ConfigField on = other;
            if (on == null) continue;
            rows.mShow.add(() -> {
                boolean shown = field.shownFor(java.util.Collections.singletonMap(on.key, rows.value(on)));
                row.setVisibility(shown ? android.view.View.VISIBLE : android.view.View.GONE);
            });
        }
        rows.show();
        return rows;
    }

    /** Every row reads the widget's settings again. */
    public void show() {
        for (Runnable show : mShow) show.run();
    }

    @NonNull
    private String value(@NonNull BuiltinWidgetView.ConfigField field) {
        return BuiltinWidgetConfigSheet.startValue(field, mWidget.settings());
    }

    private void addSwitch(@NonNull Context context, @NonNull LinearLayout group,
                           @NonNull BuiltinWidgetView.ConfigField field) {
        CompoundButton toggle = mKit.switchRow(context, group, field.label);
        CompoundButton.OnCheckedChangeListener changed = (button, checked) ->
            mWidget.set(field.key, switched(field, checked, mWidget.settings()));
        toggle.setOnCheckedChangeListener(changed);
        mShow.add(() -> {
            boolean on = BuiltinWidgetView.ConfigField.ON.equals(value(field));
            if (toggle.isChecked() == on) return;
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(on);
            toggle.setOnCheckedChangeListener(changed);
        });
    }

    /**
     * What a switch put {@code on} stores among {@code settings}: its answer, or nothing where that
     * is what it holds by itself and that moves with another setting, so it follows that again.
     */
    @NonNull
    static String switched(@NonNull BuiltinWidgetView.ConfigField field, boolean on, @NonNull Bundle settings) {
        String answer = on ? BuiltinWidgetView.ConfigField.ON : BuiltinWidgetView.ConfigField.OFF;
        return field.fallbackMoves() && answer.equals(field.fallbackIn(settings)) ? "" : answer;
    }

    private void addChoice(@NonNull Context context, @NonNull LinearLayout group,
                           @NonNull BuiltinWidgetView.ConfigField field) {
        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        List<TextView> chips = new ArrayList<>();
        for (BuiltinWidgetView.ConfigField.Option option : field.options) {
            chips.add(mKit.chip(context, controls, option.label, view -> {
                if (!option.value.equals(value(field))) mWidget.set(field.key, option.value);
            }));
        }
        mKit.choiceRow(context, group, field.label, controls);
        mShow.add(() -> {
            String now = value(field);
            for (int i = 0; i < chips.size(); i++) {
                mKit.showChip(chips.get(i), field.options.get(i).value.equals(now));
            }
        });
    }

    /** One of a list that may be long: what is picked at the row's end, the list in a dialog. */
    private void addList(@NonNull Context context, @NonNull LinearLayout group,
                         @NonNull BuiltinWidgetView.ConfigField field) {
        TextView value = mKit.valueDoor(context, group, field.label, view ->
            BuiltinWidgetConfigSheet.pick(context, field, value(field), picked -> mWidget.set(field.key, picked)));
        String[] named = new String[1];
        mShow.add(() -> {
            // The rows are read again at every change on the card; the name asks the package manager.
            String now = value(field);
            if (now.equals(named[0])) return;
            named[0] = now;
            mKit.showValue(value, BuiltinWidgetConfigSheet.nameOf(context, field, now));
        });
    }

    /** One of the Clock's extra zones: its city, typed in a dialog that names the zone it finds. */
    private void addZone(@NonNull Context context, @NonNull LinearLayout group, @NonNull String key, int label) {
        String words = context.getString(label);
        TextView value = mKit.valueDoor(context, group, words, view -> {
            TextInputEditText draft = draft(context, stored(key));
            mWidget.onSystemImeRequested();
            BuiltinWidgetConfigSheet.editZone(context, words, draft,
                () -> keep(key, draft, stored(key)), mWidget::onSystemImeReleased);
        });
        mShow.add(() -> {
            java.time.ZoneId zone = ClockWidgetFormats.resolveZone(stored(key));
            String city = zone == null ? null : ClockWidgetFormats.cityName(zone.getId());
            mKit.showValue(value, city == null ? context.getString(R.string.bw_clock_zones_none) : city);
        });
    }

    /** A line of text (a file's path): shown at the row's end, typed in a dialog. */
    private void addText(@NonNull Context context, @NonNull LinearLayout group,
                         @NonNull BuiltinWidgetView.ConfigField field) {
        TextView value = mKit.valueDoor(context, group, field.label, view -> {
            TextInputEditText draft = draft(context, text(field));
            mWidget.onSystemImeRequested();
            BuiltinWidgetConfigSheet.editText(context, field.label, field.summary, draft,
                () -> keep(field.key, draft, text(field)), mWidget::onSystemImeReleased);
        });
        mShow.add(() -> {
            String text = text(field);
            mKit.showValue(value, text.isEmpty() ? context.getString(R.string.bw_clock_zones_none) : text);
        });
    }

    private void keep(@NonNull String key, @NonNull TextInputEditText draft, @NonNull String was) {
        String typed = String.valueOf(draft.getText()).trim();
        if (!typed.equals(was)) mWidget.set(key, typed);
    }

    @NonNull
    private String text(@NonNull BuiltinWidgetView.ConfigField field) {
        String stored = mWidget.settings().getString(field.key);
        return stored == null ? field.fallback : stored;
    }

    @NonNull
    private String stored(@NonNull String key) {
        String stored = mWidget.settings().getString(key);
        return stored == null ? "" : stored;
    }

    @NonNull
    private static TextInputEditText draft(@NonNull Context context, @NonNull String text) {
        TextInputEditText draft = new TextInputEditText(context);
        draft.setText(text);
        return draft;
    }
}
