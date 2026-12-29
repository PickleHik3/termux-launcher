package com.termux.app.fragments.settings.trmx;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.app.editmode.EditModeController;
import com.termux.app.editmode.EditModeDoor;
import com.termux.app.fragments.settings.EditModeSearch;
import com.termux.app.fragments.settings.RegistryPreferenceDataStore;
import com.termux.app.fragments.settings.SettingsSearchIndex;
import com.termux.app.fragments.settings.SettingsTree;
import com.termux.R;
import com.termux.app.terminal.keybind.ActionBindings;
import com.termux.shared.termux.settings.registry.FontSizeSettingsAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the search over Trmx's Settings from its tree: each group, each setting row (its
 * declaration's title, summary and the words people say for it), each link, and the rows of v1's
 * index that live on a page a group opens. Home's hits carry "Home is off" under Use as
 * Terminal; nothing is left out for it.
 */
final class TrmxSettingsIndex {

    /** v1's Home page, whose gesture rows and terminal swipe Gestures builds. */
    private static final String HOME_PAGE =
        com.termux.app.fragments.settings.termux.HomePreferencesFragment.class.getName();

    private TrmxSettingsIndex() {}

    @NonNull
    static TrmxSettingsSearch build(@NonNull Context context) {
        return build(context, SettingsSearchIndex.get(context));
    }

    /** As {@link #build(Context)}, over v1's {@code rows}, so a caller may keep none of them. */
    @NonNull
    static TrmxSettingsSearch build(@NonNull Context context, @NonNull SettingsSearchIndex rows) {
        SettingsRegistry registry = TrmxSettings.registry(context);
        boolean homeOff = TrmxSettings.homeIsOff(context);
        List<TrmxSettingsSearch.Entry> entries = new ArrayList<>();
        String settingsTitle = context.getString(R.string.title_activity_termux_settings);
        for (TrmxSettingsTree.Group group : TrmxSettingsTree.groups()) {
            if (!TrmxSettings.shows(context, group)) continue;
            String groupTitle = context.getString(group.titleRes);
            String trail = note(context, groupTitle, group, homeOff);
            entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.GROUP, groupTitle,
                context.getString(group.summaryRes), note(context, settingsTitle, group, homeOff),
                group, null, TrmxSettingsTree.hostedPage(group), null));
            for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group)) {
                if (!TrmxSettings.has(context, item.need)) continue;
                if (item.kind == TrmxSettingsTree.Item.Kind.SETTING) {
                    SettingDeclaration declaration = registry.declaration(item.id);
                    if (declaration == null) continue;
                    if (item.page != null) {
                        // Its row stands on one of the group's older pages: found by the same words,
                        // opened there.
                        SettingsTree.Screen holder = SettingsTree.find(item.page);
                        String at = holder == null ? trail
                            : trail + SettingsSearchIndex.PATH_SEPARATOR + context.getString(holder.titleRes);
                        entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.PAGE_ROW,
                            TrmxSettingWords.name(context, declaration),
                            TrmxSettingWords.line(context, declaration) + " " + String.join(" ",
                            declaration.phrases), at, group, declaration.id, item.page,
                            TrmxSettingsTree.rowKey(item)));
                        continue;
                    }
                    entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.SETTING,
                        TrmxSettingWords.name(context, declaration),
                        TrmxSettingWords.line(context, declaration) + " " + String.join(" ",
                        declaration.phrases), trail, group, declaration.id, null, null));
                } else if (item.kind == TrmxSettingsTree.Item.Kind.LINK) {
                    int words = TrmxSettingsTree.searchWords(item.page);
                    entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.LINK,
                        context.getString(item.titleRes),
                        (item.summaryRes == 0 ? "" : context.getString(item.summaryRes))
                            + (words == 0 ? "" : " " + context.getString(words)), trail,
                        group, null, item.page, null));
                } else if (item.kind == TrmxSettingsTree.Item.Kind.ACTION) {
                    // An action row is found like Tips: a hit lands on its row of the group.
                    entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.SETTING,
                        context.getString(item.titleRes),
                        item.summaryRes == 0 ? null : context.getString(item.summaryRes), trail,
                        group, item.key(), null, null));
                } else if (item.kind == TrmxSettingsTree.Item.Kind.CARD && item.page != null) {
                    // A card row opens edit mode on its card, as a hit on one of its looks does.
                    entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.EDIT_MODE,
                        context.getString(item.titleRes),
                        item.summaryRes == 0 ? null : context.getString(item.summaryRes), trail,
                        null, null, null, null, item.page));
                }
            }
        }
        // Setup progress and Tips, the rows of System that are no declared setting (#529, #443).
        if (TrmxSettings.shows(context, TrmxSettingsTree.Group.SYSTEM)) {
            entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.SETTING,
                context.getString(R.string.setup_progress_title), null,
                context.getString(TrmxSettingsTree.Group.SYSTEM.titleRes),
                TrmxSettingsTree.Group.SYSTEM, TrmxSettingsTree.SETUP_PROGRESS_KEY, null, null));
            entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.SETTING,
                context.getString(R.string.setup_rerun_title),
                context.getString(R.string.setup_rerun_summary),
                context.getString(TrmxSettingsTree.Group.SYSTEM.titleRes),
                TrmxSettingsTree.Group.SYSTEM, TrmxSettingsTree.SETUP_AGAIN_KEY, null, null));
            entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.SETTING,
                context.getString(R.string.tips_settings_title),
                context.getString(R.string.tips_settings_summary),
                context.getString(TrmxSettingsTree.Group.SYSTEM.titleRes),
                TrmxSettingsTree.Group.SYSTEM, TrmxSettingsTree.TIPS_KEY, null, null));
        }
        // Each action on the shortcut keys page, landed on its row.
        if (TrmxSettings.shows(context, TrmxSettingsTree.Group.KEYBOARD)) {
            String trail = context.getString(TrmxSettingsTree.Group.KEYBOARD.titleRes)
                + SettingsSearchIndex.PATH_SEPARATOR + context.getString(R.string.trmx_settings_bindings_title);
            for (ActionBindings.Action action : TrmxKeyBindingsFragment.actions(context)) {
                entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.PAGE_ROW, action.title,
                    context.getString(R.string.trmx_settings_bindings_title), trail,
                    TrmxSettingsTree.Group.KEYBOARD, null, TrmxSettingsTree.BINDINGS_PAGE, action.tool));
            }
        }
        // The rows of the v1 pages the groups open, found where Trmx opens them.
        for (SettingsSearchIndex.Entry row : rows.entries()) {
            // A page a group links or hosts is found as that link or group already.
            if (row.key == null && TrmxSettingsTree.groupLinking(row.screenClass) != null) continue;
            // v1's Home rows a group builds (Home's gestures, the terminal swipe) are found on
            // that group's page, landed on the row.
            TrmxSettingsTree.Group holding = HOME_PAGE.equals(row.screenClass)
                ? TrmxSettingsTree.groupHoldingHomeRow(row.key) : null;
            if (holding != null) {
                if (TrmxSettings.shows(context, holding)) {
                    entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.SETTING, row.title,
                        row.breadcrumb, note(context, context.getString(holding.titleRes), holding, homeOff),
                        holding, row.key, null, null));
                }
                continue;
            }
            String screenClass = row.screenClass;
            // An editor opens from the row on its page (one app's page needs the app).
            SettingsTree.Screen screen = SettingsTree.find(screenClass);
            if (row.key == null && screen != null && screen.editor) continue;
            TrmxSettingsTree.Route route = TrmxSettingsTree.routeTo(screenClass);
            if (route == null || !TrmxSettings.shows(context, route.group)) continue;
            StringBuilder trail = new StringBuilder(context.getString(route.group.titleRes));
            // A page's trail ends at the page above it; a row's at its own page.
            int end = row.key == null ? route.pages.size() - 1 : route.pages.size();
            for (SettingsTree.Screen page : route.pages.subList(0, end)) {
                if (page.className.equals(TrmxSettingsTree.hostedPage(route.group))) continue;
                trail.append(SettingsSearchIndex.PATH_SEPARATOR).append(context.getString(page.titleRes));
            }
            // A row that holds a setting of the group's (the AI page switch, on the Assistant's page) is
            // found as that setting already.
            TrmxSettingsTree.Item held = row.key == null ? null
                : TrmxSettingsTree.setting(RegistryPreferenceDataStore.ROWS.get(row.key));
            if (held != null && screenClass.equals(held.page)) continue;
            // Found by its title, where it is, and the words its page gave it to be found by.
            String words = row.searchTerms().isEmpty() ? row.breadcrumb : row.breadcrumb + " " + row.searchTerms();
            entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.PAGE_ROW, row.title,
                words, note(context, trail.toString(), route.group, homeOff), route.group,
                null, screenClass, row.key));
        }
        // Edit mode's door and controls, each opening edit mode on its card (#454). Home's card
        // hides under Use as Terminal only, and its hits say so.
        for (SettingsSearchIndex.Entry control : EditModeSearch.all(context)) {
            // A setting Settings has a row for is found there once, not again as edit mode's control.
            if (control.key != null && TrmxSettings.shows(context, control.key)) continue;
            if (FontSizeSettingsAdapter.FONT_SIZE.equals(control.key)) continue;
            String card = EditModeDoor.extraOf(control.screenClass);
            boolean door = control.key == null && EditModeDoor.AT_REST.equals(card);
            String trail = homeOff && EditModeDoor.cardOf(card) == EditModeController.Card.HOME
                ? context.getString(R.string.trmx_settings_home_off_note, control.breadcrumb)
                : control.breadcrumb;
            entries.add(new TrmxSettingsSearch.Entry(TrmxSettingsSearch.Kind.EDIT_MODE, control.title,
                door ? EditModeSearch.DOOR_WORDS : EditModeSearch.wordsOf(control.key), trail, null, control.key, null, null, card));
        }
        return new TrmxSettingsSearch(entries);
    }

    @NonNull
    private static String note(@NonNull Context context, @NonNull String trail,
                               @NonNull TrmxSettingsTree.Group group, boolean homeOff) {
        return homeOff && group == TrmxSettingsTree.Group.HOME
            ? context.getString(R.string.trmx_settings_home_off_note, trail) : trail;
    }
}
