package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;
import com.termux.app.fonts.TerminalSampleView;
import com.termux.app.fragments.settings.SliderPreference;

/** The terminal's text size over a sample of it at that size, so a search lands on both. */
@Keep
public final class TerminalSizePreference extends SliderPreference {

    private int mSizePx;
    @Nullable private TerminalSampleView mSample;

    public TerminalSizePreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.preference_terminal_size);
    }

    /** Resizes the sample in place: no rebind, so a finger on the slider keeps its hold. */
    void showSize(int px) {
        mSizePx = px;
        if (mSample != null) mSample.setTerminalSize(px);
    }

    /** The terminal's font may have changed. */
    void refreshFont() {
        if (mSample != null) mSample.showTerminalFont();
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View view = holder.findViewById(R.id.terminal_sample);
        mSample = view instanceof TerminalSampleView ? (TerminalSampleView) view : null;
        if (mSample == null) return;
        mSample.showTerminalFont();
        if (mSizePx > 0) mSample.setTerminalSize(mSizePx);
    }
}
