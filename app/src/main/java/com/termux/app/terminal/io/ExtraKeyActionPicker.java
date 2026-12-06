package com.termux.app.terminal.io;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDragHandleView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.termux.R;
import com.termux.app.material.M3;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.termux.extrakeys.ExtraKeyIcons;
import com.termux.shared.termux.font.NerdFontSpans;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The "Choose a key" sheet: the one place a key's action is chosen, for a new key, a tap and a
 * swipe up alike.
 *
 * <p>It offers the vocabularies the row accepts: terminal keys and symbols, grouped by category
 * chips and drawn as a grid of tiles; launcher actions from {@link LauncherToolRegistry}, written
 * as {@code tool:<name>[:arg=value]}; and anything typed in the search field, which is always
 * offered back as literal text (and as a macro when it has spaces). That typed row is how a
 * key value that is in no list gets onto a key.
 *
 * <p>A tile only selects; the confirm button at the bottom takes it, so a mis-tap costs nothing.
 * The caller may pass an {@code onClosed} runnable, invoked exactly once when the sheet (and any
 * follow-up argument prompt) is gone, so an owning sheet can hide while this one is up.
 */
public final class ExtraKeyActionPicker {

    /** What the picker hands back: the value to store plus a display suggestion. */
    public interface OnPicked {
        void onPicked(@NonNull ExtraKeysLayoutModel.Key key);
    }

    private static final int SPAN = 4;
    private static final int TILE_MIN_DP = 56;
    private static final int GAP_DP = 8;

    /** A key tile's label shrinks within these bounds (the segmented pills' floor and ceiling). */
    private static final int TILE_AUTOSIZE_MIN_SP = 10;
    private static final int TILE_AUTOSIZE_MAX_SP = 14;

    /**
     * Lines a key tile's label may take: a label of several words wraps at its spaces onto a
     * second line; a single word stays on one line and shrinks, so it is never split.
     */
    static int tileMaxLines(@Nullable CharSequence label) {
        if (label == null) return 1;
        for (int i = 0; i < label.length(); i++) {
            if (Character.isWhitespace(label.charAt(i)) && i > 0 && i < label.length() - 1) return 2;
        }
        return 1;
    }
    private static final int CELL_HEADER = 0;
    private static final int CELL_TILE = 1;
    private static final int CELL_WIDE = 2;
    /** A launcher action: the bar's cap as the leading mark, then the name. */
    private static final int CELL_ACTION = 3;
    /** The leading mark's slot, the same for every action row so the names line up. */
    static final int MARK_SLOT_DP = 40;

    /** One thing that can be selected: what to call it, and how to turn it into a key. */
    static final class Choice {
        final String id;
        final String label;
        @Nullable final ExtraKeysLayoutModel.Key key;
        @Nullable final LauncherToolRegistry.ToolMetadata promptTool;
        @Nullable final String promptArgument;
        @Nullable final String promptLabel;

        Choice(String id, String label, @Nullable ExtraKeysLayoutModel.Key key) {
            this.id = id;
            this.label = label;
            this.key = key;
            this.promptTool = null;
            this.promptArgument = null;
            this.promptLabel = null;
        }

        Choice(String id, String label, @NonNull LauncherToolRegistry.ToolMetadata tool,
               @NonNull String argument, @NonNull String promptLabel) {
            this.id = id;
            this.label = label;
            this.key = null;
            this.promptTool = tool;
            this.promptArgument = argument;
            this.promptLabel = promptLabel;
        }
    }

    private interface OnSelect {
        void onSelect(@NonNull Choice choice);
    }

    /** One cell of the grid: a section header, a square tile or a full-width row. */
    static final class Cell {
        final int type;
        final String label;
        @Nullable final String summary;
        @Nullable final Choice choice;
        /** An action row's cap exactly as the bar will draw it (an icon's code point or text). */
        @Nullable final String mark;

        Cell(int type, String label, @Nullable String summary, @Nullable Choice choice) {
            this(type, label, summary, choice, null);
        }

        Cell(int type, String label, @Nullable String summary, @Nullable Choice choice,
             @Nullable String mark) {
            this.type = type;
            this.label = label;
            this.summary = summary;
            this.choice = choice;
            this.mark = mark;
        }
    }

    private final Context context;
    private final float density;
    private final int colorText;
    private final int colorSubtle;

    @Nullable private Runnable onClosed;
    @Nullable private String subtitle;
    @StringRes private int confirmRes = R.string.settings_extra_keys_picker_confirm_use;
    /** True while an argument prompt owns the close callback instead of the picker sheet. */
    private boolean handedOffToPrompt;

    ExtraKeyActionPicker.Category category = Category.COMMON;
    String query = "";
    @Nullable private Choice selected;

    enum Category {
        COMMON(ExtraKeyPickerCatalog.Category.COMMON, R.string.settings_extra_keys_picker_common),
        NAVIGATION(ExtraKeyPickerCatalog.Category.NAVIGATION,
            R.string.settings_extra_keys_picker_navigation),
        SYMBOLS(ExtraKeyPickerCatalog.Category.SYMBOLS, R.string.settings_extra_keys_picker_symbols),
        OTHER(ExtraKeyPickerCatalog.Category.OTHER, R.string.settings_extra_keys_picker_other),
        ACTIONS(ExtraKeyPickerCatalog.Category.ACTIONS, R.string.settings_extra_keys_picker_actions);

        final ExtraKeyPickerCatalog.Category catalog;
        @StringRes final int title;

        Category(ExtraKeyPickerCatalog.Category catalog, int title) {
            this.catalog = catalog;
            this.title = title;
        }
    }

    public ExtraKeyActionPicker(@NonNull Context context) {
        this.context = context;
        this.density = context.getResources().getDisplayMetrics().density;
        this.colorText = M3.onSurface(context);
        this.colorSubtle = M3.onSurfaceVariant(context);
    }

    public static void show(@NonNull Context context, @NonNull OnPicked onPicked) {
        show(context, onPicked, null);
    }

    public static void show(@NonNull Context context, @NonNull OnPicked onPicked,
                            @Nullable Runnable onClosed) {
        show(context, null, R.string.settings_extra_keys_picker_confirm_use, onPicked, onClosed);
    }

    /**
     * @param subtitle   a line under the title ("Adding to Row 2"), or null.
     * @param confirmRes the confirm button's text with the chosen key as its one argument.
     */
    public static void show(@NonNull Context context, @Nullable String subtitle,
                            @StringRes int confirmRes, @NonNull OnPicked onPicked,
                            @Nullable Runnable onClosed) {
        ExtraKeyActionPicker picker = new ExtraKeyActionPicker(context);
        picker.onClosed = onClosed;
        picker.subtitle = subtitle;
        picker.confirmRes = confirmRes;
        picker.open(onPicked);
    }

    public void open(@NonNull OnPicked onPicked) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        LinearLayout root = column();
        root.setPadding(pad(16), 0, pad(16), 0);
        root.addView(new BottomSheetDragHandleView(context), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout headerRow = row();
        TextView titleView = text(R.string.settings_extra_keys_action_picker_title,
            com.google.android.material.R.attr.textAppearanceTitleLarge, colorText);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        headerRow.addView(titleView, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        MaterialButton close = new MaterialButton(context, null,
            com.google.android.material.R.attr.materialIconButtonStyle);
        close.setIconResource(R.drawable.ic_rl_close);
        close.setContentDescription(context.getString(R.string.settings_extra_keys_action_back));
        close.setOnClickListener(v -> dialog.dismiss());
        headerRow.addView(close, new LinearLayout.LayoutParams(pad(48), pad(48)));
        root.addView(headerRow);

        if (subtitle != null) {
            TextView sub = new TextView(context);
            sub.setText(subtitle);
            M3.textAppearance(sub, com.google.android.material.R.attr.textAppearanceBodyMedium);
            sub.setTextColor(colorSubtle);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            root.addView(sub);
        }

        TextInputLayout searchLayout = new TextInputLayout(context);
        searchLayout.setEndIconMode(TextInputLayout.END_ICON_CLEAR_TEXT);
        searchLayout.setHint(context.getString(R.string.settings_extra_keys_action_search_hint));
        searchLayout.setStartIconDrawable(R.drawable.ic_symbol_search);
        TextInputEditText search = new TextInputEditText(searchLayout.getContext());
        search.setSingleLine(true);
        searchLayout.addView(search, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchParams.topMargin = pad(8);
        root.addView(searchLayout, searchParams);

        GridAdapter adapter = new GridAdapter();
        MaterialButton confirm = new MaterialButton(context);
        Runnable refreshConfirm = () -> {
            confirm.setEnabled(selected != null);
            confirm.setText(selected == null
                ? context.getString(R.string.settings_extra_keys_picker_confirm_none)
                : context.getString(confirmRes, selected.label));
        };

        ChipGroup chips = new ChipGroup(context);
        chips.setSingleLine(true);
        chips.setSingleSelection(true);
        chips.setSelectionRequired(false);
        chips.setChipSpacingHorizontal(pad(8));
        for (Category entry : Category.values()) {
            Chip chip = new Chip(context);
            chip.setText(entry.title);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setId(View.generateViewId());
            chip.setChecked(entry == category);
            chip.setOnClickListener(v -> {
                category = entry;
                for (int i = 0; i < chips.getChildCount(); i++) {
                    ((Chip) chips.getChildAt(i)).setChecked(chips.getChildAt(i) == v);
                }
                adapter.rebuild();
            });
            chips.addView(chip);
        }
        HorizontalScrollView chipScroll = new HorizontalScrollView(context);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.addView(chips);
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipParams.topMargin = pad(4);
        root.addView(chipScroll, chipParams);

        RecyclerView grid = new RecyclerView(context);
        GridLayoutManager manager = new GridLayoutManager(context, SPAN);
        manager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                return adapter.cells.get(position).type == CELL_TILE ? 1 : SPAN;
            }
        });
        grid.setLayoutManager(manager);
        grid.setAdapter(adapter);
        grid.setClipToPadding(false);
        grid.setPadding(0, pad(8), 0, pad(8));
        root.addView(grid, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bar = row();
        bar.setPadding(0, pad(8), 0, pad(12));
        MaterialButton cancel = new MaterialButton(context, null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle);
        cancel.setText(android.R.string.cancel);
        cancel.setOnClickListener(v -> dialog.dismiss());
        bar.addView(cancel);
        bar.addView(new View(context), new LinearLayout.LayoutParams(0, 0, 1f));
        confirm.setSingleLine(true);
        confirm.setEllipsize(TextUtils.TruncateAt.END);
        confirm.setOnClickListener(v -> take(dialog, onPicked));
        LinearLayout.LayoutParams confirmParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        confirmParams.setMarginStart(pad(12));
        bar.addView(confirm, confirmParams);
        root.addView(bar);
        // The sheet already lifts its content above the navigation bar and the keyboard; padding
        // the column for them again left the grid no height once the keyboard was up.
        // The column takes the first focus, so the sheet opens on the grid and the keyboard only
        // comes up when the search field is tapped.
        root.setFocusableInTouchMode(true);

        adapter.onSelect = choice -> {
            selected = choice;
            adapter.notifyDataSetChanged();
            refreshConfirm.run();
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString();
                // A typed query searches every category: no chip reads as selected.
                boolean searching = !query.trim().isEmpty();
                Category[] categories = Category.values();
                for (int i = 0; i < chips.getChildCount() && i < categories.length; i++) {
                    ((Chip) chips.getChildAt(i)).setChecked(!searching && categories[i] == category);
                }
                adapter.rebuild();
                grid.scrollToPosition(0);
            }
        });
        adapter.rebuild();
        refreshConfirm.run();

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            ViewGroup.LayoutParams params = sheet.getLayoutParams();
            if (params != null) {
                params.height = ViewGroup.LayoutParams.MATCH_PARENT;
                sheet.setLayoutParams(params);
            }
        }
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        behavior.setSkipCollapsed(true);
        dialog.setOnDismissListener(d -> {
            if (!handedOffToPrompt && onClosed != null) onClosed.run();
        });
        dialog.show();
    }

    /** Confirm: a plain choice goes straight back; a tool that wants a value asks for it first. */
    private void take(@NonNull BottomSheetDialog dialog, @NonNull OnPicked onPicked) {
        Choice choice = selected;
        if (choice == null) return;
        if (choice.key != null) {
            dialog.dismiss();
            onPicked.onPicked(choice.key);
            return;
        }
        if (choice.promptTool != null && choice.promptArgument != null && choice.promptLabel != null) {
            // The picker sheet leaves before the argument prompt appears, so the two are never
            // stacked; the prompt inherits the close callback.
            handedOffToPrompt = true;
            dialog.dismiss();
            promptForArgument(choice.promptTool, choice.promptArgument, choice.promptLabel, onPicked);
        }
    }

    // ------------------------------------------------------------------ cells

    @NonNull
    List<Cell> buildCells() {
        List<Cell> cells = new ArrayList<>();
        String needle = query.trim().toLowerCase(Locale.ROOT);
        if (!needle.isEmpty()) {
            // Anything typed is also usable as-is: the literal always leads the results, and a
            // space-separated value can additionally become a macro.
            String typed = query.trim();
            ExtraKeyChord.Parsed chord = ExtraKeyChord.parse(typed);
            if (chord != null) {
                cells.add(new Cell(CELL_ACTION,
                    context.getString(R.string.settings_extra_keys_action_send_chord, chord.display), null,
                    new Choice("macro:" + chord.macro, chord.display,
                        new ExtraKeysLayoutModel.Key(chord.macro, true, chord.display, null))));
            }
            cells.add(new Cell(CELL_ACTION,
                context.getString(R.string.settings_extra_keys_action_send_text, typed), null,
                new Choice("text:" + typed, typed, new ExtraKeysLayoutModel.Key(typed))));
            if (typed.contains(" ")) {
                cells.add(new Cell(CELL_ACTION, typed,
                    context.getString(R.string.settings_extra_keys_action_macro_summary),
                    new Choice("macro:" + ExtraKeyChord.normaliseMacro(typed), typed,
                        new ExtraKeysLayoutModel.Key(ExtraKeyChord.normaliseMacro(typed), true, null, null))));
            }
            List<String> keys = ExtraKeyPickerCatalog.search(needle);
            if (!keys.isEmpty()) {
                cells.add(new Cell(CELL_HEADER,
                    context.getString(R.string.settings_extra_keys_action_keys), null, null));
                addKeyTiles(cells, keys);
            }
            addActionCells(cells, needle);
        } else if (category == Category.ACTIONS) {
            addActionCells(cells, "");
        } else {
            addKeyTiles(cells, ExtraKeyPickerCatalog.keys(category.catalog));
        }
        if (cells.isEmpty()) {
            cells.add(new Cell(CELL_HEADER,
                context.getString(R.string.settings_extra_keys_action_no_match), null, null));
        }
        return cells;
    }

    private void addKeyTiles(@NonNull List<Cell> cells, @NonNull List<String> keys) {
        for (String key : keys) {
            cells.add(new Cell(CELL_TILE, key, null,
                new Choice("key:" + key, key, new ExtraKeysLayoutModel.Key(key))));
        }
    }

    private void addActionCells(@NonNull List<Cell> cells, @NonNull String needle) {
        Map<String, List<LauncherToolRegistry.ToolMetadata>> grouped =
            LauncherToolRegistry.getInstance().getUiToolsByCategory();
        for (Map.Entry<String, List<LauncherToolRegistry.ToolMetadata>> group : grouped.entrySet()) {
            boolean groupHeaderWritten = false;
            for (LauncherToolRegistry.ToolMetadata tool : group.getValue()) {
                // No title is what marks a tool agent-only, the same rule the command palette
                // reads: a state query has nothing to put on a key cap.
                if (tool.titleRes == 0) continue;
                // Palette-only tools ask first, and a key would skip the question.
                if (LauncherToolRegistry.isPaletteOnly(tool.name)) continue;
                // A key carries one action and no keyboard, so an action that insists on two
                // typed values can never be bound right from here.
                if (requiredArgumentCount(tool.schema) > 1) continue;
                String label = context.getString(tool.titleRes);
                String required = firstRequiredArgument(tool.schema);
                List<String> choices = enumChoices(tool.schema, required);
                if (!matches(tool.name, needle) && !matches(label, needle)
                    && !matches(group.getKey(), needle)
                    && !matchesAny(choices, needle)) continue;
                if (!groupHeaderWritten) {
                    cells.add(new Cell(CELL_HEADER, group.getKey(), null, null));
                    groupHeaderWritten = true;
                }
                if (choices != null) {
                    // A fixed set of values is a row each - "Pane layout · grid" - so binding one
                    // is picking rather than typing a value the user would have to already know.
                    String ownIcon = ExtraKeyActionLabels.defaultCapGlyph(tool.name);
                    for (String choice : choices) {
                        String choiceLabel = label + " · " + choice;
                        ExtraKeysLayoutModel.Key key =
                            toolKey(tool.name, required, choice, choiceLabel, true);
                        cells.add(new Cell(CELL_ACTION, choiceLabel, null,
                            new Choice("tool:" + tool.name + ":" + choice, choiceLabel, key),
                            // The row wears its action's own icon even where the key's cap
                            // is the value's text, so a list of choices stays in one column.
                            // A value with an icon of its own (a focus direction) wears that.
                            ExtraKeyActionLabels.defaultCapGlyph(tool.name, choice) != null
                                ? ExtraKeyActionLabels.defaultCapGlyph(tool.name, choice)
                                : ownIcon != null ? ownIcon : key.display));
                    }
                } else if (required == null) {
                    ExtraKeysLayoutModel.Key key = toolKey(tool.name, null, null, label, false);
                    cells.add(new Cell(CELL_ACTION, label, null,
                        new Choice("tool:" + tool.name, label, key), key.display));
                } else {
                    cells.add(new Cell(CELL_ACTION, label, null,
                        new Choice("tool:" + tool.name, label, tool, required, label),
                        toolKey(tool.name, required, null, label, false).display));
                }
            }
        }
    }

    final class GridAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        List<Cell> cells = new ArrayList<>();
        OnSelect onSelect = choice -> { };

        @android.annotation.SuppressLint("NotifyDataSetChanged")
        void rebuild() {
            cells = buildCells();
            notifyDataSetChanged();
        }

        @Override public int getItemViewType(int position) {
            return cells.get(position).type;
        }

        @Override public int getItemCount() {
            return cells.size();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            if (type == CELL_ACTION) return actionHolder();
            TextView view = new TextView(context);
            view.setTextColor(colorText);
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (type == CELL_HEADER) {
                M3.textAppearance(view,
                    com.google.android.material.R.attr.textAppearanceLabelMedium);
                view.setTextColor(colorSubtle);
                view.setAllCaps(true);
                view.setPadding(pad(2), pad(12), 0, pad(4));
            } else {
                M3.textAppearance(view, com.google.android.material.R.attr.textAppearanceLabelLarge);
                view.setTextColor(colorText);
                view.setMinHeight(pad(TILE_MIN_DP));
                view.setMaxLines(type == CELL_TILE ? 1 : 3);
                view.setEllipsize(TextUtils.TruncateAt.END);
                params.setMargins(pad(GAP_DP / 2f), pad(GAP_DP / 2f), pad(GAP_DP / 2f),
                    pad(GAP_DP / 2f));
                if (type == CELL_TILE) {
                    // A key name shrinks to fit the cell; several words may take a second line,
                    // wrapping at spaces only (no hyphens), and a single word never splits.
                    view.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
                    view.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
                    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        view, TILE_AUTOSIZE_MIN_SP, TILE_AUTOSIZE_MAX_SP, 1,
                        android.util.TypedValue.COMPLEX_UNIT_SP);
                    view.setGravity(Gravity.CENTER);
                    view.setPadding(pad(4), pad(4), pad(4), pad(4));
                } else {
                    view.setGravity(Gravity.CENTER_VERTICAL);
                    view.setPadding(pad(14), pad(8), pad(14), pad(8));
                }
            }
            view.setLayoutParams(params);
            return new RecyclerView.ViewHolder(view) { };
        }

        /** Mark slot, then the name: one line, so the row's height is the touch height. */
        private RecyclerView.ViewHolder actionHolder() {
            LinearLayout row = row();
            row.setMinimumHeight(pad(TILE_MIN_DP));
            row.setPadding(pad(14), pad(8), pad(14), pad(8));
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(pad(GAP_DP / 2f), pad(GAP_DP / 2f), pad(GAP_DP / 2f),
                pad(GAP_DP / 2f));
            row.setLayoutParams(params);
            TextView mark = new TextView(context);
            M3.textAppearance(mark, com.google.android.material.R.attr.textAppearanceLabelLarge);
            mark.setTextColor(colorText);
            mark.setGravity(Gravity.CENTER);
            mark.setMaxLines(1);
            // dp, not sp: the slot is a fixed width, so a cap in it must not grow with the font.
            mark.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 14);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(mark, new LinearLayout.LayoutParams(pad(MARK_SLOT_DP),
                ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView name = new TextView(context);
            M3.textAppearance(name, com.google.android.material.R.attr.textAppearanceLabelLarge);
            name.setTextColor(colorText);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nameParams.setMarginStart(pad(8));
            row.addView(name, nameParams);
            return new RecyclerView.ViewHolder(row) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Cell cell = cells.get(position);
            if (cell.type == CELL_ACTION) {
                bindAction((LinearLayout) holder.itemView, cell);
                return;
            }
            TextView view = (TextView) holder.itemView;
            if (cell.type == CELL_HEADER) {
                view.setText(cell.label);
                return;
            }
            boolean isSelected = selected != null && cell.choice != null
                && selected.id.equals(cell.choice.id);
            view.setText(cell.summary == null ? NerdFontSpans.span(context, cell.label)
                : cell.label + "\n" + cell.summary);
            if (cell.type == CELL_TILE) {
                int lines = tileMaxLines(cell.label);
                if (view.getMaxLines() != lines) view.setMaxLines(lines);
            }
            styleCell(view, cell, isSelected);
        }

        private void bindAction(@NonNull LinearLayout row, @NonNull Cell cell) {
            boolean isSelected = selected != null && cell.choice != null
                && selected.id.equals(cell.choice.id);
            // The mark goes through the span the bar's cap uses, so an icon is the drawable the
            // bar will draw. A text cap shows only when all of it fits the slot; anything else,
            // and a row with no cap of its own, wears the one generic mark, never an ellipsis.
            TextView mark = (TextView) row.getChildAt(0);
            CharSequence cap = cell.mark == null ? "" : NerdFontSpans.span(context, cell.mark);
            boolean icon = cap instanceof android.text.Spanned;
            if (!icon && (cap.length() == 0
                || mark.getPaint().measureText(cap.toString()) > pad(MARK_SLOT_DP))) {
                cap = NerdFontSpans.span(context, ExtraKeyIcons.string(ExtraKeyIcons.COMMAND));
            }
            mark.setText(cap);
            ((TextView) row.getChildAt(1)).setText(
                cell.summary == null ? cell.label : cell.label + "\n" + cell.summary);
            row.setContentDescription(cell.label);
            styleCell(row, cell, isSelected);
        }

        private void styleCell(@NonNull View view, @NonNull Cell cell, boolean isSelected) {
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(pad(12));
            background.setColor(isSelected
                ? M3.stateLayer(M3.primary(context), 0.16f) : M3.surfaceContainerHigh(context));
            background.setStroke(Math.max(1, pad(isSelected ? 2 : 1)),
                isSelected ? M3.primary(context) : M3.outlineVariant(context));
            view.setBackground(background);
            view.setSelected(isSelected);
            view.setOnClickListener(v -> {
                if (cell.choice != null) onSelect.onSelect(cell.choice);
            });
        }
    }

    // ----------------------------------------------------------------- prompt

    /** Tools with a required argument get one prompt; the value is folded into the key spec. */
    private void promptForArgument(@NonNull LauncherToolRegistry.ToolMetadata tool,
                                   @NonNull String argument, @NonNull String label,
                                   @NonNull OnPicked onPicked) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        LinearLayout root = column();
        root.setPadding(pad(20), 0, pad(20), pad(20));
        root.addView(new BottomSheetDragHandleView(context), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(text(label, com.google.android.material.R.attr.textAppearanceTitleLarge,
            colorText));
        root.addView(text(argument, com.google.android.material.R.attr.textAppearanceLabelMedium,
            colorSubtle));
        TextInputLayout inputLayout = new TextInputLayout(context);
        inputLayout.setHint(tool.name + ":" + argument + "=…");
        TextInputEditText input = new TextInputEditText(inputLayout.getContext());
        input.setSingleLine(true);
        inputLayout.addView(input, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(inputLayout);
        MaterialButton ok = new MaterialButton(context);
        ok.setText(android.R.string.ok);
        ok.setOnClickListener(v -> {
            String value = input.getText().toString().trim();
            dialog.dismiss();
            onPicked.onPicked(toolKey(tool.name, argument, value.isEmpty() ? null : value, label, false));
        });
        LinearLayout.LayoutParams okParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        okParams.gravity = Gravity.END;
        okParams.topMargin = pad(12);
        root.addView(ok, okParams);
        dialog.setContentView(root);
        dialog.setOnDismissListener(d -> {
            if (onClosed != null) onClosed.run();
        });
        dialog.show();
    }

    @NonNull
    private static ExtraKeysLayoutModel.Key toolKey(@NonNull String toolName,
                                                    @Nullable String argument,
                                                    @Nullable String value,
                                                    @NonNull String label,
                                                    boolean fromChoices) {
        String spec = "tool:" + toolName;
        if (argument != null && value != null) spec += ":" + argument + "=" + value;
        // A tool with a glyph of its own wears it; otherwise the label seeds the display text and
        // the user can shorten it in the key sheet.
        String glyph = ExtraKeyActionLabels.defaultCapGlyph(toolName, fromChoices ? value : null);
        return new ExtraKeysLayoutModel.Key(spec, false, glyph != null ? glyph : label, null);
    }

    /** How many values a tool insists on, so the ones a key cannot supply stay out. */
    private static int requiredArgumentCount(@Nullable JSONObject schema) {
        if (schema == null) return 0;
        JSONArray required = schema.optJSONArray("required");
        return required == null ? 0 : required.length();
    }

    /** The fixed values an argument accepts, or null when it is free text. */
    @Nullable
    private static List<String> enumChoices(@Nullable JSONObject schema,
                                            @Nullable String argument) {
        if (schema == null || argument == null) return null;
        JSONObject properties = schema.optJSONObject("properties");
        JSONObject property = properties == null ? null : properties.optJSONObject(argument);
        JSONArray values = property == null ? null : property.optJSONArray("enum");
        if (values == null || values.length() == 0) return null;
        List<String> choices = new ArrayList<>(values.length());
        for (int i = 0; i < values.length(); i++) {
            String value = values.optString(i, "");
            if (!value.isEmpty()) choices.add(value);
        }
        return choices.isEmpty() ? null : choices;
    }

    private static boolean matchesAny(@Nullable List<String> candidates, @NonNull String needle) {
        if (candidates == null || needle.isEmpty()) return false;
        for (String candidate : candidates) if (matches(candidate, needle)) return true;
        return false;
    }

    @Nullable
    private static String firstRequiredArgument(@Nullable JSONObject schema) {
        if (schema == null) return null;
        JSONArray required = schema.optJSONArray("required");
        if (required == null || required.length() == 0) return null;
        String name = required.optString(0, null);
        return name == null || name.isEmpty() ? null : name;
    }

    private static boolean matches(@NonNull String candidate, @NonNull String needle) {
        return needle.isEmpty() || candidate.toLowerCase(Locale.ROOT).contains(needle);
    }

    // ---------------------------------------------------------------- helpers

    private TextView text(@StringRes int res, int appearanceAttr, int color) {
        return text(context.getString(res), appearanceAttr, color);
    }

    private TextView text(@NonNull String value, int appearanceAttr, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        M3.textAppearance(view, appearanceAttr);
        view.setTextColor(color);
        return view;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private int pad(float dp) {
        return Math.round(dp * density);
    }
}
