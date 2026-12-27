package com.termux.app.help;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.VisibleForTesting;
import com.termux.R;
import com.termux.app.page.PageKind;
import com.termux.shared.termux.TermuxConstants;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The help centre's pages, as {@link HelpActivity} hosts them under its own toolbar: help home,
 * search, the glossary and one topic. Which of them is showing, what was typed and where the body
 * is scrolled to are all {@link HelpNavigation}'s, and this draws that frame and reports what was
 * tapped.
 *
 * <p>The only thing it measures for itself is its own width — bounded and centred on a wide
 * screen, filling a narrow one — and the keyboard's inset, which shortens the body.
 */
public final class HelpPanelView extends FrameLayout {

    /** Everything the reader can ask for from a page. The controller answers all of it. */
    public interface Listener {
        void onHome();
        void onSearch();
        void onQueryChanged(String text);
        /** The field wants the configured keyboard; the controller owns the input hand-off. */
        void onTextEntry(EditText field);
        void onTopic(String topicId);
        void onGlossary();
        /** Expand a term where it stands, or collapse the one already open. */
        void onTerm(String termId);
        void onExplore();
        void onShowOnScreen(String topicId);
        void onShowGesture(String topicId);
        void onLink(String url);
        void onScroll(int y);
    }

    @VisibleForTesting
    static final String DOCS_INDEX = TermuxConstants.TERMUX_LAUNCHER_DOCS_URL;
    /** Questions go to the Discord server, where the help bot answers first. */
    @VisibleForTesting
    static final String SUPPORT = TermuxConstants.TERMUX_LAUNCHER_DISCORD_URL;

    private final LinearLayout panel;
    private final ScrollView scroll;
    private final LinearLayout body;
    /** The list under a field, rebuilt on every keystroke while the field above it stays put. */
    private final LinearLayout list;
    /** The two text fields outlive a render, so typing keeps its caret and its keyboard. */
    private EditText searchField;
    private EditText filterField;
    /** Named views of the last render, so a reader's finger and a test find the same thing. */
    private final Map<String, View> named = new LinkedHashMap<>();

    /** The diagram on the topic page showing now, or null: only ever one at a time. */
    private HelpDiagramView diagram;

    private HelpStyle style;
    private HelpTopics.Text text;
    private Listener listener;
    /** The stack the last render drew, so the page can redraw itself when only it changed. */
    private HelpNavigation navigation;
    private PageKind place = PageKind.TERMINAL;
    /** The guide section on show, for the toolbar's title. */
    @androidx.annotation.Nullable private com.termux.app.assistant.PaletteGuide.Page guide;
    @androidx.annotation.Nullable private String guideId;
    /** The glossary's own filter. It is not the search query and does not outlive the page. */
    private String termFilter = "";
    private int panelWidth = -1;

    public HelpPanelView(Context context) {
        super(context);
        style = HelpStyle.of(context, place);
        text = HelpSearch.text(context);
        setBackgroundColor(style.pageColor());
        setClickable(true);
        setFocusable(true);
        // In touch mode a plain focusable is refused focus, and the strokes of a hardware keyboard
        // would go on reaching the terminal underneath while help is up.
        setFocusableInTouchMode(true);
        setContentDescription(context.getString(R.string.help_accessibility));

        panel = style.column();
        panel.setPadding(style.dp(14), style.dp(10), style.dp(14), style.dp(10));
        panel.setClickable(true);
        panel.setFocusable(true);
        addView(panel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT,
            Gravity.CENTER_HORIZONTAL));

        scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        body = style.column();
        scroll.addView(body, new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        list = style.column();

        scroll.getViewTreeObserver().addOnScrollChangedListener(() -> {
            if (listener != null && isShowing()) listener.onScroll(scroll.getScrollY());
        });
        setVisibility(GONE);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void show() {
        setVisibility(VISIBLE);
        com.termux.app.window.WindowLayers.raiseWithin(this);
        requestFocus();
        // Asked for rather than waited on: the keyboard's inset is what the body has to clear.
        requestApplyInsets();
    }

    public void hide() {
        // Nothing animates for a page nobody is reading; showing the page again starts it over.
        releaseDiagram();
        setVisibility(GONE);
    }

    public boolean isShowing() {
        return getVisibility() == VISIBLE;
    }

    // ---- rendering ---------------------------------------------------------------------------

    /** Draw the frame on top of the navigation stack. */
    public void render(HelpNavigation navigation) {
        this.navigation = navigation;
        this.place = navigation.place();
        // Re-read every pass: the dress and the accent move with the theme and the place.
        style = HelpStyle.of(getContext(), place);
        text = HelpSearch.text(getContext());
        setBackgroundColor(style.pageColor());
        named.clear();
        clearDiagram();
        body.removeAllViews();
        list.removeAllViews();
        detach(list);

        HelpNavigation.Frame frame = navigation.frame();
        switch (frame.screen) {
            case SEARCH:
                searchPage(navigation);
                break;
            case GLOSSARY:
                glossaryPage();
                break;
            case TOPIC:
                topicPage(frame);
                break;
            case GUIDE:
                guidePage(frame);
                break;
            default:
                homePage();
                break;
        }
        final int y = frame.scroll;
        scroll.scrollTo(0, y);
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    /** A keystroke: only the list under the field, so the caret and the keyboard stay where they are. */
    public void renderList(HelpNavigation navigation) {
        list.removeAllViews();
        if (navigation.screen() == HelpNavigation.Screen.SEARCH) results(navigation.query());
        else if (navigation.screen() == HelpNavigation.Screen.GLOSSARY) terms();
    }

    /** The title of the page showing now, for the screen's own toolbar. */
    public String pageTitle() {
        return navigation == null ? string(R.string.help_centre_title)
            : headerTitle(navigation.frame());
    }

    private String headerTitle(HelpNavigation.Frame frame) {
        if (frame.screen == HelpNavigation.Screen.GUIDE && guide != null) return guide.heading;
        if (frame.screen == HelpNavigation.Screen.TOPIC) {
            HelpTopics.Entry entry = HelpTopics.entry(frame.id);
            if (entry != null) return text.get(entry.titleRes);
        }
        if (frame.screen == HelpNavigation.Screen.GLOSSARY) return string(R.string.help_home_glossary);
        return string(R.string.help_centre_title);
    }

    // ---- help home ---------------------------------------------------------------------------

    private void homePage() {
        body.addView(add(string(R.string.help_search_field_hint),
            style.fieldButton(string(R.string.help_search_field_hint),
                () -> { if (listener != null) listener.onSearch(); })), style.stacked(style.dp(6)));

        // No "On this screen" section: the guide is read away from the launcher, where nothing
        // has been measured, and every topic reads on every place.
        body.addView(add(string(R.string.help_home_explore),
            style.button(string(R.string.help_home_explore), true,
                () -> { if (listener != null) listener.onExplore(); })), style.stacked(style.dp(10)));

        body.addView(style.sectionLabel(string(R.string.help_home_browse)));
        int section = 0;
        for (HelpTopics.Group group : HelpTopics.Group.values()) {
            List<HelpTopics.Entry> topics = HelpTopics.inGroup(group);
            if (topics.isEmpty()) continue;
            if (group.sectionRes != group.labelRes && group.sectionRes != section)
                body.addView(style.sectionLabel(text.get(group.sectionRes)));
            section = group.sectionRes;
            body.addView(style.groupLabel(text.get(group.labelRes)));
            for (HelpTopics.Entry entry : topics)
                body.addView(topicRow(entry, null), style.stacked(style.dp(6)));
        }

        body.addView(style.divider(), style.hairline(style.dp(14)));
        body.addView(add(string(R.string.help_home_glossary),
            style.link(string(R.string.help_home_glossary),
                () -> { if (listener != null) listener.onGlossary(); })));
        body.addView(add(string(R.string.help_docs_link),
            style.link(string(R.string.help_docs_link),
                () -> { if (listener != null) listener.onLink(DOCS_INDEX); })));
        body.addView(add(string(R.string.help_support_link),
            style.link(string(R.string.help_support_link),
                () -> { if (listener != null) listener.onLink(SUPPORT); })));
    }

    // ---- search ------------------------------------------------------------------------------

    /**
     * The search page's field takes the caret and asks for the keyboard at once: the reader who
     * tapped "Search help" has already said they want to type, and should not have to say it twice.
     */
    public void focusSearch() {
        if (searchField == null || searchField.getParent() == null) return;
        searchField.requestFocus();
        if (listener != null) listener.onTextEntry(searchField);
    }

    private void searchPage(HelpNavigation navigation) {
        if (searchField == null) {
            searchField = style.field(string(R.string.help_search_field_hint));
            watch(searchField);
        }
        detach(searchField);
        if (!searchField.getText().toString().equals(navigation.query()))
            searchField.setText(navigation.query());
        body.addView(add(string(R.string.help_search_field_hint), searchField),
            style.stacked(style.dp(6)));
        body.addView(list, style.stacked(style.dp(6)));
        results(navigation.query());
    }

    private void results(String query) {
        if (query == null || query.trim().isEmpty()) {
            list.addView(style.sectionLabel(string(R.string.help_search_suggested)));
            // Nothing is measured here, so the suggestion is where the guide itself starts.
            for (HelpTopics.Entry entry : HelpTopics.inGroup(HelpTopics.Group.FIND_YOUR_WAY))
                list.addView(topicRow(entry, null), style.stacked(style.dp(6)));
            return;
        }
        List<HelpSearch.Result> found = HelpSearch.search(query, place, text);
        if (found.isEmpty()) {
            list.addView(style.body(string(R.string.help_search_empty)));
            list.addView(add(string(R.string.help_home_browse),
                style.link(string(R.string.help_home_browse),
                    () -> { if (listener != null) listener.onHome(); })));
            list.addView(add(string(R.string.help_support_link),
                style.link(string(R.string.help_support_link),
                    () -> { if (listener != null) listener.onLink(SUPPORT); })));
            return;
        }
        for (HelpSearch.Result result : found) {
            final HelpSearch.Result found1 = result;
            list.addView(add(result.title, style.row(result.title, result.excerpt,
                kindLabel(result.kind), true, () -> open(found1))), style.stacked(style.dp(6)));
        }
    }

    private void open(HelpSearch.Result result) {
        if (listener == null) return;
        if (result.kind != HelpSearch.Kind.TERM) {
            listener.onTopic(result.id);
            return;
        }
        // A term's own answer is already in the result; its topic is where it is used.
        HelpGlossary.Term term = HelpGlossary.term(result.id);
        if (term != null && term.topicId != null) listener.onTopic(term.topicId);
        else listener.onGlossary();
    }

    private String kindLabel(HelpSearch.Kind kind) {
        if (kind == HelpSearch.Kind.TERM) return string(R.string.help_search_kind_term);
        if (kind == HelpSearch.Kind.FIX) return string(R.string.help_search_kind_fix);
        return string(R.string.help_search_kind_guide);
    }

    // ---- glossary ----------------------------------------------------------------------------

    private void glossaryPage() {
        if (filterField == null) {
            filterField = style.field(string(R.string.help_glossary_filter_hint));
            filterField.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void afterTextChanged(Editable s) {
                    termFilter = s.toString();
                    list.removeAllViews();
                    terms();
                }
            });
            focusHandOff(filterField);
        }
        detach(filterField);
        body.addView(add(string(R.string.help_glossary_filter_hint), filterField),
            style.stacked(style.dp(6)));
        body.addView(list, style.stacked(style.dp(6)));
        terms();
    }

    private void terms() {
        String needle = termFilter == null ? "" : termFilter.trim().toLowerCase();
        for (HelpGlossary.Term term : HelpGlossary.alphabetical(text)) {
            String title = text.get(term.titleRes);
            String definition = text.get(term.definitionRes);
            if (!needle.isEmpty() && !title.toLowerCase().contains(needle)
                && !definition.toLowerCase().contains(needle)) continue;
            HelpTopics.Entry topic = term.topicId == null ? null : HelpTopics.entry(term.topicId);
            final String topicId = topic == null ? null : topic.id;
            list.addView(add(title, style.row(title, definition, null, true, () -> {
                if (listener != null && topicId != null) listener.onTopic(topicId);
            })), style.stacked(style.dp(6)));
        }
    }

    // ---- one topic ---------------------------------------------------------------------------

    /** One section of the user guide, which is written in English. */
    private void guidePage(HelpNavigation.Frame frame) {
        // Read once a section: the page is drawn again on each return to it.
        if (guide == null || !frame.id.equals(guideId))
            guide = com.termux.app.assistant.PaletteGuide.markdown(getContext(), frame.id);
        guideId = frame.id;
        if (guide == null) {
            body.addView(style.body(string(R.string.help_topic_unavailable)));
            return;
        }
        if (!guide.above.isEmpty()) body.addView(style.sectionLabel(guide.above));
        com.termux.app.assistant.AssistantMarkdown.Style inline =
            new com.termux.app.assistant.AssistantMarkdown.Style(
                androidx.core.graphics.ColorUtils.setAlphaComponent(style.textColor(), 20),
                style.textColor(), style.accent, android.graphics.Typeface.MONOSPACE);
        for (com.termux.app.assistant.AssistantMarkdown.Block block
            : com.termux.app.assistant.AssistantMarkdown.parse(guide.markdown)) {
            if (block.kind == com.termux.app.assistant.AssistantMarkdown.Kind.CODE) {
                body.addView(style.command(block.text), style.stacked(style.dp(8)));
                continue;
            }
            boolean heading =
                block.kind == com.termux.app.assistant.AssistantMarkdown.Kind.HEADING;
            boolean item =
                block.kind == com.termux.app.assistant.AssistantMarkdown.Kind.LIST_ITEM;
            // The guide wraps its lines by hand; the page wraps them by its own width.
            android.text.SpannableStringBuilder copy = new android.text.SpannableStringBuilder(
                com.termux.app.assistant.AssistantMarkdown.inline(
                    block.text.replace('\n', ' '), inline));
            TextView view = heading ? style.groupLabel("") : style.body("");
            if (item) {
                String marker = block.marker + " ";
                copy.insert(0, marker);
                // Wrapped lines start where the words after the marker do.
                copy.setSpan(new android.text.style.LeadingMarginSpan.Standard(0,
                        Math.round(view.getPaint().measureText(marker))),
                    0, copy.length(), android.text.Spanned.SPAN_INCLUSIVE_EXCLUSIVE);
            }
            view.setText(copy);
            if (item) view.setPadding(style.dp(12 * block.level), view.getPaddingTop(), 0,
                view.getPaddingBottom());
            view.setLinkTextColor(style.accent);
            view.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
            body.addView(view);
        }
    }

    private void topicPage(HelpNavigation.Frame frame) {
        // By id alone: a topic reads on every place, and the page says nothing about whether its
        // control happens to be on the screen the reader came from.
        HelpTopics.Entry entry = HelpTopics.entry(frame.id);
        if (entry == null) {
            body.addView(style.body(string(R.string.help_topic_unavailable)));
            return;
        }
        body.addView(style.body(text.get(entry.summaryRes)));
        body.addView(style.instruction(text.get(entry.actionRes)));
        // Under the instruction, so the two sentences the topic is about stay together at the top
        // of the page and the drawing sits in sight of the words that name it.
        addDiagram(entry.id, text.get(entry.actionRes));
        int step = 1;
        for (Integer stepRes : entry.stepsRes) {
            body.addView(style.body(getContext().getString(R.string.help_topic_step,
                step++, text.get(stepRes))));
        }
        if (entry.command != null) {
            body.addView(style.command(entry.command), style.stacked(style.dp(8)));
            body.addView(add(string(R.string.help_copy_command),
                style.link(string(R.string.help_copy_command), () -> copy(entry.command))));
        }
        if (entry.wayBackRes != 0) body.addView(style.body(text.get(entry.wayBackRes)));

        LinearLayout actions = style.row();
        final String id = entry.id;
        if (entry.targetId != null) {
            actions.addView(add(string(R.string.help_show_on_screen),
                style.button(string(R.string.help_show_on_screen), true,
                    () -> { if (listener != null) listener.onShowOnScreen(id); })));
        }
        if (entry.gesture != null && entry.gesture != HelpGesture.NONE) {
            actions.addView(add(string(R.string.help_show_gesture),
                style.button(string(R.string.help_show_gesture), true,
                    () -> { if (listener != null) listener.onShowGesture(id); })),
                style.beside(style.dp(6)));
        }
        if (actions.getChildCount() > 0) body.addView(actions, style.stacked(style.dp(12)));

        if (!entry.relatedIds.isEmpty()) {
            body.addView(style.sectionLabel(string(R.string.help_topic_related)));
            for (String relatedId : entry.relatedIds) {
                HelpTopics.Entry related = HelpTopics.entry(relatedId);
                if (related != null) body.addView(topicRow(related, null), style.stacked(style.dp(6)));
            }
        }
        if (!entry.termIds.isEmpty()) {
            body.addView(style.sectionLabel(string(R.string.help_topic_words)));
            for (String termId : entry.termIds) {
                HelpGlossary.Term term = HelpGlossary.term(termId);
                if (term == null) continue;
                final String openId = termId;
                body.addView(add(text.get(term.titleRes), style.link(text.get(term.titleRes),
                    () -> { if (listener != null) listener.onTerm(openId); })));
                if (!termId.equals(frame.openTermId)) continue;
                // Expanded where it stands: nothing floats over what the reader was reading.
                body.addView(style.note(text.get(term.definitionRes)));
                body.addView(add(string(R.string.help_topic_open_glossary),
                    style.link(string(R.string.help_topic_open_glossary),
                        () -> { if (listener != null) listener.onGlossary(); })));
            }
        }
    }

    // ---- pieces ------------------------------------------------------------------------------

    private void copy(String command) {
        android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
            getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(null, command));
        com.termux.app.notice.AppNotice.show(getContext(), R.string.assistant_copied, false);
    }

    private View topicRow(HelpTopics.Entry entry, String label) {
        final String id = entry.id;
        return add(text.get(entry.titleRes), style.row(text.get(entry.titleRes),
            text.get(entry.summaryRes), label, true,
            () -> { if (listener != null) listener.onTopic(id); }));
    }

    private void watch(EditText field) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (listener != null) listener.onQueryChanged(s.toString());
            }
        });
        focusHandOff(field);
    }

    /** A field the reader touches asks the controller for the configured keyboard, never for one of its own. */
    private void focusHandOff(EditText field) {
        field.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && listener != null)
                listener.onTextEntry(field);
            return false;
        });
        field.setOnFocusChangeListener((view, hasFocus) -> {
            if (hasFocus && listener != null) listener.onTextEntry(field);
        });
    }

    /**
     * The drawn diagram for this topic. A topic with no drawing gets no card and no apology for
     * the missing card.
     */
    private void addDiagram(String topicId, CharSequence description) {
        if (HelpDiagrams.forTopic(topicId) == 0) return;
        HelpDiagramView card = new HelpDiagramView(getContext(), style, topicId, description);
        if (!card.hasDiagram()) return;
        diagram = card;
        body.addView(card, style.stacked(style.dp(10)));
    }

    /** Stop animating, but keep the card: the page is still the page. */
    private void releaseDiagram() {
        if (diagram != null) diagram.release();
    }

    /** The card itself is going: the body is being rebuilt, or the panel is leaving the window. */
    private void clearDiagram() {
        HelpDiagramView going = diagram;
        diagram = null;
        if (going != null) going.release();
    }

    private static void detach(View view) {
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
    }

    private View add(String name, View view) {
        named.put(name, view);
        return view;
    }

    private String string(int res) {
        return res == 0 ? "" : getContext().getString(res);
    }

    // ---- geometry ----------------------------------------------------------------------------

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // The activity's window already holds the system bars off the content, and its toolbar
        // sits above these pages: the column is centred and bounded, nothing more.
        int room = MeasureSpec.getSize(widthSpec);
        int width = Math.min(Math.max(style.dp(160), room), style.dp(HelpStyle.MAX_WIDTH_DP));
        LayoutParams params = (LayoutParams) panel.getLayoutParams();
        if (panelWidth != width) {
            panelWidth = width;
            params.width = width;
            panel.setLayoutParams(params);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void onDetachedFromWindow() {
        clearDiagram();
        super.onDetachedFromWindow();
    }

    /**
     * Nothing typed while reading reaches the terminal. There is nothing underneath to protect on
     * a screen of its own, so Back, Escape and every other key are the activity's to route.
     */
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        return super.dispatchKeyEvent(event);
    }

    /** A touch that lands on nothing clickable is not this view's to consume. */
    @Override public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    // ---- for the tests -----------------------------------------------------------------------

    /** A row, button or link of the current page by the name a reader would hear. */
    @VisibleForTesting
    View named(String name) {
        return named.get(name);
    }

    /** The diagram card of the page showing now, or null when the page has none. */
    @VisibleForTesting
    HelpDiagramView diagram() {
        return diagram;
    }

    /** Everything the current page says, for a test that cares about a sentence, not a view. */
    @VisibleForTesting
    String pageText() {
        StringBuilder out = new StringBuilder();
        collect(panel, out);
        return out.toString();
    }

    private static void collect(View view, StringBuilder out) {
        if (view instanceof TextView) out.append(((TextView) view).getText()).append('\n');
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
    }
}
