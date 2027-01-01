package com.termux.app.chrome;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.google.android.material.color.utilities.ColorUtils;
import com.google.android.material.color.utilities.Hct;

/** The two ends of an evened-out wallpaper as colours: the grounds text is held to in the tests. */
public final class EvenOutEnds {
    @ColorInt public final int darkest;
    @ColorInt public final int lightest;

    private EvenOutEnds(@ColorInt int darkest, @ColorInt int lightest) {
        this.darkest = darkest;
        this.lightest = lightest;
    }

    @NonNull
    public static EvenOutEnds of(@NonNull EvenOut.Mapping mapping) {
        Hct mean = Hct.fromInt(mapping.meanColor);
        int low = at(mean, mapping.apply(mapping.srcLo));
        int high = at(mean, mapping.apply(mapping.srcHi));
        return ColorUtils.lstarFromArgb(low) <= ColorUtils.lstarFromArgb(high)
            ? new EvenOutEnds(low, high) : new EvenOutEnds(high, low);
    }

    @ColorInt
    private static int at(@NonNull Hct mean, double tone) {
        return OnGlass.opaque(Hct.from(mean.getHue(), mean.getChroma(), Math.max(0d, Math.min(100d, tone))).toInt());
    }

    /** The end {@code polarity} reads worst on: the lighter for pale ink, the darker for dark. */
    @ColorInt
    public int worstFor(@NonNull ChromeInk.Polarity polarity) {
        return polarity == ChromeInk.Polarity.PALE_INK ? lightest : darkest;
    }
}
