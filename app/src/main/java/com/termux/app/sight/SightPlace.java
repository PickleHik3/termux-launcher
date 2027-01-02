package com.termux.app.sight;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * A place of the launcher by the name a command gives it. The Assistant's page has none: going there counts as reading the
 * chat, so it is seen in front or not at all. Pure.
 */
public final class SightPlace {
    /** The names there are, for a refusal and for help. */
    public static final String NAMES = "front, home, home:N, workspace, workspace:N or display";

    public enum Kind { FRONT, HOME, WORKSPACE, DISPLAY }

    @NonNull public final Kind kind;
    /** Which Home page or Workspace, from 1 as it is shown; 0 for the one the user would find there. */
    public final int number;

    private SightPlace(@NonNull Kind kind, int number) {
        this.kind = kind;
        this.number = number;
    }

    /** The place {@code name} is; nothing said is the one in front, null for no such name. */
    @Nullable
    public static SightPlace of(@Nullable String name) {
        String said = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        switch (said) {
            case "":
            case "front": return new SightPlace(Kind.FRONT, 0);
            case "home": return new SightPlace(Kind.HOME, 0);
            case "workspace": return new SightPlace(Kind.WORKSPACE, 0);
            case "display": return new SightPlace(Kind.DISPLAY, 0);
            default: break;
        }
        int colon = said.indexOf(':');
        String digits = colon < 0 ? "" : said.substring(colon + 1);
        // Six digits at most: no number of a place is longer, and none of these overflows.
        if (!digits.matches("[1-9][0-9]{0,5}")) return null;
        int number = Integer.parseInt(digits);
        switch (said.substring(0, colon)) {
            case "home": return new SightPlace(Kind.HOME, number);
            case "workspace": return new SightPlace(Kind.WORKSPACE, number);
            default: return null;
        }
    }
}
