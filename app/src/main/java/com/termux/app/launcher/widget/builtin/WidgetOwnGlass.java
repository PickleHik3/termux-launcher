package com.termux.app.launcher.widget.builtin;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.LauncherWidgetRecord;
import com.termux.app.look.TrmxProperty;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

/**
 * A built-in widget's own Opacity and Blur (ADR 0031, amended 2026-12-15): the one thing one
 * widget may hold apart from the Look, so it can be more or less see-through than the rest. Kept
 * in the widget's own settings, per record, as every per-widget choice is, under two keys whose
 * presence is the override: an absent key follows the Look, as a surface holding no own value
 * does. Removing the widget removes them with its record. Blur is stored as one of Blur's stops
 * (dp), as a surface's own Blur is.
 *
 * <p>Pure: the card, the view and the resets ask here.
 */
public final class WidgetOwnGlass {

    /** The widget's own Opacity, percent, as a string like every setting. */
    public static final String KEY_OPACITY = "glass_opacity";
    /** The widget's own Blur, dp, one of Blur's stops. */
    public static final String KEY_BLUR = "glass_blur";

    private WidgetOwnGlass() {}

    /** Whether {@code key} is one of the two; they alone never rebuild a widget's content. */
    public static boolean isKey(@Nullable String key) {
        return KEY_OPACITY.equals(key) || KEY_BLUR.equals(key);
    }

    @NonNull
    private static String keyOf(@NonNull TrmxProperty property) {
        return property == TrmxProperty.OPACITY ? KEY_OPACITY : KEY_BLUR;
    }

    /**
     * The own value {@code settings} holds for {@code property}, fitted (Blur to its nearest
     * stop), or -1 when it holds none or something unreadable: the widget follows the Look.
     */
    public static int valueOf(@Nullable Bundle settings, @NonNull TrmxProperty property) {
        if (settings == null) return -1;
        String stored = settings.getString(keyOf(property));
        if (stored == null) return -1;
        try {
            return property.fit(Integer.parseInt(stored.trim()));
        } catch (NumberFormatException unreadable) {
            return -1;
        }
    }

    /** Whether {@code settings} holds an own value for {@code property}. */
    public static boolean holds(@Nullable Bundle settings, @NonNull TrmxProperty property) {
        return valueOf(settings, property) >= 0;
    }

    /** Whether {@code settings} holds either own value. */
    public static boolean holdsAny(@Nullable Bundle settings) {
        return holds(settings, TrmxProperty.OPACITY) || holds(settings, TrmxProperty.BLUR);
    }

    /**
     * {@code settings} with its own {@code property} set to {@code value} (fitted), or, for a
     * negative value, left out so the widget follows the Look. A copy; the other settings stay.
     */
    @NonNull
    public static Bundle with(@NonNull Bundle settings, @NonNull TrmxProperty property, int value) {
        Bundle out = new Bundle(settings);
        if (value < 0) out.remove(keyOf(property));
        else out.putString(keyOf(property), Integer.toString(property.fit(value)));
        return out;
    }

    /** {@code settings} with both own values left out. A copy. */
    @NonNull
    public static Bundle following(@NonNull Bundle settings) {
        Bundle out = new Bundle(settings);
        out.remove(KEY_OPACITY);
        out.remove(KEY_BLUR);
        return out;
    }

    /**
     * Whether a widget's card in Edit mode offers the two sliders: a built-in with a card (not
     * Glance, which is always Bare, nor one chosen Bare) wearing glass. An app widget draws no
     * card of the launcher's, so it never does; where the glass is off (a solid card) there is
     * nothing for the numbers to change.
     *
     * @param glassStored the widget's own Glass choice ({@link BuiltinWidgetGlass#CONFIG_KEY})
     * @param pageOn      the Look's "Widgets on glass" switch
     */
    public static boolean offered(@Nullable BuiltinWidgetKind kind, @Nullable String glassStored,
                                  boolean pageOn) {
        if (kind == null || kind == BuiltinWidgetKind.GLANCE) return false;
        if (BuiltinWidgetGlass.choseBare(glassStored)) return false;
        return BuiltinWidgetGlass.resolve(glassStored, pageOn);
    }

    /**
     * The records among {@code records} that hold an own Opacity or Blur, each as it is with both
     * left out: what a reset of the look writes, so every widget follows the Look again.
     */
    @NonNull
    public static List<LauncherWidgetRecord> followLook(
            @NonNull Collection<LauncherWidgetRecord> records) {
        List<LauncherWidgetRecord> out = new ArrayList<>();
        for (LauncherWidgetRecord record : records) {
            if (!record.isBuiltin()) continue;
            Bundle settings = record.sizeOptions();
            if (!settings.containsKey(KEY_OPACITY) && !settings.containsKey(KEY_BLUR)) continue;
            out.add(record.withSizeOptions(following(settings)));
        }
        return out;
    }

    /**
     * The widget wall's stored state with both keys taken out of every record's options, wherever
     * the record stands (a page, a shelved orientation, a page set aside): what the appearance
     * reset writes, which runs before the repository is built. Anything that is not the state's
     * JSON comes back as it was.
     */
    @NonNull
    public static String scrub(@NonNull String stateJson) {
        try {
            Object root = stateJson.trim().startsWith("[") ? new JSONArray(stateJson)
                : new JSONObject(stateJson);
            if (!scrubNode(root)) return stateJson;
            return root.toString();
        } catch (JSONException notJson) {
            return stateJson;
        }
    }

    private static boolean scrubNode(@Nullable Object node) throws JSONException {
        boolean changed = false;
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject options = object.optJSONObject("options");
            if (options != null) {
                changed |= options.remove(KEY_OPACITY) != null;
                changed |= options.remove(KEY_BLUR) != null;
            }
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) changed |= scrubNode(object.opt(keys.next()));
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) changed |= scrubNode(array.opt(i));
        }
        return changed;
    }
}
