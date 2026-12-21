package com.termux.app.wall;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;

/** What a wall page is called, in the phone's language. */
public final class PageNames {

    private PageNames() {}

    /** The page's own name, else "Home n" (n counts the Home pages on the wall) or its kind's name. */
    @NonNull
    public static String of(@NonNull Context context, @NonNull WallPages pages, @NonNull WallPages.Page page) {
        if (page.name != null) return page.name;
        switch (page.kind) {
            case HOME: {
                int number = pages.homeNumber(page);
                return number > 0 ? context.getString(R.string.page_name_home_number, number)
                    : context.getString(R.string.overview_stack_home);
            }
            case TERMINAL: return context.getString(R.string.home_actions_terminal);
            case ASSISTANT: return context.getString(R.string.assistant_title);
            case LINUX: return context.getString(R.string.linux_window_app);
            case DISPLAY:
            default: return context.getString(R.string.display_place_name);
        }
    }
}
