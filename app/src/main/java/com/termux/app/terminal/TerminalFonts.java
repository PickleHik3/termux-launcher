package com.termux.app.terminal;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.shared.logger.Logger;
import com.termux.view.TerminalView;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** The configured terminal faces on the terminal views of one activity. */
final class TerminalFonts {

    interface Host {
        /** The font config was read; it holds more than fonts. */
        void onFontConfig(@NonNull TerminalFontConfig.Result config);

        void showFontErrors(@NonNull String text);
    }

    private static final String LOG_TAG = "TerminalFonts";

    @NonNull private final Context mContext;
    @NonNull private final Host mHost;
    @NonNull private String mLastErrors = "";
    /** The resolved faces, so a new pane does not re-read and re-scan the font config. */
    private final TerminalFontMemo mMemo = new TerminalFontMemo();
    /** The faces each pane wears, so that a pane is handed a font only when it changed. */
    private final Map<TerminalView, TerminalFontLoader.Faces> mWorn = new WeakHashMap<>();

    TerminalFonts(@NonNull Context context, @NonNull Host host) {
        mContext = context;
        mHost = host;
    }

    /**
     * Apply the configured faces to every pane that has a renderer and wears others. A new font
     * makes a pane a new renderer, and this runs on every change of pane.
     *
     * @param reload load the faces afresh, for a config edit or a return from Settings
     */
    void apply(@NonNull List<TerminalView> views, boolean reload) {
        try {
            TerminalFontMemo.Entry loaded = reload ? mMemo.reload() : mMemo.current();
            TerminalFontConfig.Result config = loaded.config;
            TerminalFontLoader.Faces faces = loaded.faces;
            reportFontErrors(faces.errors);
            for (TerminalView v : views) {
                if (v.isFontInitialized() && mWorn.get(v) != faces) wear(v, faces);
            }
            // kitty.conf's cursor_trail* directives are read from the same file, at the same time.
            mHost.onFontConfig(config);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Error in apply()", e);
        }
    }

    /** Apply the configured terminal font (nerd-font typeface) to a single pane view. */
    void apply(@Nullable TerminalView view) {
        if (view == null || !view.isFontInitialized())
            return;
        try {
            TerminalFontLoader.Faces faces = mMemo.current().faces;
            for (String error : faces.errors) Logger.logError(LOG_TAG, "Font config: " + error);
            wear(view, faces);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Error in apply(view)", e);
        }
    }

    private void wear(@NonNull TerminalView view,
                      @NonNull TerminalFontLoader.Faces faces) {
        view.setTypeface(faces.regular, faces.bold, faces.italic, faces.boldItalic,
            faces.symbolMaps, faces.ligaturePolicy, faces.fontFeatures,
            faces.fontVariations, faces.fontMetricsAdjustments,
            faces.boxDrawingPolicy, fallbackTypefaces(faces), faces.symbolExpansion);
        mWorn.put(view, faces);
    }

    /**
     * The {@code fallback_font} chain in config order, as the renderer's array form. The app's own
     * symbols face comes last, so a prompt's icons show in a font that has none.
     */
    private android.graphics.Typeface[] fallbackTypefaces(@NonNull TerminalFontLoader.Faces faces) {
        java.util.List<android.graphics.Typeface> chain = new java.util.ArrayList<>(faces.fallbackFonts);
        android.graphics.Typeface symbols =
            com.termux.shared.termux.font.NerdFontSpans.typeface(mContext);
        if (symbols != null) chain.add(symbols);
        return chain.toArray(new android.graphics.Typeface[0]);
    }

    private void reportFontErrors(@NonNull java.util.List<String> errors) {
        String summary = android.text.TextUtils.join("\n", errors);
        if (summary.equals(mLastErrors)) return;
        mLastErrors = summary;
        if (errors.isEmpty()) return;
        for (String error : errors) Logger.logError(LOG_TAG, "Font config: " + error);
        mHost.showFontErrors(mContext.getResources().getQuantityString(
            R.plurals.terminal_font_config_errors, errors.size(), errors.size()));
    }
}
