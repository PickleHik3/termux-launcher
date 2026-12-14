package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Stored JSON values kept verbatim: a value's canonical text (object keys sorted, so the same
 * value always reads the same text whatever map the JSON runtime keeps), and back.
 */
final class RawJson {

    private RawJson() {}

    /** The canonical text of a JSON value (object, array, string, number, boolean or null). */
    @NonNull
    static String canonical(@Nullable Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value);
        return out.toString();
    }

    private static void write(@NonNull StringBuilder out, @Nullable Object value) {
        if (value == null || value == JSONObject.NULL) {
            out.append("null");
        } else if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            List<String> keys = new ArrayList<>();
            Iterator<String> it = object.keys();
            while (it.hasNext()) keys.add(it.next());
            Collections.sort(keys);
            out.append('{');
            for (int i = 0; i < keys.size(); i++) {
                if (i > 0) out.append(',');
                out.append(JSONObject.quote(keys.get(i))).append(':');
                write(out, object.opt(keys.get(i)));
            }
            out.append('}');
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            out.append('[');
            for (int i = 0; i < array.length(); i++) {
                if (i > 0) out.append(',');
                write(out, array.opt(i));
            }
            out.append(']');
        } else if (value instanceof String) {
            out.append(JSONObject.quote((String) value));
        } else if (value instanceof Number) {
            out.append(numberText((Number) value));
        } else {
            out.append(value);
        }
    }

    @NonNull
    private static String numberText(@NonNull Number number) {
        // A whole double keeps its point ("2.0"), so it reads back a double, not an int: Home's
        // options bundle restores its type from the number's form.
        if (number instanceof Double || number instanceof Float) {
            return Double.toString(number.doubleValue());
        }
        if (number instanceof java.math.BigDecimal) {
            java.math.BigDecimal decimal = (java.math.BigDecimal) number;
            return decimal.scale() > 0 ? Double.toString(decimal.doubleValue()) : decimal.toString();
        }
        return number.toString();
    }

    /** The value a canonical (or any JSON) text holds. */
    @Nullable
    static Object parse(@NonNull String text) throws JSONException {
        Object value = new JSONTokener(text).nextValue();
        return value == JSONObject.NULL ? JSONObject.NULL : value;
    }

    /** The object a JSON text holds, or an empty object for null text. */
    @NonNull
    static JSONObject object(@Nullable String text) throws JSONException {
        return text == null ? new JSONObject() : new JSONObject(text);
    }

    /** SHA-256 of {@code text} in hex; the hash of null is the hash of the empty string. */
    @NonNull
    static String hash(@Nullable String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(digest.length * 2);
            for (byte b : digest) out.append(String.format("%02x", b & 0xff));
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
