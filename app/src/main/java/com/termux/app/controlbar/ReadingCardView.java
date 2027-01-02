package com.termux.app.controlbar;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.TextViewCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.controlbar.dock.model.ReadingKind;
import com.termux.app.statusbar.KernelProcessName;
import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;
import com.termux.app.statusbar.WeatherIconDrawable;
import com.termux.app.statusbar.WeatherIcons;
import com.termux.app.statusbar.WeatherPalette;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The status popover (#494), which replaced the card a held reading slot opened (#428): a tab per
 * glyph of the status group (CPU, Memory, Battery, Weather), each its glyph over its name, and last,
 * only while something plays, a Media tab ({@link StatusMediaPanel}). Each tab is its own page
 * ({@link StatusPopoverPage}): a hero reading large with a second beside it, then the processor's and
 * the memory's last minute and their facts, the battery drawn with its estimate, or the weather's sky
 * and the hours ahead. CPU and Memory end on More, which turns the page to their busiest processes
 * ({@link StatusPopoverProcesses}) with a way back. Every page is as tall as the tallest, so a tab
 * never moves the card. It wears the popups' glass ({@link com.termux.app.launcher.popup.PopupGlass#trmxLook}),
 * the {@link PhysicalSurface} at {@code RAISED} where the Look has no sheet corners.
 * A sheet in the SHEETS layer: a clear scrim takes a touch outside as "close". It stands where
 * {@link StatusPopoverPlacement} says, opening in {@value StatusPopoverPlacement#OPEN_MS} ms and
 * closing in {@value StatusPopoverPlacement#CLOSE_MS} ms. It reads only what {@link ReadingSlot}
 * keeps ({@link ReadingDetails}): no source of its own.
 */
public final class ReadingCardView extends FrameLayout implements TopPaneFeed.Observer {

    /** The surface's width, its corners and its padding, dp (the board). */
    static final float WIDTH_DP = 300f;
    private static final float RADIUS_DP = 24f;
    private static final float PAD_DP = 14f;
    /** The air between a page's parts, and under the tab strip's rule. */
    private static final float GAP_DP = 10f;
    private static final float TAB_HEIGHT_DP = 50f;
    private static final float TAB_ICON_DP = 18f;
    private static final float TAB_CORNER_DP = 10f;
    private static final float TAB_SP = 11.5f;
    /** The smallest a tab label shrinks to when five of them share the card. */
    private static final float TAB_MIN_SP = 6f;
    /** The chosen tab's wash: the accent at about 8%. */
    private static final int TAB_WASH_ALPHA = 0x15;
    private static final float EYEBROW_SP = 11.5f;
    private static final float HERO_SP = 40f;
    /** A hero value's unit, against its number. */
    private static final float UNIT_SCALE = 0.57f;
    private static final float SIDE_SP = 22f;
    private static final float SECTION_SP = 11f;
    private static final float AXIS_SP = 9.5f;
    private static final float LABEL_SP = 10.5f;
    private static final float STAT_SP = 16f;
    private static final float CPU_LINE_DP = 60f;
    private static final float RAM_LINE_DP = 34f;
    private static final float ALLOCATION_DP = 11f;
    private static final float BOX_CORNER_DP = 8f;
    private static final float BUTTON_HEIGHT_DP = 34f;
    private static final float CHEVRON_DP = 14f;
    private static final float BATTERY_WIDTH_DP = 77f;
    private static final float BATTERY_HEIGHT_DP = 41f;
    private static final float SKY_DP = 44f;
    private static final float HOUR_SKY_DP = 22f;
    private static final float RANGE_WIDTH_DP = 60f;
    private static final float RANGE_HEIGHT_DP = 3f;
    private static final float DOT_DP = 7f;
    private static final float TILE_DP = 26f;
    private static final float ROW_DP = 34f;
    private static final float METER_DP = 3f;
    /** The wash and edge of the More button, the back button and the battery's box, of 255. */
    private static final int WASH_ALPHA = 0x0B;
    private static final int EDGE_ALPHA = 0x1A;
    /**
     * New samples with no process list before More says the phone keeps it from the launcher: the
     * first after opening may be a read that started without the list.
     */
    private static final int SAMPLES_BEFORE_NO_LIST = 3;
    /** A history this long or longer is "the last minute". */
    private static final long MINUTE_MS = 55_000L;
    /** What a reading with no value shows. */
    private static final String DASH = "–";

    /**
     * What a sheet over the bar needs of it: its glass, its ink and its corner. The popover itself
     * wears the popups' glass; the pane menu still dresses by this.
     */
    public interface Style {
        float cornerRadiusPx();

        int ink();

        /** The scheme's accent, for what is chosen; the ink where a card has none of its own. */
        default int accent() {
            return ink();
        }
    }

    /** What the popover asks of its owner. */
    public interface Listener {
        /** A touch outside the popover. */
        void onDismiss();

        /** The More page opened or closed: the processes are listed only while it is open. */
        default void onProcesses(boolean open) { }

        /** The Media tab came in front of the open popover, or left it. */
        default void onMediaShown(boolean shown) { }

        /** Whether the weather waits for the phone's location to be allowed. */
        default boolean weatherNeedsLocation() { return false; }

        /** The Weather tab's button was tapped: Android may ask for the location now. */
        default void onAllowLocation() { }
    }

    @NonNull private final Listener mListener;
    @NonNull private final PhysicalSurface.Spec mSpec;
    private final int mAccent;
    private final int mDim;
    private final float mDensity;
    /**
     * The card under the content: the popups' glass, made afresh each time it opens
     * ({@link #restyle}), else the physical card. Its ink is the theme's on-surface either way.
     */
    @NonNull private FrameLayout mCard;
    @NonNull private int[] mInsets;
    /** What the card holds: it moves to each new card. */
    @NonNull private final ScrollView mContent;
    /** The row of tabs: the four glyphs, then what is playing. */
    private static final ReadingKind[] ROW = {ReadingKind.CPU, ReadingKind.RAM, ReadingKind.BATTERY,
        ReadingKind.WEATHER, StatusPopoverPage.MEDIA_TAB};

    @NonNull private final TextView[] mTabs = new TextView[ROW.length];
    @NonNull private final Pages mPages;
    @NonNull private final CpuPage mCpu;
    @NonNull private final RamPage mRam;
    @NonNull private final BatteryPage mBattery;
    @NonNull private final WeatherPage mWeather;
    /** What the Weather tab shows until the location it needs is allowed. */
    @NonNull private final View mWeatherAsk;
    /** There is a forecast to show, however old: it is never hidden behind the offer. */
    private boolean mWeatherKnown;
    @NonNull private final MorePage mMore;
    @NonNull private final StatusMediaPanel mMedia;
    @Nullable private Drawable mMediaIcon;
    @Nullable private String mMediaIconPackage;

    @NonNull private ReadingKind mTab = StatusPopoverPage.TABS[0];
    /** Whether the More page stands in front of the chosen tab's overview. */
    private boolean mMoreOpen;
    @Nullable private ReadingDetails mDetails;
    private boolean mFahrenheit;
    private boolean mClosing;
    /** How the forecast writes the hour being lived through, where the weather's hours start. */
    @NonNull private final SimpleDateFormat mHour = new SimpleDateFormat("yyyy-MM-dd'T'HH':00'", Locale.ROOT);

    @SuppressLint("ClickableViewAccessibility")
    public ReadingCardView(@NonNull Context context, @NonNull Listener listener) {
        super(context);
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSpec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        mAccent = PhysicalSurfaceViews.palette(context).primary;
        mDim = ColorUtils.setAlphaComponent(mSpec.ink, 0xB8);
        setContentDescription(context.getString(R.string.status_popover));

        mCard = new FrameLayout(context);
        mInsets = dressCard(context, mCard);
        ScrollView scroll = new ScrollView(context);
        mContent = scroll;
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = px(PAD_DP);
        body.setPadding(pad, pad, pad, pad);
        scroll.addView(body, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mCard.addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        body.addView(tabs(context), matchWrap(0f));
        body.addView(rule(context), sized(Math.max(1, px(1f)), GAP_DP / 2f));

        mPages = new Pages(context);
        body.addView(mPages, matchWrap(GAP_DP));
        mCpu = new CpuPage(context);
        mRam = new RamPage(context);
        mBattery = new BatteryPage(context);
        mWeather = new WeatherPage(context);
        mMore = new MorePage(context);
        for (View page : new View[] {mCpu.root, mRam.root, mBattery.root, mWeather.root}) {
            mPages.addView(page, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        }
        mWeatherAsk = weatherAsk(context);
        mPages.addView(mWeatherAsk, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        mPages.addView(mMore.root, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP));
        // Concentric with the card: its corner less the padding the art stands in by.
        mMedia = new StatusMediaPanel(context, mSpec, mDim, px(RADIUS_DP - PAD_DP));
        mMedia.setVisibility(GONE);
        mPages.addView(mMedia, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        addView(mCard, new LayoutParams(px(WIDTH_DP) + mInsets[0] + mInsets[2],
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) mListener.onDismiss();
            return true;
        });
        select(mTab);
    }

    /** Dresses {@code card} as the physical card at {@code RAISED}; returns its shadow insets. */
    @NonNull
    private int[] dressCard(@NonNull Context context, @NonNull FrameLayout card) {
        PhysicalSurfaceViews.dress(card, mSpec, RADIUS_DP * mDensity, 0);
        // A touch on the popover is its own; only the scrim around it closes.
        card.setClickable(true);
        return PhysicalSurfaceViews.insetsPx(mSpec, mDensity);
    }

    /**
     * Puts the card the Look of now asks for under the content: the popups' glass, made afresh as
     * every popup's is, or the physical card. The content moves across; nothing else changes.
     */
    private void restyle() {
        Context context = getContext();
        com.termux.app.launcher.popup.PopupGlass.Look look =
            com.termux.app.launcher.popup.PopupGlass.trmxLook(context,
                com.google.android.material.color.MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorSurface, 0));
        FrameLayout card;
        int[] insets;
        if (look != null) {
            card = new com.termux.app.launcher.popup.PopupGlass(context, this, look,
                com.termux.app.launcher.popup.PopupGlassPolicy.kind(true, look.blurDp)).root();
            card.setClickable(true);
            insets = new int[4];
        } else if (!(mCard instanceof com.termux.app.launcher.popup.PopupGlass.Slab)) {
            return;
        } else {
            card = new FrameLayout(context);
            insets = dressCard(context, card);
        }
        FrameLayout old = mCard;
        old.removeView(mContent);
        card.addView(mContent, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        int at = indexOfChild(old);
        ViewGroup.LayoutParams params = old.getLayoutParams();
        removeView(old);
        addView(card, at < 0 ? 0 : at, params);
        mCard = card;
        mInsets = insets;
    }

    // ---- building --------------------------------------------------------------------------------

    /** The tab strip: each reading's glyph over its name; the chosen one in the accent on its wash. */
    @NonNull
    private View tabs(@NonNull Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < mTabs.length; i++) {
            ReadingKind kind = ROW[i];
            TextView tab = text(context, TAB_SP, mDim);
            tab.setText(nameOf(kind));
            tab.setGravity(Gravity.CENTER);
            Drawable glyph = glyph(context, glyphOf(kind), TAB_ICON_DP);
            tab.setCompoundDrawablesRelative(null, glyph, null, null);
            tab.setCompoundDrawablePadding(px(3f));
            int inner = px(4f);
            tab.setPadding(0, inner, 0, inner);
            // Five labels share the card: they shrink to fit one line (never wrap or ellipsize) at any font scale.
            tab.setMinWidth(0);
            tab.setMinimumWidth(0);
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(tab, (int) TAB_MIN_SP, (int) TAB_SP, 1,
                TypedValue.COMPLEX_UNIT_SP);
            tab.setFocusable(true);
            tab.setClickable(true);
            tab.setOnClickListener(v -> {
                select(kind);
                refresh();
            });
            if (kind == StatusPopoverPage.MEDIA_TAB) tab.setVisibility(GONE);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, px(TAB_HEIGHT_DP), 1f);
            if (i > 0) params.setMarginStart(px(2f));
            row.addView(tab, params);
            mTabs[i] = tab;
        }
        return row;
    }

    /** The hero: a reading large under its name, and a second, smaller, at the end. */
    private final class Hero {
        @NonNull final LinearLayout root;
        @NonNull final LinearLayout main;
        @NonNull final TextView name;
        @NonNull final TextView value;
        @NonNull final LinearLayout side;
        @NonNull final TextView sideName;
        @NonNull final TextView sideValue;

        Hero(@NonNull Context context) {
            root = new LinearLayout(context);
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.setGravity(Gravity.CENTER_VERTICAL);
            main = new LinearLayout(context);
            main.setOrientation(LinearLayout.VERTICAL);
            main.setFocusable(true);
            name = text(context, EYEBROW_SP, mDim);
            name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            value = text(context, HERO_SP, mSpec.ink);
            value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            value.setLetterSpacing(-0.05f);
            value.setIncludeFontPadding(false);
            value.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            main.addView(name);
            LinearLayout.LayoutParams valueParams = wrap(4f);
            main.addView(value, valueParams);
            root.addView(main, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            side = new LinearLayout(context);
            side.setOrientation(LinearLayout.VERTICAL);
            side.setGravity(Gravity.END);
            side.setFocusable(true);
            sideName = text(context, LABEL_SP, mDim);
            sideName.setGravity(Gravity.END);
            sideName.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            sideValue = text(context, SIDE_SP, mSpec.ink);
            sideValue.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            sideValue.setLetterSpacing(-0.03f);
            sideValue.setGravity(Gravity.END);
            sideValue.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            // The column is as wide as its widest line; each line stands at its end.
            LinearLayout.LayoutParams sideNameParams = wrap(0f);
            sideNameParams.gravity = Gravity.END;
            side.addView(sideName, sideNameParams);
            LinearLayout.LayoutParams sideValueParams = wrap(4f);
            sideValueParams.gravity = Gravity.END;
            side.addView(sideValue, sideValueParams);
            LinearLayout.LayoutParams sideParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sideParams.setMarginStart(px(GAP_DP));
            root.addView(side, sideParams);
        }

        void bind(@NonNull StatusPopoverPage.Stat first, @NonNull StatusPopoverPage.Stat second) {
            String label = label(first);
            setText(name, label);
            String shown = shownValue(first);
            setText(value, heroText(shown));
            main.setContentDescription(spoken(label, first, shown));
            String sideLabel = label(second);
            setText(sideName, sideLabel);
            String sideShown = shownValue(second);
            setText(sideValue, sideShown);
            side.setContentDescription(spoken(sideLabel, second, sideShown));
        }
    }

    /** A section's heading: its name at the start, a note at the end. */
    private final class Section {
        @NonNull final LinearLayout root;
        @NonNull final TextView name;
        @NonNull final TextView note;

        Section(@NonNull Context context, @StringRes int heading) {
            root = new LinearLayout(context);
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.setGravity(Gravity.CENTER_VERTICAL);
            name = text(context, SECTION_SP, mSpec.ink);
            name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            name.setText(heading);
            note = text(context, SECTION_SP, mDim);
            note.setGravity(Gravity.END);
            root.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            params.setMarginStart(px(8f));
            root.addView(note, params);
        }
    }

    /** A usage line under its heading, with how far back it reaches and now at its ends. */
    private final class Usage {
        @NonNull final Section section;
        @NonNull final SparklineView line;
        @NonNull final TextView start;
        @NonNull final TextView end;

        Usage(@NonNull Context context, @NonNull LinearLayout page, float lineDp, boolean scale,
              float topDp) {
            section = new Section(context, R.string.status_popover_usage_history);
            page.addView(section.root, matchWrap(topDp));
            line = new SparklineView(context, mSpec.ink, mDim, mAccent);
            line.setScaleShown(scale);
            page.addView(line, sized(px(lineDp), 6f));
            LinearLayout ends = new LinearLayout(context);
            ends.setOrientation(LinearLayout.HORIZONTAL);
            ends.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            start = text(context, AXIS_SP, mDim);
            end = text(context, AXIS_SP, mDim);
            end.setGravity(Gravity.END);
            end.setText(R.string.status_popover_line_now);
            ends.addView(start, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ends.addView(end, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            page.addView(ends, matchWrap(4f));
        }

        void bind(@NonNull StatusPopoverPage page, @NonNull ReadingKind kind) {
            Context context = getContext();
            line.setLine(page.line, page.lineCount);
            long seconds = Math.max(1, Math.round(page.spanMs / 1000.0));
            boolean minute = page.spanMs >= MINUTE_MS;
            setText(section.note, page.lineCount < 2 ? ""
                : context.getString(R.string.status_popover_last_seconds, minute ? 60 : (int) seconds));
            setText(start, page.lineCount < 2 ? "" : minute
                ? context.getString(R.string.status_popover_minute_ago)
                : context.getString(R.string.status_popover_seconds_ago, (int) seconds));
            line.setContentDescription(page.lineCount == 0
                ? context.getString(R.string.status_popover_line_empty)
                : context.getString(R.string.status_popover_line_past, context.getString(nameOf(kind))));
        }
    }

    /** Two facts side by side, a hairline between them; over a rule, or in a box of their own. */
    private final class Facts {
        @NonNull final LinearLayout root;
        @NonNull final LinearLayout[] cells = new LinearLayout[2];

        Facts(@NonNull Context context, boolean boxed) {
            root = new LinearLayout(context);
            root.setOrientation(LinearLayout.HORIZONTAL);
            if (boxed) {
                root.setBackground(box(0x08, 0x12));
                root.setPadding(px(9f), px(8f), px(9f), px(8f));
            } else {
                root.setPadding(0, px(8f), 0, 0);
            }
            for (int i = 0; i < 2; i++) {
                LinearLayout cell = new LinearLayout(context);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setFocusable(true);
                TextView name = text(context, LABEL_SP, mDim);
                name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                TextView value = text(context, STAT_SP, mSpec.ink);
                value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                value.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                cell.addView(name);
                cell.addView(value, wrap(4f));
                if (i == 1) {
                    View hairline = new View(context);
                    hairline.setBackgroundColor(boxed ? 0 : mSpec.divider);
                    root.addView(hairline, new LinearLayout.LayoutParams(Math.max(1, px(1f)),
                        ViewGroup.LayoutParams.MATCH_PARENT));
                }
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i == 1) params.setMarginStart(px(GAP_DP));
                root.addView(cell, params);
                cells[i] = cell;
            }
        }

        void bind(@NonNull StatusPopoverPage.Stat[] stats) {
            for (int i = 0; i < cells.length; i++) {
                LinearLayout cell = cells[i];
                if (i >= stats.length) {
                    cell.setVisibility(INVISIBLE);
                    continue;
                }
                cell.setVisibility(VISIBLE);
                bindFact(cell, stats[i]);
            }
        }
    }

    /** The button at the foot of CPU and Memory that turns the page to their busiest processes. */
    @NonNull
    private View moreButton(@NonNull Context context) {
        LinearLayout button = new LinearLayout(context);
        button.setOrientation(LinearLayout.HORIZONTAL);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setBackground(box(WASH_ALPHA, EDGE_ALPHA));
        button.setForeground(PhysicalSurfaceViews.rowStateLayer(context, mSpec));
        int side = px(9f);
        button.setPadding(side, 0, side, 0);
        button.setFocusable(true);
        button.setClickable(true);
        TextView label = text(context, LABEL_SP, mAccent);
        label.setText(R.string.status_popover_more);
        button.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView chevron = new ImageView(context);
        chevron.setImageDrawable(chevron(context));
        chevron.setImageTintList(ColorStateList.valueOf(mAccent));
        chevron.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        button.addView(chevron, new LinearLayout.LayoutParams(px(CHEVRON_DP), px(CHEVRON_DP)));
        button.setOnClickListener(v -> setMoreOpen(true));
        return button;
    }

    /** The CPU tab: use and temperature, the last minute with its scale, cores and top speed, More. */
    private final class CpuPage {
        @NonNull final LinearLayout root;
        @NonNull final Hero hero;
        @NonNull final Usage usage;
        @NonNull final Facts facts;
        @NonNull final View more;

        CpuPage(@NonNull Context context) {
            root = page(context);
            hero = new Hero(context);
            root.addView(hero.root, matchWrap(0f));
            usage = new Usage(context, root, CPU_LINE_DP, true, GAP_DP);
            root.addView(spacer(context), spacerParams());
            root.addView(rule(context), sized(Math.max(1, px(1f)), GAP_DP));
            facts = new Facts(context, false);
            root.addView(facts.root, matchWrap(0f));
            more = moreButton(context);
            root.addView(more, sized(px(BUTTON_HEIGHT_DP), GAP_DP));
        }

        void bind(@NonNull StatusPopoverPage page) {
            hero.bind(page.first, page.second);
            usage.bind(page, ReadingKind.CPU);
            facts.bind(page.foot);
        }
    }

    /** The Memory tab: used and its share, the allocation over the total, the last minute, More. */
    private final class RamPage {
        @NonNull final LinearLayout root;
        @NonNull final Hero hero;
        @NonNull final Section allocation;
        @NonNull final StatusPopoverArt.Bar bar;
        @NonNull final TextView used;
        @NonNull final TextView free;
        @NonNull final Usage usage;
        @NonNull final View more;

        RamPage(@NonNull Context context) {
            root = page(context);
            hero = new Hero(context);
            root.addView(hero.root, matchWrap(0f));
            allocation = new Section(context, R.string.status_popover_memory_allocation);
            root.addView(allocation.root, matchWrap(GAP_DP));
            bar = new StatusPopoverArt.Bar(context, StatusPopoverArt.Bar.Form.SPLIT, mSpec.ink, mAccent);
            root.addView(bar, sized(px(ALLOCATION_DP), 6f));
            LinearLayout legend = new LinearLayout(context);
            legend.setOrientation(LinearLayout.HORIZONTAL);
            used = text(context, LABEL_SP, mDim);
            free = text(context, LABEL_SP, mDim);
            free.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            used.setCompoundDrawablesRelative(dot(mAccent, 2f), null, null, null);
            free.setCompoundDrawablesRelative(dot(ColorUtils.setAlphaComponent(mSpec.ink, 0x66), 2f),
                null, null, null);
            used.setCompoundDrawablePadding(px(5f));
            free.setCompoundDrawablePadding(px(5f));
            legend.addView(used, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            legend.addView(free, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            root.addView(legend, matchWrap(6f));
            usage = new Usage(context, root, RAM_LINE_DP, false, GAP_DP);
            root.addView(spacer(context), spacerParams());
            more = moreButton(context);
            root.addView(more, sized(px(BUTTON_HEIGHT_DP), GAP_DP));
        }

        void bind(@NonNull StatusPopoverPage page) {
            hero.bind(page.first, page.second);
            StatusPopoverPage.Stat total = page.extra;
            setText(allocation.note, total != null && total.value != null
                ? getContext().getString(R.string.status_popover_total_of, total.value) : DASH);
            bar.setShare(page.share);
            bindLegend(used, page.foot[0]);
            bindLegend(free, page.foot[1]);
            usage.bind(page, ReadingKind.RAM);
        }

        private void bindLegend(@NonNull TextView view, @NonNull StatusPopoverPage.Stat stat) {
            String label = label(stat);
            String shown = shownValue(stat);
            SpannableString text = new SpannableString(label + "  " + shown);
            text.setSpan(new android.text.style.ForegroundColorSpan(mSpec.ink), label.length() + 2,
                text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            setText(view, text);
            view.setContentDescription(spoken(label, stat, shown));
        }
    }

    /** The Battery tab: the charge drawn, its estimate, its rate and temperature, what feeds it. */
    private final class BatteryPage {
        @NonNull final LinearLayout root;
        @NonNull final LinearLayout main;
        @NonNull final TextView name;
        @NonNull final TextView value;
        @NonNull final TextView status;
        @NonNull final StatusPopoverArt.Battery art;
        @NonNull final Section estimate;
        @NonNull final TextView estimateNote;
        @NonNull final Facts facts;
        @NonNull final LinearLayout sourceRow;
        @NonNull final TextView sourceName;
        @NonNull final TextView sourceValue;

        BatteryPage(@NonNull Context context) {
            root = page(context);
            LinearLayout hero = new LinearLayout(context);
            hero.setOrientation(LinearLayout.HORIZONTAL);
            hero.setGravity(Gravity.CENTER_VERTICAL);
            main = new LinearLayout(context);
            main.setOrientation(LinearLayout.VERTICAL);
            main.setFocusable(true);
            name = text(context, EYEBROW_SP, mDim);
            name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            value = text(context, HERO_SP, mSpec.ink);
            value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            value.setLetterSpacing(-0.05f);
            value.setIncludeFontPadding(false);
            value.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            status = text(context, LABEL_SP, mDim);
            status.setCompoundDrawablesRelative(dot(ColorUtils.setAlphaComponent(mSpec.ink, 0x99), 2f),
                null, null, null);
            status.setCompoundDrawablePadding(px(5f));
            status.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            main.addView(name);
            main.addView(value, wrap(4f));
            main.addView(status, wrap(4f));
            hero.addView(main, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            art = new StatusPopoverArt.Battery(context, mSpec.ink, mAccent);
            hero.addView(art, new LinearLayout.LayoutParams(px(BATTERY_WIDTH_DP), px(BATTERY_HEIGHT_DP)));
            root.addView(hero, matchWrap(0f));

            estimate = new Section(context, R.string.status_popover_remaining);
            estimate.note.setTextColor(mAccent);
            estimate.note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            estimate.root.setFocusable(true);
            root.addView(estimate.root, matchWrap(GAP_DP));
            estimateNote = text(context, LABEL_SP, mDim);
            estimateNote.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            root.addView(estimateNote, matchWrap(2f));
            facts = new Facts(context, true);
            root.addView(facts.root, matchWrap(GAP_DP));

            root.addView(spacer(context), spacerParams());
            root.addView(rule(context), sized(Math.max(1, px(1f)), GAP_DP));
            sourceRow = new LinearLayout(context);
            sourceRow.setOrientation(LinearLayout.HORIZONTAL);
            sourceRow.setFocusable(true);
            sourceName = text(context, LABEL_SP, mDim);
            sourceName.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            sourceValue = text(context, LABEL_SP, mSpec.ink);
            sourceValue.setGravity(Gravity.END);
            sourceValue.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            sourceRow.addView(sourceName, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            sourceRow.addView(sourceValue, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            root.addView(sourceRow, matchWrap(8f));
        }

        void bind(@NonNull StatusPopoverPage page) {
            Context context = getContext();
            String label = label(page.first);
            setText(name, label);
            String shown = shownValue(page.first);
            setText(value, heroText(shown));
            StatusPopoverPage.Stat note = page.note;
            String state = note == null ? "" : shownValue(note);
            setText(status, state);
            main.setContentDescription(spoken(label, page.first, shown) + (state.isEmpty() ? "" : ", " + state));
            art.setShare(page.share);
            StatusPopoverPage.Stat estimateStat = page.extra;
            if (estimateStat != null) {
                String estimateLabel = label(estimateStat);
                setText(estimate.name, estimateLabel);
                String estimateShown = shownValue(estimateStat);
                setText(estimate.note, estimateShown);
                estimate.root.setContentDescription(spoken(estimateLabel, estimateStat, estimateShown));
            }
            setText(estimateNote, context.getString(page.charging
                ? R.string.status_popover_until_full_note : R.string.status_popover_remaining_note));
            facts.bind(page.foot);
            StatusPopoverPage.Stat source = page.source;
            if (source != null) {
                String sourceLabel = label(source);
                setText(sourceName, sourceLabel);
                String sourceShown = shownValue(source);
                setText(sourceValue, sourceShown);
                sourceRow.setContentDescription(spoken(sourceLabel, source, sourceShown));
            }
        }
    }

    /** What the location is for, then the button that asks for it. */
    @NonNull
    private View weatherAsk(@NonNull Context context) {
        LinearLayout page = page(context);
        page.setGravity(Gravity.CENTER_VERTICAL);
        TextView words = text(context, 14f, mSpec.ink);
        words.setSingleLine(false);
        words.setText(R.string.weather_card_location_ask);
        page.addView(words, matchWrap(0f));
        TextView button = text(context, 14f, mAccent);
        button.setText(R.string.weather_card_allow_location);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(px(48f));
        button.setBackground(box(WASH_ALPHA, EDGE_ALPHA));
        button.setForeground(PhysicalSurfaceViews.rowStateLayer(context, mSpec));
        button.setFocusable(true);
        button.setOnClickListener(v -> mListener.onAllowLocation());
        page.addView(button, matchWrap(GAP_DP));
        return page;
    }

    /** The Weather tab: now with its sky, today's high and low, the hours ahead, the place and the humidity. */
    private final class WeatherPage {
        @NonNull final LinearLayout root;
        @NonNull final Hero hero;
        @NonNull final ImageView sky;
        @NonNull final WeatherIconDrawable skyArt;
        @NonNull final TextView condition;
        @NonNull final StatusPopoverArt.Bar range;
        @NonNull final Section next;
        @NonNull final LinearLayout hours;
        @NonNull final TextView[] hourTimes = new TextView[StatusPopoverPage.HOURS];
        @NonNull final WeatherIconDrawable[] hourArt = new WeatherIconDrawable[StatusPopoverPage.HOURS];
        @NonNull final TextView[] hourTemps = new TextView[StatusPopoverPage.HOURS];
        @NonNull final LinearLayout[] hourCells = new LinearLayout[StatusPopoverPage.HOURS];
        @NonNull final TextView place;
        @NonNull final TextView humidity;
        @NonNull final TextView credit;
        @NonNull final WeatherPalette palette;

        WeatherPage(@NonNull Context context) {
            root = page(context);
            palette = WeatherPalette.of(WeatherPalette.Mode.FULL, mAccent, mSpec.ink, mAccent);
            hero = new Hero(context);
            // The sky beside the temperature, the words under both.
            LinearLayout now = new LinearLayout(context);
            now.setOrientation(LinearLayout.HORIZONTAL);
            now.setGravity(Gravity.CENTER_VERTICAL);
            hero.main.removeView(hero.value);
            now.addView(hero.value, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            sky = new ImageView(context);
            skyArt = new WeatherIconDrawable(context);
            sky.setImageDrawable(skyArt);
            sky.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams skyParams = new LinearLayout.LayoutParams(px(SKY_DP), px(SKY_DP));
            skyParams.setMarginStart(px(8f));
            now.addView(sky, skyParams);
            hero.main.addView(now, wrap(2f));
            condition = text(context, 12f, mDim);
            condition.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            hero.main.addView(condition, wrap(2f));
            range = new StatusPopoverArt.Bar(context, StatusPopoverArt.Bar.Form.MARK, mSpec.ink, mAccent);
            LinearLayout.LayoutParams rangeParams = new LinearLayout.LayoutParams(px(RANGE_WIDTH_DP),
                px(RANGE_HEIGHT_DP));
            rangeParams.topMargin = px(8f);
            rangeParams.gravity = Gravity.END;
            hero.side.addView(range, rangeParams);
            root.addView(hero.root, matchWrap(0f));

            next = new Section(context, R.string.status_popover_next_hours);
            next.name.setText(context.getString(R.string.status_popover_next_hours, StatusPopoverPage.HOURS));
            next.note.setText(R.string.status_popover_local_time);
            root.addView(next.root, matchWrap(GAP_DP));
            hours = new LinearLayout(context);
            hours.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < StatusPopoverPage.HOURS; i++) {
                LinearLayout cell = new LinearLayout(context);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(0, px(5f), 0, px(5f));
                cell.setFocusable(true);
                if (i == 0) cell.setBackground(box(0x0A, 0));
                TextView time = text(context, LABEL_SP, mDim);
                time.setGravity(Gravity.CENTER);
                time.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                ImageView art = new ImageView(context);
                WeatherIconDrawable drawable = new WeatherIconDrawable(context);
                art.setImageDrawable(drawable);
                art.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                TextView temp = text(context, 14f, mSpec.ink);
                temp.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                temp.setGravity(Gravity.CENTER);
                temp.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                cell.addView(time);
                LinearLayout.LayoutParams artParams = new LinearLayout.LayoutParams(px(HOUR_SKY_DP), px(HOUR_SKY_DP));
                artParams.topMargin = px(4f);
                cell.addView(art, artParams);
                cell.addView(temp, wrap(4f));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) params.setMarginStart(px(2f));
                hours.addView(cell, params);
                hourCells[i] = cell;
                hourTimes[i] = time;
                hourArt[i] = drawable;
                hourTemps[i] = temp;
            }
            root.addView(hours, matchWrap(6f));

            root.addView(spacer(context), spacerParams());
            root.addView(rule(context), sized(Math.max(1, px(1f)), GAP_DP));
            LinearLayout foot = new LinearLayout(context);
            foot.setOrientation(LinearLayout.HORIZONTAL);
            foot.setGravity(Gravity.CENTER_VERTICAL);
            place = text(context, 12.5f, mSpec.ink);
            place.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            place.setFocusable(true);
            foot.addView(place, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            humidity = text(context, 14f, mSpec.ink);
            humidity.setCompoundDrawablesRelative(glyph(context, R.drawable.ic_rl_wx_drop_base, 14f),
                null, null, null);
            TextViewCompat.setCompoundDrawableTintList(humidity, ColorStateList.valueOf(mDim));
            humidity.setCompoundDrawablePadding(px(4f));
            humidity.setFocusable(true);
            LinearLayout.LayoutParams humidityParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            humidityParams.setMarginStart(px(8f));
            foot.addView(humidity, humidityParams);
            root.addView(foot, matchWrap(8f));
            // Open-Meteo's forecasts are CC BY 4.0: the credit stands beside the data and opens its site.
            credit = text(context, LABEL_SP, mDim);
            credit.setText(R.string.weather_attribution);
            credit.setOnClickListener(v -> com.termux.app.statusbar.WeatherCredit.open(v.getContext()));
            root.addView(credit, matchWrap(6f));
        }

        void bind(@NonNull StatusPopoverPage page) {
            Context context = getContext();
            hero.bind(page.first, page.second);
            boolean known = page.sky >= 0;
            sky.setVisibility(known ? VISIBLE : INVISIBLE);
            if (known) skyArt.set(WeatherIcons.forCode(page.sky, page.skyDay), WeatherIcons.Set.FILLED, palette);
            StatusPopoverPage.Stat feels = page.foot[0];
            String words = known ? com.termux.app.statusbar.WeatherController.describe(context, page.sky) : "";
            String feelsShown = feels.value;
            setText(condition, feelsShown == null ? words : words.isEmpty()
                ? label(feels) + " " + feelsShown
                : context.getString(R.string.status_popover_condition_feels, words, feelsShown));
            hero.main.setContentDescription(hero.main.getContentDescription()
                + (condition.getText().length() > 0 ? ", " + condition.getText() : ""));
            range.setShare(page.share);
            range.setVisibility(page.share >= 0f ? VISIBLE : INVISIBLE);
            for (int i = 0; i < StatusPopoverPage.HOURS; i++) {
                boolean shown = i < page.hours.length;
                // An hour with nothing keeps its room, so the page keeps its height.
                hourCells[i].setVisibility(shown ? VISIBLE : INVISIBLE);
                if (!shown) continue;
                StatusPopoverPage.Hour hour = page.hours[i];
                String time = clock(hour.time);
                setText(hourTimes[i], time);
                hourArt[i].set(WeatherIcons.forCode(hour.code, hour.day), WeatherIcons.Set.FILLED, palette);
                setText(hourTemps[i], hour.temperature);
                hourCells[i].setContentDescription(time + ", "
                    + com.termux.app.statusbar.WeatherController.describe(getContext(), hour.code) + ", " + hour.temperature);
            }
            StatusPopoverPage.Stat placeStat = page.extra;
            setText(place, placeStat == null ? DASH : shownValue(placeStat));
            if (placeStat != null) place.setContentDescription(spoken(label(placeStat), placeStat, shownValue(placeStat)));
            StatusPopoverPage.Stat humid = page.foot[1];
            String humidShown = shownValue(humid);
            setText(humidity, humidShown);
            humidity.setContentDescription(spoken(label(humid), humid, humidShown));
        }
    }

    /**
     * The More page: CPU's or Memory's busiest processes, each its tile, name, meter and value, under
     * a head with the way back and the system's total. As tall as the overview it stands over; the
     * list scrolls within it.
     */
    private final class MorePage {
        @NonNull final LinearLayout root;
        @NonNull final View back;
        @NonNull final TextView subtitle;
        @NonNull final TextView total;
        @NonNull final TextView measure;
        @NonNull final ScrollView scroll;
        @NonNull final LinearLayout list;
        @NonNull final TextView empty;
        @NonNull final List<ProcessRow> rows = new ArrayList<>();
        /** What each process is called, kept while the popover lives (a few dozen names at most). */
        @NonNull final Map<String, Name> names = new HashMap<>();
        /** The samples seen since the page opened: an empty list after two means none will come. */
        @Nullable Object lastSample;
        int samples;

        MorePage(@NonNull Context context) {
            root = page(context);
            root.setVisibility(INVISIBLE);
            LinearLayout head = new LinearLayout(context);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            ImageView backGlyph = new ImageView(context);
            backGlyph.setImageDrawable(chevron(context));
            // The same chevron, turned to point back.
            backGlyph.setRotation(180f);
            backGlyph.setImageTintList(ColorStateList.valueOf(mSpec.ink));
            backGlyph.setScaleType(ImageView.ScaleType.CENTER);
            backGlyph.setBackground(box(WASH_ALPHA, EDGE_ALPHA));
            backGlyph.setForeground(PhysicalSurfaceViews.rowStateLayer(context, mSpec));
            backGlyph.setFocusable(true);
            backGlyph.setClickable(true);
            backGlyph.setOnClickListener(v -> setMoreOpen(false));
            back = backGlyph;
            head.addView(back, new LinearLayout.LayoutParams(px(BUTTON_HEIGHT_DP), px(BUTTON_HEIGHT_DP)));
            LinearLayout heading = new LinearLayout(context);
            heading.setOrientation(LinearLayout.VERTICAL);
            TextView title = text(context, 13.5f, mSpec.ink);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            title.setText(R.string.status_popover_more);
            subtitle = text(context, AXIS_SP, mDim);
            heading.addView(title);
            heading.addView(subtitle, wrap(2f));
            LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            headingParams.setMarginStart(px(GAP_DP));
            head.addView(heading, headingParams);
            LinearLayout totals = new LinearLayout(context);
            totals.setOrientation(LinearLayout.VERTICAL);
            totals.setGravity(Gravity.END);
            totals.setFocusable(true);
            total = text(context, 20f, mSpec.ink);
            total.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            total.setLetterSpacing(-0.03f);
            total.setGravity(Gravity.END);
            total.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            TextView totalName = text(context, 9f, mDim);
            totalName.setText(R.string.status_popover_more_total);
            totalName.setGravity(Gravity.END);
            totalName.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            totals.addView(total);
            totals.addView(totalName);
            LinearLayout.LayoutParams totalsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            totalsParams.setMarginStart(px(8f));
            head.addView(totals, totalsParams);
            root.addView(head, matchWrap(0f));

            LinearLayout columns = new LinearLayout(context);
            columns.setOrientation(LinearLayout.HORIZONTAL);
            columns.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            TextView process = text(context, AXIS_SP, mDim);
            process.setText(R.string.status_popover_more_process);
            measure = text(context, AXIS_SP, mDim);
            measure.setGravity(Gravity.END);
            columns.addView(process, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            columns.addView(measure, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            root.addView(columns, matchWrap(GAP_DP));
            root.addView(rule(context), sized(Math.max(1, px(1f)), 4f));

            FrameLayout body = new FrameLayout(context);
            scroll = new ScrollView(context);
            // Inside the card's own scroll: a card cut short (keyboard up) still lets the list scroll.
            scroll.setNestedScrollingEnabled(true);
            scroll.setVerticalScrollBarEnabled(true);
            scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
            list = new LinearLayout(context);
            list.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            body.addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            empty = text(context, LABEL_SP, mDim);
            empty.setSingleLine(false);
            empty.setMaxLines(3);
            empty.setGravity(Gravity.CENTER);
            body.addView(empty, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            root.addView(body, bodyParams);
        }

        void opened() {
            // The sample held when the page opens was read without the list: it does not count.
            lastSample = mDetails == null ? null : mDetails.stats;
            samples = 0;
            scroll.scrollTo(0, 0);
        }

        void bind(@NonNull ReadingKind tab, @Nullable ReadingDetails details) {
            Context context = getContext();
            boolean cpu = tab == ReadingKind.CPU;
            back.setContentDescription(context.getString(R.string.status_popover_more_back,
                context.getString(ReadingCardView.nameOf(tab))));
            setText(subtitle, context.getString(cpu ? R.string.status_popover_more_cpu
                : R.string.status_popover_more_ram));
            setText(measure, context.getString(cpu ? R.string.status_popover_more_cpu_column
                : R.string.status_popover_more_ram_column));
            com.termux.app.statusbar.SystemStatsController.Stats stats = details == null ? null : details.stats;
            String sum = StatusPopoverProcesses.total(stats, tab);
            setText(total, sum == null ? DASH : sum);
            ((View) total.getParent()).setContentDescription(
                context.getString(R.string.status_popover_more_total) + ", " + (sum == null ? DASH : sum));
            if (stats != null && stats != lastSample) {
                lastSample = stats;
                samples++;
            }
            List<StatusPopoverProcesses.Row> ranked = StatusPopoverProcesses.rank(stats, tab);
            boolean none = ranked.isEmpty();
            setText(empty, !none ? "" : context.getString(samples >= SAMPLES_BEFORE_NO_LIST
                ? R.string.status_popover_more_needs_access : R.string.status_popover_more_waiting));
            empty.setVisibility(none ? VISIBLE : GONE);
            while (rows.size() < ranked.size()) {
                ProcessRow row = new ProcessRow(context, rows.isEmpty());
                rows.add(row);
                list.addView(row.root, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            for (int i = 0; i < rows.size(); i++) {
                ProcessRow row = rows.get(i);
                boolean shown = i < ranked.size();
                if (row.root.getVisibility() != (shown ? VISIBLE : GONE)) row.root.setVisibility(shown ? VISIBLE : GONE);
                if (shown) row.bind(ranked.get(i));
            }
        }

        /** What a process is called: an app's label, a kernel thread's plain name, else its own name. */
        @NonNull
        Name nameOf(@NonNull StatusPopoverProcesses.Row row) {
            Name cached = names.get(row.name);
            if (cached != null) return cached;
            Name name;
            String app = row.kernel ? null : appLabel(row.name);
            if (row.kernel) {
                name = new Name(KernelProcessName.friendly(row.name), false);
            } else if (app != null) {
                name = new Name(app, true);
            } else {
                String plain = row.name.replace('_', ' ');
                name = new Name(plain.isEmpty() ? row.name
                    : Character.toUpperCase(plain.charAt(0)) + plain.substring(1), false);
            }
            names.put(row.name, name);
            return name;
        }

        /** The label of the app {@code process} belongs to; null when it is not an installed app. */
        @Nullable
        private String appLabel(@NonNull String process) {
            int colon = process.indexOf(':');
            String packageName = colon > 0 ? process.substring(0, colon) : process;
            if (!packageName.contains(".")) return null;
            try {
                android.content.pm.PackageManager pm = getContext().getPackageManager();
                CharSequence label = pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0));
                return TextUtils.isEmpty(label) ? null : label.toString();
            } catch (Exception e) {
                return null;
            }
        }

        /** One process: its tile (an app's initial, else the processor glyph), name, meter and value. */
        private final class ProcessRow {
            @NonNull final LinearLayout root;
            @NonNull final TextView initial;
            @NonNull final ImageView chip;
            @NonNull final TextView name;
            @NonNull final StatusPopoverArt.Bar meter;
            @NonNull final TextView value;

            ProcessRow(@NonNull Context context, boolean first) {
                root = new LinearLayout(context);
                root.setOrientation(LinearLayout.HORIZONTAL);
                root.setGravity(Gravity.CENTER_VERTICAL);
                root.setMinimumHeight(px(ROW_DP));
                root.setFocusable(true);
                FrameLayout tile = new FrameLayout(context);
                tile.setBackground(box(0x12, 0));
                tile.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                int tileInk = ColorUtils.setAlphaComponent(mSpec.ink, 0xD0);
                initial = text(context, 11f, tileInk);
                initial.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                initial.setGravity(Gravity.CENTER);
                tile.addView(initial, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
                chip = new ImageView(context);
                chip.setImageDrawable(glyph(context, R.drawable.ic_reading_cpu_outline, 14f));
                chip.setImageTintList(ColorStateList.valueOf(tileInk));
                chip.setScaleType(ImageView.ScaleType.CENTER);
                tile.addView(chip, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
                LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(px(TILE_DP), px(TILE_DP));
                tileParams.topMargin = px(4f);
                tileParams.bottomMargin = px(4f);
                root.addView(tile, tileParams);
                LinearLayout middle = new LinearLayout(context);
                middle.setOrientation(LinearLayout.VERTICAL);
                name = text(context, 11.5f, mSpec.ink);
                name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                middle.addView(name);
                meter = new StatusPopoverArt.Bar(context, StatusPopoverArt.Bar.Form.METER, mSpec.ink, mAccent);
                middle.addView(meter, sized(px(METER_DP), 4f));
                LinearLayout.LayoutParams middleParams = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                middleParams.setMarginStart(px(GAP_DP));
                middleParams.setMarginEnd(px(GAP_DP));
                root.addView(middle, middleParams);
                value = text(context, 12f, mSpec.ink);
                value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                value.setFontFeatureSettings("tnum");
                value.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                root.addView(value, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            void bind(@NonNull StatusPopoverProcesses.Row row) {
                Name shown = nameOf(row);
                setText(name, shown.label);
                // An app wears its initial; the system and the kernel the processor's glyph.
                int letter = shown.app ? VISIBLE : GONE;
                if (initial.getVisibility() != letter) initial.setVisibility(letter);
                int glyph = shown.app ? GONE : VISIBLE;
                if (chip.getVisibility() != glyph) chip.setVisibility(glyph);
                if (shown.app) setText(initial, shown.label.substring(0, 1).toUpperCase(Locale.getDefault()));
                meter.setShare(row.fraction);
                setText(value, row.value);
                root.setContentDescription(shown.label + ", " + row.value);
            }
        }
    }

    /** What a process is called, and whether it is an app's. */
    private static final class Name {
        @NonNull final String label;
        final boolean app;

        Name(@NonNull String label, boolean app) {
            this.label = label;
            this.app = app;
        }
    }

    /** A page: a column. */
    @NonNull
    private LinearLayout page(@NonNull Context context) {
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        return page;
    }

    /** What takes up a short page's spare height, so its foot stands at the bottom like the tallest page's. */
    @NonNull
    private View spacer(@NonNull Context context) {
        View spacer = new View(context);
        spacer.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return spacer;
    }

    @NonNull
    private LinearLayout.LayoutParams spacerParams() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
    }

    /**
     * The pages' frame: as tall as the tallest overview (or Media). Every page is then made that tall,
     * so each page's foot stands at the same place; Media no taller than the card shows without
     * scrolling (a phone on its side), so its buttons stay in sight.
     */
    private final class Pages extends FrameLayout {
        Pages(@NonNull Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int childWidth = MeasureSpec.makeMeasureSpec(Math.max(0, width - getPaddingLeft()
                - getPaddingRight()), MeasureSpec.EXACTLY);
            int unbounded = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            // The card scrolls, so the spec is unbounded; its size is still what the scroller shows of this.
            int shown = MeasureSpec.getSize(heightMeasureSpec) - getPaddingTop() - getPaddingBottom();
            int tallest = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child == mMore.root || child.getVisibility() == GONE) continue;
                child.measure(childWidth, unbounded);
                tallest = Math.max(tallest, child.getMeasuredHeight());
            }
            int exact = MeasureSpec.makeMeasureSpec(tallest, MeasureSpec.EXACTLY);
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                if (child == mMedia) {
                    int height = Math.max(child.getMeasuredHeight(), Math.min(tallest, shown));
                    child.measure(childWidth, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
                } else if (child == mMore.root || child.getMeasuredHeight() != tallest) {
                    child.measure(childWidth, exact);
                }
            }
            setMeasuredDimension(width, tallest + getPaddingTop() + getPaddingBottom());
        }
    }

    @NonNull
    private TextView text(@NonNull Context context, float sp, int color) {
        // AppCompat's text view: TextViewCompat autosizes only these before API 27.
        TextView text = new androidx.appcompat.widget.AppCompatTextView(context);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        text.setTextColor(color);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        return text;
    }

    @NonNull
    private View rule(@NonNull Context context) {
        View rule = new View(context);
        rule.setBackgroundColor(mSpec.divider);
        rule.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return rule;
    }

    /** A rounded box: the ink washed at {@code fillAlpha} with an edge at {@code edgeAlpha} (0 for none). */
    @NonNull
    private Drawable box(int fillAlpha, int edgeAlpha) {
        GradientDrawable box = new GradientDrawable();
        box.setCornerRadius(BOX_CORNER_DP * mDensity);
        box.setColor(ColorUtils.setAlphaComponent(mSpec.ink, fillAlpha));
        if (edgeAlpha > 0) box.setStroke(Math.max(1, px(1f)), ColorUtils.setAlphaComponent(mSpec.ink, edgeAlpha));
        return box;
    }

    /** A small rounded square in {@code color}, for a legend or a status. */
    @NonNull
    private Drawable dot(int color, float cornerDp) {
        GradientDrawable dot = new GradientDrawable();
        dot.setCornerRadius(cornerDp * mDensity);
        dot.setColor(color);
        int size = px(DOT_DP);
        dot.setSize(size, size);
        dot.setBounds(0, 0, size, size);
        return dot;
    }

    /** {@code res} at {@code sizeDp}, its own copy, to be tinted by whoever shows it. */
    @NonNull
    private Drawable glyph(@NonNull Context context, @DrawableRes int res, float sizeDp) {
        Drawable drawable = ContextCompat.getDrawable(context, res);
        if (drawable == null) drawable = new android.graphics.drawable.ColorDrawable(0);
        drawable = drawable.mutate();
        int size = px(sizeDp);
        drawable.setBounds(0, 0, size, size);
        return drawable;
    }

    /** The chevron that points onward (mirrored in a right-to-left locale). */
    @NonNull
    private Drawable chevron(@NonNull Context context) {
        Drawable drawable = glyph(context, R.drawable.ic_settings_chevron_right, CHEVRON_DP);
        drawable.setAutoMirrored(true);
        return drawable;
    }

    @NonNull
    private LinearLayout.LayoutParams matchWrap(float topDp) {
        return sized(ViewGroup.LayoutParams.WRAP_CONTENT, topDp);
    }

    @NonNull
    private LinearLayout.LayoutParams sized(int height, float topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, height);
        params.topMargin = px(topDp);
        return params;
    }

    @NonNull
    private LinearLayout.LayoutParams wrap(float topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = px(topDp);
        return params;
    }

    private int px(float dp) {
        return Math.round(dp * mDensity);
    }

    /** Sets {@code text} only when it differs, so an unchanged sample asks for no layout. */
    private static void setText(@NonNull TextView view, @NonNull CharSequence text) {
        if (!TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    /** An hour ("15:00") as the phone's clock writes it: "15:00", or "3 PM" on a 12-hour clock. */
    @NonNull
    private String clock(@NonNull String hhmm) {
        if (android.text.format.DateFormat.is24HourFormat(getContext()) || hhmm.length() < 2) return hhmm;
        try {
            int hour = Integer.parseInt(hhmm.substring(0, 2));
            java.util.Calendar at = java.util.Calendar.getInstance();
            at.set(java.util.Calendar.HOUR_OF_DAY, hour);
            at.set(java.util.Calendar.MINUTE, 0);
            return android.text.format.DateFormat.format("h a", at).toString();
        } catch (NumberFormatException e) {
            return hhmm;
        }
    }

    /** A hero value with its unit drawn smaller ("10" large, "%" small). */
    @NonNull
    private static CharSequence heroText(@NonNull String shown) {
        int unit = StatusPopoverPage.unitStart(shown);
        if (unit <= 0 || unit >= shown.length()) return shown;
        SpannableString text = new SpannableString(shown);
        text.setSpan(new RelativeSizeSpan(UNIT_SCALE), unit, shown.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    // ---- showing ---------------------------------------------------------------------------------

    /**
     * Opens the popover in the SHEETS layer at the status group's {@code cell} in {@code bar}, on
     * {@code tab}: upward from a bar at the bottom, downward from one at the top, clear of the
     * keyboard. False when there is no sheets layer (nothing shows).
     */
    public boolean show(@NonNull View bar, @NonNull Rect cell, @NonNull ReadingKind tab) {
        if (isOpen()) return true;
        if (mClosing) {
            // Reopened while it was leaving: the card's close stops here, before a new card
            // takes its place (restyle), so its end can never take the reopened popover away.
            mCard.animate().cancel();
            finishClose();
        }
        ViewGroup host = WindowLayers.host(id -> bar.getRootView().findViewById(id), WindowLayer.SHEETS);
        if (host == null || host.getWidth() <= 0 || host.getHeight() <= 0) return false;
        // The Look may have changed since it last opened: it wears the glass of now.
        restyle();
        // It opens on the overview, whatever page it closed on.
        setMoreOpen(false);
        select(StatusPopoverPage.settledTab(tab, TopPaneFeed.getMedia() != null));
        refresh();
        int[] bl = new int[2];
        int[] hl = new int[2];
        bar.getLocationOnScreen(bl);
        host.getLocationOnScreen(hl);
        StatusPopoverPlacement.Box anchor = new StatusPopoverPlacement.Box(bl[0] - hl[0] + cell.left,
            bl[1] - hl[1] + cell.top, bl[0] - hl[0] + cell.right, bl[1] - hl[1] + cell.bottom);
        boolean barOnTop = (anchor.top + anchor.bottom) / 2 < host.getHeight() / 2;

        int cardWidth = px(WIDTH_DP) + mInsets[0] + mInsets[2];
        mCard.measure(MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int surfaceHeight = mCard.getMeasuredHeight() - mInsets[1] - mInsets[3];
        StatusPopoverPlacement.Result placed = StatusPopoverPlacement.place(anchor, safeArea(host, hl),
            keyboardTop(host, hl), px(WIDTH_DP), surfaceHeight, barOnTop,
            px(StatusPopoverPlacement.GAP_DP), px(StatusPopoverPlacement.MARGIN_DP));
        StatusPopoverPlacement.Box box = placed.box;
        LayoutParams params = (LayoutParams) mCard.getLayoutParams();
        params.width = box.width() + mInsets[0] + mInsets[2];
        params.height = box.height() < surfaceHeight
            ? box.height() + mInsets[1] + mInsets[3] : ViewGroup.LayoutParams.WRAP_CONTENT;
        // Pinned at its bar-side edge, so a later change of height (a tab, the media widget) grows
        // away from the bar, never over it.
        boolean up = placed.direction == StatusPopoverPlacement.Direction.UP;
        params.gravity = (up ? Gravity.BOTTOM : Gravity.TOP) | Gravity.START;
        params.leftMargin = box.left - mInsets[0];
        params.topMargin = up ? 0 : box.top - mInsets[1];
        params.bottomMargin = up ? host.getHeight() - box.bottom - mInsets[3] : 0;
        mCard.setLayoutParams(params);
        host.addView(this, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        updateLive();

        // It grows out of the status group: from the anchor's end, at the side it opened from.
        mCard.setPivotX(Math.max(0, Math.min(params.width, anchor.right - params.leftMargin)));
        mCard.setPivotY(up ? mInsets[1] + box.height() : mInsets[1]);
        mCard.setAlpha(0f);
        mCard.setScaleX(StatusPopoverPlacement.START_SCALE);
        mCard.setScaleY(StatusPopoverPlacement.START_SCALE);
        mCard.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(StatusPopoverPlacement.OPEN_MS)
            .setInterpolator(new DecelerateInterpolator())
            .setListener(null)
            .start();
        return true;
    }

    /** The safe area in the host's coordinates: the pane less its system bars and cutout. */
    @NonNull
    private static StatusPopoverPlacement.Box safeArea(@NonNull ViewGroup host, @NonNull int[] hl) {
        androidx.core.graphics.Insets bars = androidx.core.graphics.Insets.NONE;
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(host);
        if (insets != null) {
            bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout());
        }
        View root = host.getRootView();
        int[] rl = new int[2];
        root.getLocationOnScreen(rl);
        int left = Math.max(0, rl[0] + bars.left - hl[0]);
        int top = Math.max(0, rl[1] + bars.top - hl[1]);
        int right = Math.min(host.getWidth(), rl[0] + root.getWidth() - bars.right - hl[0]);
        int bottom = Math.min(host.getHeight(), rl[1] + root.getHeight() - bars.bottom - hl[1]);
        return new StatusPopoverPlacement.Box(left, top, Math.max(left, right), Math.max(top, bottom));
    }

    /**
     * The top of whatever keyboard stands now, in the host's coordinates: the system keyboard's
     * inset, the in-app keyboard and the extra-keys row; {@link StatusPopoverPlacement#NO_KEYBOARD}
     * with none.
     */
    private static int keyboardTop(@NonNull ViewGroup host, @NonNull int[] hl) {
        int top = StatusPopoverPlacement.NO_KEYBOARD;
        View root = host.getRootView();
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(host);
        if (insets != null && insets.isVisible(WindowInsetsCompat.Type.ime())) {
            int ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            if (ime > 0) {
                int[] rl = new int[2];
                root.getLocationOnScreen(rl);
                top = rl[1] + root.getHeight() - ime - hl[1];
            }
        }
        int[] at = new int[2];
        for (int id : new int[] {R.id.inapp_keyboard_container}) {
            View keys = root.findViewById(id);
            if (keys == null || !keys.isShown() || keys.getHeight() <= 0) continue;
            keys.getLocationOnScreen(at);
            top = Math.min(top, at[1] - hl[1]);
        }
        return top;
    }

    /** Whether the popover is on screen and not on its way out. */
    public boolean isOpen() {
        return getParent() != null && !mClosing;
    }

    /** The tab label at {@code index} of the row. */
    @androidx.annotation.VisibleForTesting
    @NonNull
    TextView tabAt(int index) {
        return mTabs[index];
    }

    /** Whether the Media panel holds playback or art. */
    @androidx.annotation.VisibleForTesting
    boolean mediaPanelHoldsPlayback() {
        return mMedia.holdsPlayback() || mMedia.holdsArt();
    }

    /** Turns the chosen tab's page to More, as its button does. */
    @androidx.annotation.VisibleForTesting
    void openMore() {
        setMoreOpen(true);
    }

    /** Whether the More page is in front. */
    @androidx.annotation.VisibleForTesting
    boolean isMoreOpen() {
        return mMoreOpen;
    }

    /** Takes the popover off the screen, shrinking back into the status group. */
    public void close() {
        if (!isOpen()) return;
        mClosing = true;
        // The list stops now; the page stays as it is while the card shrinks, and opens on the overview.
        if (mMoreOpen) mListener.onProcesses(false);
        updateLive();
        final FrameLayout card = mCard;
        card.animate().alpha(0f)
            .scaleX(StatusPopoverPlacement.START_SCALE).scaleY(StatusPopoverPlacement.START_SCALE)
            .setDuration(StatusPopoverPlacement.CLOSE_MS)
            .setInterpolator(new AccelerateInterpolator())
            .setListener(new AnimatorListenerAdapter() {
                private boolean mCancelled;

                @Override public void onAnimationCancel(Animator animation) {
                    mCancelled = true;
                }

                @Override public void onAnimationEnd(Animator animation) {
                    card.animate().setListener(null);
                    if (!mCancelled) finishClose();
                }
            })
            .start();
    }

    private void finishClose() {
        mClosing = false;
        ViewGroup parent = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (parent != null) parent.removeView(this);
    }

    // ---- what it shows ---------------------------------------------------------------------------

    /** The readings to show, read again on each change while the popover is open. */
    public void bind(@NonNull ReadingDetails details, boolean fahrenheit) {
        mDetails = details;
        mFahrenheit = fahrenheit;
        refresh();
    }

    private void select(@NonNull ReadingKind tab) {
        mTab = tab;
        // More stays open across CPU and Memory, and gives way to any other tab.
        if (mMoreOpen && !StatusPopoverPage.hasProcesses(tab)) setMoreOpen(false);
        showPage();
        updateLive();
        for (int i = 0; i < mTabs.length; i++) {
            boolean on = ROW[i] == tab;
            TextView view = mTabs[i];
            view.setSelected(on);
            int color = on ? mAccent : mDim;
            view.setTextColor(color);
            TextViewCompat.setCompoundDrawableTintList(view, ColorStateList.valueOf(color));
            if (on) {
                GradientDrawable wash = new GradientDrawable();
                wash.setCornerRadius(TAB_CORNER_DP * mDensity);
                wash.setColor(ColorUtils.setAlphaComponent(mAccent, TAB_WASH_ALPHA));
                view.setBackground(wash);
            } else {
                view.setBackground(PhysicalSurfaceViews.rowStateLayer(getContext(), mSpec));
            }
        }
    }

    /** Opens or closes the More page over the chosen tab's overview. */
    private void setMoreOpen(boolean open) {
        boolean allowed = open && StatusPopoverPage.hasProcesses(mTab);
        if (allowed == mMoreOpen) return;
        mMoreOpen = allowed;
        if (allowed) mMore.opened();
        showPage();
        mListener.onProcesses(allowed);
        refreshReadings();
        // Focus follows the turn: onto the way back, or back onto the More that was pressed.
        View focus = allowed ? mMore.back : mTab == ReadingKind.CPU ? mCpu.more
            : mTab == ReadingKind.RAM ? mRam.more : null;
        if (focus != null && isAttachedToWindow() && !mClosing) focus.requestFocus();
    }

    /** Shows the chosen tab's page; the rest keep their room (so every tab is one height) unseen. */
    private void showPage() {
        boolean media = mTab == StatusPopoverPage.MEDIA_TAB;
        show(mCpu.root, !mMoreOpen && mTab == ReadingKind.CPU);
        show(mRam.root, !mMoreOpen && mTab == ReadingKind.RAM);
        show(mBattery.root, mTab == ReadingKind.BATTERY);
        boolean ask = !mWeatherKnown && mListener.weatherNeedsLocation();
        show(mWeather.root, mTab == ReadingKind.WEATHER && !ask);
        show(mWeatherAsk, mTab == ReadingKind.WEATHER && ask);
        show(mMore.root, mMoreOpen);
        int mediaShown = media ? VISIBLE : GONE;
        if (mMedia.getVisibility() != mediaShown) mMedia.setVisibility(mediaShown);
    }

    private static void show(@NonNull View page, boolean shown) {
        int visibility = shown ? VISIBLE : INVISIBLE;
        if (page.getVisibility() != visibility) page.setVisibility(visibility);
    }

    private void refresh() {
        refreshReadings();
        // The location may have been allowed since.
        showPage();
        refreshMedia();
    }

    /** Binds every page, shown or not, so each keeps the height its readings give it. */
    private void refreshReadings() {
        ReadingDetails details = mDetails;
        if (details == null) details = new ReadingDetails();
        long now = android.os.SystemClock.uptimeMillis();
        String hour = mHour.format(new Date());
        mCpu.bind(StatusPopoverPage.of(ReadingKind.CPU, details, mFahrenheit, hour, now));
        mRam.bind(StatusPopoverPage.of(ReadingKind.RAM, details, mFahrenheit, hour, now));
        mBattery.bind(StatusPopoverPage.of(ReadingKind.BATTERY, details, mFahrenheit, hour, now));
        StatusPopoverPage weather = StatusPopoverPage.of(ReadingKind.WEATHER, details, mFahrenheit, hour, now);
        mWeatherKnown = weather.sky >= 0;
        mWeather.bind(weather);
        if (mMoreOpen) mMore.bind(mTab, mDetails);
    }

    /**
     * The Media tab: in the row only while something plays; the popover falls back to the first tab
     * when playback ends under it.
     */
    private void refreshMedia() {
        TopPaneMediaState media = TopPaneFeed.getMedia();
        TextView tab = mTabs[ROW.length - 1];
        int shown = media != null ? VISIBLE : GONE;
        if (tab.getVisibility() != shown) tab.setVisibility(shown);
        ReadingKind settled = StatusPopoverPage.settledTab(mTab, media != null);
        if (settled != mTab) {
            select(settled);
            refreshReadings();
        }
        // The art is bound only while the Media page is in a pane: not under another tab, and
        // not for a popover that never opened.
        if (media != null && mTab == StatusPopoverPage.MEDIA_TAB && getParent() != null) {
            mMedia.bind(media, ownerIcon(media.packageName));
        } else {
            mMedia.clear();
        }
        updateLive();
    }

    /** Whether the Media page was on screen when the bar was last told ({@link Listener#onMediaShown}). */
    private boolean mMediaShown;

    /** The Media tab is live (bars capturing, times moving) only while it is open, chosen and playing. */
    private void updateLive() {
        TopPaneMediaState media = TopPaneFeed.getMedia();
        boolean shown = isOpen() && mTab == StatusPopoverPage.MEDIA_TAB && media != null;
        mMedia.setLive(shown && media.playing);
        if (shown == mMediaShown) return;
        mMediaShown = shown;
        mListener.onMediaShown(shown);
    }

    @Override
    public void onTopPaneFeedChanged() {
        if (getParent() != null) refreshMedia();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        TopPaneFeed.addObserver(this);
        refreshMedia();
    }

    @Override
    protected void onDetachedFromWindow() {
        TopPaneFeed.removeObserver(this);
        // The card is kept between openings: it lets go of the art and the playback until shown again.
        mMedia.clear();
        // The app may be updated before it opens again.
        mMediaIcon = null;
        mMediaIconPackage = null;
        super.onDetachedFromWindow();
    }

    private void bindFact(@NonNull LinearLayout cell, @NonNull StatusPopoverPage.Stat stat) {
        TextView name = (TextView) cell.getChildAt(0);
        TextView value = (TextView) cell.getChildAt(1);
        String label = label(stat);
        setText(name, label);
        String shown = shownValue(stat);
        setText(value, shown);
        cell.setContentDescription(spoken(label, stat, shown));
    }

    @NonNull
    private String label(@NonNull StatusPopoverPage.Stat stat) {
        return getContext().getString(labelOf(stat.label));
    }

    @NonNull
    private String shownValue(@NonNull StatusPopoverPage.Stat stat) {
        if (stat.value != null) return stat.value;
        if (stat.word != null) return getContext().getString(wordOf(stat.word));
        return DASH;
    }

    /** What a reading says aloud: its name and value, or for a dash, why there is none. */
    @NonNull
    private String spoken(@NonNull String label, @NonNull StatusPopoverPage.Stat stat, @NonNull String shown) {
        if (stat.missing == StatusPopoverPage.Missing.NOT_EXPOSED) {
            return getContext().getString(R.string.status_popover_not_exposed, label);
        }
        if (stat.missing == StatusPopoverPage.Missing.NOT_YET) {
            return getContext().getString(R.string.status_popover_not_yet, label);
        }
        return label + ", " + shown;
    }

    @Nullable
    private Drawable ownerIcon(@NonNull String packageName) {
        if (packageName.isEmpty()) return null;
        if (!packageName.equals(mMediaIconPackage)) {
            mMediaIconPackage = packageName;
            mMediaIcon = com.termux.app.launcher.icon.PackageIcons.artwork(getContext(), packageName);
        }
        return mMediaIcon;
    }

    @StringRes
    static int labelOf(@NonNull StatusPopoverPage.Label label) {
        switch (label) {
            case CPU_IN_USE: return R.string.status_popover_cpu_in_use;
            case TEMPERATURE: return R.string.status_popover_temperature;
            case CORES: return R.string.status_popover_cores;
            case TOP_SPEED: return R.string.status_popover_top_speed;
            case MEMORY_USED: return R.string.status_popover_memory_used;
            case UTILIZATION: return R.string.status_popover_utilization;
            case USED: return R.string.status_popover_used;
            case FREE: return R.string.status_popover_free;
            case TOTAL: return R.string.status_popover_total;
            case CHARGE: return R.string.status_popover_charge;
            case STATUS: return R.string.status_popover_status;
            case REMAINING: return R.string.status_popover_remaining;
            case UNTIL_FULL: return R.string.status_popover_until_full;
            case DRAIN_RATE: return R.string.status_popover_drain_rate;
            case CHARGE_RATE: return R.string.status_popover_charge_rate;
            case POWER_SOURCE: return R.string.status_popover_power_source;
            case NOW: return R.string.status_popover_now;
            case HIGH_LOW: return R.string.status_popover_high_low;
            case FEELS_LIKE: return R.string.status_popover_feels_like;
            case HUMIDITY: return R.string.status_popover_humidity;
            case PLACE:
            default: return R.string.status_popover_place;
        }
    }

    @StringRes
    static int wordOf(@NonNull StatusPopoverPage.Word word) {
        switch (word) {
            case CHARGING: return R.string.status_popover_charging;
            case FULL: return R.string.status_popover_full;
            case UNPLUGGED: return R.string.status_popover_unplugged;
            case CHARGER: return R.string.status_popover_charger;
            case USB: return R.string.status_popover_usb;
            case WIRELESS: return R.string.status_popover_wireless;
            case DOCK: return R.string.status_popover_dock;
            case ON_BATTERY:
            default: return R.string.status_popover_on_battery;
        }
    }

    @StringRes
    static int nameOf(@NonNull ReadingKind kind) {
        switch (kind) {
            case CPU: return R.string.control_bar_reading_cpu;
            case RAM: return R.string.control_bar_reading_ram;
            case WEATHER: return R.string.control_bar_reading_weather;
            case MEDIA: return R.string.control_bar_reading_media;
            case BATTERY:
            default: return R.string.control_bar_reading_battery;
        }
    }

    /** Each tab's glyph: the status group's own outlines, and a note for what is playing. */
    @DrawableRes
    static int glyphOf(@NonNull ReadingKind kind) {
        switch (kind) {
            case CPU: return R.drawable.ic_reading_cpu_outline;
            case RAM: return R.drawable.ic_reading_ram_outline;
            case WEATHER: return R.drawable.ic_reading_cloud;
            case MEDIA: return R.drawable.ic_ms_music_note;
            case BATTERY:
            default: return R.drawable.ic_reading_battery_outline;
        }
    }
}
