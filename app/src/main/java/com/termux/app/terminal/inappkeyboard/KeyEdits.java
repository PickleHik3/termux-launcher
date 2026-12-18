package com.termux.app.terminal.inappkeyboard;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import juloo.keyboard2.KeyValue;
import juloo.keyboard2.KeyboardData;

/**
 * The user's own edits to the keyboard's keys: any key's tap and eight swipes, set from edit
 * mode's key card. An edit names the key by what the layout puts at its centre ({@link #identityOf}),
 * so it follows the key to every layout that has it (R is R in QWERTY and in Dvorak). Laid over
 * whichever layout shows, last ({@code LayoutModifier.LayoutOptions.keyEdits}). Immutable.
 *
 * <p>A slot holds one of three things: nothing stored (the layout's own value), {@link #NOTHING}
 * (the slot left empty) or a key name as {@code KeyValue.getKeyByName} reads it ({@code esc},
 * {@code ctrl}, {@code tool:pane.split}).
 *
 * <p>Stored as one line per slot, {@code <key> <slot> <value>}, each word URL-encoded.
 */
public final class KeyEdits implements KeyboardData.MapKey {

    /** A key's slots: 0 is its tap, 1 to 8 its swipes (KeyboardData.Key's order). */
    public static final int SLOTS = 9;
    /** A slot the user emptied. */
    public static final String NOTHING = "";

    public static final KeyEdits NONE = new KeyEdits(Collections.<String, String[]>emptyMap());


    /** By key, its nine slots; a null slot is the layout's own. Never an all-null array. */
    @NonNull private final Map<String, String[]> mEdits;

    private KeyEdits(@NonNull Map<String, String[]> edits) {
        mEdits = edits;
    }

    /** The edits {@code stored} holds; {@link #NONE} for null, empty or unreadable lines. */
    @NonNull
    public static KeyEdits parse(@Nullable String stored) {
        if (stored == null || stored.isEmpty()) return NONE;
        Map<String, String[]> edits = new LinkedHashMap<>();
        for (String line : stored.split("\n")) {
            String[] words = line.split(" ", -1);
            if (words.length != 3) continue;
            int slot;
            try {
                slot = Integer.parseInt(words[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            String key = decode(words[0]);
            String value = decode(words[2]);
            if (key == null || key.isEmpty() || value == null || slot < 0 || slot >= SLOTS) continue;
            String[] slots = edits.get(key);
            if (slots == null) {
                slots = new String[SLOTS];
                edits.put(key, slots);
            }
            slots[slot] = value;
        }
        return edits.isEmpty() ? NONE : new KeyEdits(Collections.unmodifiableMap(edits));
    }

    /** As {@link #parse} reads it back. */
    @NonNull
    public String stored() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, String[]> entry : mEdits.entrySet()) {
            String[] slots = entry.getValue();
            for (int slot = 0; slot < SLOTS; slot++) {
                if (slots[slot] == null) continue;
                if (out.length() > 0) out.append('\n');
                out.append(encode(entry.getKey())).append(' ').append(slot).append(' ')
                    .append(encode(slots[slot]));
            }
        }
        return out.toString();
    }

    public boolean isEmpty() {
        return mEdits.isEmpty();
    }

    /** Whether the user changed anything on {@code key}. */
    public boolean edited(@Nullable String key) {
        return key != null && mEdits.containsKey(key);
    }

    /** What {@code key}'s {@code slot} holds by the user's edit, or null for the layout's own. */
    @Nullable
    public String slot(@Nullable String key, int slot) {
        String[] slots = key == null ? null : mEdits.get(key);
        return slots == null || slot < 0 || slot >= SLOTS ? null : slots[slot];
    }

    /** These edits with {@code key}'s {@code slot} holding {@code value}; null gives it back to the layout. */
    @NonNull
    public KeyEdits with(@NonNull String key, int slot, @Nullable String value) {
        if (slot < 0 || slot >= SLOTS) return this;
        String[] before = mEdits.get(key);
        String[] slots = before == null ? new String[SLOTS] : before.clone();
        slots[slot] = value;
        Map<String, String[]> edits = new LinkedHashMap<>(mEdits);
        if (allNull(slots)) edits.remove(key);
        else edits.put(key, slots);
        return edits.isEmpty() ? NONE : new KeyEdits(Collections.unmodifiableMap(edits));
    }

    /** These edits with {@code key} back to what the layout ships. */
    @NonNull
    public KeyEdits reset(@NonNull String key) {
        if (!mEdits.containsKey(key)) return this;
        Map<String, String[]> edits = new LinkedHashMap<>(mEdits);
        edits.remove(key);
        return edits.isEmpty() ? NONE : new KeyEdits(Collections.unmodifiableMap(edits));
    }

    /** The layout's key with the user's edits on it; a key with none is returned as it is. */
    @Override
    public KeyboardData.Key apply(KeyboardData.Key key) {
        String identity = centreIdentity(key);
        String[] slots = identity == null ? null : mEdits.get(identity);
        if (slots == null) return key;
        // A key whose tap is edited no longer says at its centre which key it was: it carries
        // that on itself, through every copy (the split keyboard's halves included).
        KeyboardData.Key edited = key.withOrigin(key.keys[0]);
        for (int slot = 0; slot < SLOTS && slot < key.keys.length; slot++) {
            String value = slots[slot];
            if (value == null) continue;
            edited = edited.withKeyValue(slot, NOTHING.equals(value) ? null : KeyValue.getKeyByName(value));
        }
        return edited;
    }

    /**
     * The name an edit gives {@code key}, a key of the keyboard as it shows: the key it was made
     * from when the user edited it, else what stands at its centre. Null for a key with nothing at
     * its centre that no edit made.
     */
    @Nullable
    public static String identityOf(@Nullable KeyboardData.Key key) {
        KeyValue shipped = shippedCentre(key);
        return shipped == null ? null : shipped.toString();
    }

    /** What the layout put at {@code key}'s centre, before any edit; null for nothing. */
    @Nullable
    public static KeyValue shippedCentre(@Nullable KeyboardData.Key key) {
        if (key == null) return null;
        KeyValue origin = key.origin;
        return origin != null ? origin : key.keys.length > 0 ? key.keys[0] : null;
    }

    /** What stands at {@code key}'s centre, as a stable word; null for nothing. */
    @Nullable
    static String centreIdentity(@NonNull KeyboardData.Key key) {
        KeyValue centre = key.keys.length > 0 ? key.keys[0] : null;
        return centre == null ? null : centre.toString();
    }

    /**
     * The key name that runs Dock action {@code action} ({@code keyboard.set_form:form=split} is
     * {@code tool:keyboard.set_form?form=split}): a tool key's first colon ends its id, so an
     * action's arguments ride after a {@code ?} instead, joined by {@code &}.
     */
    @NonNull
    public static String toolKey(@NonNull String action) {
        int colon = action.indexOf(':');
        String id = colon < 0 ? action : action.substring(0, colon);
        if (colon < 0 || colon == action.length() - 1) return KeyValue.LAUNCHER_TOOL_PREFIX + id;
        return KeyValue.LAUNCHER_TOOL_PREFIX + id + '?' + action.substring(colon + 1).replace(',', '&');
    }

    /** The Dock action a tool key's id runs, the inverse of {@link #toolKey}: {@code a?b=c&d=e} is {@code a:b=c,d=e}. */
    @NonNull
    public static String dockAction(@NonNull String toolId) {
        int mark = toolId.indexOf('?');
        if (mark < 0) return toolId;
        String id = toolId.substring(0, mark);
        String arguments = toolId.substring(mark + 1).replace('&', ',');
        return arguments.isEmpty() ? id : id + ':' + arguments;
    }

    /** The registry tool a tool key's id runs: {@code a?b=c} runs {@code a}. */
    @NonNull
    public static String toolIdOf(@NonNull String toolKeyId) {
        int mark = toolKeyId.indexOf('?');
        return mark < 0 ? toolKeyId : toolKeyId.substring(0, mark);
    }

    /** The arguments a tool key's id hands its tool, in order: {@code a?b=c&d=e} gives b=c, d=e. */
    @NonNull
    public static Map<String, String> toolArguments(@NonNull String toolKeyId) {
        Map<String, String> arguments = new LinkedHashMap<>();
        int mark = toolKeyId.indexOf('?');
        if (mark < 0) return arguments;
        for (String pair : toolKeyId.substring(mark + 1).split("&")) {
            int equals = pair.indexOf('=');
            if (equals > 0) arguments.put(pair.substring(0, equals), pair.substring(equals + 1));
        }
        return arguments;
    }

    private static boolean allNull(@NonNull String[] slots) {
        for (String slot : slots) if (slot != null) return false;
        return true;
    }

    @NonNull
    private static String encode(@NonNull String word) {
        try {
            return URLEncoder.encode(word, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Nullable
    private static String decode(@NonNull String word) {
        try {
            return URLDecoder.decode(word, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof KeyEdits)) return false;
        Map<String, String[]> them = ((KeyEdits) other).mEdits;
        if (!them.keySet().equals(mEdits.keySet())) return false;
        for (Map.Entry<String, String[]> entry : mEdits.entrySet())
            if (!Arrays.equals(entry.getValue(), them.get(entry.getKey()))) return false;
        return true;
    }

    @Override
    public int hashCode() {
        return stored().hashCode();
    }
}
