package com.termux.app.assistant.face;

import android.graphics.Canvas;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;

import com.termux.app.assistant.mood.MoodProjection;
import com.termux.app.controlbar.DockAssistantFace;

/**
 * The Assistant's face as the Dock's widget wears it. It moves only from one state to the next, and for a
 * moment when it is glad ({@link #cheer}); between those it is a still picture, and nothing asks for a frame.
 * Not a view and not a clock: who draws it says what time it is, and draws again while {@link #movingAt}.
 */
public final class DockFace implements DockAssistantFace {

    /** The moods as poses, each one plain from the others at the size of a button. */
    private enum Pose {
        /** Nothing to do: its eyes are shut. */
        REST(BotDirector.Bearing.CONTENT, 1f, 0f, .8f),
        /** At work: narrowed eyes, on what lies before it. */
        WORK(BotDirector.Bearing.WORK, 0f, 0f, 1.8f),
        /** It needs the user: wide eyes, at them. */
        ASK(BotDirector.Bearing.ASK, 0f, 0f, 0f),
        /** Done, and pleased. */
        DONE(BotDirector.Bearing.GLAD, 0f, 0f, .4f),
        /** It broke off: no smile. */
        SORRY(BotDirector.Bearing.CONCERN, 0f, 0f, 1f);

        private final float[] at = new float[POSE];

        Pose(BotDirector.Bearing bearing, float shut, float gazeX, float gazeY) {
            bearing.wear(at);
            // As small as a button brows run into the eyes under them.
            at[MoodProjection.BROW_INNER_RAISE] = 0f;
            at[MoodProjection.BROW_OUTER_RAISE] = 0f;
            at[MoodProjection.BROW_LOWER] = 0f;
            at[SHUT] = shut;
            at[GAZE_X] = gazeX;
            at[GAZE_Y] = gazeY;
        }

        @NonNull
        static float[] of(@NonNull Mood mood) {
            switch (mood) {
                case WORK: return WORK.at;
                case ASK: return ASK.at;
                case DONE: return DONE.at;
                case SORRY: return SORRY.at;
                default: return REST.at;
            }
        }
    }

    /** A pose: the muscles, how far the eyes are shut, and where they look, in cells. */
    private static final int SHUT = MoodProjection.MUSCLE_COUNT, GAZE_X = SHUT + 1, GAZE_Y = SHUT + 2, POSE = SHUT + 3;

    /** From one state to the next. */
    static final long EASE_MS = 620L;
    /** Glad: up to it, all of it, and back to what it does. */
    static final long CHEER_MS = 1_500L;
    private static final float CHEER_IN = .2f, CHEER_OUT = .66f;
    /** Its one hop, and the light that runs out over the head as it lands. */
    private static final float HOP_CELLS = 2.4f, HOP_ENDS = .42f, SHINE_FROM = .16f, SHINE_ENDS = .72f;
    /** The head and as far as it goes with a look, in cells; and the features alone. */
    private static final float ROOM = 30f, BARE_ROWS = 20f, BARE_COLS = 21f;
    /** How far under the middle of the raster the features' middle is, in cells. */
    private static final float BARE_DOWN = -.4f;
    private static final long NEVER = Long.MIN_VALUE;

    @NonNull private final SmallFacePainter painter;
    @NonNull private final FacePose pose = new FacePose();
    @NonNull private final BotRaster raster = new BotRaster();
    private final float[] from = new float[POSE], to = new float[POSE], now = new float[POSE];
    private final float[] muscles = new float[MoodProjection.MUSCLE_COUNT];
    private final float[] coverage = new float[BotRaster.CELLS], head = new float[BotRaster.CELLS];
    private long since = NEVER, cheers = NEVER;
    private int litFrom, litTo;
    /** The raster holds the pose at rest: it is not made again for a redraw. */
    private boolean kept;
    private float shineAt = -1f;
    @NonNull private Mood mood = Mood.REST;
    private float lookX, lookY;

    public DockFace(float density) {
        painter = new SmallFacePainter(density);
        System.arraycopy(Pose.of(mood), 0, to, 0, POSE);
        System.arraycopy(to, 0, from, 0, POSE);
    }

    @Override
    public void show(@NonNull Mood mood, float lookX, float lookY, int lit, long time, boolean still) {
        boolean same = mood == this.mood && lookX == this.lookX && lookY == this.lookY;
        if (same) {
            // Recoloured with the theme it does not move, nor start over.
            if (!movingAt(time)) litFrom = lit;
            litTo = lit;
            return;
        }
        poseAt(time);
        litFrom = litAt(time);
        System.arraycopy(now, 0, from, 0, POSE);
        this.mood = mood;
        this.lookX = lookX;
        this.lookY = lookY;
        System.arraycopy(Pose.of(mood), 0, to, 0, POSE);
        to[GAZE_X] += lookX;
        to[GAZE_Y] += lookY;
        litTo = lit;
        since = still ? NEVER : time;
        kept = false;
    }

    @Override
    public void cheer(long time, boolean still) {
        if (still) return;
        cheers = time;
        kept = false;
    }

    @Override
    public boolean movingAt(long time) {
        return runs(since, EASE_MS, time) || runs(cheers, CHEER_MS, time);
    }

    private static boolean runs(long from, long lasts, long time) {
        return from != NEVER && time >= from && time - from < lasts;
    }

    private static float ease(float t) {
        float k = Math.max(0f, Math.min(1f, t));
        return k * k * (3f - 2f * k);
    }

    private float along(long time) {
        return runs(since, EASE_MS, time) ? ease((time - since) / (float) EASE_MS) : 1f;
    }

    /** How glad it is, 0 to 1. */
    @VisibleForTesting
    float gladAt(long time) {
        if (!runs(cheers, CHEER_MS, time)) return 0f;
        float t = (time - cheers) / (float) CHEER_MS;
        return t < CHEER_IN ? ease(t / CHEER_IN) : t < CHEER_OUT ? 1f : 1f - ease((t - CHEER_OUT) / (1f - CHEER_OUT));
    }

    private int litAt(long time) {
        return ColorUtils.blendARGB(litFrom, litTo, along(time));
    }

    private void poseAt(long time) {
        float k = along(time), glad = gladAt(time);
        for (int i = 0; i < POSE; i++) {
            float here = from[i] + (to[i] - from[i]) * k;
            now[i] = here + (Pose.DONE.at[i] - here) * glad;
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas, float cx, float cy, float width, float height, boolean bare, int plain, long time) {
        float cell = bare ? Math.min(width / BARE_COLS, height / BARE_ROWS) : Math.min(width, height) / ROOM;
        if (cell <= 0f) return;
        boolean moving = movingAt(time);
        if (moving || !kept) {
            poseAt(time);
            System.arraycopy(now, 0, muscles, 0, muscles.length);
            pose.set(muscles, now[SHUT], now[GAZE_X], now[GAZE_Y], 0f, 0f);
            raster.render(pose, coverage);
            BotRaster.head(now[GAZE_X], now[GAZE_Y] - BotDirector.REST_GAZE_Y, head);
            kept = !moving;
        }
        float hop = 0f;
        shineAt = -1f;
        if (runs(cheers, CHEER_MS, time)) {
            float t = (time - cheers) / (float) CHEER_MS;
            if (t < HOP_ENDS) hop = HOP_CELLS * (float) Math.sin(Math.PI * t / HOP_ENDS);
            if (t > SHINE_FROM && t < SHINE_ENDS) shineAt = (t - SHINE_FROM) / (SHINE_ENDS - SHINE_FROM);
        }
        float y = cy - (hop - (bare ? BARE_DOWN : 0f)) * cell;
        painter.draw(canvas, cx, y, cell, coverage, bare ? null : head, 1f, bare ? 0f : now[GAZE_X] * .6f,
            bare ? 0f : (now[GAZE_Y] - BotDirector.REST_GAZE_Y) * .4f, false, shineAt < 0f ? null : this::shine, plain, litAt(time));
    }

    /** A soft ring of light, going out and fading as it goes. */
    private float shine(float cellsOut) {
        float off = (cellsOut - 15f * shineAt) / 1.7f;
        return (1f - shineAt) * (float) Math.exp(-off * off);
    }
}
