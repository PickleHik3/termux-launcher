package com.termux.app.chrome.scene;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A shader's own knobs, as its text declares them (ADR 0066, spec §4):
 * {@code uniform float uName; // @param "Label" min max default}. At most {@link #MAX} are honoured,
 * in the order they appear, outside comments; one with a range that is not a range, or a name the prelude owns, is
 * skipped and stays an ordinary uniform the launcher never sets. Pure.
 */
public final class ShaderParams {

    /** How many own knobs a shader gets: a scene is tuned with a few, not a panel. */
    public static final int MAX = 2;

    private static final String NUM = "(-?\\d+(?:\\.\\d+)?|-?\\.\\d+)";
    private static final Pattern DECLARATION = Pattern.compile(
        "^[ \\t]*uniform[ \\t]+(?:(?:highp|mediump|lowp)[ \\t]+)?float[ \\t]+([A-Za-z_][A-Za-z0-9_]*)[ \\t]*;"
            + "[ \\t]*//[ \\t]*@param[ \\t]+\"([^\"\\n]{1,40})\"[ \\t]+" + NUM + "[ \\t]+" + NUM + "[ \\t]+" + NUM,
        Pattern.MULTILINE);

    /** One own knob. */
    public static final class Param {
        @NonNull public final String name;
        @NonNull public final String label;
        public final float min;
        public final float max;
        public final float def;

        Param(@NonNull String name, @NonNull String label, float min, float max, float def) {
            this.name = name;
            this.label = label;
            this.min = min;
            this.max = max;
            this.def = clamp(def, min, max);
        }

        /** {@code v} held to the range. */
        public float clamp(float v) {
            return clamp(v, min, max);
        }

        private static float clamp(float v, float min, float max) {
            return Float.isNaN(v) ? min : Math.max(min, Math.min(max, v));
        }
    }

    private ShaderParams() {}

    @NonNull
    public static List<Param> parse(@NonNull String source) {
        Set<String> owned = new HashSet<>();
        for (ShaderPrelude.Uniform u : ShaderPrelude.UNIFORMS) owned.add(u.name);
        List<Param> out = new ArrayList<>(MAX);
        Set<String> seen = new HashSet<>();
        // Comments blanked in place: a declaration whose name is blank there sits in a comment.
        String code = ShaderPrelude.stripComments(source);
        Matcher m = DECLARATION.matcher(source);
        while (m.find() && out.size() < MAX) {
            String name = m.group(1);
            if (code.charAt(m.start(1)) == ' ') continue;
            if (owned.contains(name) || !seen.add(name)) continue;
            float min, max, def;
            try {
                min = Float.parseFloat(m.group(3));
                max = Float.parseFloat(m.group(4));
                def = Float.parseFloat(m.group(5));
            } catch (NumberFormatException e) {
                continue;
            }
            if (!(min < max) || Float.isInfinite(min) || Float.isInfinite(max)) continue;
            out.add(new Param(name, m.group(2).trim(), min, max, def));
        }
        return Collections.unmodifiableList(out);
    }
}
