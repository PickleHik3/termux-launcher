package com.termux.app.wall;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/** What a Home page's card in Overview offers when it is held, top to bottom. Pure. */
public final class PageCardMenuPolicy {

    private PageCardMenuPolicy() {}

    /** One row of a card's menu. */
    public enum Action {
        /** The card's page becomes the home page. */
        SET_HOME,
        /** The page takes a name of its own. */
        RENAME,
        /** The page leaves Home, with what it holds. */
        REMOVE
    }

    /**
     * The rows for a Home page's card: Set as home unless it is home already ({@code isHome}), and
     * Remove unless it is the last of {@code homePages}.
     */
    @NonNull
    public static List<Action> actions(boolean isHome, int homePages) {
        List<Action> out = new ArrayList<>(3);
        if (!isHome) out.add(Action.SET_HOME);
        out.add(Action.RENAME);
        if (homePages > 1) out.add(Action.REMOVE);
        return out;
    }
}
