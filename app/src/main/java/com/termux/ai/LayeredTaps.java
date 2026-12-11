package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Tap-to-choose on a Layered photo, as pure rules on grey planes (0..255, white = front): a tap on
 * an object outside the front adds it, a tap inside the front removes the object there, and the
 * front is the base (the subject a model found, or the depth map cut at a level) with every tap's
 * object added or removed in the order tapped, so a later remove beats an earlier add on the same
 * pixels. The base is never changed; the front is always made again from it and the taps, so undo
 * is dropping the last tap and reset is dropping them all. A tap on a place an earlier tap changed
 * takes that tap back whole ({@link #undoneBy}): what one tap put in front, one tap takes out.
 *
 * <p>Each tap's object is the decoder's mask for that point, saved beside the photo as
 * {@link #fileName}; the taps themselves are saved in the choices ({@link LayeredStore.Choices#taps}).</p>
 */
public final class LayeredTaps {
    /** A pixel at or above this is in the front. */
    public static final int FRONT = 128;
    /** The most taps one photo keeps; a tap past it is refused, so the saved list stays small. */
    public static final int MAX_TAPS = 32;

    private LayeredTaps() {}

    /** One tap: where (0..1 across the photo), whether it added or removed, and its object's file id. */
    public static final class Tap {
        public final int id;
        public final float x;
        public final float y;
        public final boolean add;

        public Tap(int id, float x, float y, boolean add) {
            this.id = id;
            this.x = unit(x);
            this.y = unit(y);
            this.add = add;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Tap)) return false;
            Tap that = (Tap) o;
            return id == that.id && x == that.x && y == that.y && add == that.add;
        }

        @Override
        public int hashCode() {
            return ((id * 31 + Float.floatToIntBits(x)) * 31 + Float.floatToIntBits(y)) * 2 + (add ? 1 : 0);
        }
    }

    /** The file a tap's object is saved in, in the photo's folder. */
    @NonNull
    public static String fileName(int id) {
        return "tap-" + id + ".png";
    }

    /** The id the next tap's object takes: one past the highest in {@code taps}. */
    public static int nextId(@NonNull List<Tap> taps) {
        int next = 1;
        for (Tap tap : taps) next = Math.max(next, tap.id + 1);
        return next;
    }

    /** True when the tap at {@code (x, y)} (0..1) lands in {@code front}'s front: that tap removes. */
    public static boolean inFront(@NonNull byte[] front, int w, int h, float x, float y) {
        if (w <= 0 || h <= 0 || front.length < w * h) return false;
        int px = Math.min(w - 1, Math.max(0, (int) (unit(x) * w)));
        int py = Math.min(h - 1, Math.max(0, (int) (unit(y) * h)));
        return (front[py * w + px] & 0xFF) >= FRONT;
    }

    /**
     * The front: {@code automatic} ({@code w x h}) with each tap's object added (the brighter of the
     * two) or removed (darkened by the object), in order. {@code objects.get(i)} is tap {@code i}'s
     * object at {@code w x h}; a null one (its file is gone) changes nothing. {@code automatic} is not touched.
     */
    @NonNull
    public static byte[] combine(@NonNull byte[] automatic, int w, int h, @NonNull List<Tap> taps,
                                 @NonNull List<byte[]> objects) {
        int n = w * h;
        if (automatic.length < n) throw new IllegalArgumentException("automatic mask is smaller than " + w + "x" + h);
        byte[] out = new byte[n];
        System.arraycopy(automatic, 0, out, 0, n);
        for (int t = 0; t < taps.size() && t < objects.size(); t++) {
            byte[] object = objects.get(t);
            if (object == null || object.length < n) continue;
            if (taps.get(t).add) {
                for (int i = 0; i < n; i++) {
                    int o = object[i] & 0xFF;
                    if (o > (out[i] & 0xFF)) out[i] = (byte) o;
                }
            } else {
                for (int i = 0; i < n; i++) {
                    int keep = 255 - (object[i] & 0xFF);
                    if (keep < (out[i] & 0xFF)) out[i] = (byte) keep;
                }
            }
        }
        return out;
    }

    /**
     * The tap a new tap at {@code (x, y)} (0..1) takes back, as an index into {@code taps}, or -1
     * when it is a tap of its own: the latest tap whose object covers the place and without which
     * the place would be on the other side (an add that put it in front, a remove that took it
     * out). {@code base}, {@code taps} and {@code objects} are {@link #combine}'s.
     */
    public static int undoneBy(@NonNull byte[] base, int w, int h, @NonNull List<Tap> taps,
                               @NonNull List<byte[]> objects, float x, float y) {
        int n = w * h;
        if (w <= 0 || h <= 0 || base.length < n) return -1;
        int px = Math.min(w - 1, Math.max(0, (int) (unit(x) * w)));
        int py = Math.min(h - 1, Math.max(0, (int) (unit(y) * h)));
        int at = py * w + px;
        int count = Math.min(taps.size(), objects.size());
        boolean front = valueAt(base, taps, objects, count, at, -1) >= FRONT;
        for (int t = count - 1; t >= 0; t--) {
            byte[] object = objects.get(t);
            if (object == null || object.length < n || (object[at] & 0xFF) < FRONT) continue;
            if (taps.get(t).add != front) continue;
            if ((valueAt(base, taps, objects, count, at, t) >= FRONT) != front) return t;
        }
        return -1;
    }

    /**
     * True when {@code (x, y)} (0..1) is in the front {@link #combine} makes of {@code base} and the
     * taps, read at that one place: what a new tap there does, without making the front.
     */
    public static boolean frontAt(@NonNull byte[] base, int w, int h, @NonNull List<Tap> taps,
                                  @NonNull List<byte[]> objects, float x, float y) {
        if (w <= 0 || h <= 0 || base.length < w * h) return false;
        int px = Math.min(w - 1, Math.max(0, (int) (unit(x) * w)));
        int py = Math.min(h - 1, Math.max(0, (int) (unit(y) * h)));
        return valueAt(base, taps, objects, Math.min(taps.size(), objects.size()), py * w + px, -1) >= FRONT;
    }

    /** {@link #combine}'s value at one pixel, leaving tap {@code skip} out (-1: none). */
    private static int valueAt(@NonNull byte[] base, @NonNull List<Tap> taps, @NonNull List<byte[]> objects,
                               int count, int at, int skip) {
        int value = base[at] & 0xFF;
        for (int t = 0; t < count; t++) {
            byte[] object = objects.get(t);
            if (t == skip || object == null || object.length <= at) continue;
            int o = object[at] & 0xFF;
            if (taps.get(t).add) value = Math.max(value, o);
            else value = Math.min(value, 255 - o);
        }
        return value;
    }

    /** {@code object} ({@code ow x oh}) at {@code w x h}, smoothly resampled; the same array when it already is. */
    @NonNull
    public static byte[] fit(@NonNull byte[] object, int ow, int oh, int w, int h) {
        if (ow == w && oh == h) return object;
        return LayeredMath.resizePlane(object, ow, oh, w, h);
    }

    /** True when {@code front} covers too little to be a front (the clock then goes on top). */
    public static boolean isEmpty(@NonNull byte[] front) {
        return LayeredMath.isEmpty(front);
    }

    // ---- Saved form ---------------------------------------------------------------------------

    /** The taps as text, for a screen's saved state. */
    @NonNull
    public static String toText(@NonNull List<Tap> taps) {
        try {
            return toJson(taps).toString();
        } catch (JSONException e) {
            return "[]";
        }
    }

    /** The taps {@link #toText} wrote; none for null or text that is not that. */
    @NonNull
    public static List<Tap> fromText(@Nullable String text) {
        if (text == null || text.isEmpty()) return Collections.emptyList();
        try {
            return parse(new JSONArray(text));
        } catch (JSONException e) {
            return Collections.emptyList();
        }
    }

    /** The id in a tap object's file name, or 0 when {@code name} is not one. */
    public static int idOfFile(@NonNull String name) {
        if (!name.startsWith("tap-") || !name.endsWith(".png")) return 0;
        try {
            int id = Integer.parseInt(name.substring(4, name.length() - 4));
            return Math.max(0, id);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The taps as the choices file holds them: {@code [{"id":1,"x":0.4,"y":0.6,"add":true}, ...]}. */
    @NonNull
    static JSONArray toJson(@NonNull List<Tap> taps) throws JSONException {
        JSONArray array = new JSONArray();
        for (Tap tap : taps) {
            array.put(new JSONObject().put("id", tap.id).put("x", (double) tap.x).put("y", (double) tap.y)
                .put("add", tap.add));
        }
        return array;
    }

    /** The taps {@code array} holds; none for null. A malformed entry is skipped; at most {@link #MAX_TAPS}. */
    @NonNull
    static List<Tap> parse(@Nullable JSONArray array) {
        if (array == null || array.length() == 0) return Collections.emptyList();
        List<Tap> out = new ArrayList<>();
        for (int i = 0; i < array.length() && out.size() < MAX_TAPS; i++) {
            JSONObject json = array.optJSONObject(i);
            if (json == null || !json.has("id") || !json.has("x") || !json.has("y")) continue;
            int id = json.optInt("id", 0);
            double x = json.optDouble("x", Double.NaN);
            double y = json.optDouble("y", Double.NaN);
            if (id <= 0 || Double.isNaN(x) || Double.isNaN(y)) continue;
            out.add(new Tap(id, (float) x, (float) y, json.optBoolean("add", true)));
        }
        return Collections.unmodifiableList(out);
    }

    private static float unit(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return 0.5f;
        return Math.max(0f, Math.min(1f, value));
    }
}
