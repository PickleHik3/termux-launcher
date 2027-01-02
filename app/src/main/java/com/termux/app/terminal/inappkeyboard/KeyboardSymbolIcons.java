package com.termux.app.terminal.inappkeyboard;

import android.content.Context;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.terminal.io.ExtraKeyActionLabels;
import com.termux.shared.termux.extrakeys.ExtraKeyIcons;

import java.util.HashMap;

import juloo.keyboard2.KeyValue;
import juloo.keyboard2.SymbolIcons;

/**
 * The in-app keyboard's key symbols that draw as Roundline icons, the same drawings the extra-keys
 * bar wears. One table per source of a label: the bundled key font's code points, and the code
 * points that are not in it (the paste picture, the bar's own icon code points). A symbol with no
 * Roundline drawing yet is simply not listed, and the keyboard keeps drawing it from its font:
 * adding one is one line in the matching table.
 *
 * <p>Accent and combining marks (E050+, E150+, E200+) are never listed.
 */
public final class KeyboardSymbolIcons implements SymbolIcons {

    /** Key-font code points ({@code KeyValue.FLAG_KEY_FONT}) and the drawable that replaces each. */
    static final int[][] KEY_FONT_ICONS = {
        {0xE00E, R.drawable.ic_rl_enter},
        {0xE011, R.drawable.ic_rl_backspace},
        {0xE010, R.drawable.ic_rl_delete_forward},
        {0xE00F, R.drawable.ic_rl_tab},
        {0xE00D, R.drawable.ic_rl_space},
        {0xE005, R.drawable.ic_rl_arrow_up},
        {0xE006, R.drawable.ic_rl_arrow_right},
        {0xE007, R.drawable.ic_rl_arrow_down},
        {0xE008, R.drawable.ic_rl_arrow_left},
        {0xE002, R.drawable.ic_rl_page_up},
        {0xE003, R.drawable.ic_rl_page_down},
        {0xE00B, R.drawable.ic_rl_key_home},
        {0xE00C, R.drawable.ic_rl_key_end},
        {0xE032, R.drawable.ic_rl_paste},
        {0xE036, R.drawable.ic_rl_undo},
        {0xE015, R.drawable.ic_rl_mic},
        {0xE038, R.drawable.ic_rl_assistant},
        {0xE004, R.drawable.ic_rl_settings},
        {0xE009, R.drawable.ic_rl_keyboard},
        {0xE013, R.drawable.ic_rl_switch_layout},
        {0xE014, R.drawable.ic_rl_switch_layout},
        {0xE001, R.drawable.ic_rl_emoji},
        {0xE012, R.drawable.ic_rl_caps_lock},
        {0xE016, R.drawable.ic_rl_compose},
        {0xE01A, R.drawable.ic_rl_compose},
        {0xE017, R.drawable.ic_rl_clipboard},
        {0xE01B, R.drawable.ic_rl_delete_word_back},
        {0xE01C, R.drawable.ic_rl_delete_word_forward},
        {0xE030, R.drawable.ic_rl_copy},
        {0xE031, R.drawable.ic_rl_cut},
        {0xE033, R.drawable.ic_rl_select_all},
        {0xE037, R.drawable.ic_rl_redo},
    };

    /**
     * Other code points: the paste picture (distinct from plain paste) and the launcher's window
     * and session marks the layouts ship as Nerd glyphs.
     */
    static final int[][] OTHER_ICONS = {
        {0xF02E9, R.drawable.ic_rl_image},
        {0xF0733, R.drawable.ic_rl_window_previous},
        {0xF0736, R.drawable.ic_rl_window_next},
        {0xF0739, R.drawable.ic_rl_session_previous},
        {0xF0730, R.drawable.ic_rl_session_next},
        // The Trmx key's cap (KeyValue.TRMX_KEY_SYMBOL): Trmx's glyph.
        {0xF0633, R.drawable.ic_trmx_key},
    };

    /**
     * Tool keys the keyboard's own layouts ship with a Nerd glyph the bar's {@code ExtraKeyIcons}
     * table does not know: {tool id, code point, icon}. The bar's table answers for the rest.
     */
    static final Object[][] SHIPPED_TOOL_GLYPHS = {
        {"app.command_palette", 0xF13B1, ExtraKeyIcons.COMMAND},
    };

    private final Context mContext;
    private final HashMap<String, HashMap<String, String>> mToolLabels = new HashMap<>();

    public KeyboardSymbolIcons(@NonNull Context context) {
        Context app = context.getApplicationContext();
        // The app's theme: the Dock's glyphs fill with theme colours (colorOnSurfaceVariant), which
        // the bare application context cannot resolve on a device. The keyboard tints every icon.
        mContext = new android.view.ContextThemeWrapper(app != null ? app : context,
            com.termux.R.style.Theme_TermuxApp_DayNight_NoActionBar);
    }

    /**
     * The Dock's glyphs that tool keys wear, by their stand-in code point ({@link #DOCK_GLYPH_BASE}
     * plus the index here): a key set from edit mode's key card looks like the Dock tile picked.
     */
    private static final java.util.ArrayList<Integer> DOCK_GLYPHS = new java.util.ArrayList<>();
    /**
     * The stand-in code points: a block of plane 16's private use area clear of the bar's own
     * icons (ExtraKeyIcons, from U+10FF00), which no font here draws.
     */
    static final int DOCK_GLYPH_BASE = 0x10E000;
    static final int DOCK_GLYPH_END = 0x10F000;

    /** The stand-in label for the Dock glyph {@code res}. */
    @NonNull
    static String dockGlyphLabel(int res) {
        synchronized (DOCK_GLYPHS) {
            int index = DOCK_GLYPHS.indexOf(res);
            if (index < 0) {
                DOCK_GLYPHS.add(res);
                index = DOCK_GLYPHS.size() - 1;
            }
            return new String(Character.toChars(DOCK_GLYPH_BASE + index));
        }
    }

    /** The drawable resource for a one-code-point label, or 0 when the font keeps it. */
    static int drawableFor(int codePoint, boolean keyFont) {
        if (!keyFont && codePoint >= DOCK_GLYPH_BASE && codePoint < DOCK_GLYPH_END) {
            synchronized (DOCK_GLYPHS) {
                int index = codePoint - DOCK_GLYPH_BASE;
                return index < DOCK_GLYPHS.size() ? DOCK_GLYPHS.get(index) : 0;
            }
        }
        for (int[] row : keyFont ? KEY_FONT_ICONS : OTHER_ICONS) {
            if (row[0] == codePoint) return row[1];
        }
        if (keyFont) return 0;
        for (int[] row : ExtraKeyActionLabels.ICON_DRAWABLES) {
            if (row[0] == codePoint && codePoint != ExtraKeyIcons.PAGE_SWITCHER) return row[1];
        }
        return 0;
    }

    @Nullable
    @Override
    public Drawable iconFor(@NonNull String label, boolean keyFont) {
        if (label.isEmpty() || label.codePointCount(0, label.length()) != 1) return null;
        int res = drawableFor(label.codePointAt(0), keyFont);
        if (res == 0) return null;
        try {
            return mContext.getDrawable(res);
        } catch (RuntimeException e) {
            return null;
        }
    }

    @NonNull
    @Override
    public String toolLabel(@NonNull String toolId, @NonNull String symbol) {
        HashMap<String, String> bySymbol = mToolLabels.get(toolId);
        if (bySymbol == null) {
            bySymbol = new HashMap<>();
            mToolLabels.put(toolId, bySymbol);
        }
        String label = bySymbol.get(symbol);
        if (label == null) {
            label = resolveTool(toolId, symbol);
            bySymbol.put(symbol, label);
        }
        return label;
    }

    /** The tool's icon label (a code point {@link #drawableFor} knows), else the symbol itself. */
    @NonNull
    static String resolveTool(@NonNull String toolId, @NonNull String symbol) {
        // A tool key with no glyph of its own (the key card writes none) wears its Dock glyph.
        if (KeyValue.LAUNCHER_TOOL_DEFAULT_SYMBOL.equals(symbol)) {
            int dock = com.termux.app.controlbar.ControlBar.toolGlyphRes(
                DockAct.action(KeyEdits.dockAction(toolId)));
            if (dock != 0) return dockGlyphLabel(dock);
        }
        String effective = ExtraKeyIcons.effectiveDisplay("tool:" + toolId, symbol);
        if (effective != null && !effective.equals(symbol)) return effective;
        if (symbol.codePointCount(0, symbol.length()) == 1) {
            int codePoint = symbol.codePointAt(0);
            for (Object[] row : SHIPPED_TOOL_GLYPHS) {
                if (row[0].equals(toolId) && (Integer) row[1] == codePoint) {
                    return ExtraKeyIcons.string((Integer) row[2]);
                }
            }
        }
        return symbol;
    }
}
