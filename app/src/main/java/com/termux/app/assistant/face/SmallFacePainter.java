package com.termux.app.assistant.face;

import android.graphics.Canvas;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Draws the face with its dots close together: in a card ({@link SmallFaceView}) and on the Dock ({@link DockFace}). */
final class SmallFacePainter {
    private static final float HEAD_ALPHA = .34f;

    private final DotBatch batch;
    private final float density;

    SmallFacePainter(float density) {
        this.density = density;
        batch = new DotBatch(density);
    }

    /** The shine that runs over the head from its middle: how much of it a dot this far out has, 0 to 1. */
    interface Shine {
        float at(float cellsOut);
    }

    /**
     * The face around ({@code cx}, {@code cy}), {@code cell} px from dot to dot, its head turned to
     * ({@code headX}, {@code headY}). {@code sheet}: with the faint dots round the head; {@code head} null: the
     * features alone, and {@code headShare} how much of it.
     */
    void draw(@NonNull Canvas canvas, float cx, float cy, float cell, @Nullable float[] coverage, @Nullable float[] head,
              float headShare, float headX, float headY, boolean sheet, @Nullable Shine shine, int plain, int accent) {
        batch.start((shine == null ? 2 : 3) * BotRaster.CELLS);
        // The head turns a little after the eyes, and leans with the turn.
        float turn = headX * .011f;
        for (int c = 0; c < BotRaster.CELLS; c++) {
            float gx = c % BotRaster.COLS + .5f - BotRaster.COLS / 2f;
            float gy = c / BotRaster.COLS + .5f - BotRaster.ROWS / 2f;
            float x = cx + cell * (gx + .35f * headX - gy * turn);
            float y = cy + cell * (gy + .43f * headY + gx * turn);
            float v = coverage == null ? 0f : coverage[c];
            if (v > BotView.LIT_MIN) {
                float radius = BotView.LIT_RADIUS * cell * (.95f + .55f * v);
                batch.add(x, y, BotView.GLOW_RADIUS * radius, BotView.GLOW_ALPHA * v, true);
                batch.add(x, y, radius, .3f + .7f * v, true);
                continue;
            }
            float h = head == null ? 0f : headShare * head[c];
            float out = sheet ? sheetAlpha(gx, gy) : 0f;
            addUnlit(batch, x, y, DotSheetView.mix(.3f * density, DotSheetView.headRadius(cell), h),
                DotSheetView.mix(out, HEAD_ALPHA, h), h);
            float shines = shine == null || h == 0f ? 0f : h * shine.at((float) Math.sqrt(gx * gx + gy * gy));
            if (shines > 0f) batch.add(x, y, BotView.LIT_RADIUS * cell, .75f * shines, true);
        }
        batch.draw(canvas, plain, accent);
    }

    /** An unlit dot, {@code head} part of the head: in the two colours laid over each other. */
    private static void addUnlit(DotBatch to, float x, float y, float radius, float alpha, float head) {
        float accent = DotSheetView.headTint(head) * alpha;
        to.add(x, y, radius, (alpha - accent) / (1f - accent), false);
        if (accent > 0f) to.add(x, y, radius, accent, true);
    }

    /** The alpha of a dot of the sheet it brings along: it thins out towards the rim. */
    private static float sheetAlpha(float gx, float gy) {
        float t = Math.max(0f, Math.min(1f, ((float) Math.hypot(gx / 16.5f, gy / 14.6f) - .3f) / .72f));
        return .24f * (1f - t * t * t * (t * (t * 6f - 15f) + 10f));
    }
}
