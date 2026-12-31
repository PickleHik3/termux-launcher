package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.ImageViewCompat;

import com.termux.R;

import java.util.function.Consumer;

/** The search of a card that holds a list. The launcher's own keyboard types into it ({@link AssistantFieldKeys}). */
final class AssistantSearchBox extends LinearLayout {
    static final float HIGH_DP = 48f;

    @NonNull final EditText field;

    /**
     * {@code typed} runs at every change of its words. {@code focused} is told when it takes or loses the focus, and again
     * at a tap while it has it: the launcher's keyboard follows.
     */
    AssistantSearchBox(@NonNull Context c, @NonNull AssistantUi.Palette p, @StringRes int hint, @NonNull Runnable typed, @NonNull Consumer<Boolean> focused) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        int high = AssistantUi.dp(c, HIGH_DP);
        setBackground(AssistantUi.fill(ColorUtils.setAlphaComponent(p.onSurface, 20), high / 2f));
        setPaddingRelative(AssistantUi.dp(c, 14), 0, 0, 0);
        ImageView mark = new ImageView(c);
        mark.setImageResource(R.drawable.ic_assistant_search);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ImageViewCompat.setImageTintList(mark, ColorStateList.valueOf(p.onSurfaceVariant));
        addView(mark, new LayoutParams(AssistantUi.dp(c, 20), AssistantUi.dp(c, 20)));
        field = new EditText(c);
        field.setBackground(null);
        AssistantUi.body(field, p.onSurface);
        field.setHint(hint);
        field.setHintTextColor(p.onSurfaceVariant);
        field.setSingleLine(true);
        field.setShowSoftInputOnFocus(false);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setPaddingRelative(AssistantUi.dp(c, 12), 0, 0, 0);
        addView(field, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        ImageButton clear = AssistantUi.iconButton(c, R.drawable.ic_assistant_close, R.string.assistant_search_clear, p.onSurfaceVariant, 20f);
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(v -> field.setText(""));
        addView(clear, new LayoutParams(high, high));
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                AssistantUi.setVisible(clear, s.length() > 0);
                typed.run();
            }
        });
        field.setOnFocusChangeListener((v, has) -> focused.accept(has));
        field.setOnClickListener(v -> focused.accept(true));
    }

    @NonNull
    String words() {
        return field.getText().toString().trim();
    }
}
