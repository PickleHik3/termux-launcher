package com.termux.app.fragments.settings.terl;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.app.editmode.EditModeController;
import com.termux.app.editmode.EditModeDoor;
import com.termux.app.fragments.settings.EditModeSearch;
import com.termux.app.fragments.settings.SettingsSearchIndex;
import com.termux.app.fragments.settings.SettingsTree;
import com.termux.R;
import com.termux.app.terminal.keybind.ActionBindings;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the search over Terl's Settings from its tree: each group, each setting row (its
 * declaration's title, summary and the words people say for it), each link, and the rows of v1's
 * index that live on a page a group opens. Home's hits carry "Home is off" under Use Terl as
 * Terminal; nothing is left out for it.
 */
final class TerlSettingsIndex {

    private TerlSettingsIndex() {}

    @NonNull
    static TerlSettingsSearch build(@NonNull Context context) {
        SettingsRegistry registry = TerlSettings.registry(context);
        boolean homeOff = TerlSettings.homeIsOff(context);
        List<TerlSettingsSearch.Entry> entries = new ArrayList<>();
        String settingsTitle = context.getString(R.string.title_activity_termux_settings);
        for (TerlSettingsTree.Group group : TerlSettingsTree.groups()) {
            if (!TerlSettings.shows(context, group)) continue;
            String groupTitle = context.getString(group.titleRes);
            String trail = note(context, groupTitle, group, homeOff);
            entries.add(new TerlSettingsSearch.Entry(TerlSettingsSearch.Kind.GROUP, groupTitle,
                context.getString(group.summaryRes), note(context, settingsTitle, group, homeOff),
                group, null, TerlSettingsTree.hostedPage(group), null));
            for (TerlSettingsTree.Item item : TerlSettingsTree.items(group)) {
                if (!TerlSettings.has(context, item.need)) continue;
                if (item.kind == TerlSettingsTree.Item.Kind.SETTING) {
                    SettingDeclaration declaration = registry.declaration(item.id);
                    if (declaration == null) continue;
                    entries.add(new TerlSettingsSearch.Entry(TerlSettingsSearch.Kind.SETTING,
                        declaration.title, declaration.summary + " " + String.join(" ",
                        declaration.phrases), trail, group, declaration.id, null, null));
                } else if (item.kind == TerlSettingsTree.Item.Kind.LINK) {
                    entries.add(new TerlSettingsSearch.Entry(TerlSettingsSearch.Kind.LINK,
                        context.getString(item.titleRes),
                        item.summaryRes == 0 ? null : context.getString(item.summaryRes), trail,
                        group, null, item.page, null));
                } else if (item.kind == TerlSettingsTree.Item.Kind.ACTION) {
                    // An action row is found like Tips: a hit lands on its row of the group.
                    entries.add(new TerlSettingsSearch.Entry(TerlSettingsSearch.Kind.SETTING,
                        context.getString(item.titleRes),
                        item.summaryRes == 0 ? null : context.getString(item.summaryRes), trail,
                        group, item.key(), null, null));
                } else if (item.kind == TerlSettingsTree.Item.Kind.CARD && item.page != null) {
                    // A card row opens edit mode on its card, as a hit on one of its looks does.
                    entries.add(new TerlSettingsSearch.Entry(TerlSettingsSearch.Kind.EDIT_MODE,
                        context.getString(item.titleRes),
                        item.summaryRes == 0 ? null : context.getString(item.summaryRes), trail,
                        null, null, null, null, item.page));
                }
            }
        }
        // Tips, the one row of System that is no declared setting (#443).
        if (TerlSettings.shows(context, TerlSettingsTree.Group.SYSTEM)) {
            entries.add(new TerlSettingsSearch.Entry(TerlSettingsSearch.Kind.SETTING,
                context.getString(R.string.tips_settings_title),
                context.getString(R.string.tips_settings_summary),
                context.getString(TerlSettingsTree.Group.SYSTEM.titleRes),
                TerlSettingsTree.Group.SYSTEM, TerlSettingsTree.TIPS_KEY, null, null));
        }
        // Each action on the shortcut keys page, landed on its row.
        if (TerlSettings.shows(context, TerlSettingsTree.Group.KEYBOARD)) {
            String trail = context.getString(TerlSettingsTree.Group.KEYBOARD.titleRes)
                + SettingsSearchIndex.PATH_SEPARATOR + context.getString(R.string.terl_settings_bindings_title);
            for (ActionBindings.Action action : TerlKeyBindingsFragment.actions(context)) {
                entries.add(new TerlSettingsSearch.Entry(TerlSettingsSearch.Kind.PAGE_ROW, action.title,
                    context.getString(R.string.terl_settings_bindings_title), trail,
                    TerlSettingsTree.Group.KEYBOARD, null, TerlSettingsTree.BINDINGS_PAGE, action.tool));
            }
        }
        // The rows of the v1 pages the groups open, found where Terl opens them.
        for (SettingsSearchIndex.Entry row : SettingsSearchIndex.get(context).entries()) {
            // A page a group links or hosts is found as that link or group already.
            if (row.key == null && TerlSettingsTree.groupLinking(row.screenClass) != null) continue;
            // Home's gesture rows stand on Gestures' own page under Terl.
            String screenClass = com.termux.app.fragments.settings.termux.HomeGesturesPreferencesFragment
                .holds(row.screenClass, row.key)
                ? com.termux.app.fragments.settings.termux.HomeGesturesPreferencesFragment.class.getName()
                : row.screenClass;
            // An editor opens from the row on its page (one app's page needs the app).
            SettingsTree.Screen screen = SettingsTree.find(screenClass);
            if (row.key == null && screen != null && screen.editor) continue;
            TerlSettingsTree.Route route = TerlSettingsTree.routeTo(screenClass);
            if (route == null || !TerlSettings.shows(context, route.group)) continue;
            StringBuilder trail = new StringBuilder(context.getString(route.group.titleRes));
            // A page's trail ends at the page above it; a row's at its own page.
            int end = row.key == null ? route.pages.size() - 1 : route.pages.size();
            for (SettingsTree.Screen page : route.pages.subList(0, end)) {
                if (page.className.equals(TerlSettingsTree.hostedPage(route.group))) continue;
                trail.append(SettingsSearchIndex.PATH_SEPARATOR).append(context.getString(page.titleRes));
            }
            entries.add(new TerlSettingsSearch.Entry(TerlSettingsSearch.Kind.PAGE_ROW, row.title,
                row.breadcrumb, note(context, trail.toString(), route.group, homeOff), route.group,
                null, screenClass, row.key));
        }
        // Edit mode's door and controls, each opening edit mode on its card (#454). Home's card
        // hides under Use Terl as Terminal, and its hits say so.
        for (SettingsSearchIndex.Entry control : EditModeSearch.all(context)) {
            // A setting Settings has a row for is found there once, not again as edit mode's control.
            if (control.key != null && TerlSettingsTree.setting(control.key) != null) continue;
            String card = EditModeDoor.extraOf(control.screenClass);
            boolean door = control.key == null && EditModeDoor.AT_REST.equals(card);
            String trail = homeOff && EditModeController.Card.HOME.name().equals(card)
                ? context.getString(R.string.terl_settings_home_off_note, control.breadcrumb)
                : control.breadcrumb;
            entries.add(new TerlSettingsSearch.Entry(TerlSettingsSearch.Kind.EDIT_MODE, control.title,
                door ? EditModeSearch.DOOR_WORDS : EditModeSearch.wordsOf(control.key), trail, null, control.key, null, null, card));
        }
        return new TerlSettingsSearch(entries);
    }

    @NonNull
    private static String note(@NonNull Context context, @NonNull String trail,
                               @NonNull TerlSettingsTree.Group group, boolean homeOff) {
        return homeOff && group == TerlSettingsTree.Group.HOME
            ? context.getString(R.string.terl_settings_home_off_note, trail) : trail;
    }
}
