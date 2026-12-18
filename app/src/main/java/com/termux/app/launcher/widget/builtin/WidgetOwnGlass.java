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
 * A built-in widget's own Opacity (ADR 0031, amended 2026-12-15): the one thing one widget may
 * hold apart from the Look, so it can be more or less see-through than the rest. Kept in the
 * widget's own settings, per record, as every per-widget choice is, under a key whose presence is
 * the override: an absent key follows the Look, as a surface holding no own value does. Removing
 * the widget removes it with its record.
 *
 * <p>An earlier build also stored an own Blur ({@link #KEY_BLUR}). It is not offered or worn any
 * more: a stored one is ignored, and goes wherever the own Opacity goes ({@link #following},
 * {@link #followLook}, {@link #scrub}).
 *
 * <p>Pure: the card, the view and the resets ask here.
 */
public final class WidgetOwnGlass {

    /** The widget's own Opacity, percent, as a string like every setting. */
    public static final String KEY_OPACITY = "glass_opacity";
    /** Left by an earlier build and no longer read; cleared with {@link #KEY_OPACITY}. */
    public static final String KEY_BLUR = "glass_blur";

    private WidgetOwnGlass() {}

    /** Whether {@code key} is the own Opacity (or the retired Blur); neither ever rebuilds a widget's content. */
    public static boolean isKey(@Nullable String key) {
        return KEY_OPACITY.equals(key) || KEY_BLUR.equals(key);
    }

    /**
     * The own Opacity {@code settings} holds, fitted to 0..100, or -1 when it holds none or
     * something unreadable: the widget follows the Look.
     */
    public static int opacityOf(@Nullable Bundle settings) {
        if (settings == null) return -1;
        String stored = settings.getString(KEY_OPACITY);
        if (stored == null) return -1;
        try {
            return TrmxProperty.OPACITY.fit(Integer.parseInt(stored.trim()));
        } catch (NumberFormatException unreadable) {
            return -1;
        }
    }

    /** Whether {@code settings} holds an own Opacity. */
    public static boolean holdsOpacity(@Nullable Bundle settings) {
        return opacityOf(settings) >= 0;
    }

    /**
     * {@code settings} with its own Opacity set to {@code percent} (fitted), or, for a negative
     * number, left out so the widget follows the Look. A copy; the other settings stay, but a
     * retired Blur is dropped.
     */
    @NonNull
    public static Bundle withOpacity(@NonNull Bundle settings, int percent) {
        Bundle out = new Bundle(settings);
        // Any write settles the record: a Blur an earlier build stored goes with it.
        out.remove(KEY_BLUR);
        if (percent < 0) out.remove(KEY_OPACITY);
        else out.putString(KEY_OPACITY, Integer.toString(TrmxProperty.OPACITY.fit(percent)));
        return out;
    }

    /** {@code settings} with the own Opacity (and any retired Blur) left out. A copy. */
    @NonNull
    public static Bundle following(@NonNull Bundle settings) {
        Bundle out = new Bundle(settings);
        out.remove(KEY_OPACITY);
        out.remove(KEY_BLUR);
        return out;
    }

    /**
     * Whether a widget's card in Edit mode offers the Opacity slider: a built-in with a card (not
     * Glance, which is always Bare, nor one chosen Bare) wearing glass. An app widget draws no
     * card of the launcher's, so it never does; where the glass is off (a solid card) there is
     * nothing for the number to change.
     *
     * @param glassStored the widget's own Glass choice ({@link BuiltinWidgetGlass#CONFIG_KEY})
     * @param pageOn      the Look's "Widgets on glass" switch
     */
    public static boolean offered(@Nullable BuiltinWidgetKind kind, @Nullable String glassStored,
                                  boolean pageOn) {
        if (kind == null || kind == BuiltinWidgetKind.GLANCE) return false;
        String offered = BuiltinWidgetGlass.offeredChoice(kind, glassStored);
        if (BuiltinWidgetGlass.choseBare(offered)) return false;
        return BuiltinWidgetGlass.resolve(offered, pageOn);
    }

    /**
     * The records among {@code records} that hold an own Opacity (or a retired Blur), each as it is with both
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
