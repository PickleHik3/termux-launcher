package com.termux.app.help;

import android.content.Context;
import android.content.Intent;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.termux.R;
import com.termux.app.page.PageKind;
import com.termux.shared.interact.ShareUtils;

/**
 * The help centre, as its own screen. Everything the reader reads — help home, search, the
 * glossary, a term, one topic with its clip — is the same {@link HelpPanelView} the sheet used,
 * hosted under an ordinary toolbar: Up, the page's title, and Search.
 *
 * <p>It is a reading screen and nothing else. It measures no control, borrows no keyboard and
 * changes nothing about the launcher: the three things that do happen on the launcher — explore a
 * screen, show one control, play its gesture — finish this screen with an action in its result,
 * and {@code TermuxActivity} runs them and brings the reader back to the page they left.
 */
public final class HelpActivity extends AppCompatActivity {

    /** Which place the reader came from, as a {@link PageKind} name; absent = TERMINAL. */
    public static final String EXTRA_PLACE = "com.termux.app.help.extra.PLACE";
    /** The topic to open on, and the topic an action in the result is about; absent = home. */
    public static final String EXTRA_TOPIC = "com.termux.app.help.extra.TOPIC";
    /** A page stack from {@link HelpNavigation#saveState()}, in and out. */
    public static final String EXTRA_NAVIGATION = "com.termux.app.help.extra.NAVIGATION";
    /** What the reader asked the launcher for, in the result: one of the three actions below. */
    public static final String EXTRA_ACTION = "com.termux.app.help.extra.ACTION";

    /** Explore the whole screen the reader came from. */
    public static final String ACTION_EXPLORE = "explore";
    /** Point at one control on that screen. */
    public static final String ACTION_SHOW_ON_SCREEN = "show_on_screen";
    /** Point at it and play its gesture. */
    public static final String ACTION_SHOW_GESTURE = "show_gesture";

    /** A user-guide section to read, {@code Page.md#anchor}. */
    private static final String EXTRA_GUIDE = "com.termux.app.help.extra.GUIDE";

    private static final String STATE_NAVIGATION = "help_navigation";
    private static final int MENU_SEARCH = 1;

    /** The whole guide, opened on a place; a topic id opens that page, null opens home. */
    public static Intent intent(Context context, @Nullable PageKind place,
                                @Nullable String topicId, @Nullable Bundle navigation) {
        Intent intent = new Intent(context, HelpActivity.class);
        if (place != null) intent.putExtra(EXTRA_PLACE, place.name());
        if (topicId != null) intent.putExtra(EXTRA_TOPIC, topicId);
        if (navigation != null) intent.putExtra(EXTRA_NAVIGATION, navigation);
        return intent;
    }

    /** The user guide's section at {@code target}, on the help screen. */
    public static Intent guideIntent(Context context, String target) {
        return new Intent(context, HelpActivity.class).putExtra(EXTRA_GUIDE, target);
    }

    private final HelpNavigation navigation = new HelpNavigation();
    private HelpPanelView panel;
    private Toolbar toolbar;

    @Override protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle saved = savedInstanceState == null ? null
            : savedInstanceState.getBundle(STATE_NAVIGATION);
        if (saved == null) saved = getIntent() == null ? null
            : getIntent().getBundleExtra(EXTRA_NAVIGATION);
        if (!navigation.restoreState(saved)) openFromIntent();

        HelpStyle style = HelpStyle.of(this, navigation.place());
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(style.pageColor());
        root.setFitsSystemWindows(true);

        toolbar = new Toolbar(this);
        toolbar.setBackgroundColor(style.pageColor());
        toolbar.setTitleTextColor(style.textColor());
        toolbar.setNavigationContentDescription(R.string.help_back_action);
        root.addView(toolbar, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        panel = new HelpPanelView(this);
        panel.setListener(listener);
        root.addView(panel, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        applySystemBars(style);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        tintNavigationIcon(style);
        panel.show();
        render();
    }

    /** What the Intent asks for: one topic, or the whole guide from its home page. */
    private void openFromIntent() {
        Intent intent = getIntent();
        PageKind place = place(intent == null ? null : intent.getStringExtra(EXTRA_PLACE));
        String topicId = intent == null ? null : intent.getStringExtra(EXTRA_TOPIC);
        String guide = intent == null ? null : intent.getStringExtra(EXTRA_GUIDE);
        if (guide != null) navigation.openGuide(place, guide);
        else if (topicId != null && HelpTopics.entry(topicId) != null) navigation.openTopic(place, topicId);
        else navigation.open(place);
    }

    @Override protected void onStart() {
        super.onStart();
        // A clip decodes only while its page is on screen.
        if (panel != null && !panel.isShowing()) {
            panel.show();
            render();
        }
    }

    @Override protected void onStop() {
        if (panel != null) panel.hide();
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBundle(STATE_NAVIGATION, navigation.saveState());
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        MenuItem search = menu.add(Menu.NONE, MENU_SEARCH, Menu.NONE,
            R.string.help_search_field_hint);
        search.setIcon(R.drawable.ic_symbol_search);
        search.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        tintMenuIcon(search);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == MENU_SEARCH) {
            openSearch();
            return true;
        }
        if (item.getItemId() == android.R.id.home) {
            // Up is Back: the pages are a stack, and at the root of it help is done.
            goBack();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override public void onBackPressed() {
        goBack();
    }

    /** An open definition first, then one page, then the screen itself. */
    private void goBack() {
        if (navigation.frame().openTermId != null) {
            navigation.closeTerm();
            render();
            return;
        }
        if (navigation.back()) {
            render();
            return;
        }
        finish();
    }

    private void openSearch() {
        navigation.search();
        render();
        panel.focusSearch();
    }

    private void render() {
        panel.render(navigation);
        // Through the activity's own title: the support action bar owns the toolbar's, and sets
        // it from here after onCreate has run.
        setTitle(panel.pageTitle());
    }

    /**
     * The three things that only the launcher can do. The screen finishes with what was asked for
     * and the page stack it was asked from, and the launcher brings the reader back to it.
     */
    private void finishWith(String action, @Nullable String topicId) {
        Intent data = new Intent();
        data.putExtra(EXTRA_ACTION, action);
        if (topicId != null) data.putExtra(EXTRA_TOPIC, topicId);
        data.putExtra(EXTRA_NAVIGATION, navigation.saveState());
        if (getCallingActivity() == null) {
            // Opened from Settings, the palette or a shortcut: nobody is waiting for a result, so
            // the ask goes to the launcher itself, which is the only thing that can run it. It is
            // the home activity and a single task, so this is the one instance of it coming
            // forward, never a second.
            Intent launcher = new Intent(this, com.termux.app.TermuxActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtras(data);
            startActivity(launcher);
            finish();
            return;
        }
        setResult(RESULT_OK, data);
        finish();
    }

    private final HelpPanelView.Listener listener = new HelpPanelView.Listener() {
        @Override public void onHome() {
            navigation.home();
            render();
        }

        @Override public void onSearch() { openSearch(); }

        @Override public void onQueryChanged(String text) {
            navigation.setQuery(text);
            // Only the results move; the field keeps its caret and the keyboard stays up.
            panel.renderList(navigation);
        }

        @Override public void onTextEntry(EditText field) {
            // The system keyboard, asked for plainly: nothing here borrows the launcher's.
            InputMethodManager manager = (InputMethodManager)
                getSystemService(Context.INPUT_METHOD_SERVICE);
            if (manager != null) manager.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        }

        @Override public void onTopic(String topicId) {
            // A row may name a topic by the target id the explorer knows it as; one lookup
            // answers both, and by id alone so every topic reads on every place.
            HelpTopics.Entry entry = HelpTopics.entry(topicId);
            navigation.topic(entry == null ? topicId : entry.id);
            render();
        }

        @Override public void onGlossary() {
            navigation.glossary();
            render();
        }

        @Override public void onTerm(String termId) {
            if (termId != null && termId.equals(navigation.frame().openTermId))
                navigation.closeTerm();
            else navigation.openTerm(termId);
            render();
        }

        @Override public void onExplore() { finishWith(ACTION_EXPLORE, null); }

        @Override public void onShowOnScreen(String topicId) {
            finishWith(ACTION_SHOW_ON_SCREEN, topicId);
        }

        @Override public void onShowGesture(String topicId) {
            finishWith(ACTION_SHOW_GESTURE, topicId);
        }

        @Override public void onLink(String url) { ShareUtils.openUrl(HelpActivity.this, url); }

        @Override public void onScroll(int y) { navigation.setScroll(y); }
    };

    private static PageKind place(@Nullable String name) {
        if (name == null) return PageKind.TERMINAL;
        // Old intents and saved states name Home "WIDGETS".
        if ("WIDGETS".equals(name)) return PageKind.HOME;
        for (PageKind page : PageKind.values()) if (page.name().equals(name)) return page;
        return PageKind.TERMINAL;
    }

    /**
     * The system bars take the page's colour and icons that read on it: the page is dressed from
     * the launcher's own colours, which the theme's bars know nothing of.
     */
    private void applySystemBars(HelpStyle style) {
        Window window = getWindow();
        int page = style.pageColor();
        window.setStatusBarColor(page);
        window.setNavigationBarColor(page);
        boolean light = ColorUtils.calculateLuminance(page) > 0.5;
        WindowInsetsControllerCompat bars =
            WindowCompat.getInsetsController(window, toolbar);
        bars.setAppearanceLightStatusBars(light);
        bars.setAppearanceLightNavigationBars(light);
    }

    /** The toolbar is dressed from the launcher's own colours, so its glyphs are dressed too. */
    private void tintNavigationIcon(HelpStyle style) {
        Drawable icon = toolbar.getNavigationIcon();
        if (icon != null) icon.setColorFilter(style.textColor(), PorterDuff.Mode.SRC_IN);
    }

    private void tintMenuIcon(MenuItem item) {
        Drawable icon = item.getIcon();
        if (icon == null) return;
        icon.setColorFilter(HelpStyle.of(this, navigation.place()).textColor(),
            PorterDuff.Mode.SRC_IN);
    }

    // ---- for the tests -----------------------------------------------------------------------

    @VisibleForTesting
    HelpPanelView panel() {
        return panel;
    }

    @VisibleForTesting
    HelpNavigation navigation() {
        return navigation;
    }

    @VisibleForTesting
    String title() {
        CharSequence title = getTitle();
        return title == null ? "" : title.toString();
    }

    /** The Search action as the toolbar holds it, for a test that wants to press it. */
    @VisibleForTesting
    @Nullable MenuItem searchMenuItem() {
        return toolbar == null ? null : toolbar.getMenu().findItem(MENU_SEARCH);
    }
}
