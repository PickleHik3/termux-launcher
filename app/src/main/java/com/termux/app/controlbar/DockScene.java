package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * What a Dock button does, as a small moving picture of windows and panes: the cue on the button
 * itself and the picture in its hint draw the same one ({@link DockScenePainter}). Pure: a scene is
 * poses at times, and {@link Film#at} the pose between two of them. The last pose is the scene's
 * still picture, the one shown where nothing may move, so each says what the button does by itself.
 *
 * <p>Lengths are in windows: a window stands from 0 to 1 both ways, the next one on its right from
 * {@link #NEXT}. Scenes hold sample panes only, never what is on screen.
 */
enum DockScene {
    /** Fit panes on: a dragged border makes the pane beside it narrower, inside the window. */
    FIT_ON {
        @Override void shoot(@NonNull Film film) {
            dragBorder(film, 1f);
        }
    },
    /** Fit panes off: the pane beside it keeps its width and slides past the window's side. */
    FIT_OFF {
        @Override void shoot(@NonNull Film film) {
            dragBorder(film, 1f + DRAG);
        }
    },
    /** A new pane takes the right half of the pane in front. */
    JOIN_BESIDE {
        @Override void shoot(@NonNull Film film) {
            film.start(onePane());
            film.hold(0.2f);
            film.to(0.75f, film.next().pane(0, 0f, 0f, 0.5f, 1f, 1f, 0f).pane(1, 0.5f, 0f, 1f, 1f, 1f, 1f));
            film.start().pane(1, 1f, 0f, 1f, 1f, 1f, 1f);
        }
    },
    /** A new pane takes the lower half of the pane in front. */
    JOIN_BELOW {
        @Override void shoot(@NonNull Film film) {
            film.start(onePane());
            film.hold(0.2f);
            film.to(0.75f, film.next().pane(0, 0f, 0f, 1f, 0.5f, 1f, 0f).pane(1, 0f, 0.5f, 1f, 1f, 1f, 1f));
            film.start().pane(1, 0f, 1f, 1f, 1f, 1f, 1f);
        }
    },
    /** A new pane opens a window of its own, right of the one in front. */
    NEW_WINDOW {
        @Override void shoot(@NonNull Film film) {
            film.start(onePane().pane(1, NEXT + 0.4f, 0f, NEXT + 1.4f, 1f, 0f, 1f).window(1, NEXT + 0.4f, 0f));
            film.hold(0.2f);
            film.to(0.75f, film.next().camera(BETWEEN, PAIR).pane(0, 0f, 0f, 1f, 1f, 1f, 0f)
                .pane(1, NEXT, 0f, NEXT + 1f, 1f, 1f, 1f).window(1, NEXT, 1f));
        }
    },
    /** Navigation mode: the windows pull back, and a drag goes from one to the next. */
    NAVIGATION {
        @Override void shoot(@NonNull Film film) {
            film.start(new Pose().camera(0.5f, 0.92f).pane(0, 0f, 0f, 1f, 1f, 1f, 1f)
                .pane(1, NEXT, 0f, NEXT + 1f, 1f, 0f, 0f).pane(2, 2f * NEXT, 0f, 2f * NEXT + 1f, 1f, 0f, 0f)
                .finger(1.15f, 0.62f, 0f));
            film.hold(0.08f);
            film.to(0.38f, film.next().camera(0.5f, ROW).pane(1, NEXT, 0f, NEXT + 1f, 1f, 1f, 0f)
                .pane(2, 2f * NEXT, 0f, 2f * NEXT + 1f, 1f, 1f, 0f));
            film.to(0.46f, film.next().finger(1.15f, 0.62f, 1f));
            // The finger holds its place on the row: both go left under it.
            film.drag(0.82f, film.next().camera(0.5f + NEXT, ROW).pane(0, 0f, 0f, 1f, 1f, 1f, 0f)
                .pane(1, NEXT, 0f, NEXT + 1f, 1f, 1f, 1f));
        }
    },
    /** Trackpad mode: the pointer crosses panes that stay where they are. */
    TRACKPAD {
        @Override void shoot(@NonNull Film film) {
            film.start(twoPanes().pointer(0.16f, 0.66f, 0f));
            film.to(0.14f, film.next().pointer(0.16f, 0.66f, 1f));
            film.drag(0.5f, film.next().pointer(0.46f, 0.24f, 1f));
            film.drag(0.86f, film.next().pointer(0.7f, 0.46f, 1f));
        }
    },
    /** Float: the pane lifts off, and the one beside it takes the room. */
    FLOAT(1) {
        @Override void shoot(@NonNull Film film) {
            film.start(twoPanes().pane(0, 0f, 0f, 0.5f, 1f, 1f, 0f).pane(1, 0.5f, 0f, 1f, 1f, 1f, 1f));
            film.hold(0.2f);
            film.to(0.75f, film.next().pane(0, 0f, 0f, 1f, 1f, 1f, 0f).pane(1, 0.36f, 0.24f, 0.88f, 0.8f, 1f, 1f));
        }
    },
    /** Pop out: the pane floats and stands over the next window too. */
    POP_OUT(2) {
        @Override void shoot(@NonNull Film film) {
            film.start(twoPanes().window(1, NEXT, 0f).pane(2, 0.5f, 0f, 1f, 1f, 1f, 1f).pane(1, NEXT, 0f, NEXT + 1f, 1f, 0f, 0f)
                .pane(3, NEXT + 0.36f, 0.24f, NEXT + 0.88f, 0.8f, 0f, 1f).pane(0, 0f, 0f, 0.5f, 1f, 1f, 0f));
            film.hold(0.12f);
            film.to(0.48f, film.next().pane(0, 0f, 0f, 1f, 1f, 1f, 0f).pane(2, 0.36f, 0.24f, 0.88f, 0.8f, 1f, 1f));
            film.to(0.88f, film.next().camera(BETWEEN, PAIR).window(1, NEXT, 1f)
                .pane(1, NEXT, 0f, NEXT + 1f, 1f, 1f, 0f).pane(3, NEXT + 0.36f, 0.24f, NEXT + 0.88f, 0.8f, 1f, 1f));
        }
    },
    /** Maximise: the pane fills the window over the Dock. */
    MAXIMISE {
        @Override void shoot(@NonNull Film film) {
            film.start(overDock());
            film.hold(0.2f);
            film.to(0.75f, film.next().pane(0, 0f, 0f, 0f, OVER_DOCK, 1f, 0f).pane(1, 0f, 0f, 1f, OVER_DOCK, 1f, 1f));
        }
    },
    /** Full screen: the pane fills the screen and the Dock goes. */
    FULL_SCREEN {
        @Override void shoot(@NonNull Film film) {
            film.start(overDock());
            film.hold(0.2f);
            film.to(0.75f, film.next().pane(0, 0f, 0f, 0f, 1f, 1f, 0f).pane(1, 0f, 0f, 1f, 1f, 1f, 1f)
                .pane(2, 0.25f, 1f, 0.75f, 1.12f, 0f, 0f));
        }
    },
    /** A button that types a line: a sample line grows after a sample prompt. */
    TYPES {
        @Override void shoot(@NonNull Film film) {
            film.start(new Pose().camera(0.5f, WHOLE).window(0, 0f, 1f).pane(0, 0.1f, 0.16f, 0.2f, 0.32f, 1f, 0f)
                .pane(1, 0.23f, 0.16f, 0.27f, 0.32f, 1f, 1f));
            film.hold(0.15f);
            film.drag(0.8f, film.next().pane(1, 0.23f, 0.16f, 0.78f, 0.32f, 1f, 1f));
        }
    },
    /** A button that presses keys in turn: three sample keys, one after the other. */
    PRESSES {
        @Override void shoot(@NonNull Film film) {
            film.start(keys(-1));
            film.to(0.2f, keys(0));
            film.hold(0.34f);
            film.to(0.46f, keys(1));
            film.hold(0.6f);
            film.to(0.72f, keys(2));
        }
    },
    /** A button that opens an app: a sample tile grows to fill the screen. */
    OPENS_APP {
        @Override void shoot(@NonNull Film film) {
            film.start(new Pose().camera(0.5f, WHOLE).window(0, 0f, 1f).pane(0, 0.42f, 0.74f, 0.58f, 0.98f, 1f, 1f));
            film.hold(0.2f);
            film.to(0.75f, film.next().pane(0, 0f, 0f, 1f, 1f, 1f, 1f));
        }
    };

    /** Where the window on the right starts, and the middle of the two. */
    static final float NEXT = 1.1f;
    private static final float BETWEEN = (NEXT + 1f) / 2f;
    /** How much of the picture's width a window takes: alone, one of two, and one of a row. */
    private static final float WHOLE = 0.78f;
    private static final float PAIR = 0.44f;
    private static final float ROW = 0.54f;
    /** How far the border is dragged. */
    private static final float DRAG = 0.2f;
    /** The panes' foot over a sample Dock. */
    private static final float OVER_DOCK = 0.8f;

    /** The first pane that floats: the panes before it are cut clear of it; -1 for none. */
    final int raisedFrom;

    DockScene() {
        this(-1);
    }

    DockScene(int raisedFrom) {
        this.raisedFrom = raisedFrom;
    }

    abstract void shoot(@NonNull Film film);

    /** The scene's poses, made for one showing: who shows it drops them with it. */
    @NonNull
    Film film() {
        Film film = new Film();
        shoot(film);
        return film;
    }

    private static void dragBorder(@NonNull Film film, float neighbourEnds) {
        film.start(twoPanes().camera(0.55f, 0.74f).finger(0.5f, 0.5f, 0f));
        film.to(0.16f, film.next().finger(0.5f, 0.5f, 1f));
        film.drag(0.74f, film.next().finger(0.5f + DRAG, 0.5f, 1f).pane(0, 0f, 0f, 0.5f + DRAG, 1f, 1f, 1f)
            .pane(1, 0.5f + DRAG, 0f, neighbourEnds, 1f, 1f, 0f));
        film.to(0.88f, film.next().finger(0.5f + DRAG, 0.5f, 0f));
    }

    /** One window holding one pane, the pane in front. */
    @NonNull
    private static Pose onePane() {
        return new Pose().camera(0.5f, WHOLE).window(0, 0f, 1f).pane(0, 0f, 0f, 1f, 1f, 1f, 1f);
    }

    /** One window holding two panes side by side, the left one in front. */
    @NonNull
    private static Pose twoPanes() {
        return onePane().pane(0, 0f, 0f, 0.5f, 1f, 1f, 1f).pane(1, 0.5f, 0f, 1f, 1f, 1f, 0f);
    }

    /** A screen: two panes, the right one in front, over a Dock. */
    @NonNull
    private static Pose overDock() {
        return new Pose().camera(0.5f, WHOLE).window(0, 0f, 1f).pane(0, 0f, 0f, 0.5f, OVER_DOCK, 1f, 0f)
            .pane(1, 0.5f, 0f, 1f, OVER_DOCK, 1f, 1f).pane(2, 0.25f, 0.83f, 0.75f, 0.97f, 1f, 0f);
    }

    /** Three keys, the first {@code pressed} + 1 of them pressed. */
    @NonNull
    private static Pose keys(int pressed) {
        Pose pose = new Pose().camera(0.5f, WHOLE);
        for (int i = 0; i < 3; i++) {
            float left = 0.02f + i * 0.33f;
            pose.pane(i, left, 0.26f, left + 0.3f, 0.74f, 1f, i <= pressed ? 1f : 0f);
        }
        return pose;
    }

    /** Where everything in the picture stands at one moment. */
    static final class Pose {
        static final int WINDOWS = 2;
        static final int PANES = 4;
        private static final int CAMERA = 0;
        private static final int WINDOW = 2;
        private static final int PANE = WINDOW + 2 * WINDOWS;
        private static final int FINGER = PANE + 6 * PANES;
        private static final int POINTER = FINGER + 3;
        private static final int SIZE = POINTER + 3;

        @NonNull private final float[] v = new float[SIZE];

        /** The picture's middle stands at {@code x}, and a window takes {@code scale} of its width. */
        @NonNull
        Pose camera(float x, float scale) {
            v[CAMERA] = x;
            v[CAMERA + 1] = scale;
            return this;
        }

        @NonNull
        Pose window(int i, float x, float alpha) {
            v[WINDOW + 2 * i] = x;
            v[WINDOW + 2 * i + 1] = alpha;
            return this;
        }

        /** {@code lit} 1 for the pane in front. */
        @NonNull
        Pose pane(int i, float left, float top, float right, float bottom, float alpha, float lit) {
            int at = PANE + 6 * i;
            v[at] = left;
            v[at + 1] = top;
            v[at + 2] = right;
            v[at + 3] = bottom;
            v[at + 4] = alpha;
            v[at + 5] = lit;
            return this;
        }

        @NonNull
        Pose finger(float x, float y, float alpha) {
            return mark(FINGER, x, y, alpha);
        }

        @NonNull
        Pose pointer(float x, float y, float alpha) {
            return mark(POINTER, x, y, alpha);
        }

        @NonNull
        private Pose mark(int at, float x, float y, float alpha) {
            v[at] = x;
            v[at + 1] = y;
            v[at + 2] = alpha;
            return this;
        }

        float cameraX() { return v[CAMERA]; }
        float scale() { return v[CAMERA + 1]; }
        float windowX(int i) { return v[WINDOW + 2 * i]; }
        float windowAlpha(int i) { return v[WINDOW + 2 * i + 1]; }
        float left(int i) { return v[PANE + 6 * i]; }
        float top(int i) { return v[PANE + 6 * i + 1]; }
        float right(int i) { return v[PANE + 6 * i + 2]; }
        float bottom(int i) { return v[PANE + 6 * i + 3]; }
        float paneAlpha(int i) { return v[PANE + 6 * i + 4]; }
        float lit(int i) { return v[PANE + 6 * i + 5]; }
        float fingerX() { return v[FINGER]; }
        float fingerY() { return v[FINGER + 1]; }
        float fingerAlpha() { return v[FINGER + 2]; }
        float pointerX() { return v[POINTER]; }
        float pointerY() { return v[POINTER + 1]; }
        float pointerAlpha() { return v[POINTER + 2]; }

        /** {@code share} of the way from {@code from} to {@code to}. */
        private void between(@NonNull Pose from, @NonNull Pose to, float share) {
            for (int i = 0; i < SIZE; i++) v[i] = from.v[i] + (to.v[i] - from.v[i]) * share;
        }
    }

    /** A scene's poses, each reached at its own time, 0 to 1. */
    static final class Film {
        @NonNull private final List<Pose> mPoses = new ArrayList<>();
        @NonNull private final List<Float> mTimes = new ArrayList<>();
        @NonNull private final List<Boolean> mDrags = new ArrayList<>();

        private void add(float time, @NonNull Pose pose, boolean drag) {
            mPoses.add(pose);
            mTimes.add(time);
            mDrags.add(drag);
        }

        void start(@NonNull Pose pose) {
            add(0f, pose, false);
        }

        /** The first pose, to say where a pane that is not there yet grows from. */
        @NonNull
        Pose start() {
            return mPoses.get(0);
        }

        /** A copy of the last pose, for the next one to change. */
        @NonNull
        Pose next() {
            Pose last = mPoses.get(mPoses.size() - 1);
            Pose copy = new Pose();
            copy.between(last, last, 0f);
            return copy;
        }

        void hold(float until) {
            add(until, mPoses.get(mPoses.size() - 1), false);
        }

        /** What the launcher moves: quick off, settling into place. */
        void to(float time, @NonNull Pose pose) {
            add(time, pose, false);
        }

        /** What a finger moves: eased at both ends. */
        void drag(float time, @NonNull Pose pose) {
            add(time, pose, true);
        }

        /** The pose at {@code t} (0 the start, 1 the end) into {@code out}. */
        void at(float t, @NonNull Pose out) {
            int last = mPoses.size() - 1;
            int i = 1;
            while (i <= last && mTimes.get(i) <= t) i++;
            if (i > last) {
                Pose end = mPoses.get(last);
                out.between(end, end, 0f);
                return;
            }
            float from = mTimes.get(i - 1);
            float share = Math.max(0f, (t - from) / (mTimes.get(i) - from));
            float left = 1f - share;
            out.between(mPoses.get(i - 1), mPoses.get(i),
                mDrags.get(i) ? share * share * (3f - 2f * share) : 1f - left * left * left);
        }
    }
}
