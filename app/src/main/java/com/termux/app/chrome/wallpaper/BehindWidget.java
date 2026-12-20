package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.BehindBox;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The widget that stands behind a Layered photo's subject (ADR 0064), as {@link DepthLook} keeps
 * it: one of the launcher's own ({@link #builtinKind} and its settings) or an app's (its id on the
 * depth widget host and its provider), and its place and size in the home view ({@link BehindBox}).
 * Immutable.
 */
public final class BehindWidget {
    /** Where a widget stands when nothing moved it: the middle across, a fifth of the way down. */
    public static final float DEFAULT_ACROSS = 0.5f;
    public static final float DEFAULT_HEIGHT = 0.2f;

    /** The launcher's own widget's kind ({@code BuiltinWidgetKind#id}); null for an app's. */
    @Nullable public final String builtinKind;
    /** A launcher widget's settings, as its Home record keeps them; empty for an app's. */
    @NonNull public final Map<String, String> settings;
    /** An app widget's id on the depth widget host; 0 for a launcher widget. */
    public final int appWidgetId;
    /** An app widget's provider ({@code ComponentName#flattenToString}); empty for a launcher widget. */
    @NonNull public final String provider;
    /** The provider's profile, as {@code UserManager} numbers it. */
    public final long profileSerial;
    /** The box's middle, as shares of the home view from its left and its top. */
    public final float across;
    public final float height;
    /** The box's width as a share of the home view's, and its shape, height over width. */
    public final float width;
    public final float shape;

    private BehindWidget(@Nullable String builtinKind, @NonNull Map<String, String> settings,
                         int appWidgetId, @NonNull String provider, long profileSerial,
                         float across, float height, float width, float shape) {
        this.builtinKind = builtinKind;
        this.settings = Collections.unmodifiableMap(new LinkedHashMap<>(settings));
        this.appWidgetId = appWidgetId;
        this.provider = provider;
        this.profileSerial = profileSerial;
        this.across = unit(across, DEFAULT_ACROSS);
        this.height = unit(height, DEFAULT_HEIGHT);
        this.width = BehindBox.heldWidth(width);
        this.shape = BehindBox.heldShape(shape);
    }

    /** One of the launcher's own widgets, {@code kind}, with {@code settings}, in the box given. */
    @NonNull
    public static BehindWidget builtin(@NonNull String kind, @NonNull Map<String, String> settings,
                                       float across, float height, float width, float shape) {
        return new BehindWidget(kind, settings, 0, "", 0L, across, height, width, shape);
    }

    /** An app's widget, bound as {@code appWidgetId} on the depth widget host, in the box given. */
    @NonNull
    public static BehindWidget app(int appWidgetId, @NonNull String provider, long profileSerial,
                                   float across, float height, float width, float shape) {
        return new BehindWidget(null, Collections.<String, String>emptyMap(), appWidgetId, provider,
            profileSerial, across, height, width, shape);
    }

    /** True for one of the launcher's own widgets. */
    public boolean isBuiltin() {
        return builtinKind != null;
    }

    /** This widget moved and resized to the place and size given. */
    @NonNull
    public BehindWidget withBox(float acrossValue, float heightValue, float widthValue, float shapeValue) {
        return new BehindWidget(builtinKind, settings, appWidgetId, provider, profileSerial,
            acrossValue, heightValue, widthValue, shapeValue);
    }

    /** This launcher widget with {@code next} as its settings. */
    @NonNull
    public BehindWidget withSettings(@NonNull Map<String, String> next) {
        return new BehindWidget(builtinKind, next, appWidgetId, provider, profileSerial, across, height,
            width, shape);
    }

    /** True when {@code other} is the same widget, wherever it stands and however it is set. */
    public boolean sameWidget(@Nullable BehindWidget other) {
        if (other == null) return false;
        if (isBuiltin()) return builtinKind.equals(other.builtinKind);
        return !other.isBuiltin() && appWidgetId == other.appWidgetId;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof BehindWidget)) return false;
        BehindWidget that = (BehindWidget) o;
        return java.util.Objects.equals(builtinKind, that.builtinKind) && settings.equals(that.settings)
            && appWidgetId == that.appWidgetId && provider.equals(that.provider)
            && profileSerial == that.profileSerial && Float.compare(across, that.across) == 0
            && Float.compare(height, that.height) == 0 && Float.compare(width, that.width) == 0
            && Float.compare(shape, that.shape) == 0;
    }

    @Override
    public int hashCode() {
        return java.util.Arrays.hashCode(new Object[] {builtinKind, settings, appWidgetId, provider,
            profileSerial, across, height, width, shape});
    }

    @NonNull
    JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject().put("across", (double) across).put("height", (double) height)
            .put("width", (double) width).put("shape", (double) shape);
        if (isBuiltin()) {
            JSONObject values = new JSONObject();
            for (Map.Entry<String, String> entry : settings.entrySet()) values.put(entry.getKey(), entry.getValue());
            json.put("builtin", builtinKind).put("settings", values);
        } else {
            json.put("id", appWidgetId).put("provider", provider).put("profile", profileSerial);
        }
        return json;
    }

    /** The widget {@code json} holds; null when it holds none this build can stand. */
    @Nullable
    static BehindWidget parse(@Nullable JSONObject json) {
        if (json == null) return null;
        float across = (float) json.optDouble("across", DEFAULT_ACROSS);
        float height = (float) json.optDouble("height", DEFAULT_HEIGHT);
        float width = (float) json.optDouble("width", Double.NaN);
        float shape = (float) json.optDouble("shape", Double.NaN);
        String kind = json.optString("builtin", "");
        if (!kind.isEmpty()) {
            Map<String, String> settings = new LinkedHashMap<>();
            JSONObject values = json.optJSONObject("settings");
            if (values != null) {
                for (Iterator<String> keys = values.keys(); keys.hasNext(); ) {
                    String key = keys.next();
                    settings.put(key, values.optString(key, ""));
                }
            }
            return builtin(kind, settings, across, height, width, shape);
        }
        int id = json.optInt("id", 0);
        String provider = json.optString("provider", "");
        if (id == 0 || provider.isEmpty()) return null;
        return app(id, provider, json.optLong("profile", 0L), across, height, width, shape);
    }

    private static float unit(float value, float fallback) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return fallback;
        return Math.max(0f, Math.min(1f, value));
    }
}
