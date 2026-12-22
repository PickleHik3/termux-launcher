package com.termux.app.terminal;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.launcher.AppOpen;
import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.data.LauncherRankingEngine;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.launcherctl.LauncherToolRegistry;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The rows the palette leads with when the Trmx control bar's search opens it
 * (#435): with nothing typed an All apps row, then
 * Terminal (Terminal itself, then the launcher's Assistant), Linux apps (Display among them, as in
 * the drawer) and Android apps; typing filters all three with the drawer's ranking, drops All apps,
 * and offers Appearance for "edit" or "appearance". Each app row says at its end what a tap does
 * ({@link AppOpen.Hint}), and a tap opens the app as the desktop does ({@link AppOpen}): the open
 * window when there is one.
 *
 * <p>The arrangement is pure; the projection to palette rows reads only strings.
 */
final class CommandPaletteTrmxSet {

    /** Display-only grouping keys, not registry categories. */
    static final String CATEGORY_LEAD = "terl";
    /** Window jump rows a typed search lists. */
    static final int MAX_WINDOW_ROWS = 3;
    static final String CATEGORY_TERMINAL = "terl_terminal";
    static final String CATEGORY_ANDROID_APPS = "android_apps";

    /** Rows the Trmx host runs, under names the registry does not know. */
    static final String TOOL_ALL_APPS = "terl.all_apps";
    static final String TOOL_EDIT_LOOK = "terl.edit_look";

    /** The fuzzy-match floor the drawer's search and the palette's Apps section use. */
    static final int TOLERANCE = 70;

    /** Where a row lives; a search lists them in one ranked list, with no headers. */
    enum Section {
        EDIT_LOOK, ALL_APPS, TERMINAL, LINUX, ANDROID
    }

    /** One listed row: Appearance and All apps have no app. */
    static final class Row {
        @NonNull final Section section;
        @Nullable final LauncherAppEntry entry;

        Row(@NonNull Section section, @Nullable LauncherAppEntry entry) {
            this.section = section;
            this.entry = entry;
        }
    }

    /** Null until asked for; empty when nothing answers for the phone's settings. */
    @Nullable private static volatile Optional<ComponentName> sAndroidSettings;

    private CommandPaletteTrmxSet() {}

    /** The section an app is listed in. */
    @NonNull
    static Section sectionOf(@NonNull LauncherAppEntry entry) {
        if (LauncherEntries.isEntry(entry.appRef)) {
            return LauncherEntries.DISPLAY.equals(LauncherEntries.idOf(entry.appRef))
                ? Section.LINUX : Section.TERMINAL;
        }
        return AppOpen.targetOf(entry.appRef) == AppOpen.Target.LINUX_APP ? Section.LINUX : Section.ANDROID;
    }

    /**
     * Whether typing {@code query} offers the Appearance row (#442): at least two letters starting
     * "edit" or "appearance" (so "ed", "edit", "appear" do, "editor" and "dit" do not).
     */
    static boolean offersEditLook(@NonNull String query) {
        String typed = query.trim().toLowerCase(Locale.ROOT);
        return typed.length() >= 2 && ("edit".startsWith(typed) || "appearance".startsWith(typed));
    }

    /**
     * Whether {@code app} is this launcher's own Android entry: the palette is already the
     * launcher, so it never offers to open it. Terminal, Display and the Assistant live under
     * {@code LauncherEntries.PACKAGE}, not the app's package, and stay.
     */
    static boolean isLauncherItself(@NonNull Context context, @Nullable LauncherAppEntry app) {
        return app != null && app.appRef != null
            && context.getPackageName().equals(app.appRef.packageName);
    }

    /**
     * Android's own Settings, named so in search: Trmx has settings too, and two rows that both
     * say "Settings" leave the tap to luck.
     */
    static boolean isAndroidSettings(@NonNull Context context, @NonNull LauncherAppEntry app) {
        if (app.appRef == null || LauncherEntries.isEntry(app.appRef)) return false;
        ComponentName settings = androidSettingsActivity(context);
        return settings != null && settings.getPackageName().equals(app.appRef.packageName)
            && settings.getClassName().equals(app.appRef.activityName);
    }

    @Nullable
    private static LauncherAppEntry androidSettings(@NonNull Context context,
                                                    @NonNull List<LauncherAppEntry> apps) {
        for (LauncherAppEntry app : apps) if (isAndroidSettings(context, app)) return app;
        return null;
    }

    /** The launcher activity of whatever answers for the phone's settings; asked for once. */
    @Nullable
    private static ComponentName androidSettingsActivity(@NonNull Context context) {
        Optional<ComponentName> known = sAndroidSettings;
        if (known == null) {
            PackageManager packages = context.getPackageManager();
            ComponentName answers = new Intent(Settings.ACTION_SETTINGS).resolveActivity(packages);
            Intent launch = answers == null ? null
                : packages.getLaunchIntentForPackage(answers.getPackageName());
            known = Optional.ofNullable(launch == null ? null : launch.getComponent());
            sAndroidSettings = known;
        }
        return known.orElse(null);
    }

    /**
     * The one list a typed query shows: the apps matching {@code query} (the drawer's filter, each
     * scored by {@link CommandPaletteAppMatch}) ranked together with {@code others} (the actions,
     * sessions and contacts the caller scored) by {@link CommandPaletteRanking#rank}, so match
     * level decides first and use only orders rows within a level. No headers: an app row says
     * what it is in its own subtitle and how a tap opens it in its hint. At most {@code limit}
     * rows; Appearance, when {@code editLook} and the query offers it, leads and counts toward
     * the limit. {@code appsByKey} receives each listed app by its row's icon key, for artwork.
     */
    @NonNull
    static List<CommandPaletteFilter.Entry> rankSearch(
        @NonNull Context context, @NonNull List<LauncherAppEntry> apps, @NonNull String query,
        boolean editLook, @NonNull List<CommandPaletteRanking.Candidate> others,
        @NonNull Map<String, Double> appUsage, @NonNull Map<String, Double> rowUsage,
        @NonNull Map<String, CommandPaletteQueryMemory.Remembered> remembered,
        @NonNull WindowOpen windowOpen, @NonNull Map<String, String> shortcuts, int limit,
        @NonNull Map<String, LauncherAppEntry> appsByKey) {
        String typed = query.trim();
        List<CommandPaletteRanking.Candidate> candidates = new ArrayList<>(others);
        LauncherAppEntry settings = androidSettings(context, apps);
        if (!typed.isEmpty()) {
            List<LauncherAppEntry> matches =
                new ArrayList<>(LauncherRankingEngine.filterAndRank(apps, typed, TOLERANCE));
            // The name search gives it finds it too, not only its own label.
            boolean named = settings != null && context.getString(R.string.palette_android_settings)
                .toLowerCase(Locale.ROOT).startsWith(typed.toLowerCase(Locale.ROOT));
            if (named && !matches.contains(settings)) matches.add(settings);
            for (LauncherAppEntry app : matches) {
                if (isLauncherItself(context, app)) continue;
                int score = CommandPaletteAppMatch.score(app, typed);
                if (named && app == settings)
                    score = Math.max(score, CommandPaletteFilter.SCORE_TITLE_PREFIX);
                if (score <= 0) continue;
                Row row = new Row(sectionOf(app), app);
                CommandPaletteFilter.Entry entry = entryFor(context, row,
                    hintText(context, hintOf(row, windowOpen)), shortcuts);
                candidates.add(new CommandPaletteRanking.Candidate(entry,
                    CommandPaletteRanking.Source.APP, score));
            }
        }
        List<CommandPaletteFilter.Entry> ranked =
            CommandPaletteRanking.rank(candidates, appUsage, rowUsage, remembered);
        List<CommandPaletteFilter.Entry> out = new ArrayList<>(Math.min(ranked.size(), limit) + 1);
        if (editLook && offersEditLook(typed)) {
            Row row = new Row(Section.EDIT_LOOK, null);
            out.add(entryFor(context, row, hintText(context, hintOf(row, windowOpen)), shortcuts));
        }
        int windows = 0;
        for (CommandPaletteFilter.Entry entry : ranked) {
            if (out.size() >= limit) break;
            // Open windows are many and often alike: a search lists the first few, so they never
            // fill the list; a query that names one still finds it.
            if (CommandPalettePlaceRows.CATEGORY_WINDOWS.equals(entry.category)
                && ++windows > MAX_WINDOW_ROWS) continue;
            out.add(entry);
        }
        Map<String, LauncherAppEntry> byId = new java.util.HashMap<>();
        for (LauncherAppEntry app : apps) byId.put(app.appRef.stableId(), app);
        for (CommandPaletteFilter.Entry entry : out) {
            LauncherAppEntry app = entry.isAppRow() && entry.iconKey != null
                ? byId.get(entry.iconKey) : null;
            if (app != null) appsByKey.put(entry.iconKey, app);
        }
        return out;
    }

    /** What a tap on {@code row} does to a window, as its end says it. */
    @NonNull
    static AppOpen.Hint hintOf(@NonNull Row row, @NonNull WindowOpen windowOpen) {
        if (row.section == Section.EDIT_LOOK) return AppOpen.Hint.NONE;
        if (row.entry == null) return AppOpen.hint(true, AppOpen.Action.NONE);
        AppOpen.Target target = AppOpen.targetOf(row.entry.appRef);
        return AppOpen.hint(false, AppOpen.tap(target, windowOpen.test(target, row.entry)));
    }

    /** Whether a window of an app is open on the desktop. */
    interface WindowOpen {
        boolean test(@NonNull AppOpen.Target target, @NonNull LauncherAppEntry entry);
    }

    /** The words a row's end says for {@code hint}; empty for none. */
    @NonNull
    static String hintText(@NonNull Context context, @NonNull AppOpen.Hint hint) {
        switch (hint) {
            case OPEN_DRAWER: return context.getString(R.string.palette_trmx_hint_open_drawer);
            case NEW_WINDOW: return context.getString(R.string.palette_trmx_hint_new_window);
            case OPEN: return context.getString(R.string.palette_trmx_hint_open);
            default: return "";
        }
    }

    @NonNull
    static String categoryOf(@NonNull Section section) {
        switch (section) {
            case TERMINAL: return CATEGORY_TERMINAL;
            case LINUX: return TerminalCommandPalette.CATEGORY_LINUX_APPS;
            case ANDROID: return CATEGORY_ANDROID_APPS;
            default: return CATEGORY_LEAD;
        }
    }

    /**
     * {@code row} as a palette row ending in {@code hint}. An app row is an app row in every other
     * way ({@code app.launch} by stable id, its icon, its bound chord, held to bind a key); only
     * its tap goes through the Trmx host ({@link #runHostRow}).
     */
    @NonNull
    static CommandPaletteFilter.Entry entryFor(@NonNull Context context, @NonNull Row row,
                                               @NonNull String hint,
                                               @NonNull Map<String, String> shortcuts) {
        if (row.section == Section.EDIT_LOOK)
            return hostRow(TOOL_EDIT_LOOK, context.getString(R.string.palette_trmx_edit_look),
                context.getString(R.string.palette_trmx_edit_look_hint), hint);
        if (row.entry == null)
            return hostRow(TOOL_ALL_APPS, context.getString(R.string.palette_trmx_all_apps),
                context.getString(R.string.palette_trmx_all_apps_hint), hint);
        LauncherAppEntry app = row.entry;
        String stableId = app.appRef.stableId();
        JSONObject arguments = new JSONObject();
        try {
            arguments.put("query", stableId);
        } catch (JSONException ignored) {
        }
        String subtitle;
        if (LauncherEntries.isEntry(app.appRef))
            subtitle = context.getString(R.string.palette_launcher_entry_row_subtitle);
        else if (row.section == Section.LINUX)
            subtitle = context.getString(R.string.palette_linux_app_row_subtitle);
        else subtitle = context.getString(R.string.palette_app_row_subtitle, app.appRef.packageName);
        String stroke = shortcuts.get(stableId);
        return new CommandPaletteFilter.Entry(LauncherToolRegistry.TOOL_APP_LAUNCH,
            isAndroidSettings(context, app) ? context.getString(R.string.palette_android_settings)
                : app.label == null ? "" : app.label, subtitle, categoryOf(row.section),
            stroke == null ? Collections.<String>emptyList() : Collections.singletonList(stroke),
            true, null, false, LauncherToolRegistry.ToolRisk.MEDIUM, arguments, null, null,
            stableId).withHint(hint);
    }

    @NonNull
    private static CommandPaletteFilter.Entry hostRow(@NonNull String tool, @NonNull String title,
                                                      @NonNull String subtitle,
                                                      @NonNull String hint) {
        return new CommandPaletteFilter.Entry(tool, title, subtitle, CATEGORY_LEAD,
            Collections.<String>emptyList(), true, null, false,
            LauncherToolRegistry.ToolRisk.LOW, null).withHint(hint);
    }

    /** Whether {@code toolName} is a row only the Trmx host runs. */
    static boolean isHostRow(@NonNull String toolName) {
        return TOOL_ALL_APPS.equals(toolName) || TOOL_EDIT_LOOK.equals(toolName);
    }

    /** Finds the app a row's stable id names, or null. */
    interface AppLookup {
        @Nullable LauncherAppEntry find(@NonNull String stableId);
    }

    /**
     * Runs a row the Trmx host owns: Appearance, All apps, and every app row (the bar's search and
     * its strip open an app as the desktop does). False for any other row, for an app row off the
     * desktop (v1), and for an app the catalogue no longer has, which the caller hands to the
     * dispatcher.
     */
    static boolean runHostRow(@NonNull CommandPaletteFilter.Entry entry,
                              @NonNull CommandPaletteTrmxHost host, @NonNull AppLookup apps) {
        if (TOOL_EDIT_LOOK.equals(entry.toolName)) {
            host.openEditMode();
            return true;
        }
        if (TOOL_ALL_APPS.equals(entry.toolName)) {
            host.openDrawer();
            return true;
        }
        // Off the desktop an app row is the dispatcher's app.launch, the one launch path there.
        if (!host.desktopOn() || !entry.isAppRow() || entry.arguments == null) return false;
        String stableId = entry.arguments.optString("query", "");
        LauncherAppEntry app = stableId.isEmpty() ? null : apps.find(stableId);
        if (app == null) return false;
        host.open(app);
        return true;
    }

    private static boolean isTerminal(@NonNull LauncherAppEntry entry) {
        return LauncherEntries.TERMINAL.equals(LauncherEntries.idOf(entry.appRef));
    }
}
