package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.chrome.RetroVeilPainter;
import com.termux.app.terminal.PaneRetroStyle;

/**
 * A CRT's lines and tint, or the TFT's cells, over the AI page's glass, its dots and its face, and under every
 * word, which stays flat. It stays recorded while the face moves.
 */
final class SheetLinesView extends View {

    private final RetroVeilPainter painter = new RetroVeilPainter();
    private PaneRetroStyle style = PaneRetroStyle.NONE;
    private float amount;

    SheetLinesView(@NonNull Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setLook(@NonNull PaneRetroStyle style, float amount) {
        this.style = style;
        this.amount = amount;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (style == PaneRetroStyle.NONE) return;
        painter.draw(canvas, 0f, 0f, getWidth(), getHeight(), style, getResources().getDisplayMetrics().density, amount, 1f);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
