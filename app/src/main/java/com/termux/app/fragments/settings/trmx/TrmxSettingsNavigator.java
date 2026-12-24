package com.termux.app.fragments.settings.trmx;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.SettingsTree;

/**
 * Opens a place in Trmx's Settings inside the Settings window: a group's page, landed on a row, or
 * a v1 page a group opens, with the group's page under it so Back walks up as if the reader had
 * come down the tree.
 */
final class TrmxSettingsNavigator {

    private TrmxSettingsNavigator() {}

    /** Opens what a search hit names. */
    static void open(@Nullable FragmentActivity activity, @NonNull TrmxSettingsSearch.Entry entry) {
        switch (entry.kind) {
            case GROUP:
                if (entry.group != null) openGroup(activity, entry.group, null);
                break;
            case SETTING:
                if (entry.group != null) openGroup(activity, entry.group, entry.id);
                break;
            case EDIT_MODE:
                // The launcher's edit mode opens on the card, as v1's search opens it (#442).
                if (activity != null && entry.card != null) {
                    activity.startActivity(com.termux.app.fragments.settings.termux.SettingsEditorDoors
                        .editModeIntent(activity, entry.card));
                }
                break;
            default:
                if (entry.page != null) openPage(activity, entry.page, entry.key);
        }
    }

    /** Opens {@code group}'s page, landed on the row keyed {@code key} when not null. */
    static void openGroup(@Nullable FragmentActivity activity, @NonNull TrmxSettingsTree.Group group,
                          @Nullable String key) {
        if (!(activity instanceof SettingsActivity)) return;
        ((SettingsActivity) activity).openScreen(screenClass(activity, TrmxSettingsTree.pageOf(group)),
            group.titleRes, landedOn(key));
    }

    /** Opens v1's {@code page} under its group, landed on {@code key} when not null. */
    static void openPage(@Nullable FragmentActivity activity, @NonNull String page, @Nullable String key) {
        if (!(activity instanceof SettingsActivity)) return;
        if (TrmxSettingsTree.isTrmxPage(page)) {
            // Trmx's own page, one level under the group that links it.
            TrmxSettingsTree.Item link = TrmxSettingsTree.linkTo(page);
            if (link == null) return;
            SettingsActivity settings = (SettingsActivity) activity;
            settings.openScreen(screenClass(activity, TrmxSettingsTree.pageOf(link.group)),
                link.group.titleRes, null);
            settings.openScreen(screenClass(activity, page), link.titleRes, landedOn(key));
            return;
        }
        if (TrmxSettingsTree.isLayoutEditor(page)) {
            TrmxSettingsTree.Item link = TrmxSettingsTree.linkTo(page);
            if (link == null) return;
            openGroup(activity, link.group, null);
            openLayoutEditor((SettingsActivity) activity, link.titleRes);
            return;
        }
        TrmxSettingsTree.Route route = TrmxSettingsTree.routeTo(page);
        if (route == null) return;
        SettingsActivity settings = (SettingsActivity) activity;
        if (!route.startsAtHostedPage()) {
            settings.openScreen(screenClass(activity, TrmxSettingsTree.pageOf(route.group)),
                route.group.titleRes, null);
        }
        for (int i = 0; i < route.pages.size(); i++) {
            SettingsTree.Screen screen = route.pages.get(i);
            boolean last = i == route.pages.size() - 1;
            settings.openScreen(screenClass(activity, screen.className), screen.titleRes,
                last ? landedOn(key) : null);
        }
    }

    /**
     * The keyboard editor on the launcher layout (it opens only with the layout named); saving it
     * makes it the one in use, nothing before.
     */
    static void openLayoutEditor(@NonNull SettingsActivity activity, int titleRes) {
        Bundle args = new Bundle();
        args.putString(com.termux.app.fragments.settings.termux.KeyboardLayoutEditorFragment.ARG_LAYOUT_ID, "main");
        activity.openScreen(com.termux.app.fragments.settings.termux.KeyboardLayoutEditorFragment.class, titleRes, args);
    }

    @Nullable
    private static Bundle landedOn(@Nullable String key) {
        if (key == null) return null;
        Bundle args = new Bundle();
        args.putString(SettingsActivity.EXTRA_SCROLL_TO_KEY, key);
        return args;
    }

    @SuppressWarnings("unchecked")
    @NonNull
    private static Class<? extends Fragment> screenClass(@NonNull FragmentActivity activity,
                                                         @NonNull String className) {
        try {
            return (Class<? extends Fragment>) activity.getClassLoader().loadClass(className);
        } catch (ClassNotFoundException e) {
            // TrmxSettingsTreeTest holds every page the tree names to an existing class.
            throw new IllegalStateException(className, e);
        }
    }
}
