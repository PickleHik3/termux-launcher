package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * What a terminal tab says (spec section 04, decisions of 2026-11-29): the running program's short
 * name while a program runs ({@link #program}), else its folder, home-relative ({@code ~}); unknown is the fallback name.
 * Fitted to a tab, the folder loses its leading ancestors first ({@code …/src}), then its last
 * component is cut in the middle. Two tabs whose short labels would read the same each keep the
 * parents that tell them apart. Pure.
 */
final class TabLabels {

    /** The mark standing for what a label left out. */
    static final String ELLIPSIS = "…";

    /** The most code points a running program's name keeps; a longer one ends in {@link #ELLIPSIS}. */
    static final int PROGRAM_MAX_CHARS = 16;

    /** Measures a label's width in px; the header's text paint, or a stand-in in tests. */
    interface Measure {
        float width(@NonNull String text);
    }

    private TabLabels() {}

    /** {@code cwd} as a tab names it: {@code ~} for {@code home} and under it, else as it is; null when unknown. */
    @Nullable
    static String folder(@Nullable String cwd, @Nullable String home) {
        if (cwd == null || cwd.isEmpty()) return null;
        String path = cwd.length() > 1 && cwd.endsWith("/") ? cwd.substring(0, cwd.length() - 1) : cwd;
        if (home != null && !home.isEmpty()) {
            String h = home.length() > 1 && home.endsWith("/") ? home.substring(0, home.length() - 1) : home;
            if (path.equals(h)) return "~";
            if (path.startsWith(h + "/")) return "~" + path.substring(h.length());
        }
        return path;
    }

    /**
     * A terminal tab's label: the program's short name ({@link #program}) from its {@code title}
     * while {@code running}, else its {@link #folder}, else {@code fallback}.
     */
    @NonNull
    static String label(boolean running, @Nullable String title, @Nullable String folder, @NonNull String fallback) {
        String program = running ? program(title) : null;
        if (program != null) return program;
        return folder != null ? folder : fallback;
    }

    /**
     * The program a terminal {@code title} names, short: its first word holding a letter or digit
     * (a leading status mark such as {@code ✳} is skipped), that word's basename when it is a path,
     * without arguments or a trailing colon, and at most {@link #PROGRAM_MAX_CHARS} code points
     * (the last an {@link #ELLIPSIS} when cut). Null when the title names nothing.
     */
    @Nullable
    static String program(@Nullable String title) {
        if (title == null) return null;
        for (String word : title.trim().split("\\s+")) {
            String name = word;
            int slash = name.lastIndexOf('/');
            if (slash >= 0 && slash < name.length() - 1) name = name.substring(slash + 1);
            while (name.endsWith(":") || name.endsWith(",")) name = name.substring(0, name.length() - 1);
            if (!hasLetterOrDigit(name)) continue;
            if (name.codePointCount(0, name.length()) <= PROGRAM_MAX_CHARS) return name;
            return name.substring(0, name.offsetByCodePoints(0, PROGRAM_MAX_CHARS - 1)) + ELLIPSIS;
        }
        return null;
    }

    private static boolean hasLetterOrDigit(@NonNull String text) {
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (Character.isLetterOrDigit(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    /** Whether {@code label} is a path a tab may shorten by its ancestors. */
    static boolean isPath(@NonNull String label) {
        return label.startsWith("/") || label.equals("~") || label.startsWith("~/");
    }

    /** How many trailing components a path has ({@code ~} and {@code /} count none). */
    static int components(@NonNull String path) {
        int count = 0;
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty() || (i == 0 && parts[i].equals("~"))) continue;
            count++;
        }
        return count;
    }

    /** The last {@code keep} components of {@code path} behind {@link #ELLIPSIS}; the whole path when it has no more. */
    @NonNull
    static String tail(@NonNull String path, int keep) {
        int count = components(path);
        if (keep >= count) return path;
        int k = Math.max(1, keep);
        int at = path.length();
        for (int seen = 0; seen < k; seen++) at = path.lastIndexOf('/', at - 1);
        return ELLIPSIS + path.substring(at);
    }

    /**
     * For each of {@code labels} (the visible tabs'), how many trailing components it keeps so no
     * two shortened paths read the same: 1 unless another path shares its tail. Non-paths keep 0.
     */
    @NonNull
    static int[] keeps(@NonNull List<String> labels) {
        int n = labels.size();
        int[] keep = new int[n];
        for (int i = 0; i < n; i++) {
            String label = labels.get(i);
            if (!isPath(label) || components(label) == 0) continue;
            int k = 1;
            int most = components(label);
            while (k < most && collides(labels, i, k)) k++;
            keep[i] = k;
        }
        return keep;
    }

    private static boolean collides(@NonNull List<String> labels, int i, int keep) {
        String mine = tail(labels.get(i), keep);
        for (int j = 0; j < labels.size(); j++) {
            if (j == i || labels.get(j).equals(labels.get(i))) continue;
            String other = labels.get(j);
            if (isPath(other) && tail(other, keep).equals(mine)) return true;
        }
        return false;
    }

    /**
     * {@code label} fitted to {@code roomPx}: whole when it fits; a path then drops ancestors from
     * the left down to {@code keep} components; what still does not fit is cut in the middle
     * (a path's last component keeps its leading {@code …/}); a title or a name is cut at its end.
     * Never null; may be just the ellipsis.
     */
    @NonNull
    static String fit(@NonNull String label, int keep, float roomPx, @NonNull Measure measure) {
        if (measure.width(label) <= roomPx) return label;
        String text = label;
        if (isPath(label)) {
            int count = components(label);
            for (int k = count - 1; k >= Math.max(1, keep); k--) {
                text = tail(label, k);
                if (measure.width(text) <= roomPx) return text;
            }
            return middle(text, roomPx, measure);
        }
        return end(label, roomPx, measure);
    }

    /** {@code text} cut at its end to fit {@code roomPx}. */
    @NonNull
    static String end(@NonNull String text, float roomPx, @NonNull Measure measure) {
        int[] cps = text.codePoints().toArray();
        for (int keep = cps.length - 1; keep >= 1; keep--) {
            String cut = new String(cps, 0, keep) + ELLIPSIS;
            if (measure.width(cut) <= roomPx) return cut;
        }
        return ELLIPSIS;
    }

    /** {@code text} cut in the middle to fit {@code roomPx}; a {@code …/} lead is kept whole. */
    @NonNull
    static String middle(@NonNull String text, float roomPx, @NonNull Measure measure) {
        String lead = "";
        String body = text;
        String pathLead = ELLIPSIS + "/";
        if (body.startsWith(pathLead) && body.length() > pathLead.length()) {
            lead = pathLead;
            body = body.substring(pathLead.length());
        }
        // Drop characters from the middle until it fits; whole code points only.
        int[] cps = body.codePoints().toArray();
        for (int keep = cps.length - 1; keep >= 1; keep--) {
            int head = (keep + 1) / 2;
            int tailCount = keep - head;
            String cut = lead + new String(cps, 0, head) + ELLIPSIS + new String(cps, cps.length - tailCount, tailCount);
            if (measure.width(cut) <= roomPx) return cut;
        }
        if (!lead.isEmpty() && measure.width(ELLIPSIS + "/" + ELLIPSIS) <= roomPx) return ELLIPSIS + "/" + ELLIPSIS;
        return ELLIPSIS;
    }
}
