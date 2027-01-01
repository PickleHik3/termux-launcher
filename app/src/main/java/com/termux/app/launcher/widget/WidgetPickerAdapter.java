package com.termux.app.launcher.widget;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.haptics.Haptics;
import com.termux.app.material.M3;
import com.termux.shared.termux.font.NerdFontSpans;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Collapsed app rows and their provider cards for the focusless in-pane picker.
 *
 * <p>A phone offers a few hundred widgets; one row each is a scroll nobody reads to the end of. The
 * list is therefore one row per app — icon, name, how many widgets it offers — and the cards appear
 * only inside the app the user opened. Which apps are open is sheet-scoped state held here, so a
 * picker that closes and reopens starts collapsed again, and a search opens the apps it found
 * matches in so the results need no second tap.
 */
public final class WidgetPickerAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    public interface Listener {
        void onProviderSelected(@NonNull WidgetProviderItem item);
        /**
         * The card was held rather than tapped: the finger is taking this widget out of the sheet
         * to choose a cell for it. {@code card} is the row the press landed on, whose picture the
         * finger carries, and the coordinates are the finger's, on screen.
         */
        default void onProviderHeld(@NonNull WidgetProviderItem item, @NonNull View card,
                                    float rawX, float rawY) { }
    }
    /** Whether a widget fits the grid at all; a card that does not is shut. */
    public interface FitPredicate { boolean canFit(@NonNull WidgetProviderItem item); }
    public interface PreviewLoader {
        /**
         * Resolves the card's artwork: a live preview where the provider offers one, otherwise its
         * preview bitmap, otherwise its icon.
         */
        void loadPreview(@NonNull WidgetProviderItem item,
                         @NonNull WidgetProviderCatalogLoader.PreviewCallback callback);
        /** This provider's live preview would not inflate; give the card a flat one from now on. */
        default void notePreviewRenderFailed(@NonNull WidgetProviderItem item) { }
        /** The rows are gone, so is every preview that was held for them. */
        void releasePreviews();
    }
    private static final int HEADER = 0;
    private static final int PROVIDER = 1;
    private final ArrayList<WidgetAppGroup> catalog = new ArrayList<>();
    private final Set<String> expanded = new HashSet<>();
    private final Set<String> expandedBeforeSearch = new HashSet<>();
    private final ArrayList<Object> rows = new ArrayList<>();
    private final Listener listener;
    private String query = "";
    private FitPredicate fit = item -> item.fits;
    @Nullable private PreviewLoader previews;

    public WidgetPickerAdapter(@NonNull Listener listener) { this.listener = listener; }
    /**
     * Only a widget's card reads the predicate. It is set again with every catalogue that arrives,
     * and a picker showing app rows alone, as a fresh open does, has nothing to rebind for it.
     */
    public void setFitPredicate(@NonNull FitPredicate value) {
        fit = value;
        for (Object row : rows) {
            if (row instanceof WidgetProviderItem) { notifyDataSetChanged(); return; }
        }
    }
    public void setPreviewLoader(@Nullable PreviewLoader value) { previews = value; }

    /** A row bound again for this alone keeps everything but its inks. */
    private static final Object INKS = new Object();
    /** How strong a count, a chevron and a description are beside the names. */
    private static final int QUIET_ALPHA = 0xB3;
    /** What the names are written in, and the quieter words; 0 for the theme's own. */
    @ColorInt private int ink, quietInk;

    /** The theme's ink {@code ink} as the rows' quieter words wear it. */
    @ColorInt
    static int quiet(@ColorInt int ink) {
        return (ink & 0x00FFFFFF) | (QUIET_ALPHA << 24);
    }

    /** The inks the rows read in on the sheet's glass: the names' and the quieter words'. */
    void setInks(@ColorInt int names, @ColorInt int quieter) {
        if (names == ink && quieter == quietInk) return;
        ink = names; quietInk = quieter;
        notifyItemRangeChanged(0, rows.size(), INKS);
    }

    private void inkRow(@NonNull View row, boolean header) {
        int theme = M3.onSurfaceVariant(row.getContext());
        int names = ink == 0 ? theme : ink;
        int quieter = quietInk == 0 ? quiet(theme) : quietInk;
        ink(row, header ? "label" : "title", names);
        ink(row, header ? "count" : "description", quieter);
        ink(row, header ? "chevron" : "span", header ? quieter : names);
    }

    private static void ink(@NonNull View row, @NonNull String tag, @ColorInt int color) {
        TextView text = row.findViewWithTag(tag);
        if (text.getCurrentTextColor() != color) text.setTextColor(color);
    }

    /** An empty catalog is the picker closing: collapse state and the query go with it. */
    public void submit(@NonNull List<WidgetAppGroup> groups) {
        catalog.clear(); catalog.addAll(groups);
        if (catalog.isEmpty()) {
            expanded.clear(); expandedBeforeSearch.clear(); query = "";
            if (previews != null) previews.releasePreviews();
        }
        rebuild();
    }

    /**
     * Filters to matching widgets and opens the apps they are in. Clearing the query puts the list
     * back the way the user had it before they started typing.
     */
    public void setQuery(@Nullable String value) {
        String next = value == null ? "" : value;
        boolean wasSearching = !WidgetPickerSearch.normalize(query).isEmpty();
        boolean searching = !WidgetPickerSearch.normalize(next).isEmpty();
        query = next;
        if (searching) {
            if (!wasSearching) { expandedBeforeSearch.clear(); expandedBeforeSearch.addAll(expanded); }
            expanded.clear();
            for (WidgetAppGroup group : WidgetPickerSearch.filter(catalog, query)) {
                expanded.add(group.key());
            }
        } else if (wasSearching) {
            expanded.clear(); expanded.addAll(expandedBeforeSearch); expandedBeforeSearch.clear();
        }
        rebuild();
    }

    /** True while a query is in force and nothing in the catalog answers it. */
    public boolean searchFoundNothing() {
        return !WidgetPickerSearch.normalize(query).isEmpty() && rows.isEmpty();
    }

    public boolean anyProviderFits() {
        for (WidgetAppGroup group : catalog) {
            for (WidgetProviderItem item : group.providers) if (fit.canFit(item)) return true;
        }
        return false;
    }

    void toggleSection(@NonNull WidgetAppGroup group) {
        if (!expanded.remove(group.key())) expanded.add(group.key());
        rebuild();
    }

    boolean isExpanded(@NonNull WidgetAppGroup group) { return expanded.contains(group.key()); }

    private void rebuild() {
        ArrayList<Object> next = new ArrayList<>();
        for (WidgetAppGroup group : WidgetPickerSearch.filter(catalog, query)) {
            boolean open = expanded.contains(group.key());
            next.add(new Section(group, open));
            if (open) next.addAll(group.providers);
        }
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new RowDiff(rows, next));
        rows.clear(); rows.addAll(next);
        diff.dispatchUpdatesTo(this);
    }

    @Override public int getItemViewType(int position) {
        return rows.get(position) instanceof Section ? HEADER : PROVIDER;
    }
    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent,
                                                                         int type) {
        float density = parent.getResources().getDisplayMetrics().density;
        if (type == HEADER) {
            LinearLayout row = new LinearLayout(parent.getContext());
            row.setGravity(Gravity.CENTER_VERTICAL); row.setOrientation(LinearLayout.HORIZONTAL);
            row.setMinimumHeight(Math.round(56 * density));
            row.setPadding(Math.round(16 * density), Math.round(10 * density),
                Math.round(16 * density), Math.round(10 * density));
            ImageView icon = new ImageView(parent.getContext()); icon.setTag("icon");
            row.addView(icon, new LinearLayout.LayoutParams(Math.round(28 * density), Math.round(28 * density)));
            TextView label = new TextView(parent.getContext()); label.setTag("label");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMarginStart(Math.round(10 * density)); row.addView(label, lp);
            TextView count = new TextView(parent.getContext()); count.setTag("count");
            LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            countParams.setMarginStart(Math.round(8 * density)); row.addView(count, countParams);
            TextView chevron = new TextView(parent.getContext()); chevron.setTag("chevron");
            chevron.setGravity(Gravity.CENTER);
            chevron.setTypeface(NerdFontSpans.typeface(parent.getContext()));
            chevron.setTextSize(14f);
            LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(
                Math.round(20 * density), ViewGroup.LayoutParams.WRAP_CONTENT);
            chevronParams.setMarginStart(Math.round(8 * density));
            row.addView(chevron, chevronParams);
            return new Holder(row, false);
        }
        LinearLayout card = new LinearLayout(parent.getContext());
        card.setOrientation(LinearLayout.HORIZONTAL); card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(Math.round(72 * density)); card.setPadding(Math.round(28 * density),
            Math.round(8 * density), Math.round(16 * density), Math.round(8 * density));
        // The slot is the card's picture of the widget: sized to a template at bind, clipped to the
        // corner the platform gives widget backgrounds, and holding either a host view or a bitmap.
        PreviewSlot slot = new PreviewSlot(parent.getContext()); slot.setTag("slot");
        slot.setClipChildren(true);
        slot.setOutlineProvider(cardOutline(parent.getContext()));
        slot.setClipToOutline(true);
        ImageView preview = new ImageView(parent.getContext()); preview.setTag("preview");
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        slot.addView(preview, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT));
        WidgetPickerCardTemplate initial = WidgetPickerCardTemplate.forSpan(1, 1);
        card.addView(slot, new LinearLayout.LayoutParams(initial.widthPx(density),
            initial.heightPx(density)));
        LinearLayout labels = new LinearLayout(parent.getContext()); labels.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(parent.getContext()); title.setTag("title");
        TextView span = new TextView(parent.getContext()); span.setTag("span");
        TextView description = new TextView(parent.getContext()); description.setTag("description");
        description.setVisibility(View.GONE);
        labels.addView(title); labels.addView(description); labels.addView(span);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMarginStart(Math.round(12 * density)); card.addView(labels, lp);
        return new Holder(card, true);
    }
    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position,
                                           @NonNull List<Object> payloads) {
        if (payloads.isEmpty()) { onBindViewHolder(holder, position); return; }
        inkRow(holder.itemView, rows.get(position) instanceof Section);
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object row = rows.get(position);
        Holder cell = (Holder) holder;
        cell.bound = row;
        inkRow(holder.itemView, row instanceof Section);
        if (row instanceof Section) { bindSection(holder, (Section) row); return; }
        WidgetProviderItem item = (WidgetProviderItem) row;
        TextView title = holder.itemView.findViewWithTag("title");
        TextView span = holder.itemView.findViewWithTag("span");
        WidgetPickerCardTemplate template = WidgetPickerCardTemplate.forSpan(item.columnSpan,
            item.rowSpan);
        cell.template = template;
        applySlotSize(cell, template);
        // The gallery glyph stands in while the artwork resolves.
        releaseHost(cell);
        ImageView slotImage = holder.itemView.findViewWithTag("preview");
        slotImage.setVisibility(View.VISIBLE);
        applyPreview(slotImage, null);
        requestArtwork(cell, item, true);
        title.setText(item.label);
        Resources res = holder.itemView.getResources();
        String spanText;
        if (item.minimumColumnSpan > 0 && item.minimumRowSpan > 0
            && (item.minimumColumnSpan != item.columnSpan || item.minimumRowSpan != item.rowSpan)) {
            spanText = res.getString(R.string.widget_picker_card_span_minimum, item.columnSpan,
                item.rowSpan, item.minimumColumnSpan, item.minimumRowSpan);
        } else {
            spanText = res.getString(R.string.widget_picker_card_span, item.columnSpan, item.rowSpan);
        }
        if (item.isBuiltin() && !item.sizes.isEmpty()) {
            // One card per kind: its sizes grouped, and what it is for.
            spanText = item.sizes;
        }
        span.setText(spanText);
        TextView description = holder.itemView.findViewWithTag("description");
        description.setText(item.description);
        description.setVisibility(item.description.isEmpty() ? View.GONE : View.VISIBLE);
        // Only a widget larger than the whole grid is shut: one that merely has no room on the
        // page on screen stays live, since a hold can still carry it to another page.
        boolean enabled = fit.canFit(item);
        holder.itemView.setEnabled(enabled); holder.itemView.setAlpha(enabled ? 1f : 0.45f);
        holder.itemView.setClickable(enabled); makeKeyboardReachable(holder.itemView);
        holder.itemView.setContentDescription(res.getString(enabled
            ? R.string.widget_picker_card_description
            : R.string.widget_picker_card_description_too_big, item.label, spanText));
        holder.itemView.setOnClickListener(enabled ? view -> listener.onProviderSelected(item) : null);
        // The hold rides alongside the tap rather than replacing it: the listener never consumes
        // an event, so a press that is not held long enough is the click it has always been.
        cell.hold.arm(enabled);
    }

    /**
     * A press held still on a card hands the widget to the finger.
     *
     * <p>It cannot be a long-click listener: a long click arrives only once the finger lifts on
     * some paths and, more to the point, {@link View} would then consume the gesture inside a list
     * that is about to be recycled away. This watches the stream without taking it, and the moment
     * the hold matures it says so; whoever answers is responsible for taking the stream off the
     * sheet. Movement past the touch slop is a scroll, and the hold is dropped.
     */
    private final class CardHold implements View.OnTouchListener {
        private final Holder cell;
        private final int slop;
        private final Runnable matured = this::mature;
        private boolean armed;
        private boolean watching;
        private float downX, downY, rawX, rawY;

        CardHold(@NonNull Holder cell) {
            this.cell = cell;
            slop = ViewConfiguration.get(cell.itemView.getContext()).getScaledTouchSlop();
            cell.itemView.setOnTouchListener(this);
        }

        /** A card too big for the grid refuses the hold exactly as it refuses the tap. */
        void arm(boolean value) { armed = value; if (!value) stop(); }

        void stop() {
            watching = false;
            cell.itemView.removeCallbacks(matured);
        }

        @Override public boolean onTouch(View view, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    stop();
                    if (!armed || !(cell.bound instanceof WidgetProviderItem)) break;
                    downX = event.getX(); downY = event.getY();
                    rawX = event.getRawX(); rawY = event.getRawY();
                    watching = true;
                    view.postDelayed(matured, ViewConfiguration.getLongPressTimeout());
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!watching) break;
                    rawX = event.getRawX(); rawY = event.getRawY();
                    if (Math.hypot(event.getX() - downX, event.getY() - downY) > slop) stop();
                    break;
                default:
                    stop();
                    break;
            }
            return false;
        }

        private void mature() {
            if (!watching) return;
            watching = false;
            Object bound = cell.bound;
            if (!(bound instanceof WidgetProviderItem)) return;
            Haptics.tick(cell.itemView, HapticFeedbackConstants.LONG_PRESS);
            listener.onProviderHeld((WidgetProviderItem) bound, cell.itemView, rawX, rawY);
        }
    }

    /**
     * Rows take focus from a keyboard or D-pad, never from a touch (touch-mode focus would move the
     * focus ring and the IME target on every tap), and show it with a wash over the row.
     */
    private static void makeKeyboardReachable(@NonNull View row) {
        row.setFocusable(true); row.setFocusableInTouchMode(false);
        if (row.getBackground() != null) return;
        android.graphics.drawable.StateListDrawable states =
            new android.graphics.drawable.StateListDrawable();
        int wash = (M3.onSurface(row.getContext()) & 0x00FFFFFF) | 0x24000000;
        states.addState(new int[]{android.R.attr.state_focused},
            new android.graphics.drawable.ColorDrawable(wash));
        row.setBackground(states);
    }

    /** The app row stays live whatever its widgets measure: it is how they are reached at all. */
    private void bindSection(@NonNull RecyclerView.ViewHolder holder, @NonNull Section section) {
        WidgetAppGroup group = section.group;
        Resources resources = holder.itemView.getResources();
        ImageView icon = holder.itemView.findViewWithTag("icon");
        TextView label = holder.itemView.findViewWithTag("label");
        TextView count = holder.itemView.findViewWithTag("count");
        TextView chevron = holder.itemView.findViewWithTag("chevron");
        icon.setImageDrawable(group.badgedIcon);
        if (!group.label.contentEquals(label.getText())) {
            label.setText(group.label);
            // The name shares the row by weight, and a text view whose width is not its own to
            // choose keeps the width it has when its text changes. Without this a reused row kept
            // the last app's name width, and the count stood a different gap away in every row.
            label.requestLayout();
        }
        String countText = resources.getQuantityString(R.plurals.widget_picker_widget_count,
            section.count, section.count);
        count.setText(countText);
        chevron.setText(com.termux.app.launcher.widget.builtin.WidgetIcons.label(chevron.getContext(),
            section.expanded ? com.termux.app.launcher.widget.builtin.WidgetIcons.CHEVRON_UP
                : com.termux.app.launcher.widget.builtin.WidgetIcons.CHEVRON_DOWN));
        holder.itemView.setEnabled(true); holder.itemView.setAlpha(1f);
        holder.itemView.setClickable(true); makeKeyboardReachable(holder.itemView);
        holder.itemView.setContentDescription(resources.getString(
            R.string.widget_picker_app_description, group.label, countText,
            resources.getString(section.expanded ? R.string.widget_picker_app_expanded
                : R.string.widget_picker_app_collapsed)));
        holder.itemView.setOnClickListener(view -> toggleSection(group));
    }

    /** A recycled card gives its host view back before the holder is aimed at another provider. */
    @Override public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewRecycled(holder);
        if (holder instanceof Holder) {
            releaseHost((Holder) holder);
            ((Holder) holder).hold.stop();
            ((Holder) holder).bound = null;
        }
    }

    private void requestArtwork(@NonNull Holder cell, @NonNull WidgetProviderItem item,
                                boolean allowRetry) {
        if (previews == null) return;
        previews.loadPreview(item, (loaded, artwork) -> {
            // The holder may have been recycled onto another row by the time this lands.
            if (cell.bound != loaded) return;
            applyArtwork(cell, item, artwork, allowRetry);
        });
    }

    /**
     * A live preview becomes a real host view with no bound id; anything else stays a bitmap. A
     * provider whose preview will not inflate is reported once and asked again for a flat one —
     * the retry cannot come back live, so it cannot loop.
     */
    private void applyArtwork(@NonNull Holder cell, @NonNull WidgetProviderItem item,
                              @Nullable WidgetPreviewArtwork artwork, boolean allowRetry) {
        ImageView preview = cell.itemView.findViewWithTag("preview");
        if (artwork != null && artwork.isLive()) {
            FrameLayout slot = cell.itemView.findViewWithTag("slot");
            try {
                PreviewHost host = cell.host;
                if (host == null) {
                    host = new PreviewHost(cell.itemView.getContext());
                    cell.host = host;
                }
                host.failed = false;
                if (host.getParent() != slot) {
                    if (host.getParent() instanceof ViewGroup) {
                        ((ViewGroup) host.getParent()).removeView(host);
                    }
                    slot.addView(host, 0);
                }
                host.setAppWidget(0, item.info);
                // The card is the edge here, so it needs none of a home screen's room around it.
                host.setPadding(0, 0, 0, 0);
                host.updateAppWidget(artwork.remoteViews);
                if (host.failed) throw new IllegalStateException("the preview layout did not build");
                // A picture of a widget, not a widget: it says nothing of its own and is not read.
                host.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                host.setContentDescription(null);
                scaleIntoSlot(host, item, cell.template,
                    cell.itemView.getResources().getDisplayMetrics().density);
                preview.setVisibility(View.GONE);
                return;
            } catch (RuntimeException | LinkageError failure) {
                releaseHost(cell);
                if (previews != null) previews.notePreviewRenderFailed(item);
                preview.setVisibility(View.VISIBLE);
                applyPreview(preview, null);
                if (allowRetry) requestArtwork(cell, item, false);
                return;
            }
        }
        releaseHost(cell);
        preview.setVisibility(View.VISIBLE);
        applyPreview(preview, artwork == null ? null : artwork.image);
    }

    /** The card is the template's size whatever the artwork turns out to be. */
    private static void applySlotSize(@NonNull Holder cell,
                                      @NonNull WidgetPickerCardTemplate template) {
        View slot = cell.itemView.findViewWithTag("slot");
        if (slot == null) return;
        float density = cell.itemView.getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams params = slot.getLayoutParams();
        int width = template.widthPx(density);
        int height = template.heightPx(density);
        if (params.width != width || params.height != height) {
            params.width = width; params.height = height; slot.setLayoutParams(params);
        }
    }

    /**
     * The host view is laid out at the widget's own pixel size and then scaled into the card, so a
     * preview layout written for a 4x2 widget is not asked to fit a 4x2 card's worth of dp.
     */
    private static void scaleIntoSlot(@NonNull AppWidgetHostView host,
                                      @NonNull WidgetProviderItem item,
                                      @NonNull WidgetPickerCardTemplate template, float density) {
        int slotWidth = template.widthPx(density);
        int slotHeight = template.heightPx(density);
        int naturalWidth = Math.max(1, item.info == null ? slotWidth : item.info.minWidth);
        int naturalHeight = Math.max(1, item.info == null ? slotHeight : item.info.minHeight);
        float scale = Math.min(slotWidth / (float) naturalWidth,
            slotHeight / (float) naturalHeight);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(naturalWidth, naturalHeight);
        params.leftMargin = Math.round((slotWidth - naturalWidth * scale) / 2f);
        params.topMargin = Math.round((slotHeight - naturalHeight * scale) / 2f);
        host.setLayoutParams(params);
        host.setPivotX(0f); host.setPivotY(0f);
        host.setScaleX(scale); host.setScaleY(scale);
    }

    /**
     * The host of one card's live preview. The platform does not throw when a provider's layout
     * will not build: it puts its own "Couldn't add widget" text in the host. This host says so
     * instead, so the card falls back to a flat picture as it does for any other failure.
     */
    private static final class PreviewHost extends AppWidgetHostView {
        boolean failed;
        PreviewHost(@NonNull android.content.Context context) { super(context); }
        @Override protected View getErrorView() {
            failed = true;
            return new View(getContext());
        }
    }

    private static void releaseHost(@NonNull Holder cell) {
        AppWidgetHostView host = cell.host;
        if (host == null) return;
        if (host.getParent() instanceof ViewGroup) ((ViewGroup) host.getParent()).removeView(host);
        cell.host = null;
    }

    /**
     * The slot swallows every touch before its children see it. A preview layout carries the
     * provider's own clickable views and pending intents, and the card is a card: tapping it adds
     * the widget. Intercepting without handling leaves the tap to the card itself.
     */
    private static final class PreviewSlot extends FrameLayout {
        PreviewSlot(@NonNull Context context) { super(context); }
        @Override public boolean onInterceptTouchEvent(MotionEvent event) { return true; }
    }

    /**
     * The corner a widget wears, never more than a quarter of the card — a 1x1 card at the
     * platform's full radius would read as a circle.
     */
    @NonNull private static ViewOutlineProvider cardOutline(@NonNull Context context) {
        final float systemRadius = systemWidgetRadius(context);
        return new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                float radius = Math.min(systemRadius,
                    Math.min(view.getWidth(), view.getHeight()) * 0.25f);
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        };
    }

    private static float systemWidgetRadius(@NonNull Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                return context.getResources().getDimension(
                    android.R.dimen.system_app_widget_background_radius);
            } catch (Resources.NotFoundException ignored) {
                // Fall through to the fixed radius.
            }
        }
        return 16f * density;
    }

    @Override public int getItemCount() { return rows.size(); }
    @Nullable public WidgetProviderItem providerAt(int adapterPosition) {
        Object value = rows.get(adapterPosition);
        return value instanceof WidgetProviderItem ? (WidgetProviderItem) value : null;
    }
    @Nullable WidgetAppGroup sectionAt(int adapterPosition) {
        Object value = rows.get(adapterPosition);
        return value instanceof Section ? ((Section) value).group : null;
    }
    /** Artwork fills the card; the stand-in glyph is left at its own size in the middle of it. */
    private static void applyPreview(@NonNull ImageView view, @Nullable Drawable preview) {
        if (preview != null) {
            view.setScaleType(ImageView.ScaleType.FIT_CENTER);
            view.setImageDrawable(preview);
        } else {
            view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            view.setImageResource(android.R.drawable.ic_menu_gallery);
        }
    }

    /** One collapsed or open app row; rebuilt on every change, so it carries its own state. */
    private static final class Section {
        final WidgetAppGroup group; final boolean expanded; final int count;
        Section(WidgetAppGroup group, boolean expanded) {
            this.group = group; this.expanded = expanded; this.count = group.providerCount;
        }
    }

    /** Rows keyed header=profile+package, provider=profile+component; app rows also compare their
     * open state and count, because those change without the catalog changing. */
    private static final class RowDiff extends DiffUtil.Callback {
        final List<Object> old; final List<Object> next;
        RowDiff(List<Object> old, List<Object> next) {
            this.old = new ArrayList<>(old); this.next = next;
        }
        @Override public int getOldListSize() { return old.size(); }
        @Override public int getNewListSize() { return next.size(); }
        @Override public boolean areItemsTheSame(int oldPosition, int newPosition) {
            return key(old.get(oldPosition)).equals(key(next.get(newPosition)));
        }
        @Override public boolean areContentsTheSame(int oldPosition, int newPosition) {
            Object before = old.get(oldPosition);
            Object after = next.get(newPosition);
            if (before instanceof Section && after instanceof Section) {
                Section a = (Section) before; Section b = (Section) after;
                // What the row shows, not which object holds it: the app rows arrive first and
                // the same apps again with their widgets, and neither arrival changes a row.
                return a.group.badgedIcon == b.group.badgedIcon
                    && a.group.label.equals(b.group.label)
                    && a.expanded == b.expanded && a.count == b.count;
            }
            return before == after;
        }
        static String key(Object row) {
            if (row instanceof Section) return "h " + ((Section) row).group.key();
            WidgetProviderItem item = (WidgetProviderItem) row;
            return "p " + item.profileSerial + " " + item.identity();
        }
    }
    private final class Holder extends RecyclerView.ViewHolder {
        Object bound;
        @Nullable PreviewHost host;
        @NonNull WidgetPickerCardTemplate template = WidgetPickerCardTemplate.forSpan(1, 1);
        /** Only provider cards are carried; an app row has nothing to take out of the sheet. */
        @NonNull final CardHold hold;
        Holder(View item, boolean provider) {
            super(item);
            hold = new CardHold(this);
            if (!provider) hold.arm(false);
        }
    }
}
