package com.termux.app.fonts;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.AttributeSet;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

import com.google.android.material.color.MaterialColors;
import com.termux.app.terminal.TerminalFontConfig;
import com.termux.app.terminal.TerminalFontLoader;
import com.termux.shared.termux.font.NerdFontSpans;
import com.termux.view.TerminalRenderer;

/**
 * A prompt, its output and the cursor in the terminal's font at its real size: what a size or a
 * family will look like before a terminal is in front. Lines are cut at the edge, never wrapped,
 * and the view is as tall as its layout says, so a bigger size moves nothing around it.
 */
public final class TerminalSampleView extends AppCompatTextView {

    public TerminalSampleView(@NonNull Context context) {
        this(context, null);
    }

    public TerminalSampleView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setHorizontallyScrolling(true);
        // Decoration: the size is read out by the control beside it.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setText(sample());
        setTypeface(Typeface.MONOSPACE);
    }

    private boolean mStock;
    private boolean mPlain;

    /** Shows the same folder in the shell the edition comes with, or in the Trmx setup's Fish. */
    public void showStock(boolean stock) {
        if (stock == mStock) return;
        mStock = stock;
        setText(sample());
    }

    /** Leaves out the line that shows how a font joins code symbols: nothing here is about the font. */
    public void showPlain() {
        mPlain = true;
        setText(sample());
    }

    @NonNull
    private CharSequence sample() {
        if (mStock) return stockSample();
        int accent = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary);
        int ink = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface);
        SpannableStringBuilder text = new SpannableStringBuilder();
        add(text, "\uf07c ~/Music\n", new ForegroundColorSpan(accent));
        add(text, "❯", new ForegroundColorSpan(accent));
        text.append(" ls\n");
        add(text, "\uf07b live  \uf07b demos", new ForegroundColorSpan(accent));
        text.append("  \uf001 set.flac\n");
        add(text, "❯", new ForegroundColorSpan(accent));
        text.append(mPlain ? " " : " a -> b != c ");
        add(text, " ", new BackgroundColorSpan(ink));
        return NerdFontSpans.span(getContext(), text);
    }

    @NonNull
    private CharSequence stockSample() {
        SpannableStringBuilder text = new SpannableStringBuilder("~/Music $ ls\ndemos  live  set.flac\n~/Music $ ");
        add(text, " ", new BackgroundColorSpan(MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorOnSurface)));
        return text;
    }

    private static void add(@NonNull SpannableStringBuilder text, @NonNull String part, @NonNull Object span) {
        int from = text.length();
        text.append(part);
        text.setSpan(span, from, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Wears the font the terminals wear now, its axes included. */
    public void showTerminalFont() {
        TerminalFontLoader.Faces faces = TerminalFontLoader.load(TerminalFontConfig.load());
        setFontVariationSettings(null);
        setTypeface(faces.regular);
        String axes = faces.fontVariations.regular();
        if (axes != null) setFontVariationSettings(axes);
        setFontFeatureSettings(faces.ligaturePolicy == TerminalRenderer.LigaturePolicy.ALWAYS
            ? TerminalRenderer.withoutLigatures(faces.fontFeatures.regular())
            : faces.fontFeatures.regular());
    }

    /** Wears a font the terminals do not wear yet. */
    public void showFace(@NonNull Typeface face) {
        setFontVariationSettings(null);
        setFontFeatureSettings(null);
        setTypeface(face);
    }

    /** The terminal's text size in px, which no system font scale touches. */
    public void setTerminalSize(int px) {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
    }
}
