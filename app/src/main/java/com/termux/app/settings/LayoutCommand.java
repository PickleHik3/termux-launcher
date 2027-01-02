package com.termux.app.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.place.layout.KindLayout;
import com.termux.app.place.layout.LayoutKind;
import com.termux.app.place.layout.LayoutStore;
import com.termux.app.place.layout.Layouts;
import com.termux.app.place.layout.LayoutsJson;
import com.termux.app.place.layout.Sizes;

import org.json.JSONException;

/**
 * {@code launcherctl layout get <kind>} and {@code layout set <kind> FILE} (ADR 0020 §6): one
 * kind's layout document, or the shared {@code sizes}, read whole and written whole through the
 * one {@link LayoutStore}, whose update asks for the one redress. A document handed
 * in is validated first and refused with the field named; nothing is written then.
 */
public final class LayoutCommand {

    /** The name {@code get} and {@code set} take for the shared sizes document. */
    public static final String SIZES = "sizes";

    private LayoutCommand() {}

    /** The names a command may take: every kind's key, then {@link #SIZES}. */
    @NonNull
    public static String names() {
        StringBuilder out = new StringBuilder();
        for (LayoutKind kind : LayoutKind.values()) {
            // A retired name (display, assistant) still works and names the Terminal's.
            if (!kind.retired() && worn(kind)) out.append(kind.key).append(", ");
        }
        return out.append(SIZES).toString();
    }

    /** Whether {@code name} names a document. */
    public static boolean isName(@Nullable String name) {
        return SIZES.equals(name) || kind(name) != null;
    }

    /** Whether a page wears {@code kind}, itself or through the kind that took its place. */
    static boolean worn(@NonNull LayoutKind kind) {
        // Kept for the documents an older version stored; no page wears it.
        return kind != LayoutKind.TERMINAL_MINIMAL;
    }

    @Nullable
    private static LayoutKind kind(@Nullable String name) {
        LayoutKind kind = LayoutKind.forKey(name);
        return kind != null && worn(kind) ? kind : null;
    }

    /** The document {@code name} names, as JSON; null for an unknown name. */
    @Nullable
    public static String get(@NonNull LayoutStore store, @Nullable String name) {
        if (SIZES.equals(name)) return LayoutsJson.write(store.current().sizes());
        LayoutKind kind = kind(name);
        return kind == null ? null : LayoutsJson.write(store.current().kind(kind));
    }

    /** The document in {@code said}: itself, or what {@code launcherctl layout get} printed of {@code name}; null for another's. */
    @Nullable
    public static org.json.JSONObject document(@NonNull String name, @NonNull org.json.JSONObject said) {
        org.json.JSONObject inside = said.has(LayoutsJson.VERSION) ? null : said.optJSONObject("layout");
        if (inside == null) return said;
        LayoutKind is = kind(said.optString("kind")), asked = kind(name);
        boolean same = is == null || asked == null ? said.optString("kind", name).equals(name) : is.live() == asked.live();
        return same ? inside : null;
    }

    /**
     * Why {@code json} may not replace the document {@code name} names, or null when it may. Run
     * before {@link #set}, off the main thread if need be: it writes nothing.
     */
    @Nullable
    public static String refusal(@Nullable String name, @NonNull String json) {
        if (!isName(name)) return "unknown layout \"" + name + "\"; one of: " + names();
        if (SIZES.equals(name)) {
            return withReplaceNote(LayoutsJson.validateSizes(json));
        }
        return withReplaceNote(LayoutsJson.validate(kind(name), json));
    }

    @Nullable
    private static String withReplaceNote(@Nullable String error) {
        return error == null ? null : error
            + " (set replaces the whole document; fields left out fall back to defaults)";
    }

    /** {@code layouts} with {@code json}, which {@link #refusal} has nothing against, as the document {@code name} names. */
    @NonNull
    public static Layouts with(@NonNull Layouts layouts, @NonNull String name, @NonNull String json) throws JSONException {
        return SIZES.equals(name) ? layouts.withSizes(LayoutsJson.parseSizes(json)) : layouts.withKind(kind(name).live(), LayoutsJson.parseKind(json));
    }

    /**
     * Replaces the document {@code name} names with {@code json}, on the main thread (the store
     * asserts it). Returns the refusal and writes nothing when the document does not validate.
     */
    @Nullable
    public static String set(@NonNull LayoutStore store, @Nullable String name,
                             @NonNull String json) {
        String refused = refusal(name, json);
        if (refused != null) return refused;
        try {
            if (SIZES.equals(name)) {
                Sizes sizes = LayoutsJson.parseSizes(json);
                store.updateSizes(before -> sizes);
            } else {
                KindLayout layout = LayoutsJson.parseKind(json);
                store.update(kind(name), before -> layout);
            }
        } catch (JSONException e) {
            return "not a layout document: " + e.getMessage();
        }
        return null;
    }
}
