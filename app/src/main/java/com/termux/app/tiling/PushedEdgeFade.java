package com.termux.app.tiling;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;

import androidx.annotation.NonNull;

/**
 * Dissolves a pushed pane's cut sides ({@link PushedEdge}): over each cut side it takes the pane
 * away towards the edge, to clear at the edge and whole at the side's reach, so the wallpaper shows
 * through. It erases what the frame drew, so the frame draws into a layer of its visible part and
 * calls this before closing it ({@code PaneFrame.draw}). One gradient, built once, serves every side
 * and reach through the canvas's transform, so a draw allocates nothing. Main thread only.
 */
public final class PushedEdgeFade {

    private final Paint mErase = new Paint();

    public PushedEdgeFade() {
        int n = PushedEdge.KEEP.length;
        int[] colours = new int[n];
        float[] at = new float[n];
        for (int i = 0; i < n; i++) {
            colours[i] = Color.argb(Math.round(255f * (1f - PushedEdge.KEEP[i])), 0, 0, 0);
            at[i] = PushedEdge.AT[i];
        }
        // Along x from 0 (the edge, all taken) to 1 (the reach, nothing taken); scaled per side.
        mErase.setShader(new LinearGradient(0f, 0f, 1f, 0f, colours, at, Shader.TileMode.CLAMP));
        mErase.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
    }

    /**
     * Takes the cut sides of the visible part {@code left..right} x {@code top..bottom} (the frame's
     * clip, in the canvas's coordinates) away over each side's reach ({@code reaches}, px, in
     * {@link PushedEdge#cuts} order). Nothing for a side with no reach.
     */
    public void erase(@NonNull Canvas canvas, @NonNull float[] reaches,
                      float left, float top, float right, float bottom) {
        float width = right - left;
        float height = bottom - top;
        if (!(width > 0f) || !(height > 0f)) return;
        for (int i = 0; i < 4; i++) {
            float reach = reaches[i];
            if (!(reach > 0f)) continue;
            int save = canvas.save();
            // Turn the canvas so x runs from the cut edge inwards and y along it, from 0 to span.
            float span;
            switch (i) {
                case 0: // left
                    canvas.translate(left, top);
                    span = height;
                    break;
                case 1: // top: x down, y leftwards
                    canvas.translate(right, top);
                    canvas.rotate(90f);
                    span = width;
                    break;
                case 2: // right: x leftwards
                    canvas.translate(right, top);
                    canvas.scale(-1f, 1f);
                    span = height;
                    break;
                default: // bottom: x up, y rightwards
                    canvas.translate(left, bottom);
                    canvas.rotate(-90f);
                    span = width;
                    break;
            }
            canvas.scale(reach, 1f);
            canvas.drawRect(0f, 0f, 1f, span, mErase);
            canvas.restoreToCount(save);
        }
    }
}
