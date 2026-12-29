package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.PaneRetroStyle;

import java.util.Arrays;

/**
 * The terminal effect as a page of the launcher wears it (ADR 0080): which one and how much of it, and the case
 * its controls and its frame are made of. {@link #NONE} for a page without.
 */
public final class PageEffect {

    public static final PageEffect NONE = new PageEffect(PaneRetroStyle.NONE, 0f, null, null);

    @NonNull public final PaneRetroStyle style;
    /** {@link com.termux.app.terminal.RetroTuning#amount}. */
    public final float amount;
    /** Null with no effect. */
    @Nullable public final RetroCase worn;
    /** What draws that case. */
    @Nullable public final RetroCaseSkin skin;
    @NonNull private final float[] tint;

    public PageEffect(@NonNull PaneRetroStyle style, float amount, @Nullable RetroCase worn, @Nullable RetroCaseSkin skin) {
        this.style = style;
        this.amount = amount;
        this.worn = worn;
        this.skin = skin;
        tint = style.tint();
    }

    public boolean isNone() {
        return style == PaneRetroStyle.NONE;
    }

    /** Material's phosphor moves with the theme under one style, so its colour is compared too. */
    @Override
    public boolean equals(Object o) {
        if (!(o instanceof PageEffect)) return false;
        PageEffect that = (PageEffect) o;
        return style == that.style && amount == that.amount && Arrays.equals(tint, that.tint)
            && java.util.Objects.equals(worn, that.worn);
    }

    @Override
    public int hashCode() {
        return style.hashCode() * 31 + Float.hashCode(amount);
    }
}
