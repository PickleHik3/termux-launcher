package com.termux.app.controlbar.dock.editor;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import com.termux.app.material.M3;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.controlbar.ControlBar;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.controlbar.dock.editor.DockEditorController.Card;
import com.termux.app.controlbar.dock.editor.DockEditorController.Slot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The Dock editor's cards, built as edit mode's are (24 dp corners, a label before each control,
 * segment chips): Button, Row, New text, Combination, App, Help and the two questions. Each
 * control steps the controller at once; the card is built again when what it shows changes.
 */
public final class DockEditorCards {

    private DockEditorCards() {}

    /** What {@code card} shows, so the screen rebuilds it only when this changes. */
    @Nullable
    static Object shows(@NonNull Card card, @NonNull DockEditorController controller) {
        switch (card) {
            case BUTTON:
            case ROW:
                return Arrays.asList(card, controller.cardLayouts(), controller.kind(), controller.selection(),
                    controller.typing());
            default:
                // A form keeps what is being typed into it: built once per opening.
                return card;
        }
    }

    static void build(@NonNull Card card, @NonNull ViewGroup holder, @NonNull DockEditorController controller,
                      @NonNull DockEditorApps apps) {
        Context context = holder.getContext();
        switch (card) {
            case BUTTON: buttonCard(context, holder, controller, apps); break;
            case ROW: rowCard(context, holder, controller); break;
            case TEXT: textCard(context, holder, controller, apps); break;
            case COMBINATION: combinationCard(context, holder, controller, apps); break;
            case APP: appCard(context, holder, controller, apps); break;
            case HELP: helpCard(context, holder, controller); break;
            case CONFIRM_RESET:
                question(context, holder, R.string.dock_editor_reset_ask, R.string.dock_editor_reset_text,
                    R.string.dock_editor_reset_do, controller::confirmReset, controller);
                break;
            case CONFIRM_LINK:
            default:
                question(context, holder, R.string.dock_editor_link_ask, R.string.dock_editor_link_text,
                    R.string.dock_editor_link_do, controller::confirmLink, controller);
                break;
        }
    }

    // ------------------------------------------------------------------------------ Help

    /** The head's Help: one line per gesture, then Reset this layout and Copy as terl.conf. */
    private static void helpCard(@NonNull Context context, @NonNull ViewGroup holder,
                                 @NonNull DockEditorController controller) {
        LinearLayout column = DockEditorLook.card(context, holder, context.getString(R.string.dock_editor_card_help));
        for (int line : new int[] {R.string.dock_editor_help_select, R.string.dock_board_hint,
            R.string.dock_editor_help_group, R.string.dock_editor_help_divider}) {
            column.addView(DockEditorLook.sentence(context, context.getString(line)));
        }
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, DockEditorLook.dp(context, 8), 0, 0);
        column.addView(actions);
        DockEditorLook.chip(context, actions, context.getString(R.string.dock_editor_reset), false,
            v -> controller.askReset());
        DockEditorLook.chip(context, actions, context.getString(R.string.dock_editor_copy), false,
            v -> controller.copyAsConf());
    }

    // ------------------------------------------------------------------------------ extra keys

    /** The "Your extra keys" card: one sentence, the button that adds them, and a glyph that hides it. */
    static void extraKeys(@NonNull ViewGroup holder, @NonNull DockEditorController controller) {
        Context context = holder.getContext();
        LinearLayout column = DockEditorLook.card(context, holder, context.getString(R.string.dock_editor_extra_title));
        column.addView(DockEditorLook.sentence(context, context.getString(R.string.dock_editor_extra_text)));
        LinearLayout actions = new LinearLayout(context);
        actions.setGravity(android.view.Gravity.CENTER_VERTICAL);
        column.addView(actions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        // The editor's back arrow (as at the edit bar's top left): the offer goes back where it came from.
        android.widget.ImageButton hide = DockEditorLook.glyphButton(context, R.drawable.ic_category_back_arrow,
            context.getString(R.string.dock_editor_extra_hide), DockEditorLook.ink(context));
        hide.setOnClickListener(v -> controller.dismissExtraKeys());
        int touch = DockEditorLook.dp(context, DockEditorLook.TOUCH_DP);
        actions.addView(hide, new LinearLayout.LayoutParams(touch, touch));
        View spacer = new View(context);
        actions.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        DockEditorLook.chip(context, actions, context.getString(R.string.dock_editor_extra_add), true,
            v -> controller.addExtraKeys());
    }

    // ------------------------------------------------------------------------------ Button

    private static void buttonCard(@NonNull Context context, @NonNull ViewGroup holder,
                                   @NonNull DockEditorController controller, @NonNull DockEditorApps apps) {
        DockButton button = controller.selectedButton();
        LinearLayout column = DockEditorLook.card(context, holder, button == null
            ? context.getString(R.string.dock_editor_card_button) : kindName(context, button.tap().kind()));
        if (button == null) return;
        int number = controller.selectedNumber();
        if (number > 0) {
            // A number button's value: which pane or Workspace it goes to.
            stepper(context, column, R.string.dock_editor_number, String.valueOf(number), number > 1,
                number < com.termux.app.controlbar.dock.DockCatalogue.MAX_NUMBER,
                () -> controller.setNumber(number - 1), () -> controller.setNumber(number + 1));
        }
        com.termux.app.controlbar.dock.DockCatalogue.Button valued = controller.selectedValued();
        if (valued != null) valueChoices(context, column, controller, valued);
        valueRow(context, column, context.getString(R.string.dock_editor_tap), describe(context, button.tap()),
            false, v -> controller.pickFor(Slot.TAP), null);
        valueRow(context, column, context.getString(R.string.dock_editor_swipe_up), button.up() == null
            ? context.getString(R.string.dock_editor_nothing) : describe(context, button.up()),
            button.up() != null, v -> controller.pickFor(Slot.UP), v -> controller.clearUp());
        column.addView(DockEditorLook.text(context, context.getString(R.string.dock_editor_label), 15),
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        EditText field = DockEditorLook.field(context, button.label(), labelHint(context, button));
        // Committed to the button this card was built for, whatever is selected by then.
        DockEdit.Spot spot = controller.selection().single();
        // One editing session: the label shows on the Dock as it is typed, and Undo takes it back whole.
        Object session = new Object();
        if (spot != null) {
            commitOnDone(field, apps, () -> controller.setLabel(spot, field.getText().toString(), session));
            field.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
                @Override public void afterTextChanged(android.text.Editable value) {
                    controller.setLabel(spot, value.toString(), session);
                }
            });
        }
        field.setMinWidth(0);
        LinearLayout.LayoutParams fieldParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        fieldParams.topMargin = DockEditorLook.dp(context, 4);
        column.addView(field, fieldParams);
        column.addView(labelHelp(context));
        com.termux.app.controlbar.dock.DockItem item = controller.itemAt(spot);
        if (spot != null && item != null) DockThingCards.height(context, column, controller, spot, item);
    }

    /**
     * A valued button's choices: the keyboard types, or the layouts the keyboard switches between.
     * The one the button carries is chosen; a tap carries another.
     */
    private static void valueChoices(@NonNull Context context, @NonNull LinearLayout column,
                                     @NonNull DockEditorController controller,
                                     @NonNull com.termux.app.controlbar.dock.DockCatalogue.Button valued) {
        String chosen = controller.selectedArgument();
        List<String> values = new ArrayList<>();
        if (valued.value == com.termux.app.controlbar.dock.DockCatalogue.Value.FORM) {
            values.addAll(Arrays.asList(com.termux.app.controlbar.dock.DockCatalogue.KEYBOARD_FORMS));
        } else {
            values.addAll(keyboardLayouts(context));
            // A layout no longer in the keyboard's list still shows, chosen, until another is picked.
            if (chosen != null && !values.contains(chosen)) values.add(chosen);
        }
        // A lone choice is a plain chip at its own width: a segment of one squeezes its name.
        boolean segment = values.size() > 1 && values.size() <= 3;
        LinearLayout controls = DockEditorLook.row(context, column, context.getString(
            valued.value == com.termux.app.controlbar.dock.DockCatalogue.Value.FORM
                ? R.string.dock_editor_value_form : R.string.dock_editor_value_layout), segment);
        if (!segment) controls.setOrientation(LinearLayout.VERTICAL);
        for (String value : values) {
            TextView chip = DockEditorLook.chip(context, controls,
                ControlBar.actionValueName(context, valued, value), value.equals(chosen),
                v -> controller.setArgument(value));
            if (!segment) {
                chip.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    DockEditorLook.dp(context, DockEditorLook.TOUCH_DP)));
            }
        }
    }

    /** The layouts the in-app keyboard switches between, in its order; the launcher's own when none is set. */
    @NonNull
    private static List<String> keyboardLayouts(@NonNull Context context) {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context);
        return com.termux.app.terminal.inappkeyboard.LauncherKeyboardLayouts.parseSelection(context.getResources(),
            preferences == null ? null : preferences.getInAppKeyboardLayouts());
    }

    /** The card's title for a button of {@code kind}: what it is. */
    @NonNull
    private static String kindName(@NonNull Context context, @NonNull DockAct.Kind kind) {
        switch (kind) {
            case KEYS: return context.getString(R.string.dock_editor_kind_combo);
            case MODIFIER: return context.getString(R.string.dock_editor_act_modifier);
            case TEXT: return context.getString(R.string.dock_editor_act_text);
            case ACTION: return context.getString(R.string.dock_editor_act_action);
            case APP: return context.getString(R.string.dock_editor_act_app);
            case TEXT_FIELD: return context.getString(R.string.dock_editor_act_field);
            case KEY:
            default: return context.getString(R.string.dock_editor_act_key);
        }
    }

    /**
     * A choice on a card: its name on one line (with a glyph that clears it, when {@code clearable}),
     * and under it a full-width field showing the value, a chevron at its end; a tap opens the chooser.
     */
    private static void valueRow(@NonNull Context context, @NonNull LinearLayout column, @NonNull CharSequence name,
                                 @NonNull CharSequence value, boolean clearable, @NonNull View.OnClickListener open,
                                 @Nullable View.OnClickListener clear) {
        int touch = DockEditorLook.dp(context, DockEditorLook.TOUCH_DP);
        LinearLayout head = new LinearLayout(context);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        head.addView(DockEditorLook.text(context, name, 15), new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (clearable && clear != null) {
            android.widget.ImageButton erase = DockEditorLook.glyphButton(context, R.drawable.ic_rl_close,
                context.getString(R.string.dock_editor_clear), DockEditorLook.ink(context));
            erase.setOnClickListener(clear);
            head.addView(erase, new LinearLayout.LayoutParams(touch, touch));
        }
        column.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            clearable ? ViewGroup.LayoutParams.WRAP_CONTENT : touch));
        TextView field = DockEditorLook.text(context, value, 15);
        field.setGravity(android.view.Gravity.CENTER_VERTICAL);
        field.setMinHeight(touch);
        field.setBackground(com.termux.app.surfaces.EditSurfaceLook.raisedPill(context, false,
            DockEditorLook.dp(context, 12)));
        int pad = DockEditorLook.dp(context, 12);
        field.setPadding(pad, 0, pad / 2, 0);
        android.graphics.drawable.Drawable chevron = androidx.core.content.ContextCompat.getDrawable(context,
            R.drawable.ic_editor_chevron_right);
        if (chevron != null) {
            chevron = chevron.mutate();
            chevron.setTint(DockEditorLook.ink(context));
            int size = DockEditorLook.dp(context, 24);
            chevron.setBounds(0, 0, size, size);
            field.setCompoundDrawablesRelative(null, null, chevron, null);
        }
        field.setContentDescription(name + ", " + value);
        field.setClickable(true);
        field.setOnClickListener(open);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = DockEditorLook.dp(context, 4);
        column.addView(field, params);
    }

    /** Where the label's icons come from. */
    static final String NERD_FONT_CHEAT_SHEET = "https://www.nerdfonts.com/cheat-sheet";

    /** One line under the Label field: where to copy an icon from; the address opens in the browser. */
    @NonNull
    static TextView labelHelp(@NonNull Context context) {
        String link = context.getString(R.string.dock_editor_label_help_link);
        String line = context.getString(R.string.dock_editor_label_help, link);
        android.text.SpannableString words = new android.text.SpannableString(line);
        int start = line.indexOf(link);
        if (start >= 0) {
            words.setSpan(new android.text.style.URLSpan(NERD_FONT_CHEAT_SHEET), start, start + link.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView help = DockEditorLook.sentence(context, words);
        help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        help.setLinkTextColor(M3.primary(context));
        help.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        return help;
    }

    // ------------------------------------------------------------------------------ Row

    private static void rowCard(@NonNull Context context, @NonNull ViewGroup holder,
                                @NonNull DockEditorController controller) {
        DockRow row = controller.selectedRow();
        // The top row is a Dock row standing on top: choosing another Shows brings it down whole.
        boolean top = row != null && row.isTop();
        LinearLayout column = DockEditorLook.card(context, holder, context.getString(
            top ? R.string.dock_editor_card_top_row : R.string.dock_editor_card_row));
        if (row == null) return;
        LinearLayout shows = DockEditorLook.row(context, column, context.getString(R.string.dock_editor_shows), true);
        DockEditorLook.chip(context, shows, context.getString(R.string.dock_editor_show_always),
            row.show() == DockRow.Show.ALWAYS, v -> controller.setShow(DockRow.Show.ALWAYS));
        DockEditorLook.chip(context, shows, context.getString(R.string.dock_editor_show_keyboard_down),
            row.show() == DockRow.Show.KEYBOARD_DOWN, v -> controller.setShow(DockRow.Show.KEYBOARD_DOWN));
        DockEditorLook.chip(context, shows, context.getString(R.string.dock_editor_show_while_typing),
            row.show() == DockRow.Show.TYPING, v -> controller.setShow(DockRow.Show.TYPING));
        DockEditorLook.chip(context, shows, context.getString(R.string.dock_editor_show_top),
            top, v -> controller.setShow(DockRow.Show.TOP));
        // The top row is one page: it has no page choices.
        if (top) return;
        LinearLayout every = DockEditorLook.row(context, column, context.getString(R.string.dock_editor_every_page), true);
        DockEditorLook.chip(context, every, context.getString(R.string.dock_editor_off), !row.everyPage(),
            v -> controller.setEveryPage(false));
        DockEditorLook.chip(context, every, context.getString(R.string.dock_editor_on), row.everyPage(),
            v -> controller.setEveryPage(true));
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, DockEditorLook.dp(context, 8), 0, 0);
        column.addView(actions);
        DockEditorLook.chip(context, actions, context.getString(R.string.dock_editor_add_page), false,
            v -> controller.addPageToRow());
    }

    /** The slider rows' label width, dp: edit mode's inline label (EditModeController.INLINE_LABEL_DP). */
    static final int SLIDER_LABEL_DP = 92;

    /**
     * A slider row on one line as edit mode's inline rows have it: the label, the slider, the value at
     * the end, and room for a reset glyph's column so the sliders line up. A drag only shows the value;
     * {@code apply} runs once, as the finger lifts (a key press on the slider applies at once).
     */
    static void slider(@NonNull Context context, @NonNull LinearLayout column, int label, int min, int max,
                       int step, int value, @NonNull java.util.function.IntFunction<String> words,
                       @NonNull java.util.function.IntConsumer apply, @NonNull java.util.function.IntSupplier now) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView name = DockEditorLook.text(context, context.getString(label), 15);
        name.setMinWidth(DockEditorLook.dp(context, SLIDER_LABEL_DP));
        name.setMaxWidth(DockEditorLook.dp(context, SLIDER_LABEL_DP + 24));
        // A long name takes a second line (the row grows), never "…" at a large font.
        name.setSingleLine(false);
        name.setMaxLines(2);
        row.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        android.widget.SeekBar bar = new android.widget.SeekBar(context);
        bar.setMax((max - min) / step);
        bar.setProgress((value - min) / step);
        android.content.res.ColorStateList accent = android.content.res.ColorStateList.valueOf(
            DockEditorLook.accent(context));
        bar.setProgressTintList(accent);
        bar.setThumbTintList(accent);
        bar.setContentDescription(context.getString(label));
        row.addView(bar, new LinearLayout.LayoutParams(0, DockEditorLook.dp(context, DockEditorLook.TOUCH_DP + 8), 1f));
        TextView shown = DockEditorLook.text(context, words.apply(value), 14);
        shown.setTextColor(DockEditorLook.withAlpha(DockEditorLook.ink(context), 0xB3));
        shown.setGravity(android.view.Gravity.END);
        shown.setMinWidth(DockEditorLook.dp(context, 44));
        row.addView(shown);
        int touch = DockEditorLook.dp(context, DockEditorLook.TOUCH_DP);
        row.addView(new View(context), new LinearLayout.LayoutParams(touch, touch));
        boolean[] dragging = {false};
        // A refused step leaves the layout as it was: the slider goes back to what stands.
        java.util.function.IntConsumer commitStep = next -> {
            apply.accept(next);
            int stands = now.getAsInt();
            if (stands != next) {
                bar.setProgress((stands - min) / step);
                shown.setText(words.apply(stands));
            }
        };
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int next = min + progress * step;
                shown.setText(words.apply(next));
                if (!dragging[0]) commitStep.accept(next);
            }

            @Override public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
                dragging[0] = true;
            }

            @Override public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
                dragging[0] = false;
                commitStep.accept(min + seekBar.getProgress() * step);
            }
        });
        column.addView(row);
    }

    /** A control that cannot act now: Material's disabled emphasis. */
    static final float DISABLED_ALPHA = 0.38f;

    static void stepper(@NonNull Context context, @NonNull LinearLayout column, int label,
                                @NonNull String value, @NonNull Runnable less, @NonNull Runnable more) {
        stepper(context, column, label, value, true, less, more);
    }

    /** A stepper whose "−" is dimmed and does nothing when {@code canLess} is false (at its least). */
    static void stepper(@NonNull Context context, @NonNull LinearLayout column, int label,
                        @NonNull String value, boolean canLess, @NonNull Runnable less, @NonNull Runnable more) {
        stepper(context, column, label, value, canLess, true, less, more);
    }

    /** A stepper whose "−" and "+" are dimmed and do nothing when they cannot step ({@code canLess}, {@code canMore}). */
    static void stepper(@NonNull Context context, @NonNull LinearLayout column, int label, @NonNull String value,
                        boolean canLess, boolean canMore, @NonNull Runnable less, @NonNull Runnable more) {
        stepper(context, column, label, value, canLess, canMore, false, false, less, more);
    }

    /**
     * As above, but a dimmed side whose refusal has words ({@code lessSays}, {@code moreSays}) still
     * answers a tap: the step refuses and says why in the editor's notice, so the user learns the reason.
     */
    static void stepper(@NonNull Context context, @NonNull LinearLayout column, int label, @NonNull String value,
                        boolean canLess, boolean canMore, boolean lessSays, boolean moreSays,
                        @NonNull Runnable less, @NonNull Runnable more) {
        LinearLayout controls = DockEditorLook.row(context, column, context.getString(label), false);
        TextView minus = DockEditorLook.chip(context, controls, "−", false, v -> less.run());
        minus.setContentDescription(context.getString(R.string.dock_editor_less));
        if (!canLess) {
            minus.setEnabled(lessSays);
            minus.setAlpha(DISABLED_ALPHA);
            // Still tappable to say why; TalkBack hears it cannot step.
            if (lessSays) androidx.core.view.ViewCompat.setStateDescription(minus,
                context.getString(R.string.dock_editor_step_unavailable));
        }
        TextView shown = DockEditorLook.text(context, value, 15);
        shown.setGravity(android.view.Gravity.CENTER);
        shown.setMinWidth(DockEditorLook.dp(context, 56));
        controls.addView(shown);
        TextView plus = DockEditorLook.chip(context, controls, "+", false, v -> more.run());
        plus.setContentDescription(context.getString(R.string.dock_editor_more));
        if (!canMore) {
            plus.setEnabled(moreSays);
            plus.setAlpha(DISABLED_ALPHA);
            // Still tappable to say why; TalkBack hears it cannot step.
            if (moreSays) androidx.core.view.ViewCompat.setStateDescription(plus,
                context.getString(R.string.dock_editor_step_unavailable));
        }
        com.termux.app.editmode.StepperPill.dress(controls, minus, shown, plus);
    }

    // ------------------------------------------------------------------------------ forms

    private static void textCard(@NonNull Context context, @NonNull ViewGroup holder,
                                 @NonNull DockEditorController controller, @NonNull DockEditorApps apps) {
        LinearLayout column = DockEditorLook.card(context, holder, context.getString(R.string.dock_editor_card_text));
        LinearLayout rows = DockEditorLook.capsuleRows(context, column);
        LinearLayout textRow = DockEditorLook.row(context, rows, context.getString(R.string.dock_editor_text), false);
        EditText text = DockEditorLook.field(context, null, null);
        imeOnFocus(text, apps);
        textRow.addView(text);
        boolean[] enter = {false};
        LinearLayout enterRow = DockEditorLook.row(context, rows, context.getString(R.string.dock_editor_ends_enter), true);
        TextView[] chips = new TextView[2];
        Runnable dress = () -> {
            DockEditorLook.dressChip(chips[0], !enter[0]);
            DockEditorLook.dressChip(chips[1], enter[0]);
        };
        chips[0] = DockEditorLook.chip(context, enterRow, context.getString(R.string.dock_editor_off), true,
            v -> { enter[0] = false; dress.run(); });
        chips[1] = DockEditorLook.chip(context, enterRow, context.getString(R.string.dock_editor_on), false,
            v -> { enter[0] = true; dress.run(); });
        LinearLayout labelRow = DockEditorLook.row(context, rows, context.getString(R.string.dock_editor_label), false);
        EditText label = DockEditorLook.field(context, null, null);
        imeOnFocus(label, apps);
        labelRow.addView(label);
        addButton(context, column, () -> {
            DockEditorForms.Answer answer = DockEditorForms.text(text.getText().toString(), enter[0],
                label.getText().toString(), context.getString(R.string.dock_editor_text_refused));
            submit(column, controller, answer);
        });
    }

    private static void combinationCard(@NonNull Context context, @NonNull ViewGroup holder,
                                        @NonNull DockEditorController controller, @NonNull DockEditorApps apps) {
        LinearLayout column = DockEditorLook.card(context, holder,
            context.getString(R.string.dock_editor_card_combination));
        LinearLayout rows = DockEditorLook.capsuleRows(context, column);
        LinearLayout keysRow = DockEditorLook.row(context, rows, context.getString(R.string.dock_editor_keys), false);
        EditText keys = DockEditorLook.field(context, null, context.getString(R.string.dock_editor_keys_hint));
        keys.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        imeOnFocus(keys, apps);
        keysRow.addView(keys);
        LinearLayout labelRow = DockEditorLook.row(context, rows, context.getString(R.string.dock_editor_label), false);
        EditText label = DockEditorLook.field(context, null, null);
        imeOnFocus(label, apps);
        labelRow.addView(label);
        addButton(context, column, () -> submit(column, controller, DockEditorForms.combination(
            keys.getText().toString(), label.getText().toString(), controller.layouts(),
            context.getString(R.string.dock_editor_not_a_key))));
    }

    private static void appCard(@NonNull Context context, @NonNull ViewGroup holder,
                                @NonNull DockEditorController controller, @NonNull DockEditorApps apps) {
        LinearLayout column = DockEditorLook.card(context, holder, context.getString(R.string.dock_editor_card_app));
        // Every app of the drawer's index, under the editor's one search bar.
        List<DockEditorApps.App> all = apps.allApps();
        List<DockEditorApps.App> shown = new java.util.ArrayList<>(all);
        com.google.android.material.textfield.TextInputLayout bar = com.termux.app.editmode.add.SearchBar.box(context);
        EditText search = new com.google.android.material.textfield.TextInputEditText(bar.getContext());
        search.setHint(R.string.dock_editor_search_apps);
        search.setSingleLine(true);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        search.setTextColor(DockEditorLook.ink(context));
        imeOnFocus(search, apps);
        bar.addView(search, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams barAt = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        barAt.topMargin = DockEditorLook.dp(context, 12);
        barAt.bottomMargin = DockEditorLook.dp(context, 8);
        column.addView(bar, barAt);
        String ownPackage = context.getPackageName();
        String linuxTag = context.getString(R.string.dock_editor_app_linux);
        String launcherTag = context.getString(R.string.dock_editor_app_launcher);
        int icon = DockEditorLook.dp(context, 32);
        int rowHeight = DockEditorLook.dp(context, DockEditorLook.TOUCH_DP + 8);
        // Only the rows on screen exist, and each asks the launcher's bounded icon store as it binds.
        RecyclerView list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(rowHeight);
                row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
                ImageView image = new ImageView(context);
                row.addView(image, new LinearLayout.LayoutParams(icon, icon));
                TextView name = DockEditorLook.text(context, "", 15);
                name.setPadding(DockEditorLook.dp(context, 12), 0, 0, 0);
                row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                // Where the app comes from, when it is not an Android app: Linux, or the launcher's own.
                TextView tag = DockEditorLook.text(context, "", 12);
                tag.setTextColor(DockEditorLook.withAlpha(DockEditorLook.ink(context), 0xB3));
                tag.setPadding(DockEditorLook.dp(context, 8), 0, DockEditorLook.dp(context, 4), 0);
                row.addView(tag);
                return new RecyclerView.ViewHolder(row) {};
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                DockEditorApps.App app = shown.get(position);
                LinearLayout row = (LinearLayout) holder.itemView;
                ((ImageView) row.getChildAt(0)).setImageDrawable(apps.iconOf(app));
                ((TextView) row.getChildAt(1)).setText(app.label);
                String tag = com.termux.app.x11.X11Apps.isLinuxApp(app.entry.appRef) ? linuxTag
                    : ownPackage.equals(app.packageName)
                    || com.termux.app.launcher.LauncherEntries.PACKAGE.equals(app.packageName) ? launcherTag : "";
                ((TextView) row.getChildAt(2)).setText(tag);
                row.setOnClickListener(v -> controller.placeButton(DockButton.of(DockAct.app(app.packageName, app.activity))));
                row.setContentDescription(app.label);
            }

            @Override
            public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
                ((ImageView) ((LinearLayout) holder.itemView).getChildAt(0)).setImageDrawable(null);
            }

            @Override
            public int getItemCount() {
                return shown.size();
            }
        });
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { }
            @SuppressWarnings("NotifyDataSetChanged")
            @Override public void afterTextChanged(android.text.Editable text) {
                shown.clear();
                shown.addAll(DockAppSearch.matching(all, text.toString()));
                if (list.getAdapter() != null) list.getAdapter().notifyDataSetChanged();
                list.scrollToPosition(0);
            }
        });
        column.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.45f)));
    }

    private static void addButton(@NonNull Context context, @NonNull LinearLayout column, @NonNull Runnable add) {
        LinearLayout actions = new LinearLayout(context);
        actions.setGravity(android.view.Gravity.END);
        actions.setPadding(0, DockEditorLook.dp(context, 8), 0, 0);
        column.addView(actions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        DockEditorLook.chip(context, actions, context.getString(R.string.dock_editor_add), true, v -> add.run());
    }

    /** A form's answer: the button goes on, or the model's words are shown. */
    private static void submit(@NonNull View anchor, @NonNull DockEditorController controller,
                               @NonNull DockEditorForms.Answer answer) {
        if (answer.button == null) {
            com.termux.app.notice.AppNotice.show(anchor.getContext(), answer.message);
            return;
        }
        hideIme(anchor);
        controller.placeButton(answer.button);
    }

    private static void question(@NonNull Context context, @NonNull ViewGroup holder, int ask, int text, int act,
                                 @NonNull Runnable yes, @NonNull DockEditorController controller) {
        LinearLayout column = DockEditorLook.card(context, holder, context.getString(ask));
        column.addView(DockEditorLook.sentence(context, context.getString(text)));
        LinearLayout actions = new LinearLayout(context);
        actions.setGravity(android.view.Gravity.END);
        column.addView(actions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        DockEditorLook.chip(context, actions, context.getString(R.string.dock_editor_cancel), false,
            v -> controller.closeCard());
        DockEditorLook.chip(context, actions, context.getString(act), true, v -> yes.run());
    }

    /** A field takes the system keyboard through the launcher's Hold, and commits on Done or when it loses focus. */
    private static void commitOnDone(@NonNull EditText field, @NonNull DockEditorApps apps, @NonNull Runnable commit) {
        imeOnFocus(field, apps);
        field.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            hideIme(view);
            commit.run();
            return true;
        });
        field.setOnFocusChangeListener((view, focused) -> {
            apps.fieldFocus(view, focused);
            if (!focused) commit.run();
        });
    }

    private static void imeOnFocus(@NonNull EditText field, @NonNull DockEditorApps apps) {
        field.setOnFocusChangeListener((view, focused) -> apps.fieldFocus(view, focused));
    }

    private static void hideIme(@NonNull View view) {
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
            view.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    // ------------------------------------------------------------------------------ names

    /** What an act does, as the Button card says it: "Key · Esc". */
    @NonNull
    static String describe(@NonNull Context context, @NonNull DockAct act) {
        int kind;
        String what;
        switch (act.kind()) {
            case KEY: kind = R.string.dock_editor_act_key; what = keyName(act.value()); break;
            case KEYS: kind = R.string.dock_editor_act_keys; what = act.value(); break;
            case MODIFIER: kind = R.string.dock_editor_act_modifier; what = keyName(act.value()); break;
            case TEXT: kind = R.string.dock_editor_act_text; what = act.value(); break;
            case ACTION: kind = R.string.dock_editor_act_action; what = actionName(context, act.value()); break;
            case APP: kind = R.string.dock_editor_act_app; what = act.packageName(); break;
            case TEXT_FIELD:
            default: return context.getString(R.string.dock_editor_act_field);
        }
        return context.getString(R.string.dock_editor_act, context.getString(kind), what);
    }

    /** The Label field's hint: the key's default face, never a label typed in this session. */
    @NonNull
    static String labelHint(@NonNull Context context, @NonNull DockButton button) {
        return buttonName(context, button.withLabel(null));
    }

    /** A button's own name on a chip: its label, else what its tap does. */
    @NonNull
    static String buttonName(@NonNull Context context, @NonNull DockButton button) {
        if (button.label() != null) return button.label();
        DockAct tap = button.tap();
        switch (tap.kind()) {
            case KEY:
            case MODIFIER: return keyName(tap.value());
            case ACTION: return actionName(context, tap.value());
            case TEXT_FIELD: return context.getString(R.string.dock_editor_act_field);
            default: return tap.value();
        }
    }

    /** The table's name for an entry. */
    @NonNull
    public static String entryName(@NonNull Context context, @NonNull DockPickerCatalogue.Entry entry) {
        if (entry.section != null && entry.button == null) {
            String id = entry.id;
            return context.getString(com.termux.app.controlbar.dock.DockCatalogue.MACRO.equals(id)
                ? R.string.dock_shelf_macro
                : com.termux.app.controlbar.dock.DockCatalogue.TEXT.equals(id) ? R.string.dock_shelf_text
                : R.string.dock_shelf_app);
        }
        if (entry.block != null) return blockName(context, entry.block);
        if (entry.button != null) {
            DockAct tap = entry.button.tap();
            if (tap.kind() == DockAct.Kind.KEY && DockNames.SCROLL.equals(tap.value())) {
                return context.getString(R.string.dock_editor_scroll);
            }
            // A button whose card picks its value is named for what it does, not the value it starts with.
            com.termux.app.controlbar.dock.DockCatalogue.Button listed = tap.kind() == DockAct.Kind.ACTION
                ? com.termux.app.controlbar.dock.DockCatalogue.ofAction(tap.value()) : null;
            if (listed != null && listed.argument() != null) {
                String bare = ControlBar.actionName(context, listed.action());
                if (bare != null) return bare;
            }
            return buttonName(context, entry.button);
        }
        return entry.id;
    }

    @NonNull
    static String blockName(@NonNull Context context, @NonNull DockBlock block) {
        return context.getString(block.nameRes());
    }

    /** A key as its keycap reads: arrows as arrows, F-keys and short names upper-cased, others capitalised. */
    @NonNull
    static String keyName(@NonNull String key) {
        switch (key) {
            case "up": return "↑";
            case "down": return "↓";
            case "left": return "←";
            case "right": return "→";
            case "pgup": return "PgUp";
            case "pgdn": return "PgDn";
            case "bksp": return "⌫";
            default: break;
        }
        if (key.length() <= 3 && key.matches("f\\d+")) return key.toUpperCase(Locale.ROOT);
        if (key.contains("+")) return key;
        return key.isEmpty() ? key : key.substring(0, 1).toUpperCase(Locale.ROOT) + key.substring(1);
    }

    /**
     * An action's name as the Dock says it ({@link ControlBar#actionName}): a tool's name or the
     * launcher action's title, and "Action" for an id nothing names; never the raw id.
     */
    @NonNull
    static String actionName(@NonNull Context context, @NonNull String id) {
        String name = ControlBar.actionName(context, id);
        return name != null ? name : context.getString(R.string.dock_button_action);
    }
}
