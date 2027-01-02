package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

/** What can be set on one of the launcher's own widgets, as a command says it: each row of its card under the name it is stored by. */
public final class WidgetOptions {
    /** The choice that follows the page, which is stored as nothing. */
    private static final String PAGE = "page";
    /** More than that, such as the icon packs of a phone, are not listed. */
    private static final int VALUES_MOST = 40;

    private WidgetOptions() {
    }

    /** What the widget holds now: every option it has with its value. */
    @NonNull
    public static JSONObject held(@Nullable BuiltinWidgetKind kind, @NonNull List<BuiltinWidgetView.ConfigField> fields, @NonNull Bundle settings) throws JSONException {
        JSONObject held = new JSONObject();
        for (BuiltinWidgetView.ConfigField field : fields) {
            switch (field.type) {
                case SWITCH:
                    held.put(field.key, BuiltinWidgetView.ConfigField.ON.equals(BuiltinWidgetConfigSheet.startValue(field, settings)));
                    break;
                case ZONES:
                    held.put(field.key, settings.getString(field.key, ""));
                    if (field.secondKey != null) held.put(field.secondKey, settings.getString(field.secondKey, ""));
                    break;
                case CHOICE:
                case LIST:
                    held.put(field.key, BuiltinWidgetConfigSheet.startValue(field, settings));
                    break;
                default:
                    held.put(field.key, settings.getString(field.key, field.fallback));
            }
        }
        if (!wearsGlass(kind)) return held;
        String glass = BuiltinWidgetGlass.offeredChoice(kind, settings.getString(BuiltinWidgetGlass.CONFIG_KEY));
        int opacity = WidgetOwnGlass.opacityOf(settings);
        return held.put(BuiltinWidgetGlass.CONFIG_KEY, glass.isEmpty() ? PAGE : glass)
            .put(WidgetOwnGlass.KEY_OPACITY, opacity < 0 ? JSONObject.NULL : opacity);
    }

    /** Every option with what it takes, for one who does not know them. */
    @NonNull
    public static JSONArray offered(@NonNull Context context, @Nullable BuiltinWidgetKind kind, @NonNull List<BuiltinWidgetView.ConfigField> fields) throws JSONException {
        JSONArray offered = new JSONArray();
        for (BuiltinWidgetView.ConfigField field : fields) {
            JSONObject each = new JSONObject().put("name", field.key).put("is", String.valueOf(field.label)), second = null;
            switch (field.type) {
                case SWITCH:
                    each.put("takes", "true or false").put("default", BuiltinWidgetView.ConfigField.ON.equals(field.fallback));
                    break;
                case CHOICE:
                case LIST:
                    each.put("takes", new JSONArray(values(context, field))).put("default", field.fallback);
                    break;
                case ZONES:
                    each.put("takes", "a time zone or a city, or \"\" for none").put("default", "");
                    if (field.secondKey != null) second = new JSONObject(each.toString()).put("name", field.secondKey);
                    break;
                default:
                    each.put("takes", "text").put("default", field.fallback);
                    if (field.summary != null) each.put("more", String.valueOf(field.summary));
            }
            if (field.shownWhenKey != null) each.put("only_while", field.shownWhenKey + " is " + field.shownWhenValue);
            offered.put(each);
            if (second != null) offered.put(second);
        }
        if (!wearsGlass(kind)) return offered;
        return offered.put(new JSONObject().put("name", BuiltinWidgetGlass.CONFIG_KEY).put("is", "Glass").put("takes", new JSONArray(glass(kind))).put("default", PAGE))
            .put(new JSONObject().put("name", WidgetOwnGlass.KEY_OPACITY).put("is", "Opacity of its glass").put("takes", "0 to 100, or null to follow the Look").put("default", JSONObject.NULL));
    }

    /**
     * {@code settings} with what {@code said} sets; null sets an option back to its default, and one that is not named stays.
     * One said to be what it is stays as it is stored, so that a default goes on being one. {@code refused} gets what can't be.
     */
    @NonNull
    public static Bundle with(@NonNull Context context, @Nullable BuiltinWidgetKind kind, @NonNull List<BuiltinWidgetView.ConfigField> fields,
                              @NonNull Bundle settings, @NonNull JSONObject wanted, @NonNull Collection<String> refused) throws JSONException {
        JSONObject held = held(kind, fields, settings), said = new JSONObject();
        for (Iterator<String> keys = wanted.keys(); keys.hasNext(); ) {
            String key = keys.next();
            if (!held.has(key) || !String.valueOf(held.get(key)).equals(String.valueOf(wanted.get(key)))) said.put(key, wanted.get(key));
        }
        Bundle out = new Bundle(settings);
        List<String> names = new ArrayList<>();
        for (BuiltinWidgetView.ConfigField field : fields) {
            names.add(field.key);
            if (said.has(field.key)) out = with(context, field, field.key, out, said.opt(field.key), refused);
            if (field.secondKey == null) continue;
            names.add(field.secondKey);
            if (said.has(field.secondKey)) out = with(context, field, field.secondKey, out, said.opt(field.secondKey), refused);
        }
        if (wearsGlass(kind)) {
            names.addAll(Arrays.asList(BuiltinWidgetGlass.CONFIG_KEY, WidgetOwnGlass.KEY_OPACITY));
            if (said.has(BuiltinWidgetGlass.CONFIG_KEY)) {
                String choice = said.isNull(BuiltinWidgetGlass.CONFIG_KEY) ? PAGE : said.optString(BuiltinWidgetGlass.CONFIG_KEY);
                if (glass(kind).contains(choice)) out = BuiltinWidgetRows.with(out, BuiltinWidgetGlass.CONFIG_KEY, PAGE.equals(choice) ? "" : choice);
                else refused.add(takes(BuiltinWidgetGlass.CONFIG_KEY, glass(kind), choice));
            }
            if (said.has(WidgetOwnGlass.KEY_OPACITY)) {
                double percent = said.isNull(WidgetOwnGlass.KEY_OPACITY) ? -1 : said.optDouble(WidgetOwnGlass.KEY_OPACITY, -2);
                if (percent == -1 || percent >= 0 && percent <= 100) out = WidgetOwnGlass.withOpacity(out, (int) Math.round(percent));
                else refused.add(WidgetOwnGlass.KEY_OPACITY + " is 0 to 100, or null to follow the Look");
            }
        }
        for (Iterator<String> keys = said.keys(); keys.hasNext(); ) {
            String key = keys.next();
            if (!names.contains(key)) refused.add("has no option " + key + (names.isEmpty() ? "" : "; its options are " + String.join(", ", names)));
        }
        return out;
    }

    @NonNull
    private static Bundle with(@NonNull Context context, @NonNull BuiltinWidgetView.ConfigField field, @NonNull String key, @NonNull Bundle settings,
                               @Nullable Object value, @NonNull Collection<String> refused) {
        String text = value == null || value == JSONObject.NULL ? null : String.valueOf(value).trim();
        if (text == null) return BuiltinWidgetRows.with(settings, key, "");
        switch (field.type) {
            case SWITCH:
                boolean on = text.equals("true") || text.equals(BuiltinWidgetView.ConfigField.ON);
                if (!on && !text.equals("false") && !text.equals(BuiltinWidgetView.ConfigField.OFF)) {
                    refused.add(key + " is true or false, not " + text);
                    return settings;
                }
                return BuiltinWidgetRows.with(settings, key, BuiltinWidgetRows.switched(field, on, settings));
            case CHOICE:
            case LIST:
                List<String> values = values(context, field);
                if (!values.contains(text)) {
                    refused.add(takes(key, values, text));
                    return settings;
                }
                return BuiltinWidgetRows.with(settings, key, text);
            case ZONES:
                ZoneId zone = text.isEmpty() ? null : ClockWidgetFormats.resolveZone(text);
                if (zone == null && !text.isEmpty()) {
                    refused.add(key + " is a time zone such as Asia/Kuwait, or a city; " + text + " is none");
                    return settings;
                }
                return BuiltinWidgetRows.with(settings, key, zone == null ? "" : zone.getId());
            default:
                return BuiltinWidgetRows.with(settings, key, text);
        }
    }

    @NonNull
    private static String takes(@NonNull String key, @NonNull List<String> values, @NonNull String said) {
        List<String> shown = values.subList(0, Math.min(values.size(), VALUES_MOST));
        return key + " is one of " + String.join(", ", shown).replace(", ,", ", \"\",") + ", not " + said;
    }

    @NonNull
    private static List<String> values(@NonNull Context context, @NonNull BuiltinWidgetView.ConfigField field) {
        List<String> values = new ArrayList<>();
        List<BuiltinWidgetView.ConfigField.Option> options = field.listing == null ? field.options : field.listing.options(context);
        for (BuiltinWidgetView.ConfigField.Option option : options) values.add(option.value);
        return values;
    }

    /** Glance is always Bare. */
    private static boolean wearsGlass(@Nullable BuiltinWidgetKind kind) {
        return BuiltinWidgetGlass.choices(kind).length > 0;
    }

    @NonNull
    private static List<String> glass(@Nullable BuiltinWidgetKind kind) {
        List<String> choices = new ArrayList<>();
        for (String choice : BuiltinWidgetGlass.choices(kind)) choices.add(choice.isEmpty() ? PAGE : choice);
        return choices;
    }
}
