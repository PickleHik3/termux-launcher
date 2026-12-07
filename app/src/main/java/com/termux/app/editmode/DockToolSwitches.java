package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Which tools the Dock card's tool switches show (spec "Quick add"): App drawer and Search are buttons
 * added through quick add now, so they are not switches. A stored tool list keeps them: what the
 * switches write goes back with them where they stood, so no stored choice is lost. Pure.
 */
public final class DockToolSwitches {

    /** The tools quick add offers as buttons instead of switches. */
    static final List<String> NOT_SWITCHES = Collections.unmodifiableList(Arrays.asList("drawer", "search"));

    private DockToolSwitches() {}

    /** {@code options} without the tools quick add offers. */
    @NonNull
    public static List<String> shown(@NonNull List<String> options) {
        List<String> out = new ArrayList<>(options.size());
        for (String tool : options) if (!NOT_SWITCHES.contains(tool)) out.add(tool);
        return out;
    }

    /**
     * The list to store when the switches now hold {@code on} (in their order) over {@code stored}
     * ({@code tool,tool}, "-" or empty for none): the tools that are not switches keep their places
     * in the stored order, the switches' tools fill the other places in turn, and any left over
     * follow. "-" when nothing is on.
     */
    @NonNull
    public static String written(@Nullable String stored, @NonNull List<String> on) {
        List<String> was = new ArrayList<>();
        if (stored != null && !"-".equals(stored)) {
            for (String tool : stored.split(",")) if (!tool.trim().isEmpty()) was.add(tool.trim());
        }
        List<String> out = new ArrayList<>();
        Iterator<String> next = on.iterator();
        for (String tool : was) {
            if (NOT_SWITCHES.contains(tool)) out.add(tool);
            else if (next.hasNext()) out.add(next.next());
        }
        while (next.hasNext()) out.add(next.next());
        if (out.isEmpty()) return "-";
        StringBuilder sb = new StringBuilder();
        for (String tool : out) {
            if (sb.length() > 0) sb.append(',');
            sb.append(tool);
        }
        return sb.toString();
    }
}
