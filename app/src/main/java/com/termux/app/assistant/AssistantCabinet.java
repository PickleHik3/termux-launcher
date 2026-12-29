package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.chrome.PageEffect;
import com.termux.app.chrome.RetroCaseSkin;

/**
 * The charcoal frame a CRT's screen stands in on the Assistant's page, the one a pane has
 * ({@link RetroCaseSkin#drawCabinet}): in the margin the chat keeps clear, over the sheet and under every word. It
 * ends where the page does while that rides the keyboard, drawn again and never laid out for it.
 */
final class AssistantCabinet extends View {

    private final RetroCaseSkin.Cabinet shape = new RetroCaseSkin.Cabinet();
    @NonNull private PageEffect effect = PageEffect.NONE;
    private float radiusPx;
    private int cutPx;

    AssistantCabinet(@NonNull Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(GONE);
    }

    void wear(@NonNull PageEffect effect, float radiusPx) {
        boolean framed = effect.skin != null && effect.worn != null && effect.worn.frame != null;
        AssistantUi.setVisible(this, framed);
        if (this.radiusPx == radiusPx && this.effect.equals(effect)) return;
        this.effect = effect;
        this.radiusPx = radiusPx;
        invalidate();
    }

    void setCutPx(int cutPx) {
        if (this.cutPx == cutPx) return;
        this.cutPx = cutPx;
        if (getVisibility() == VISIBLE) invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (effect.skin != null) effect.skin.drawCabinet(canvas, shape, getWidth(), getHeight() - cutPx, radiusPx);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
