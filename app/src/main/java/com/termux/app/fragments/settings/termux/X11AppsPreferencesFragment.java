package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.activity.OnBackPressedCallback;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;
import androidx.preference.PreferenceViewHolder;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.AppIconPreference;
import com.termux.app.fragments.settings.SettingsRowIcons;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.SettingsSearchPreference;
import com.termux.app.x11.LinuxAppCatalog;
import com.termux.app.x11.LinuxAppIcons;
import com.termux.app.x11.X11AppSettingsResolver;
import com.termux.app.x11.X11AppSettingsStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Every installed Linux app, one row each, opening that app's own page
 * ({@link X11AppPreferencesFragment}). An app whose settings differ from the display's names them.
 *
 * <p>Opened with {@link SettingsActivity#EXTRA_INITIAL_PLACE} naming a window's app (its id or
 * window class, as a window's settings button sends it), it goes on to that app's page once the
 * list is read, so Back comes to the list.
 *
 * <p>Built at runtime because the rows are the install's, like the page it replaces. The
 * catalogue and the icons are read off the main thread; coming back to the page only re-reads
 * the store, never rescans.
 *
 * <p>A search field over the list narrows it by name. Holding an app selects it; taps then add or
 * take away apps, and a bar at the bottom hides the selected apps from the app drawer or shows
 * them again. Back, the bar's close button or an action ends the selection.
 */
@Keep
public final class X11AppsPreferencesFragment extends MaterialPreferenceFragment {

    static final String KEY_PREFIX = SettingsRowIcons.LINUX_APP_KEY_PREFIX;
    /** The app still to open, kept across a recreate. */
    private static final String STATE_OPEN = "x11_apps_open";
    /** What was searched for and the apps selected, kept across a recreate (the phone turned). */
    private static final String STATE_QUERY = "x11_apps_query";
    private static final String STATE_SELECTED = "x11_apps_selected";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService loadExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "x11-apps-load");
        thread.setDaemon(true);
        return thread;
    });
    @Nullable private X11AppSettingsStore store;
    private boolean bound;
    /** The app whose page opens once the list is read; null once it has, or for none. */
    @Nullable private String openOnBind;
    /** The apps the list shows, once read; null until then. */
    @Nullable private List<LinuxAppCatalog.LinuxApp> listed;

    static final String KEY_SEARCH = "x11_apps_search";
    static final String KEY_NO_MATCH = "x11_apps_no_match";

    /** Where the list comes from; a test puts its own apps here. */
    @VisibleForTesting
    static Supplier<List<LinuxAppCatalog.LinuxApp>> sCatalog =
        () -> LinuxAppCatalog.scan(LinuxAppCatalog.roots());

    /** What the search field holds; kept across a re-read of the list. */
    @NonNull private String query = "";
    /** The selected apps' ids, in the order they were picked; empty when not selecting. */
    @NonNull private final Set<String> selected = new LinkedHashSet<>();
    @Nullable private View selectionBar;
    @Nullable private TextView selectionCount;
    @Nullable private View hideButton;
    @Nullable private View showButton;
    /** Back ends the selection before it leaves the page. */
    private final OnBackPressedCallback endSelectionOnBack = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            endSelection();
        }
    };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(context);
        setPreferenceScreen(screen);
        store = new X11AppSettingsStore(context);
        Bundle args = getArguments();
        if (savedInstanceState != null) {
            openOnBind = savedInstanceState.getString(STATE_OPEN);
            query = savedInstanceState.getString(STATE_QUERY, "");
            List<String> ids = savedInstanceState.getStringArrayList(STATE_SELECTED);
            if (ids != null) selected.addAll(ids);
        } else if (args != null) openOnBind = args.getString(SettingsActivity.EXTRA_INITIAL_PLACE);

        Preference loading = new Preference(context);
        loading.setKey("x11_apps_loading");
        loading.setTitle(R.string.settings_x11_apps_loading);
        loading.setSelectable(false);
        screen.addPreference(loading);
        SettingsLayoutUtils.applyScreenLayout(this);
        loadAsync(context.getApplicationContext());
    }

    /** The list, with the selection bar over its bottom edge (hidden until an app is held). */
    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             Bundle savedInstanceState) {
        View list = super.onCreateView(inflater, container, savedInstanceState);
        FrameLayout frame = new FrameLayout(inflater.getContext());
        frame.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(list, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT));
        View bar = inflater.inflate(R.layout.settings_linux_apps_selection_bar, frame, false);
        // The layout's own parameters, so its margins hold; only the gravity is added.
        FrameLayout.LayoutParams barParams = (FrameLayout.LayoutParams) bar.getLayoutParams();
        barParams.gravity = Gravity.BOTTOM;
        frame.addView(bar, barParams);
        bar.setVisibility(View.GONE);
        selectionBar = bar;
        selectionCount = bar.findViewById(R.id.linux_apps_selection_count);
        hideButton = bar.findViewById(R.id.linux_apps_selection_hide);
        showButton = bar.findViewById(R.id.linux_apps_selection_show);
        bar.findViewById(R.id.linux_apps_selection_close).setOnClickListener(v -> endSelection());
        hideButton.setOnClickListener(v -> setSelectedHidden(true));
        showButton.setOnClickListener(v -> setSelectedHidden(false));
        // On its side with the keyboard up there is no room for both the list and the bar.
        frame.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) v.post(this::placeBar);
        });
        return frame;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(),
            endSelectionOnBack);
        showSelection();
    }

    @Override
    public void onDestroyView() {
        selectionBar = null;
        selectionCount = null;
        hideButton = null;
        showButton = null;
        super.onDestroyView();
    }

    @Override
    public boolean onPreferenceTreeClick(@NonNull Preference preference) {
        String id = appIdOf(preference);
        if (id != null && !selected.isEmpty()) {
            toggle(id);
            return true;
        }
        return super.onPreferenceTreeClick(preference);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.settings_x11_apps_title);
        if (bound) refreshTags();
        openWanted();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (openOnBind != null) outState.putString(STATE_OPEN, openOnBind);
        outState.putString(STATE_QUERY, query);
        outState.putStringArrayList(STATE_SELECTED, new ArrayList<>(selected));
    }

    @Override
    public void onDestroy() {
        loadExecutor.shutdownNow();
        super.onDestroy();
    }

    private void loadAsync(@NonNull Context appContext) {
        loadExecutor.execute(() -> {
            List<LinuxAppCatalog.LinuxApp> apps;
            try {
                apps = new ArrayList<>(sCatalog.get());
            } catch (RuntimeException e) {
                apps = new ArrayList<>();
            }
            apps.sort(Comparator.comparing((LinuxAppCatalog.LinuxApp app) -> app.name,
                String.CASE_INSENSITIVE_ORDER));
            List<Drawable> icons = new ArrayList<>(apps.size());
            for (LinuxAppCatalog.LinuxApp app : apps) icons.add(iconOf(appContext, app));
            List<LinuxAppCatalog.LinuxApp> sorted = apps;
            handler.post(() -> bind(sorted, icons));
        });
    }

    @Nullable
    private static Drawable iconOf(@NonNull Context context, @NonNull LinuxAppCatalog.LinuxApp app) {
        try {
            File file = LinuxAppIcons.find(app);
            return file == null ? null : LinuxAppIcons.load(context.getResources(), file);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private void bind(@NonNull List<LinuxAppCatalog.LinuxApp> apps, @NonNull List<Drawable> icons) {
        if (!isAdded()) return;
        PreferenceScreen screen = getPreferenceScreen();
        X11AppSettingsStore kept = store;
        if (screen == null || kept == null) return;
        screen.removeAll();
        bound = true;
        Context context = screen.getContext();
        if (!apps.isEmpty()) {
            SettingsSearchPreference search = new SettingsSearchPreference(context, null);
            search.setKey(KEY_SEARCH);
            search.setHint(context.getString(R.string.settings_x11_apps_search_hint));
            search.setQuery(query);
            search.setOnQueryChangedListener(this::onQueryChanged);
            screen.addPreference(search);
        }
        if (apps.isEmpty()) {
            Preference empty = new Preference(context);
            empty.setKey("x11_apps_empty");
            empty.setTitle(R.string.settings_x11_apps_empty);
            empty.setSelectable(false);
            screen.addPreference(empty);
        }
        for (int i = 0; i < apps.size(); i++) {
            LinuxAppCatalog.LinuxApp app = apps.get(i);
            // An app's own icon keeps its colours; without one the row wears the settings glyph.
            Preference row = icons.get(i) != null ? new AppRow(context, this) : new GlyphAppRow(context, this);
            row.setKey(KEY_PREFIX + app.id);
            row.setTitle(app.name);
            if (icons.get(i) != null) row.setIcon(icons.get(i));
            row.setFragment(X11AppPreferencesFragment.class.getName());
            row.getExtras().putString(X11AppPreferencesFragment.ARG_ID, app.id);
            row.getExtras().putString(X11AppPreferencesFragment.ARG_NAME, app.name);
            row.getExtras().putBoolean(X11AppPreferencesFragment.ARG_DESKTOP, app.session);
            row.getExtras().putBoolean(X11AppPreferencesFragment.ARG_WAYLAND_DESKTOP,
                app.waylandSession
                    || com.termux.app.x11.DesktopsPage.isWaylandSession(app.session, app.desktopNames));
            row.setSummary(tag(context, kept, app.id));
            screen.addPreference(row);
        }
        Preference noMatch = new Preference(context);
        noMatch.setKey(KEY_NO_MATCH);
        noMatch.setTitle(R.string.settings_x11_apps_no_match);
        noMatch.setSelectable(false);
        screen.addPreference(noMatch);
        SettingsLayoutUtils.applyScreenLayout(this);
        listed = apps;
        // An app that went with the re-read leaves the selection.
        Set<String> ids = new LinkedHashSet<>();
        for (LinuxAppCatalog.LinuxApp app : apps) ids.add(app.id);
        selected.retainAll(ids);
        applyQuery();
        showSelection();
        openWanted();
    }

    /** The apps whose list was handed in, as the background read would hand them. */
    @VisibleForTesting
    boolean isBound() {
        return bound;
    }

    private void onQueryChanged(@NonNull String typed) {
        query = typed;
        applyQuery();
    }

    /** Shows the apps whose name has every word of the query; the no-match line when none does. */
    private void applyQuery() {
        PreferenceScreen screen = getPreferenceScreen();
        if (screen == null) return;
        boolean any = false;
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference row = screen.getPreference(i);
            if (appIdOf(row) == null) continue;
            boolean shown = matches(row.getTitle(), query);
            if (row.isVisible() != shown) row.setVisible(shown);
            any |= shown;
        }
        Preference noMatch = screen.findPreference(KEY_NO_MATCH);
        if (noMatch != null) {
            boolean shown = !any && !query.trim().isEmpty();
            if (noMatch.isVisible() != shown) noMatch.setVisible(shown);
        }
    }

    /** Whether {@code name} holds every word of {@code query}, any case; an empty query matches all. */
    @VisibleForTesting
    static boolean matches(@Nullable CharSequence name, @NonNull String query) {
        String haystack = name == null ? "" : name.toString().toLowerCase(Locale.ROOT);
        for (String word : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!word.isEmpty() && !haystack.contains(word)) return false;
        }
        return true;
    }

    @Nullable
    private static String appIdOf(@NonNull Preference row) {
        String key = row.getKey();
        return key != null && key.startsWith(KEY_PREFIX) ? key.substring(KEY_PREFIX.length()) : null;
    }

    /** A hold on an app: starts selecting with it, or adds or takes it away while selecting. */
    @VisibleForTesting
    void onAppHeld(@NonNull String appId) {
        toggle(appId);
    }

    private void toggle(@NonNull String appId) {
        // Picking apps comes after searching for them: the keyboard gives its room back.
        View page = getView();
        android.view.inputmethod.InputMethodManager ime = !selected.isEmpty() || page == null ? null
            : page.getContext().getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (ime != null) ime.hideSoftInputFromWindow(page.getWindowToken(), 0);
        if (!selected.remove(appId)) selected.add(appId);
        showSelection();
    }

    private void endSelection() {
        if (selected.isEmpty()) return;
        selected.clear();
        showSelection();
    }

    /** Hides the selected apps from the app drawer, or shows them again, and ends the selection. */
    @VisibleForTesting
    void setSelectedHidden(boolean hidden) {
        X11AppSettingsStore kept = store;
        if (kept == null || selected.isEmpty()) return;
        for (String id : selected) kept.setHiddenInDrawer(id, hidden);
        selected.clear();
        refreshTags();
        showSelection();
    }

    /** Which drawer actions the selection offers: Hide while any is shown, Show while any is hidden. */
    @VisibleForTesting
    boolean[] drawerActions() {
        X11AppSettingsStore kept = store;
        int hidden = 0;
        if (kept != null) for (String id : selected) if (kept.hiddenInDrawer(id)) hidden++;
        return new boolean[] {!selected.isEmpty() && hidden < selected.size(), hidden > 0};
    }

    /** Marks the selected rows and shows or hides the bar to match. */
    private void showSelection() {
        PreferenceScreen screen = getPreferenceScreen();
        if (screen != null) {
            for (int i = 0; i < screen.getPreferenceCount(); i++) {
                Preference row = screen.getPreference(i);
                String id = appIdOf(row);
                if (row instanceof Selectable) ((Selectable) row).setSelected(id != null && selected.contains(id));
            }
        }
        boolean selecting = !selected.isEmpty();
        endSelectionOnBack.setEnabled(selecting);
        View bar = selectionBar;
        if (bar == null) return;
        placeBar();
        if (selectionCount != null) {
            selectionCount.setText(getResources().getQuantityString(R.plurals.settings_x11_apps_selected,
                selected.size(), selected.size()));
        }
        boolean[] actions = drawerActions();
        if (hideButton != null) hideButton.setVisibility(actions[0] ? View.VISIBLE : View.GONE);
        if (showButton != null) showButton.setVisibility(actions[1] ? View.VISIBLE : View.GONE);
        // The last rows scroll clear of the bar while it shows.
        RecyclerView list = getListView();
        if (list != null) {
            bar.post(() -> {
                int base = Math.round(24f * list.getResources().getDisplayMetrics().density);
                int extra = bar.getVisibility() == View.VISIBLE ? bar.getHeight() : 0;
                list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), list.getPaddingRight(), base + extra);
            });
        }
    }

    /** The bar shows while apps are selected and it leaves the list at least its own height. */
    private void placeBar() {
        View bar = selectionBar;
        if (bar == null) return;
        int room = ((View) bar.getParent()).getHeight();
        boolean fits = room == 0 || room >= 2 * bar.getHeight();
        bar.setVisibility(selected.isEmpty() ? View.GONE : fits ? View.VISIBLE : View.INVISIBLE);
    }

    /** A row that shows whether it is selected. */
    interface Selectable {
        void setSelected(boolean selected);
    }

    /**
     * Binds a row's selection: a hold starts or changes it, and a selected row wears a check in
     * place of its icon. {@code restTint} is the icon's tint when not selected (null keeps an
     * app's own colours).
     */
    static void bindSelection(@NonNull PreferenceViewHolder holder, @NonNull Preference row,
                              @NonNull X11AppsPreferencesFragment page, boolean selected,
                              @Nullable ColorStateList restTint) {
        holder.itemView.setOnLongClickListener(v -> {
            String id = appIdOf(row);
            if (id == null) return false;
            page.onAppHeld(id);
            return true;
        });
        holder.itemView.setActivated(selected);
        View icon = holder.findViewById(android.R.id.icon);
        if (!(icon instanceof ImageView)) return;
        ImageView image = (ImageView) icon;
        if (selected) {
            image.setImageResource(R.drawable.ic_symbol_check_circle);
            image.setImageTintList(ColorStateList.valueOf(com.google.android.material.color.MaterialColors
                .getColor(image, androidx.appcompat.R.attr.colorPrimary)));
        } else {
            image.setImageTintList(restTint);
        }
    }

    /** An app row with the app's own icon, kept in its own colours. */
    static final class AppRow extends AppIconPreference implements Selectable {
        @NonNull private final X11AppsPreferencesFragment page;
        private boolean selected;

        AppRow(@NonNull Context context, @NonNull X11AppsPreferencesFragment page) {
            super(context);
            this.page = page;
        }

        @Override
        public void setSelected(boolean selected) {
            if (this.selected == selected) return;
            this.selected = selected;
            notifyChanged();
        }

        @Override
        public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
            super.onBindViewHolder(holder);
            bindSelection(holder, this, page, selected, null);
        }
    }

    /** An app row with no icon of its own: it wears the settings glyph, tinted as glyphs are. */
    static final class GlyphAppRow extends Preference implements Selectable {
        @NonNull private final X11AppsPreferencesFragment page;
        private boolean selected;

        GlyphAppRow(@NonNull Context context, @NonNull X11AppsPreferencesFragment page) {
            super(context);
            this.page = page;
        }

        @Override
        public void setSelected(boolean selected) {
            if (this.selected == selected) return;
            this.selected = selected;
            notifyChanged();
        }

        @Override
        public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
            super.onBindViewHolder(holder);
            View icon = holder.findViewById(android.R.id.icon);
            ColorStateList rest = null;
            if (icon instanceof ImageView) {
                // The layout's own glyph tint, read once per view before a check can replace it.
                Object kept = icon.getTag(R.id.linux_apps_selection_bar);
                if (kept == null) {
                    rest = ((ImageView) icon).getImageTintList();
                    icon.setTag(R.id.linux_apps_selection_bar, rest == null ? Boolean.FALSE : rest);
                } else if (kept instanceof ColorStateList) {
                    rest = (ColorStateList) kept;
                }
            }
            bindSelection(holder, this, page, selected, rest);
        }
    }

    /**
     * Opens the page of the app a window asked for, once the list is read and the page can
     * change screens: a list read while Settings is away waits for its return.
     */
    private void openWanted() {
        String wanted = openOnBind;
        List<LinuxAppCatalog.LinuxApp> apps = listed;
        PreferenceScreen screen = getPreferenceScreen();
        if (wanted == null || apps == null || screen == null || !isAdded() || !isResumed()
            || getParentFragmentManager().isStateSaved()) return;
        openOnBind = null;
        String id = X11AppSettingsResolver.appIdFor(apps, wanted);
        Preference row = id == null ? null : screen.findPreference(KEY_PREFIX + id);
        if (row != null) onPreferenceTreeClick(row);
    }


    /** Re-reads the store for every row; the catalogue stays as it was. */
    private void refreshTags() {
        PreferenceScreen screen = getPreferenceScreen();
        X11AppSettingsStore kept = store;
        if (screen == null || kept == null) return;
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference row = screen.getPreference(i);
            String key = row.getKey();
            if (key == null || !key.startsWith(KEY_PREFIX)) continue;
            row.setSummary(tag(row.getContext(), kept, key.substring(KEY_PREFIX.length())));
        }
    }

    /**
     * What differs for the app, named the way its page names each row and in the page's order
     * ("Display server: X11 · Touch mode"); nothing when it all follows the display.
     */
    @VisibleForTesting
    @Nullable
    static CharSequence tag(@NonNull Context context, @NonNull X11AppSettingsStore store,
                            @NonNull String appId) {
        List<String> names = new ArrayList<>();
        for (X11AppSettingsStore.Setting setting : store.differing(appId)) {
            names.add(nameOf(context, store, appId, setting));
        }
        return names.isEmpty() ? null : android.text.TextUtils.join(" · ", names);
    }

    @NonNull
    private static String nameOf(@NonNull Context context, @NonNull X11AppSettingsStore store,
                                 @NonNull String appId, @NonNull X11AppSettingsStore.Setting setting) {
        switch (setting) {
            case OPENS_IN:
                // Where it opens is the one worth naming: it decides which kind of pane the app gets.
                return context.getString(R.string.settings_x11_apps_tag_opens_in, context.getString(
                    store.display(appId) == com.termux.app.wayland.LinuxDisplayBackend.Choice.X11
                        ? R.string.settings_linux_display_x11 : R.string.settings_linux_display_wayland));
            case VIA_X11: return context.getString(R.string.settings_x11_app_via_x11_title);
            case GRAPHICS: return context.getString(R.string.settings_x11_app_graphics_title);
            case TOUCH_MODE: return context.getString(R.string.settings_x11_app_touch_title);
            case SCALE: return context.getString(R.string.settings_x11_app_scale_title);
            case OPACITY: return context.getString(R.string.settings_x11_app_opacity_title);
            case PASTE_SHORTCUT: return context.getString(R.string.settings_x11_paste_shortcut_title);
            case HIDDEN: default: return context.getString(R.string.settings_x11_apps_tag_hidden);
        }
    }
}
