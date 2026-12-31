package com.termux.app.terminal;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.terminal.extrakeys.ExtraKeyModifiers;
import com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy;
import com.termux.shared.termux.extrakeys.SpecialButton;
import com.termux.view.TerminalView;

/**
 * The keys a phone's keyboard lacks, under a {@link SeparateTerminalActivity}'s terminal, and the
 * one that raises that keyboard. In a narrow split screen the row scrolls, the keys at full size.
 */
public final class SeparateTerminalKeys extends HorizontalScrollView {

    private static final int HEIGHT_DP = 44;
    private static final int KEY_DP = 40;
    private static final int ICON_DP = 20;

    private TerminalView mTerminal;
    private Runnable mKeyboard;
    @NonNull private final LinearLayout mRow;
    @NonNull private final ExtraKeyModifiers mModifiers = new ExtraKeyModifiers();
    @ColorInt private int mGround;
    @ColorInt private int mInk;

    public SeparateTerminalKeys(@NonNull Context context, @Nullable AttributeSet attributes) {
        super(context, attributes);
        setFillViewport(true);
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        mRow = new LinearLayout(context);
        addView(mRow, new LayoutParams(LayoutParams.MATCH_PARENT, dp(HEIGHT_DP)));
        word("ESC", KeyEvent.KEYCODE_ESCAPE);
        word("TAB", KeyEvent.KEYCODE_TAB);
        modifier("CTRL", SpecialButton.CTRL);
        modifier("ALT", SpecialButton.ALT);
        arrow(R.drawable.ic_rl_arrow_left, R.string.trmx_hints_key_left, KeyEvent.KEYCODE_DPAD_LEFT);
        arrow(R.drawable.ic_rl_arrow_down, R.string.trmx_hints_key_down, KeyEvent.KEYCODE_DPAD_DOWN);
        arrow(R.drawable.ic_rl_arrow_up, R.string.trmx_hints_key_up, KeyEvent.KEYCODE_DPAD_UP);
        arrow(R.drawable.ic_rl_arrow_right, R.string.trmx_hints_key_right, KeyEvent.KEYCODE_DPAD_RIGHT);
        icon(R.drawable.ic_rl_keyboard, R.string.control_bar_tool_keyboard).setOnClickListener(key -> mKeyboard.run());
        mModifiers.addListener((button, state) -> paint());
    }

    /** The terminal the keys type into, and what the last one does. */
    void serve(@NonNull TerminalView terminal, @NonNull Runnable keyboard) {
        mTerminal = terminal;
        mKeyboard = keyboard;
    }

    @NonNull
    ExtraKeyModifiers modifiers() {
        return mModifiers;
    }

    /** The terminal's own two colours. */
    void wear(@ColorInt int ground, @ColorInt int ink) {
        if (mGround == ground && mInk == ink) return;
        mGround = ground;
        mInk = ink;
        paint();
    }

    private void word(@NonNull String label, int keyCode) {
        text(label).setOnClickListener(key -> press(keyCode));
    }

    private void modifier(@NonNull String label, @NonNull SpecialButton button) {
        TextView key = text(label);
        key.setTag(button);
        key.setOnClickListener(k -> mModifiers.tap(button));
        key.setOnLongClickListener(k -> {
            mModifiers.hold(button);
            return true;
        });
    }

    private void arrow(@DrawableRes int icon, @StringRes int name, int keyCode) {
        ImageView key = icon(icon, name);
        key.setOnClickListener(k -> press(keyCode));
        // Held, it repeats until it is let go.
        key.setOnLongClickListener(k -> {
            new Runnable() {
                @Override public void run() {
                    if (!key.isPressed() || !key.isAttachedToWindow()) return;
                    press(keyCode);
                    key.postDelayed(this, ExtraKeyPressPolicy.REPEAT_INTERVAL_MS);
                }
            }.run();
            return true;
        });
    }

    @NonNull
    private ImageView icon(@DrawableRes int icon, @StringRes int name) {
        ImageView key = new ImageView(getContext());
        key.setImageResource(icon);
        key.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int inset = dp((HEIGHT_DP - ICON_DP) / 2);
        key.setPadding(0, inset, 0, inset);
        key.setContentDescription(getContext().getString(name));
        add(key);
        return key;
    }

    @NonNull
    private TextView text(@NonNull String label) {
        TextView key = new TextView(getContext());
        key.setText(label);
        // In dp: the row is of one height, and its words are the names of keys.
        key.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 14);
        key.setGravity(Gravity.CENTER);
        key.setMaxLines(1);
        add(key);
        return key;
    }

    private void add(@NonNull View key) {
        key.setMinimumWidth(dp(KEY_DP));
        mRow.addView(key, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.MATCH_PARENT, 1f));
    }

    private void press(int keyCode) {
        mTerminal.requestFocus();
        mTerminal.onKeyDown(keyCode, new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
        mTerminal.onKeyUp(keyCode, new KeyEvent(KeyEvent.ACTION_UP, keyCode));
    }

    private void paint() {
        for (int i = 0; i < mRow.getChildCount(); i++) {
            View key = mRow.getChildAt(i);
            ExtraKeyModifiers.State state = key.getTag() instanceof SpecialButton
                ? mModifiers.state((SpecialButton) key.getTag()) : ExtraKeyModifiers.State.OFF;
            // On for the next key it is tinted, kept on it is filled.
            boolean filled = state == ExtraKeyModifiers.State.LOCKED;
            key.setSelected(state != ExtraKeyModifiers.State.OFF);
            GradientDrawable shape = new GradientDrawable();
            shape.setCornerRadius(dp(8));
            shape.setColor(filled ? mInk : state == ExtraKeyModifiers.State.ARMED
                ? ColorUtils.setAlphaComponent(mInk, 0x33) : 0);
            android.graphics.drawable.InsetDrawable inset =
                new android.graphics.drawable.InsetDrawable(shape, dp(2), dp(6), dp(2), dp(6));
            GradientDrawable mask = new GradientDrawable();
            mask.setCornerRadius(dp(8));
            mask.setColor(0xffffffff);
            key.setBackground(new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(mInk, 0x33)),
                inset, new android.graphics.drawable.InsetDrawable(mask, dp(2), dp(6), dp(2), dp(6))));
            if (key instanceof TextView) ((TextView) key).setTextColor(filled ? mGround : mInk);
            else ((ImageView) key).setImageTintList(ColorStateList.valueOf(mInk));
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
