package com.termux.app.terminal.keybind;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;

import com.termux.R;

import java.util.List;

/**
 * The Trmx key's hint strip on screen (ADR 0042): a glass panel in the sheets layer resting on the
 * bar and the keyboard, the screen's width less a gap each side. Each group of bindings is a
 * capsule across the strip: its title, small, in a column all the capsules share, then its
 * key-and-word pairs from one line ({@link PairFlow}). It shows one layer, the plain keys or the shifted ones, and its foot names
 * the held leader. It fits its room by {@link TrmxHintCardFit}: rows and type stepped down to a
 * floor, and a scroll with a visible cue only when it still does not fit. It takes no focus and no
 * touch outside itself, so the hold that raised it keeps working underneath; a tap on a key fires
 * that chord, as a second finger on the keyboard does, and the row of a chord that ran lights for
 * a beat as the strip goes.
 */
public final class TrmxHintCardView extends FrameLayout implements TrmxHintCardPresenter.Surface {

    /** What the card asks of the activity. */
    public interface Host {
        /** The sheets layer the card stands in; null while there is none. */
        @Nullable ViewGroup sheetsHost();

        /** The card's bottom edge in {@code host}'s coordinates: above the bar and the keyboard. */
        int floorPx(@NonNull ViewGroup host);

        /**
         * How far the card keeps clear of {@code host}'s left and right edges for the bar standing
         * down a side (the landscape rail), {@code {left, right}} px ({@link TrmxHintCardFit#sideClearPx});
         * none by default.
         */
        @NonNull
        default int[] sideClearPx(@NonNull ViewGroup host) {
            return new int[] {0, 0};
        }

        /** The card's top edge in {@code host}'s coordinates: under Android's status bar. */
        default int topPx(@NonNull ViewGroup host) {
            androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(host);
            if (insets == null) return host.getPaddingTop();
            int[] at = new int[2];
            host.getLocationInWindow(at);
            int bars = androidx.core.view.WindowInsetsCompat.Type.statusBars()
                | androidx.core.view.WindowInsetsCompat.Type.displayCutout();
            return Math.max(host.getPaddingTop(), insets.getInsets(bars).top - at[1]);
        }

        /** The sheets' glass at {@code radiusPx}, cut for {@code anchor}; null for the plain fill. */
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);

        float cornerRadiusPx();

        /** The ink the card's words wear on its glass, until it stands somewhere. */
        int ink();

        /**
         * The ink for the card's words where {@code card} stands: its glass is clear, so it
         * follows what shows through. {@link #ink} until told.
         */
        default int inkAt(@NonNull View card) {
            return ink();
        }

        /**
         * Which way Split ({@code otherWay}: Split the other way) would split the focused pane
         * now: true side by side, false one over the other, null when that is not known or it
         * would not split. The strip names the key by it.
         */
        @Nullable
        default Boolean splitGoesBeside(boolean otherWay) {
            return null;
        }

        /** The colour the keys are written in; the ink by default. */
        default int accent() {
            return ink();
        }

        boolean isReducedMotionEnabled();

        /** A cap was tapped: fires the leader chord {@code chord} (the stroke after the leader). */
        void fire(@NonNull String chord);
    }

    private static final float GAP_DP = 6f;
    /** The room kept between the card and the bar (or the keyboard) under it: the bar's glass edge shows. */
    static final float FLOOR_GAP_DP = 8f;
    private static final float PAD_DP = 8f;
    /** A pair's height, at the roomiest step. */
    private static final float ROW_DP = 24f;
    /** The room between two capsules, between two pairs in one, and between its title and its pairs. */
    private static final float CAPSULE_GAP_DP = 5f;
    private static final float PAIR_GAP_DP = 8f;
    private static final float TITLE_GAP_DP = 8f;
    private static final float CAPSULE_PAD_DP = 10f;
    /** How long the row of a chord that ran stays lit before the strip goes. */
    private static final long LIT_MS = 160L;
    /** The cue that the card scrolls: its last rows fade out over this. */
    private static final float CUE_DP = 28f;
    private static final float SLIDE_DP = 24f;
    private static final long ENTER_MS = 200L;
    private static final long EXIT_MS = 140L;

    @NonNull private final Host mHost;
    /** The ink the words wear ({@link #reink}); the theme's until the card stands somewhere. */
    private int mInk;
    /** What the card shows, kept so a new ink can dress it again. */
    @Nullable private String mShownLeader;
    @Nullable private List<TrmxHintCard.Section> mShownSections;
    private boolean mShownShift;
    private boolean mShownMore;
    private final float mDensity;
    @NonNull private final CardScroll mScroll;
    @NonNull private final LinearLayout mContent;

    public TrmxHintCardView(@NonNull Context context, @NonNull Host host) {
        super(context);
        mHost = host;
        mInk = host.ink();
        mDensity = context.getResources().getDisplayMetrics().density;
        // Passive: the card is no window that takes keys, and a touch beside it is not its.
        setFocusable(false);
        setClickable(false);
        mScroll = new CardScroll(context);
        mScroll.setVerticalScrollBarEnabled(false);
        mScroll.setClickable(true);
        mContent = new LinearLayout(context);
        mContent.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(PAD_DP);
        mContent.setPadding(pad, pad, pad, dp(6f));
        mScroll.addView(mContent, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(mScroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        mScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.post(this::dress);
            else if (l != ol || t != ot) v.post(this::reink);
        });
    }

    // ---------------------------------------------------------------- Surface

    @Override
    public void show(@NonNull String leaderName, @NonNull List<TrmxHintCard.Section> sections,
                     boolean shift, boolean more) {
        ViewGroup host = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : mHost.sheetsHost();
        if (host == null || host.getWidth() <= 0 || host.getHeight() <= 0) return;
        mShownLeader = leaderName;
        mShownSections = sections;
        mShownShift = shift;
        mShownMore = more;
        boolean entering = getParent() == null || mLeaving;
        int gap = dp(GAP_DP);
        // Beside the rail, never over it.
        int[] clear = mHost.sideClearPx(host);
        int width = Math.max(0, host.getWidth() - clear[0] - clear[1] - 2 * gap);
        int top = Math.max(0, mHost.topPx(host)) + gap;
        int floor = Math.max(top, Math.min(host.getHeight(), mHost.floorPx(host)) - dp(FLOOR_GAP_DP));
        // Never past the status bar, however little room is left: the strip scrolls instead.
        int room = floor - top;
        mScroll.mMaxHeight = room;
        String foot = shift ? getContext().getString(R.string.trmx_hints_foot_shift, leaderName)
            : more ? getContext().getString(R.string.trmx_hints_foot_more, leaderName) : leaderName;
        TrmxHintCardFit.Choice fit = TrmxHintCardFit.choose(room, step -> {
            populate(foot, sections, shift, step);
            mContent.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            return mContent.getMeasuredHeight();
        });
        if (fit.step != mStep) populate(foot, sections, shift, fit.step);
        showScrollCue(fit.scrolls);
        // It rests on the floor: the bar, or the keyboard.
        LayoutParams params = new LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM | Gravity.START);
        params.leftMargin = clear[0] + gap;
        params.bottomMargin = host.getHeight() - floor;
        if (getParent() == null) {
            host.addView(this, params);
        } else {
            setLayoutParams(params);
        }
        // A card on its way out comes back as a new one does.
        if (entering) animateIn();
    }

    @Override
    public void light(@NonNull String chord) {
        View pair = mPairs.get(chord);
        if (pair == null || mHost.isReducedMotionEnabled()) return;
        GradientDrawable lit = new GradientDrawable();
        lit.setCornerRadius(dp(7f));
        lit.setColor(ColorUtils.setAlphaComponent(mHost.accent(), 0x4D));
        pair.setBackground(lit);
        mLit = true;
    }

    @Override
    public void hide() {
        ViewGroup parent = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (parent == null) return;
        animate().cancel();
        if (mHost.isReducedMotionEnabled()) {
            parent.removeView(this);
            return;
        }
        mLeaving = true;
        // A row lit by the chord that ran is seen before the strip sinks back.
        animate().alpha(0f).translationY(dp(SLIDE_DP) / 2f).setDuration(EXIT_MS)
            .setStartDelay(mLit ? LIT_MS : 0L).withEndAction(this::finishLeaving).start();
    }

    /** The end of the way out: the card leaves its host. Nothing when it came back or is already gone. */
    private void finishLeaving() {
        if (!mLeaving) return;
        mLeaving = false;
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        setAlpha(1f);
        setTranslationY(0f);
    }

    @Override
    public boolean isShowing() {
        // A card on its way out is gone already: a new hold shows it again.
        return getParent() != null && getAlpha() > 0f && !mLeaving;
    }

    private boolean mLeaving;
    /** A row is lit for the chord that ran; cleared when the strip is drawn again. */
    private boolean mLit;

    private void animateIn() {
        animate().cancel();
        mLeaving = false;
        if (mHost.isReducedMotionEnabled()) {
            setAlpha(1f);
            setTranslationY(0f);
            return;
        }
        // It rises from the floor it rests on.
        setAlpha(0f);
        setTranslationY(dp(SLIDE_DP));
        animate().alpha(1f).translationY(0f).setStartDelay(0L).setDuration(ENTER_MS)
            .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        animate().cancel();
        if (mLeaving) {
            // Its way out was cut short (a new pane re-attaches the layers): it stays unseen and
            // still leaving, and goes for good when it is attached again. Standing it back up
            // here left a card on screen that no hold owned.
            setAlpha(0f);
            return;
        }
        setAlpha(1f);
        setTranslationY(0f);
    }

    // ---------------------------------------------------------------- content

    /** The step the card's rows and type stand at now ({@link TrmxHintCardFit#STEPS}). */
    private float mStep = -1f;
    private boolean mScrolls;

    /** A card that still does not fit at the floor step scrolls, and shows that it does. */
    private void showScrollCue(boolean scrolls) {
        mScrolls = scrolls;
        mScroll.setVerticalScrollBarEnabled(scrolls);
        mScroll.setScrollbarFadingEnabled(!scrolls);
        mScroll.setVerticalFadingEdgeEnabled(scrolls);
        mScroll.setFadingEdgeLength(scrolls ? dp(CUE_DP) : 0);
        if (!scrolls) mScroll.scrollTo(0, 0);
    }

    /** Whether the card scrolls with its cue showing (it did not fit at the floor step), for tests. */
    boolean scrollsWithCue() {
        return mScrolls && mScroll.isVerticalScrollBarEnabled() && !mScroll.isScrollbarFadingEnabled();
    }

    /** The step the card stands at, for tests. */
    float step() {
        return mStep;
    }

    /** Every pair in reading order, for the test helpers. */
    @NonNull private final java.util.List<ViewGroup> mReading = new java.util.ArrayList<>();
    /** The pair each chord's key stands in, for {@link #light}. */
    @NonNull private final java.util.Map<String, View> mPairs = new java.util.HashMap<>();
    /** Each capsule's title, in order. */
    @NonNull private final java.util.List<TextView> mTitles = new java.util.ArrayList<>();
    @Nullable private TextView mFoot;

    private void populate(@NonNull String foot, @NonNull List<TrmxHintCard.Section> sections,
                          boolean shift, float step) {
        mContent.removeAllViews();
        mReading.clear();
        mPairs.clear();
        mTitles.clear();
        mLit = false;
        mStep = step;
        int ink = mInk;
        int accent = mHost.accent();
        int titleWidth = 0;
        int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        for (TrmxHintCard.Section section : sections) {
            // A capsule: its title in a column every capsule shares, then its pairs from one line.
            LinearLayout capsule = new LinearLayout(getContext());
            capsule.setOrientation(LinearLayout.HORIZONTAL);
            capsule.setPadding(dp(CAPSULE_PAD_DP), dp(2f), dp(CAPSULE_PAD_DP), dp(2f));
            GradientDrawable fill = new GradientDrawable();
            fill.setCornerRadius(dp(13f));
            fill.setColor(ColorUtils.setAlphaComponent(ink, 0x12));
            capsule.setBackground(fill);
            TextView title = text(getContext().getString(groupTitle(section.group))
                .toUpperCase(java.util.Locale.ROOT), ink, TrmxHintCardFit.typeSp(10f, step), true);
            title.setLetterSpacing(0.07f);
            title.setTextColor(ColorUtils.setAlphaComponent(ink, 0x73));
            title.setGravity(Gravity.CENTER_VERTICAL);
            title.setMinHeight(dp(ROW_DP * step));
            androidx.core.view.ViewCompat.setAccessibilityHeading(title, true);
            title.measure(free, free);
            titleWidth = Math.max(titleWidth, title.getMeasuredWidth());
            capsule.addView(title);
            mTitles.add(title);
            PairFlow pairs = new PairFlow(getContext(), dp(PAIR_GAP_DP));
            for (TrmxHintCard.Row row : section.rows) {
                ViewGroup pair = pair(row, labelOf(row), ink, accent, shift, step);
                pairs.addView(pair);
                mReading.add(pair);
            }
            LinearLayout.LayoutParams pairsParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            pairsParams.leftMargin = dp(TITLE_GAP_DP);
            capsule.addView(pairs, pairsParams);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (mContent.getChildCount() > 0) params.topMargin = dp(CAPSULE_GAP_DP);
            mContent.addView(capsule, params);
        }
        for (TextView title : mTitles)
            title.setLayoutParams(new LinearLayout.LayoutParams(titleWidth, ViewGroup.LayoutParams.WRAP_CONTENT));
        mFoot = text(foot, ink, TrmxHintCardFit.typeSp(10.5f, step), true);
        mFoot.setTextColor(ColorUtils.setAlphaComponent(ink, 0x80));
        mFoot.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams footParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footParams.topMargin = dp(5f);
        mContent.addView(mFoot, footParams);
    }

    /** How many capsules the strip holds now, for tests. */
    int capsuleCount() {
        return mTitles.size();
    }

    /** How many capsules' pairs run past one line now, for tests. */
    int wrappedCapsules() {
        int wrapped = 0;
        for (TextView title : mTitles)
            if (((PairFlow) ((ViewGroup) title.getParent()).getChildAt(1)).lineCount() > 1) wrapped++;
        return wrapped;
    }

    /** The capsules' titles as drawn, for tests. */
    @NonNull
    java.util.List<String> titleTexts() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (TextView title : mTitles) out.add(title.getText().toString());
        return out;
    }

    /** The strip's foot, for tests. */
    @NonNull
    String footText() {
        return mFoot == null ? "" : mFoot.getText().toString();
    }

    /** One action: its keys in the accent, then its words. */
    @NonNull
    private ViewGroup pair(@NonNull TrmxHintCard.Row row, @NonNull String label, int ink, int accent,
                           boolean shift, float step) {
        LinearLayout pair = new LinearLayout(getContext());
        pair.setOrientation(LinearLayout.HORIZONTAL);
        pair.setGravity(Gravity.CENTER_VERTICAL);
        pair.setMinimumHeight(dp(ROW_DP * step));
        pair.setPadding(dp(2f), 0, dp(2f), 0);
        String only = null;
        int chords = 0;
        for (TrmxHintCard.Cap cap : row.caps) {
            if (cap.chord != null) {
                only = cap.chord;
                chords++;
            }
            // The strip's foot says Shift is down: its rows do not each say it again.
            if (shift && cap.chord == null && TrmxHintCard.SHIFT_CAP.equals(cap.text)) continue;
            TextView face = text(cap.text, accent, TrmxHintCardFit.typeSp(12f, step), true);
            // Letters and named keys in the fixed-width face; a glyph (↵, an arrow) keeps the
            // default one, where it is drawn at the letters' size.
            if (cap.text.charAt(0) < 0x80) face.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            face.setGravity(Gravity.CENTER);
            face.setPadding(dp(2f), 0, dp(2f), 0);
            if (cap.chord != null) {
                String chord = cap.chord;
                face.setOnClickListener(v -> mHost.fire(chord));
                // Said as the key and what it does ("Enter, Terminal"), never as its glyph.
                face.setContentDescription(getContext().getString(R.string.trmx_hints_cap_description,
                    TrmxHintCard.spokenKeys(chord, this::keyName), label));
                mPairs.put(chord, pair);
            } else {
                // ⇧ and an elided run say nothing of their own: the keys beside them do.
                face.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            pair.addView(face, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(ROW_DP * step)));
        }
        TextView words = text(label, ink, TrmxHintCardFit.typeSp(12.5f, step), false);
        words.setTextColor(ColorUtils.setAlphaComponent(ink, 0xDC));
        // A name longer than the strip is cut, never wrapped: a pair is one line.
        words.setSingleLine(true);
        words.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = dp(4f);
        pair.addView(words, params);
        // A row with one key is that key from edge to edge: the words are as good a target.
        if (only != null && chords == 1) {
            String chord = only;
            pair.setOnClickListener(v -> mHost.fire(chord));
        }
        return pair;
    }

    @NonNull
    private String labelOf(@NonNull TrmxHintCard.Row row) {
        if (row.family == null) return row.label == null ? "" : row.label;
        // Split is named by the way it would go now, where the desktop can say.
        if (row.family == TrmxHintCard.Family.SPLIT || row.family == TrmxHintCard.Family.SPLIT_OTHER) {
            Boolean beside = mHost.splitGoesBeside(row.family == TrmxHintCard.Family.SPLIT_OTHER);
            if (beside != null)
                return getContext().getString(beside ? R.string.trmx_hints_split_beside
                    : R.string.trmx_hints_split_below);
        }
        return getContext().getString(familyWords(row.family));
    }

    /**
     * The card's fill where no glass is given: the side away from the ink, so the words the ink
     * was chosen for read on it in light and dark alike (pale ink on a dark fill, dark on pale).
     */
    static int fallbackFill(int ink) {
        return ColorUtils.calculateLuminance(ink) > 0.5d
            ? ColorUtils.setAlphaComponent(0xFF1B1B1F, 0xE6)
            : ColorUtils.setAlphaComponent(0xFFF4F4F7, 0xE6);
    }

    /** A named key's spoken name, from the resources; null for a letter or a digit. */
    @Nullable
    String keyName(@NonNull String token) {
        switch (token) {
            case "shift": return getContext().getString(R.string.trmx_hints_key_shift);
            case "enter": return getContext().getString(R.string.trmx_hints_key_enter);
            case "space": return getContext().getString(R.string.trmx_hints_key_space);
            case "tab": return getContext().getString(R.string.trmx_hints_key_tab);
            case "left": return getContext().getString(R.string.trmx_hints_key_left);
            case "right": return getContext().getString(R.string.trmx_hints_key_right);
            case "up": return getContext().getString(R.string.trmx_hints_key_up);
            case "down": return getContext().getString(R.string.trmx_hints_key_down);
            case "escape": return getContext().getString(R.string.trmx_hints_key_escape);
            case "backspace": return getContext().getString(R.string.trmx_hints_key_backspace);
            case ",": return getContext().getString(R.string.trmx_hints_key_comma);
            case "pageup": return getContext().getString(R.string.trmx_hints_key_page_up);
            case "pagedown": return getContext().getString(R.string.trmx_hints_key_page_down);
            case "home": return getContext().getString(R.string.trmx_hints_key_home);
            case "end": return getContext().getString(R.string.trmx_hints_key_end);
            case "[": return getContext().getString(R.string.trmx_hints_key_left_bracket);
            case "]": return getContext().getString(R.string.trmx_hints_key_right_bracket);
            case "minus": return getContext().getString(R.string.trmx_hints_key_minus);
            case "equals": return getContext().getString(R.string.trmx_hints_key_equals);
            default: return null;
        }
    }

    @StringRes
    static int familyWords(@NonNull TrmxHintCard.Family family) {
        switch (family) {
            case NEW_PANE: return R.string.trmx_hints_new_pane;
            case NEW_WINDOW: return R.string.trmx_hints_new_window;
            case CLOSE: return R.string.trmx_hints_close;
            case POP_OUT: return R.string.trmx_hints_pop_out;
            case FOCUS: return R.string.trmx_hints_focus;
            case FOCUS_ENDS: return R.string.trmx_hints_focus_ends;
            case WINDOW_STEP: return R.string.trmx_hints_window_step;
            case MOVE: return R.string.trmx_hints_move;
            case SPLIT: return R.string.trmx_hints_split;
            case SPLIT_OTHER: return R.string.trmx_hints_split_other;
            case SIZE_NEXT: return R.string.trmx_hints_size_next;
            case SIZE_PREVIOUS: return R.string.trmx_hints_size_previous;
            case WIDTH: return R.string.trmx_hints_width;
            case HEIGHT: return R.string.trmx_hints_height;
            case MAXIMISE: return R.string.trmx_hints_maximise;
            case GO: return R.string.trmx_hints_go;
            case SEND: return R.string.trmx_hints_send;
            case WORKSPACE_STEP: return R.string.trmx_hints_workspace_step;
            case FLOAT: return R.string.trmx_hints_float;
            case FULL_SCREEN: return R.string.trmx_hints_full_screen;
            case TAB: return R.string.trmx_hints_tab;
            case AUTO_TILE: return R.string.trmx_hints_auto_tile;
            case OVERVIEW: return R.string.trmx_hints_overview;
            case SEARCH: return R.string.trmx_hints_search;
            default: return R.string.trmx_hints_edit_mode;
        }
    }

    @StringRes
    static int groupTitle(@NonNull TrmxHintCard.Group group) {
        switch (group) {
            case OPEN_CLOSE: return R.string.trmx_hints_group_open_close;
            case FOCUS: return R.string.trmx_hints_group_focus;
            case MOVE: return R.string.trmx_hints_group_move;
            case RESIZE_SPLIT: return R.string.trmx_hints_group_resize_split;
            case WORKSPACES: return R.string.trmx_hints_group_workspaces;
            case LAYOUT: return R.string.trmx_hints_group_layout;
            default: return R.string.trmx_hints_group_tools;
        }
    }

    @NonNull
    private TextView text(@NonNull CharSequence words, int ink, float sp, boolean bold) {
        TextView view = new TextView(getContext());
        view.setText(words);
        view.setTextColor(ink);
        view.setTextSize(sp);
        view.setIncludeFontPadding(false);
        if (bold) view.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        return view;
    }

    private void dress() {
        if (mScroll.getWidth() <= 0 || mScroll.getHeight() <= 0 || getParent() == null) return;
        float radius = mHost.cornerRadiusPx();
        Drawable glass = mHost.glass(radius, mScroll);
        if (glass == null) {
            GradientDrawable plain = new GradientDrawable();
            plain.setCornerRadius(radius);
            plain.setColor(fallbackFill(mHost.ink()));
            glass = plain;
        }
        mScroll.setBackground(glass);
        reink();
        mScroll.setClipToOutline(true);
        mScroll.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
    }

    /**
     * The words take the ink that reads where the card stands: built again in it when it changed
     * (posted, never from a layout pass).
     */
    private void reink() {
        if (mScroll.getWidth() <= 0 || mScroll.getHeight() <= 0 || getParent() == null || mLeaving) return;
        int ink = mHost.inkAt(mScroll);
        if (ink == mInk) return;
        mInk = ink;
        List<TrmxHintCard.Section> sections = mShownSections;
        if (sections != null && mShownLeader != null) show(mShownLeader, sections, mShownShift, mShownMore);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mLeaving) post(this::finishLeaving);
        mScroll.post(this::dress);
    }

    private int dp(float value) {
        return Math.round(value * mDensity);
    }

    /** The strip's pairs, for tests: each one's keys then its words, in reading order. */
    @NonNull
    java.util.List<String> rowTexts() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (ViewGroup pair : mReading) {
            StringBuilder text = new StringBuilder();
            for (int k = 0; k < pair.getChildCount(); k++) {
                if (text.length() > 0) text.append(' ');
                text.append(((TextView) pair.getChildAt(k)).getText());
            }
            out.add(text.toString());
        }
        return out;
    }

    /** The first key whose face is {@code face}; null when none. */
    @Nullable
    private TextView capWithFace(@NonNull String face) {
        for (ViewGroup pair : mReading) {
            for (int k = 0; k < pair.getChildCount() - 1; k++) {
                TextView cap = (TextView) pair.getChildAt(k);
                if (face.contentEquals(cap.getText())) return cap;
            }
        }
        return null;
    }

    /** The spoken label of the first key whose face is {@code face}, for tests; null when none. */
    @Nullable
    CharSequence capDescription(@NonNull String face) {
        TextView cap = capWithFace(face);
        return cap == null ? null : cap.getContentDescription();
    }

    /** Taps the first key whose face is {@code face}, for tests; false when there is none. */
    boolean tapCap(@NonNull String face) {
        TextView cap = capWithFace(face);
        return cap != null && cap.performClick();
    }

    /** Taps the row holding the key {@code face} on its words, for tests; false when that fires nothing. */
    boolean tapRowOf(@NonNull String face) {
        TextView cap = capWithFace(face);
        return cap != null && ((View) cap.getParent()).performClick();
    }

    /** Whether the pair holding the key {@code face} is lit, for tests. */
    boolean isLit(@NonNull String face) {
        TextView cap = capWithFace(face);
        return cap != null && ((View) cap.getParent()).getBackground() != null;
    }

    /**
     * A capsule's pairs in lines from its left edge, broken where the next does not fit
     * ({@link TrmxHintCardFit#lineStarts}).
     */
    static final class PairFlow extends ViewGroup {
        private final int mGap;
        private int[] mStarts = new int[0];
        private int[] mLineHeights = new int[0];

        PairFlow(@NonNull Context context, int gap) {
            super(context);
            mGap = gap;
        }

        int lineCount() {
            return mStarts.length;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int count = getChildCount();
            boolean bounded = MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED;
            int room = bounded ? MeasureSpec.getSize(widthMeasureSpec) : Integer.MAX_VALUE / 2;
            int childWidth = bounded ? MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST)
                : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int[] widths = new int[count];
            for (int i = 0; i < count; i++) {
                getChildAt(i).measure(childWidth, free);
                widths[i] = getChildAt(i).getMeasuredWidth();
            }
            mStarts = TrmxHintCardFit.lineStarts(widths, mGap, room);
            mLineHeights = new int[mStarts.length];
            int widest = 0;
            int height = 0;
            for (int line = 0; line < mStarts.length; line++) {
                int end = line + 1 < mStarts.length ? mStarts[line + 1] : count;
                int used = (end - mStarts[line] - 1) * mGap;
                for (int i = mStarts[line]; i < end; i++) {
                    used += widths[i];
                    mLineHeights[line] = Math.max(mLineHeights[line], getChildAt(i).getMeasuredHeight());
                }
                widest = Math.max(widest, used);
                height += mLineHeights[line];
            }
            setMeasuredDimension(resolveSize(widest, widthMeasureSpec), resolveSize(height, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int count = getChildCount();
            int y = 0;
            for (int line = 0; line < mStarts.length; line++) {
                int end = line + 1 < mStarts.length ? mStarts[line + 1] : count;
                int x = 0;
                for (int i = mStarts[line]; i < end; i++) {
                    View child = getChildAt(i);
                    int top = y + (mLineHeights[line] - child.getMeasuredHeight()) / 2;
                    child.layout(x, top, x + child.getMeasuredWidth(), top + child.getMeasuredHeight());
                    x += child.getMeasuredWidth() + mGap;
                }
                y += mLineHeights[line];
            }
        }
    }

    /** The strip's panel, its height capped to the room between the status bar and the bar. */
    private static final class CardScroll extends ScrollView {
        int mMaxHeight = Integer.MAX_VALUE;

        CardScroll(@NonNull Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int capped = MeasureSpec.makeMeasureSpec(mMaxHeight, MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, capped);
        }
    }
}
