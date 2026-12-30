package com.termux.app.launcher.drawer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.termux.R;
import com.termux.app.launcher.data.LauncherCategoryMoves.Move;
import com.termux.app.launcher.data.LauncherCategoryMoves.Review;
import com.termux.app.launcher.data.LauncherCategoryProposal;
import com.termux.app.launcher.icon.PackageIcons;
import com.termux.app.material.M3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * What a card of proposed moves holds: the apps under the category each would go to, with where it is
 * now and a tick, and the two answers. A category's own tick takes or leaves all of its apps. The doubtful
 * moves come first under "Check these" and wait for the person's own tick, app by app. The drawer shows it
 * on glass ({@link AppDrawerCategoryMovesCard}), its settings page in a dialog
 * ({@link AppDrawerCategoryMovesDialog}).
 */
@SuppressLint("ViewConstructor")
final class AppDrawerCategoryMovesView extends LinearLayout {

    private static final float SIDE_DP = 16f, ROW_PAD_DP = 12f, ICON_DP = 40f, ROW_DP = 60f, HEADING_DP = 44f;
    private static final float TOUCH_DP = 48f, BUTTON_DP = 44f, GAP_DP = 8f, SLAB_CORNER_DP = 16f;
    /** What the slabs under the rows are made of: the ink alone, so they read on any glass. */
    private static final int SLAB_ALPHA = 0x14, QUIET_ALPHA = 0x24;
    private static final int ICON_BYTES = 6 * 1024 * 1024;

    private static final ExecutorService ICONS = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "category-move-icons");
        thread.setDaemon(true);
        return thread;
    });

    /** The person's answers. */
    interface Answers {
        /** The ticked apps move. */
        void move();

        /** None does, for good. */
        void discard();

        /** It is asked again another time. */
        void later();
    }

    /** One row of the list: a category's heading, or one of its apps. */
    static final class Row {
        /** The heading's category; null for "Check these", and for an app. */
        @Nullable final AppDrawerCategory category;
        /** The app's move, by its place in the proposal; -1 for a heading. */
        final int move;
        /** A heading's apps. */
        @NonNull final List<Integer> members;
        final boolean first, last;

        private Row(@Nullable AppDrawerCategory category, int move, @NonNull List<Integer> members,
                    boolean first, boolean last) {
            this.category = category;
            this.move = move;
            this.members = members;
            this.first = first;
            this.last = last;
        }

        boolean isHeading() {
            return move < 0;
        }

        /** Its tick stands for more than the one under it, and none of them is one to decide app by app. */
        boolean takesAll() {
            return category != null && members.size() > 1;
        }
    }

    /**
     * The rows for {@code moves}: the doubtful ones, then the {@code added} categories, then the others, each
     * in the drawer's order.
     *
     * @param list the phone's categories with the added ones in their place
     */
    @NonNull
    static List<Row> rows(@NonNull AppDrawerCategoryList list, @NonNull Collection<AppDrawerCategory> added,
                          @NonNull List<Move> moves) {
        List<Row> rows = new ArrayList<>();
        List<Integer> doubtful = new ArrayList<>();
        for (int i = 0; i < moves.size(); i++) if (moves.get(i).doubtful) doubtful.add(i);
        section(rows, null, doubtful);
        List<AppDrawerCategory> order = new ArrayList<>();
        for (AppDrawerCategory category : list.all()) if (added.contains(category)) order.add(category);
        for (AppDrawerCategory category : list.all()) if (!added.contains(category)) order.add(category);
        for (AppDrawerCategory category : order) {
            List<Integer> members = new ArrayList<>();
            for (int i = 0; i < moves.size(); i++)
                if (!moves.get(i).doubtful && moves.get(i).toSlug.equals(category.slug)) members.add(i);
            section(rows, category, members);
        }
        return rows;
    }

    private static void section(@NonNull List<Row> rows, @Nullable AppDrawerCategory category,
                                @NonNull List<Integer> members) {
        if (members.isEmpty()) return;
        rows.add(new Row(category, -1, members, false, false));
        for (int i = 0; i < members.size(); i++)
            rows.add(new Row(null, members.get(i), Collections.emptyList(), i == 0, i == members.size() - 1));
    }

    private final float density;
    @NonNull private final AppDrawerCategoryList list;
    @NonNull private final Collection<AppDrawerCategory> added;
    @NonNull private final List<Move> moves;
    @NonNull private final boolean[] ticked;
    @NonNull private final List<Row> rows;
    private final int ink, quietInk;
    private final float slabRadius;
    private final PackageIcons icons = new PackageIcons(ICON_BYTES);
    private final Handler main = new Handler(Looper.getMainLooper());
    @VisibleForTesting final RecyclerView rowsView;
    @VisibleForTesting final MaterialButton moveButton;
    @VisibleForTesting final MaterialButton discardButton;
    private final LinearLayout buttons;
    /** Told of each row's view as it comes in, for glass that has inks of its own. */
    @Nullable private Consumer<View> onRow;

    /**
     * @param current      the phone's categories
     * @param ticked       one per move; the caller's, so a card shown again stands as it was left
     * @param cardCornerPx the corner of what this stands in
     */
    AppDrawerCategoryMovesView(@NonNull Context context, @NonNull AppDrawerCategoryList current,
                               @NonNull LauncherCategoryProposal proposal, @NonNull boolean[] ticked,
                               float cardCornerPx, @NonNull Answers answers) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        list = proposal.with(current);
        added = proposal.newCategories();
        moves = proposal.moves;
        this.ticked = ticked;
        rows = rows(list, added, moves);
        ink = M3.onSurface(context);
        quietInk = M3.onSurfaceVariant(context);
        // Rounder than the card would be odd: a Look with square cards has square slabs.
        slabRadius = Math.min(SLAB_CORNER_DP * density, cardCornerPx);
        setOrientation(VERTICAL);

        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        // The cross stands over the ticks.
        bar.setPaddingRelative(dp(SIDE_DP + ROW_PAD_DP), dp(GAP_DP), dp(SIDE_DP + 4f), 0);
        TextView title = text(18f, true, ink);
        title.setText(title(context, list, proposal));
        title.setMaxLines(2);
        // One line stands in the cross's height; two keep their distance from the card's edge and the rows.
        title.setPadding(0, dp(10f), 0, dp(10f));
        ViewCompat.setAccessibilityHeading(title, true);
        bar.addView(title, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        ImageButton close = new ImageButton(context);
        close.setImageResource(R.drawable.ic_symbol_close);
        close.setImageTintList(ColorStateList.valueOf(quietInk));
        close.setBackground(ripple(null, dp(TOUCH_DP) / 2f));
        close.setContentDescription(context.getString(R.string.app_drawer_category_review_later));
        close.setOnClickListener(v -> answers.later());
        bar.addView(close, new LayoutParams(dp(TOUCH_DP), dp(TOUCH_DP)));
        addView(bar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        rowsView = new RecyclerView(context);
        rowsView.setLayoutManager(new LinearLayoutManager(context));
        rowsView.setItemAnimator(null);
        rowsView.setPadding(dp(SIDE_DP), 0, dp(SIDE_DP), 0);
        rowsView.setVerticalFadingEdgeEnabled(true);
        rowsView.setFadingEdgeLength(dp(16f));
        rowsView.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        rowsView.setAdapter(new Rows());
        // It gives way when the card has less room than its rows ask for; the answers never do.
        addView(rowsView, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        buttons = new LinearLayout(context);
        buttons.setPadding(dp(SIDE_DP), dp(12f), dp(SIDE_DP), dp(SIDE_DP));
        discardButton = button((ink & 0x00FFFFFF) | QUIET_ALPHA << 24, ink);
        discardButton.setText(R.string.app_drawer_category_review_discard);
        discardButton.setOnClickListener(v -> answers.discard());
        moveButton = button(M3.primary(context), M3.color(context, com.google.android.material.R.attr.colorOnPrimary,
            com.google.android.material.R.color.m3_sys_color_dark_on_primary));
        moveButton.setOnClickListener(v -> answers.move());
        addView(buttons, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        countTicks();
        placeButtons(false);
    }

    void setOnRow(@Nullable Consumer<View> onRow) {
        this.onRow = onRow;
    }

    /** Why the apps move: into one category, out of a deleted one, or to wherever fits them better. */
    @NonNull
    static String title(@NonNull Context context, @NonNull AppDrawerCategoryList list,
                        @NonNull LauncherCategoryProposal proposal) {
        Review review = proposal.review;
        if (review == null || proposal.offer != null)
            return context.getString(R.string.app_drawer_category_review_title_better);
        switch (review.reason) {
            case FILL:
                return context.getString(R.string.app_drawer_category_review_title_fill,
                    label(context, list, review.categorySlug));
            case RESORT:
                return context.getString(R.string.app_drawer_category_review_title_resort);
            default:
                return context.getString(R.string.app_drawer_category_review_title_list);
        }
    }

    @NonNull
    static String label(@NonNull Context context, @NonNull AppDrawerCategoryList list, @Nullable String slug) {
        if (slug == null) return "";
        AppDrawerCategory category = list.fromSlug(slug);
        if (category == null) category = AppDrawerCategory.builtInFromSlug(slug);
        return category == null ? slug : category.label(context.getResources());
    }

    // ------------------------------------------------------------------ ticks

    /** Ticks or unticks a row's app, or all of a heading's. */
    private void tap(@NonNull Row row) {
        if (row.isHeading()) {
            boolean all = state(row) != MaterialCheckBox.STATE_CHECKED;
            for (int move : row.members) ticked[move] = all;
        } else {
            ticked[row.move] = !ticked[row.move];
        }
        RecyclerView.Adapter<?> adapter = rowsView.getAdapter();
        // With a payload the same views are told, so their ticks move instead of being set.
        if (adapter != null) adapter.notifyItemRangeChanged(0, rows.size(), Boolean.TRUE);
        countTicks();
    }

    private int state(@NonNull Row row) {
        if (!row.isHeading())
            return ticked[row.move] ? MaterialCheckBox.STATE_CHECKED : MaterialCheckBox.STATE_UNCHECKED;
        int on = 0;
        for (int move : row.members) if (ticked[move]) on++;
        return on == 0 ? MaterialCheckBox.STATE_UNCHECKED
            : on == row.members.size() ? MaterialCheckBox.STATE_CHECKED : MaterialCheckBox.STATE_INDETERMINATE;
    }

    /** Move says how many, and is there to press once something is ticked. */
    private void countTicks() {
        int on = 0;
        for (boolean tick : ticked) if (tick) on++;
        moveButton.setText(getResources().getString(R.string.app_drawer_category_review_move, on));
        moveButton.setEnabled(on > 0);
        moveButton.setAlpha(on > 0 ? 1f : M3.DISABLED_CONTENT);
    }

    // ------------------------------------------------------------------ measuring

    /** Side by side while both answers fit their half whole; else one over the other, Move first. */
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int half = (MeasureSpec.getSize(widthSpec) - 2 * dp(SIDE_DP) - dp(GAP_DP)) / 2;
        placeButtons(wanted(discardButton) > half || wanted(moveButton) > half);
        super.onMeasure(widthSpec, heightSpec);
    }

    private static int wanted(@NonNull TextView button) {
        return (int) Math.ceil(button.getPaint().measureText(button.getText().toString()))
            + button.getPaddingLeft() + button.getPaddingRight();
    }

    private void placeButtons(boolean stacked) {
        int orientation = stacked ? VERTICAL : HORIZONTAL;
        if (buttons.getChildCount() > 0 && buttons.getOrientation() == orientation) return;
        buttons.removeAllViews();
        buttons.setOrientation(orientation);
        for (MaterialButton button : stacked ? Arrays.asList(moveButton, discardButton)
            : Arrays.asList(discardButton, moveButton)) {
            LayoutParams params = stacked ? new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                : new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            if (buttons.getChildCount() > 0) {
                if (stacked) params.topMargin = dp(GAP_DP);
                else params.setMarginStart(dp(GAP_DP));
            }
            buttons.addView(button, params);
        }
    }

    // ------------------------------------------------------------------ rows

    private final class Rows extends RecyclerView.Adapter<Holder> {
        @Override public int getItemCount() {
            return rows.size();
        }

        @Override public int getItemViewType(int position) {
            return rows.get(position).isHeading() ? 0 : 1;
        }

        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(type == 0);
        }

        @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.bind(rows.get(position), position);
            if (onRow != null) onRow.accept(holder.itemView);
        }

        @Override public void onBindViewHolder(@NonNull Holder holder, int position, @NonNull List<Object> payloads) {
            if (payloads.isEmpty()) onBindViewHolder(holder, position);
            else holder.tick(rows.get(position));
        }
    }

    private final class Holder extends RecyclerView.ViewHolder {
        @Nullable final ImageView icon;
        final TextView name;
        /** An app's: where it is now. A heading's: that its category is new. */
        final TextView note;
        final MaterialCheckBox check;
        final GradientDrawable slab = new GradientDrawable();

        Holder(boolean heading) {
            super(new LinearLayout(getContext()));
            LinearLayout row = (LinearLayout) itemView;
            row.setLayoutParams(new RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPaddingRelative(dp(ROW_PAD_DP), 0, dp(ROW_PAD_DP), 0);
            row.setMinimumHeight(dp(heading ? HEADING_DP : ROW_DP));
            check = new MaterialCheckBox(getContext());
            check.setClickable(false);
            check.setFocusable(false);
            check.setMinimumWidth(0);
            check.setMinWidth(0);
            check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (heading) {
                icon = null;
                name = text(14f, true, ink);
                note = text(11f, true, M3.color(getContext(), com.google.android.material.R.attr.colorOnPrimaryContainer,
                    com.google.android.material.R.color.m3_sys_color_dark_on_primary_container));
                note.setText(R.string.app_drawer_category_review_new);
                note.setPadding(dp(8f), dp(2f), dp(8f), dp(2f));
                GradientDrawable tag = new GradientDrawable();
                tag.setCornerRadius(dp(20f));
                tag.setColor(M3.color(getContext(), com.google.android.material.R.attr.colorPrimaryContainer,
                    com.google.android.material.R.color.m3_sys_color_dark_primary_container));
                note.setBackground(tag);
                LinearLayout words = new LinearLayout(getContext()) {
                    /** The name gives way to the tag, not the tag to the name. */
                    @Override protected void onMeasure(int widthSpec, int heightSpec) {
                        int room = Math.max(0, MeasureSpec.getSize(widthSpec)
                            - (note.getVisibility() == GONE ? 0 : wanted(note) + dp(GAP_DP)));
                        if (name.getMaxWidth() != room) name.setMaxWidth(room);
                        super.onMeasure(widthSpec, heightSpec);
                    }
                };
                words.setGravity(Gravity.CENTER_VERTICAL);
                words.addView(name, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
                LayoutParams tagParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                tagParams.setMarginStart(dp(GAP_DP));
                words.addView(note, tagParams);
                row.addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
                row.setBackground(ripple(null, slabRadius));
                ViewCompat.setAccessibilityHeading(row, true);
            } else {
                icon = new ImageView(getContext());
                row.addView(icon, new LayoutParams(dp(ICON_DP), dp(ICON_DP)));
                name = text(15f, false, ink);
                note = text(13f, false, quietInk);
                // Where a doubtful app would go is at the end of the line: large text wraps it.
                note.setMaxLines(2);
                LinearLayout words = new LinearLayout(getContext());
                words.setOrientation(VERTICAL);
                words.setPadding(0, dp(GAP_DP), 0, dp(GAP_DP));
                words.addView(name);
                words.addView(note);
                LayoutParams wordsParams = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
                wordsParams.setMarginStart(dp(12f));
                wordsParams.setMarginEnd(dp(GAP_DP));
                row.addView(words, wordsParams);
                slab.setColor((ink & 0x00FFFFFF) | SLAB_ALPHA << 24);
            }
            row.addView(check, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            ViewCompat.setAccessibilityDelegate(row, new AccessibilityDelegateCompat() {
                @Override public void onInitializeAccessibilityNodeInfo(@NonNull View host,
                                                                       @NonNull AccessibilityNodeInfoCompat info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    if (!host.isClickable()) return;
                    info.setClassName(CheckBox.class.getName());
                    info.setCheckable(true);
                    info.setChecked(check.isChecked());
                }
            });
        }

        void bind(@NonNull Row row, int position) {
            boolean taps = !row.isHeading() || row.takesAll();
            check.setVisibility(taps ? VISIBLE : GONE);
            itemView.setOnClickListener(taps ? v -> tap(row) : null);
            itemView.setClickable(taps);
            tick(row);
            check.jumpDrawablesToCurrentState();
            if (row.isHeading()) {
                name.setText(row.category == null ? getContext().getString(R.string.app_drawer_category_review_check)
                    : row.category.label(getResources()));
                note.setVisibility(row.category != null && added.contains(row.category) ? VISIBLE : GONE);
                RecyclerView.LayoutParams params = (RecyclerView.LayoutParams) itemView.getLayoutParams();
                params.topMargin = position == 0 ? 0 : dp(6f);
                return;
            }
            Move move = moves.get(row.move);
            String from = label(getContext(), list, move.fromSlug), to = label(getContext(), list, move.toSlug);
            name.setText(move.label);
            // Under "Check these" no heading says where it would go.
            note.setText(move.doubtful ? getContext().getString(R.string.app_drawer_category_review_from_to, from, to)
                : getContext().getString(R.string.app_drawer_category_review_from, from));
            itemView.setContentDescription(getContext().getString(R.string.app_drawer_category_review_row,
                move.label, from, to));
            float top = row.first ? slabRadius : 0f, bottom = row.last ? slabRadius : 0f;
            float[] corners = {top, top, top, top, bottom, bottom, bottom, bottom};
            slab.setCornerRadii(corners);
            GradientDrawable mask = new GradientDrawable();
            mask.setCornerRadii(corners);
            mask.setColor(0xFFFFFFFF);
            itemView.setBackground(new RippleDrawable(ColorStateList.valueOf(M3.stateLayer(ink, M3.STATE_PRESSED)), slab, mask));
            showIcon(move.packageName);
        }

        void tick(@NonNull Row row) {
            check.setCheckedState(state(row));
            // Said when it changes, "partially checked" included.
            ViewCompat.setStateDescription(itemView, itemView.isClickable() ? ViewCompat.getStateDescription(check) : null);
        }

        /** The held icon at once; else it comes when it is drawn, unless the row holds another app by then. */
        private void showIcon(@NonNull String packageName) {
            if (icon == null) return;
            icon.setTag(packageName);
            Drawable held = icons.peek(packageName);
            icon.setImageDrawable(held);
            if (held != null) return;
            Context app = getContext().getApplicationContext();
            int size = dp(ICON_DP);
            ICONS.execute(() -> {
                Drawable drawn = icons.read(app, packageName, size);
                main.post(() -> {
                    if (packageName.equals(icon.getTag())) icon.setImageDrawable(drawn);
                });
            });
        }
    }

    // ------------------------------------------------------------------ parts

    private int dp(float dp) {
        return Math.round(dp * density);
    }

    @NonNull
    private TextView text(float sp, boolean medium, int color) {
        TextView view = new TextView(getContext());
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.setTextColor(color);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    @NonNull
    private RippleDrawable ripple(@Nullable Drawable under, float radius) {
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radius);
        mask.setColor(0xFFFFFFFF);
        return new RippleDrawable(ColorStateList.valueOf(M3.stateLayer(ink, M3.STATE_PRESSED)), under, mask);
    }

    @NonNull
    private MaterialButton button(int fill, int words) {
        MaterialButton button = new MaterialButton(getContext());
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(BUTTON_DP));
        button.setMinimumHeight(dp(BUTTON_DP));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setPadding(dp(12f), dp(GAP_DP), dp(12f), dp(GAP_DP));
        button.setCornerRadius(dp(BUTTON_DP / 2f));
        button.setMaxLines(1);
        button.setStateListAnimator(null);
        button.setBackgroundTintList(ColorStateList.valueOf(fill));
        button.setTextColor(words);
        button.setRippleColor(ColorStateList.valueOf(M3.stateLayer(words, M3.STATE_PRESSED)));
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        return button;
    }
}
