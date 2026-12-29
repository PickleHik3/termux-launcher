package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.chrome.RetroVeilPainter;
import com.termux.app.terminal.PaneRetroStyle;

/**
 * A CRT's lines and tint, or the TFT's cells, over the AI page's glass, its dots and its face, and under every
 * word, which stays flat. It stays recorded while the face moves. The window in the sheet is left out: the terminal
 * there draws its own.
 */
final class SheetLinesView extends View {

    private final RetroVeilPainter painter = new RetroVeilPainter();
    private final Path hole = new Path();
    private PaneRetroStyle style = PaneRetroStyle.NONE;
    private float amount;
    /** How far the window has opened, and where it is. */
    private float open;
    private float x, y, w, h, r;

    SheetLinesView(@NonNull Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setLook(@NonNull PaneRetroStyle style, float amount) {
        this.style = style;
        this.amount = amount;
        invalidate();
    }

    /** The window is open by {@code open}, 0 to 1, at {@code at}. */
    void setWindow(@NonNull WindowShape at, float open) {
        if (open == this.open && (open == 0f || x == at.x && y == at.y && w == at.w && h == at.h && r == at.r)) return;
        this.open = open;
        x = at.x;
        y = at.y;
        w = at.w;
        h = at.h;
        r = at.r;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (style == PaneRetroStyle.NONE) return;
        float density = getResources().getDisplayMetrics().density;
        if (open <= 0f) {
            painter.draw(canvas, 0f, 0f, getWidth(), getHeight(), style, density, amount, 1f);
            return;
        }
        hole.rewind();
        hole.addRoundRect(x, y, x + w, y + h, r, r, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipOutPath(hole);
        painter.draw(canvas, 0f, 0f, getWidth(), getHeight(), style, density, amount, 1f);
        canvas.restoreToCount(save);
        if (open >= 1f) return;
        save = canvas.save();
        canvas.clipPath(hole);
        painter.draw(canvas, x, y, x + w, y + h, style, density, amount, 1f - open);
        canvas.restoreToCount(save);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
