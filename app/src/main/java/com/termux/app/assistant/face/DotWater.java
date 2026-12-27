package com.termux.app.assistant.face;

import java.util.Arrays;
import java.util.Random;

/**
 * The sheet of dots while the terminal's window is in it. The dots lie in water: one slow stroke
 * through it, as if by a hand, carries the face to the window's corner, and the dots it leaves
 * behind settle on the window's outline; another stroke brings them all back. The water is a small
 * fluid solver (Stam's stable fluids), so every push curls round and returns; springs, loose while
 * it moves and firm afterwards, bring each dot to rest.
 *
 * <p>Dots are counted through: the face's cells first ({@link DotSheet#face}), then the rest. Where
 * they belong comes from outside at any time ({@link #setPlaces}), so the keyboard can move the
 * page while the water runs. Pure; pixels and seconds; {@link #step} allocates nothing.
 */
final class DotWater {

    static final float STEP_S = 1f / 60f;
    /** How long the water runs before everything stands still. */
    static final float OPEN_S = 4.6f, CLOSE_S = 4.8f;
    /** The window's height the strokes are drawn for, dp; a lower one gets a smaller hand. */
    private static final float DRAWN_FOR_DP = 286f;
    private static final float CELL_DP = 12f;
    private static final int PRESSURE_ROUNDS = 24;
    private static final float FADE = 1.1f;
    /** The dots begin to take their places on the outline here, a share of them each step. */
    private static final float CLAIM_FROM_S = 0.45f;
    private static final int CLAIM_STEPS = 10;
    /** The outline's dots stand this far apart, dp, in three rows, each fainter than the one inside it. */
    private static final float APART_DP = 6.1f;
    private static final float[] ROW_OUT_DP = {0f, 5.5f, 11f};
    private static final float[] ROW_RIM = {1f, .36f, .18f};
    /** The loose dots between the small face and its corner. */
    private static final int MIST = 150;
    /** The window's opening is worked out on this grid and drawn finer. */
    static final int MASK_COLS = 48, MASK_ROWS = 36, MASK_FINE = 3;
    static final int MASK_W = MASK_COLS * MASK_FINE, MASK_H = MASK_ROWS * MASK_FINE;

    final DotSheet sheet;
    final int count;
    private final float density;
    /** Where each dot is, and was a step before; how far it wears its window look, and did. */
    final float[] x, y, wasX, wasY, look, wasLook;
    private final float[] vx, vy, lookSpeed;
    /** Where each dot belongs on the sheet, and with the window open. */
    final float[] homeX, homeY;
    private final float[] openX, openY;
    /** The dots that belong off the page as it is now. */
    private final boolean[] outside;
    private final float width, height;
    /** The face's dots that go with it; the others stay and thin out like the sheet's. */
    final boolean[] goes;
    private final float[] hash;
    /** The dots under the window, and the place on its outline each one took (-1 none yet). */
    private final boolean[] under;
    private final short[] slotOf;
    /** Under the window with no place left on the outline: it melts into it. */
    final boolean[] melts;

    private final int slots;
    private final float[] slotShare, slotOut, slotX, slotY;
    /** How bright a slot is: on the outline {@code rim}, in the corner {@code mist} (0 for an outline slot). */
    private final float[] rim, mist;
    private final int rimSlots;
    private final int[] order;

    private final DotSheet.Place home = new DotSheet.Place(), corner = new DotSheet.Place();
    private final WindowShape window = new WindowShape();
    private boolean open, claimed;
    private int claimNext;
    private float t = CLOSE_S;

    private final int gw, gh;
    private final float cell;
    private float[] u, v, u2, v2;
    private final float[] p, div;
    private final float[] bez = new float[4];

    private final float[] thin = new float[MASK_COLS * MASK_ROWS], thin2 = new float[MASK_COLS * MASK_ROWS];
    private final float[] full = new float[MASK_COLS * MASK_ROWS];
    private boolean fullKnown;

    /** {@code outline}: how long the window's outline is at its largest, which sets how many dots go round it. */
    DotWater(DotSheet sheet, float width, float height, float outline, float density) {
        this.sheet = sheet;
        this.density = density;
        this.width = width;
        this.height = height;
        count = BotRaster.CELLS + sheet.rest.count;
        x = new float[count];
        y = new float[count];
        wasX = new float[count];
        wasY = new float[count];
        look = new float[count];
        wasLook = new float[count];
        vx = new float[count];
        vy = new float[count];
        lookSpeed = new float[count];
        homeX = new float[count];
        homeY = new float[count];
        openX = new float[count];
        openY = new float[count];
        hash = new float[count];
        goes = new boolean[count];
        outside = new boolean[count];
        under = new boolean[count];
        melts = new boolean[count];
        slotOf = new short[count];
        Arrays.fill(slotOf, (short) -1);
        // The same sheet always breaks up in the same way.
        Random rng = new Random(311);
        for (int i = 0; i < count; i++) {
            hash[i] = rng.nextFloat();
        }
        int row = Math.max(24, Math.round(outline / (APART_DP * density)));
        rimSlots = row;
        slots = 3 * row + MIST;
        slotShare = new float[slots];
        slotOut = new float[slots];
        slotX = new float[slots];
        slotY = new float[slots];
        rim = new float[slots];
        mist = new float[slots];
        for (int k = 0; k < 3; k++) {
            for (int i = 0; i < row; i++) {
                int s = k * row + i;
                slotShare[s] = (i + k / 2f) / row;
                slotOut[s] = (ROW_OUT_DP[k] + (k == 0 ? 0f : 2f * rng.nextFloat() - 1f)) * density;
                rim[s] = ROW_RIM[k];
            }
        }
        for (int s = 3 * row; s < slots; s++) {
            // Round the small face, thinner with the distance; its angle and distance stand in for a share.
            float far = (float) Math.pow(rng.nextFloat(), 1.5) * 44f;
            slotShare[s] = -2.5f + rng.nextFloat() * 3.2f;
            slotOut[s] = 34f + far;
            mist[s] = .8f - far / 60f;
        }
        order = order(rng);
        cell = CELL_DP * density;
        gw = (int) Math.ceil(width / cell) + 3;
        gh = (int) Math.ceil(height / cell) + 3;
        u = new float[gw * gh];
        v = new float[gw * gh];
        u2 = new float[gw * gh];
        v2 = new float[gw * gh];
        p = new float[gw * gh];
        div = new float[gw * gh];
    }

    /** The cells that can light up and the head's go with the face, and fewer and fewer of the rest: it has no edge of its own. */
    private boolean goesWithFace(int i, float gx, float gy) {
        boolean part = Math.abs(gx) < 11f && Math.abs(gy) < 10.5f || Math.hypot(gx / 13.5f, gy / 13f) < 1f;
        // Outside the window a dot that left would leave a hole.
        return part || window.distance(homeX[i], homeY[i]) < 0f && hash[i] > clamp((outFrom(gx, gy) - .5f) / .45f);
    }

    /** How far out in the face a cell is: 1 at its rim. */
    static float outFrom(float gx, float gy) {
        return (float) Math.hypot(gx / 16.5f, gy / 14.6f);
    }

    /** The outline first, evenly, so it is whole even where few dots are free; the rest mixed. */
    private int[] order(Random rng) {
        int[] all = new int[slots];
        for (int i = 0; i < slots; i++) all[i] = i;
        shuffle(all, 0, rimSlots, rng);
        shuffle(all, rimSlots, slots, rng);
        return all;
    }

    private static void shuffle(int[] a, int from, int to, Random rng) {
        for (int i = to - 1; i > from; i--) {
            int k = from + rng.nextInt(i - from + 1), keep = a[i];
            a[i] = a[k];
            a[k] = keep;
        }
    }

    /** Where the sheet, the window and the small face in its corner stand now. */
    void setPlaces(DotSheet.Place home, WindowShape window, DotSheet.Place corner) {
        this.home.set(home);
        this.corner.set(corner);
        this.window.set(window.x, window.y, window.w, window.h, window.r);
        fullKnown = false;
        float scale = corner.cell / (2.55f * density);
        for (int s = 0; s < slots; s++) {
            if (mist[s] > 0f) {
                float far = slotOut[s] * density * scale;
                slotX[s] = corner.cx + (float) Math.cos(slotShare[s]) * far;
                slotY[s] = corner.cy + (float) Math.sin(slotShare[s]) * far;
            } else {
                window.at(slotShare[s], slotOut[s], bez);
                slotX[s] = bez[0];
                slotY[s] = bez[1];
            }
        }
        for (int i = 0; i < count; i++) {
            boolean f = i < BotRaster.CELLS;
            DotSheet.Dots dots = f ? sheet.face : sheet.rest;
            int k = f ? i : i - BotRaster.CELLS;
            homeX[i] = dots.x(k, home);
            homeY[i] = dots.y(k, home);
            outside[i] = isOutside(homeX[i], homeY[i]);
            if (f && !open && !moving()) goes[i] = goesWithFace(i, dots.gx[k], dots.gy[k]);
            aim(i, k);
        }
    }

    /** Off the page and staying there, where no stroke is felt. One the outline has or wants still swims. */
    private boolean isLeftOut(int i) {
        return outside[i] && !goes[i] && slotOf[i] < 0 && !under[i] && isOutside(x[i], y[i]);
    }

    private boolean isOutside(float px, float py) {
        float m = 24f * density;
        return px < -m || py < -m || px > width + m || py > height + m;
    }

    /** Where dot {@code i} belongs with the window open. */
    private void aim(int i, int k) {
        if (goes[i]) {
            openX[i] = corner.cx + corner.cell * sheet.face.gx[k];
            openY[i] = corner.cy + corner.cell * sheet.face.gy[k];
        } else if (slotOf[i] >= 0) {
            openX[i] = slotX[slotOf[i]];
            openY[i] = slotY[slotOf[i]];
        } else {
            openX[i] = homeX[i];
            openY[i] = homeY[i];
            float d = window.distance(homeX[i], homeY[i]);
            if (d <= 0f) return;
            // The window makes room for itself: its neighbours stand back a little.
            float push = 15f * density * (float) Math.exp(-d / (30f * density));
            float dx = homeX[i] - window.coreX(homeX[i]), dy = homeY[i] - window.coreY(homeY[i]);
            float l = Math.max(1e-3f, (float) Math.sqrt(dx * dx + dy * dy));
            openX[i] += dx / l * push;
            openY[i] += dy / l * push;
        }
    }

    boolean isOpen() {
        return open;
    }

    /** Whether the water still runs. */
    boolean moving() {
        return t < (open ? OPEN_S : CLOSE_S);
    }


    /** All dots at rest on the sheet or, with {@code opened}, round the window. */
    void settle(boolean opened) {
        open = opened;
        t = opened ? OPEN_S : CLOSE_S;
        if (opened && !claimed) {
            for (int i = 0; i < count; i++) {
                x[i] = homeX[i];
                y[i] = homeY[i];
            }
            startClaim();
            claim(slots);
        }
        rest();
    }

    private void rest() {
        for (int i = 0; i < count; i++) {
            x[i] = wasX[i] = open ? openX[i] : homeX[i];
            y[i] = wasY[i] = open ? openY[i] : homeY[i];
            look[i] = wasLook[i] = open ? 1f : 0f;
            vx[i] = vy[i] = lookSpeed[i] = 0f;
        }
        Arrays.fill(u, 0f);
        Arrays.fill(v, 0f);
        Arrays.fill(p, 0f);
        if (!open) letGo();
    }

    private void letGo() {
        claimed = false;
        for (int i = 0; i < count; i++) {
            if (slotOf[i] < 0) continue;
            slotOf[i] = -1;
            // Its place on the outline is no longer where it goes.
            aim(i, i < BotRaster.CELLS ? i : i - BotRaster.CELLS);
        }
        Arrays.fill(melts, false);
        Arrays.fill(under, false);
    }

    /** The places moved while the dots were at rest: they go with them, with no water. */
    void follow() {
        if (!moving()) rest();
    }

    /** Opens the window or closes it, from wherever the dots are. */
    void begin(boolean opens) {
        if (!moving() && !open) rest();
        open = opens;
        t = 0f;
        if (opens) letGo();
    }

    private void startClaim() {
        for (int i = 0; i < count; i++) under[i] = !goes[i] && window.distance(homeX[i], homeY[i]) < 2f * density;
        claimNext = 0;
        claimed = true;
    }

    /** The next {@code n} places on the outline go to the dots the water has brought nearest. */
    private void claim(int n) {
        int to = Math.min(slots, claimNext + n);
        for (; claimNext < to; claimNext++) {
            int s = order[claimNext];
            if (mist[s] > 0f && window.distance(slotX[s], slotY[s]) > -5f * density) continue;
            int best = -1;
            float b = Float.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                if (!under[i]) continue;
                float dx = x[i] - slotX[s], dy = y[i] - slotY[s], c = dx * dx + dy * dy;
                if (c < b) {
                    b = c;
                    best = i;
                }
            }
            if (best < 0) break;
            take(best, s, false);
        }
        if (to < slots) return;
        // What is left over melts into the outline where it is.
        for (int i = 0; i < count; i++) {
            if (!under[i]) continue;
            int best = 0;
            float b = Float.MAX_VALUE;
            for (int s = 0; s < rimSlots; s++) {
                float dx = x[i] - slotX[s], dy = y[i] - slotY[s], c = dx * dx + dy * dy;
                if (c < b) {
                    b = c;
                    best = s;
                }
            }
            take(i, best, true);
        }
    }

    private void take(int dot, int slot, boolean melting) {
        under[dot] = false;
        slotOf[dot] = (short) slot;
        melts[dot] = melting;
        openX[dot] = slotX[slot];
        openY[dot] = slotY[slot];
    }

    /** A place's brightness on the outline, for a dot that has one; 0 for any other. */
    float rimOf(int dot) {
        return slotOf[dot] < 0 ? 0f : rim[slotOf[dot]];
    }

    float mistOf(int dot) {
        return slotOf[dot] < 0 ? 0f : mist[slotOf[dot]];
    }

    boolean hasSlot(int dot) {
        return slotOf[dot] >= 0;
    }

    /** How near dot {@code i}, at {@code (px, py)}, is to its place on the outline: 1 there. */
    float nearSlot(int i, float px, float py) {
        float dx = px - slotX[slotOf[i]], dy = py - slotY[slotOf[i]];
        return (float) Math.exp(-(dx * dx + dy * dy) / (900f * density * density));
    }

    /** Whether the open window stands over this place of the sheet. */
    boolean isUnderWindow(float px, float py) {
        return window.distance(px, py) <= 0f;
    }

    /** How fast dot {@code i} goes, 0 to 1. */
    float speed(int i) {
        return Math.min(1f, (float) Math.sqrt(vx[i] * vx[i] + vy[i] * vy[i]) / (260f * density));
    }

    /** One {@link #STEP_S}. At the end every dot stands exactly where it belongs. */
    void step() {
        if (!moving()) return;
        float q = t, dt = STEP_S;
        boolean back = !open;
        if (!back && q >= CLAIM_FROM_S) {
            if (!claimed) startClaim();
            if (claimNext < slots) claim((slots + CLAIM_STEPS - 1) / CLAIM_STEPS);
        }
        boolean placed = claimed && claimNext >= slots;
        stroke(q);
        flow(dt);
        for (int i = 0; i < count; i++) {
            if (isLeftOut(i)) {
                x[i] = wasX[i] = open ? openX[i] : homeX[i];
                y[i] = wasY[i] = open ? openY[i] : homeY[i];
                vx[i] = vy[i] = 0f;
                continue;
            }
            boolean face = goes[i], slot = slotOf[i] >= 0;
            float late = hash[i] * .22f;
            boolean home = back || !face && !placed;
            float gx = home ? homeX[i] : openX[i], gy = home ? homeY[i] : openY[i];
            // Loose while the water moves, then held more and more firmly.
            float s = back ? ease((q - .35f - late) / 1.5f) : face ? ease((q - .45f - late) / 1.25f)
                : slot || under[i] ? ease((q - .55f - late) / 1.15f) : .25f + .75f * ease((q - .4f) / 1.2f);
            float ks = (face ? 78f : slot ? 62f : 46f) * s, kd = 2f * (float) Math.sqrt(ks) + 9f * (1f - s);
            float wet = 1f - .75f * s, fu = tap(u, x[i], y[i]) * wet, fv = tap(v, x[i], y[i]) * wet;
            wasX[i] = x[i];
            wasY[i] = y[i];
            wasLook[i] = look[i];
            vx[i] += ((fu - vx[i]) * kd + (gx - x[i]) * ks) * dt;
            vy[i] += ((fv - vy[i]) * kd + (gy - y[i]) * ks) * dt;
            x[i] += vx[i] * dt;
            y[i] += vy[i] * dt;
            // A dot changes its look only once the water has taken it.
            float ox = x[i] - homeX[i], oy = y[i] - homeY[i];
            float goal = !back && (q > 1.4f || ox * ox + oy * oy > 100f * density * density) ? 1f : 0f;
            float w = back ? 4.6f : 5.2f, c = look[i] - goal, d = (lookSpeed[i] + w * c) * dt;
            float keep = 1f / (1f + w * dt + .48f * w * dt * w * dt);
            lookSpeed[i] = (lookSpeed[i] - w * d) * keep;
            look[i] = goal + (c + d) * keep;
        }
        t += dt;
        if (!moving()) rest();
    }

    /** The hand in the water: up through the face to the corner, or round the left and back to the middle. */
    private void stroke(float q) {
        float lasts = open ? 1.25f : 1.35f;
        if (q > lasts) return;
        float e = .012f;
        handAt(clamp((q - e) / lasts));
        float ax = bez[0], ay = bez[1];
        handAt(clamp((q + e) / lasts));
        float hx = (ax + bez[0]) / 2f, hy = (ay + bez[1]) / 2f;
        float hu = (bez[0] - ax) / (2f * e), hv = (bez[1] - ay) / (2f * e);
        float size = Math.max(.5f, Math.min(1f, window.h / (DRAWN_FOR_DP * density)));
        float r = (open ? 58f : 62f) * density * size, k = Math.min(1f, (open ? 15f : 13f) * STEP_S);
        for (int j = 0; j < gh; j++) {
            for (int i = 0; i < gw; i++) {
                float dx = (i - 1) * cell - hx, dy = (j - 1) * cell - hy, far = (dx * dx + dy * dy) / (r * r);
                if (far > 9f) continue;
                float w = (float) Math.exp(-far) * k;
                int n = i + j * gw;
                u[n] += (hu - u[n]) * w;
                v[n] += (hv - v[n]) * w;
            }
        }
    }

    private void handAt(float share) {
        float a = share * share * (3f - 2f * share), b = 1f - a;
        float x0, y0, x1, y1, x2, y2;
        if (open) {
            x0 = window.x + .21f * window.w;
            y0 = window.y + window.h + 20f * density;
            x1 = window.x + .28f * window.w;
            y1 = window.y + .39f * window.h;
            x2 = corner.cx + 4f * density;
            y2 = corner.cy + 2f * density;
        } else {
            x0 = corner.cx;
            y0 = corner.cy;
            x1 = window.x + .07f * window.w;
            y1 = window.y;
            x2 = home.cx + home.cell;
            y2 = home.cy + 6.6f * home.cell;
        }
        bez[0] = b * b * x0 + 2f * b * a * x1 + a * a * x2;
        bez[1] = b * b * y0 + 2f * b * a * y1 + a * a * y2;
    }

    /** The velocities at {@code (px, py)}. */
    private float tap(float[] field, float px, float py) {
        float i = Math.max(0f, Math.min(gw - 1.001f, px / cell + 1f));
        float j = Math.max(0f, Math.min(gh - 1.001f, py / cell + 1f));
        int a = (int) i, b = (int) j, n = a + b * gw;
        float f = i - a, g = j - b;
        return (field[n] * (1f - f) + field[n + 1] * f) * (1f - g)
            + (field[n + gw] * (1f - f) + field[n + gw + 1] * f) * g;
    }

    /** Takes every source and sink out of the water, then lets it carry itself on. */
    private void flow(float dt) {
        for (int j = 1; j < gh - 1; j++) {
            for (int i = 1; i < gw - 1; i++) {
                int n = i + j * gw;
                div[n] = .5f * (u[n + 1] - u[n - 1] + v[n + gw] - v[n - gw]);
            }
        }
        for (int k = 0; k < PRESSURE_ROUNDS; k++) {
            for (int j = 1; j < gh - 1; j++) {
                for (int i = 1; i < gw - 1; i++) {
                    int n = i + j * gw;
                    p[n] = (p[n - 1] + p[n + 1] + p[n - gw] + p[n + gw] - div[n]) * .25f;
                }
            }
        }
        for (int j = 1; j < gh - 1; j++) {
            for (int i = 1; i < gw - 1; i++) {
                int n = i + j * gw;
                u[n] -= .5f * (p[n + 1] - p[n - 1]);
                v[n] -= .5f * (p[n + gw] - p[n - gw]);
            }
        }
        float fade = (float) Math.exp(-dt * FADE);
        for (int j = 0; j < gh; j++) {
            for (int i = 0; i < gw; i++) {
                int n = i + j * gw;
                float px = (i - 1) * cell - u[n] * dt, py = (j - 1) * cell - v[n] * dt;
                u2[n] = tap(u, px, py) * fade;
                v2[n] = tap(v, px, py) * fade;
            }
        }
        float[] keep = u;
        u = u2;
        u2 = keep;
        keep = v;
        v = v2;
        v2 = keep;
    }

    /** How far the face has drawn together in the corner, 0 to 1. */
    float gathered() {
        float sum = 0f;
        int n = 0;
        for (int i = 0; i < BotRaster.CELLS; i++) {
            if (!goes[i] || outFrom(sheet.face.gx[i], sheet.face.gy[i]) >= .5f) continue;
            sum += look[i];
            n++;
        }
        return n == 0 ? 0f : clamp(sum / n);
    }

    /**
     * Writes how far the window shows, one alpha a point over {@link #MASK_W} by {@link #MASK_H}
     * points of it: what lies under the sheet shows where the dots have thinned out. Each spot is
     * measured against its own density at rest, for the sheet is thinner away from the face.
     */
    void mask(byte[] out) {
        if (!fullKnown) {
            count(homeX, homeY, full, false);
            fullKnown = true;
        }
        count(x, y, thin, true);
        float q = t;
        float starts = open ? ease((q - .15f) / .5f) : 1f - ease((q - .9f) / 1.3f);
        float whole = open ? ease((q - 1.3f) / 1f) : 1f - ease((q - .1f) / .8f);
        for (int n = 0; n < thin.length; n++) thin[n] = full[n] < 1e-3f ? 0f : thin[n] / full[n];
        // The soft density is drawn larger and cut at one level: a clean, rounded edge.
        float level = .1f + .28f * starts, show = Math.min(1f, 2f * starts);
        for (int j = 0; j < MASK_H; j++) {
            float py = Math.max(0f, Math.min(MASK_ROWS - 1.001f, (j + .5f) / MASK_FINE - .5f));
            int b = (int) py;
            float g = py - b;
            for (int i = 0; i < MASK_W; i++) {
                float px = Math.max(0f, Math.min(MASK_COLS - 1.001f, (i + .5f) / MASK_FINE - .5f));
                int a = (int) px, n = a + b * MASK_COLS;
                float f = px - a;
                float d = (thin[n] * (1f - f) + thin[n + 1] * f) * (1f - g)
                    + (thin[n + MASK_COLS] * (1f - f) + thin[n + MASK_COLS + 1] * f) * g;
                float e = 1f - clamp((d - level) / .16f);
                out[i + j * MASK_W] = (byte) Math.round(255f * Math.max(whole, show * e * e * (3f - 2f * e)));
            }
        }
    }

    /** The dots on each spot of the window, smoothed. */
    private void count(float[] atX, float[] atY, float[] to, boolean now) {
        Arrays.fill(to, 0f);
        float cw = window.w / MASK_COLS, ch = window.h / MASK_ROWS;
        for (int d = 0; d < count; d++) {
            if (now && melts[d] && look[d] > .6f) continue;
            float px = (atX[d] - window.x) / cw - .5f, py = (atY[d] - window.y) / ch - .5f;
            if (px < -1f || py < -1f || px >= MASK_COLS || py >= MASK_ROWS) continue;
            int i = (int) Math.floor(px), j = (int) Math.floor(py);
            float f = px - i, g = py - j, w = now && goes[d] ? 1f - .8f * look[d] : 1f;
            put(to, i, j, w * (1f - f) * (1f - g));
            put(to, i + 1, j, w * f * (1f - g));
            put(to, i, j + 1, w * (1f - f) * g);
            put(to, i + 1, j + 1, w * f * g);
        }
        for (int k = 0; k < 3; k++) {
            for (int j = 0; j < MASK_ROWS; j++) {
                for (int i = 0; i < MASK_COLS; i++) {
                    float sum = 0f;
                    int n = 0;
                    for (int b = Math.max(0, j - 1); b <= Math.min(MASK_ROWS - 1, j + 1); b++) {
                        for (int a = Math.max(0, i - 1); a <= Math.min(MASK_COLS - 1, i + 1); a++) {
                            sum += to[a + b * MASK_COLS];
                            n++;
                        }
                    }
                    thin2[i + j * MASK_COLS] = sum / n;
                }
            }
            System.arraycopy(thin2, 0, to, 0, to.length);
        }
    }

    private static void put(float[] to, int i, int j, float w) {
        if (i >= 0 && j >= 0 && i < MASK_COLS && j < MASK_ROWS) to[i + j * MASK_COLS] += w;
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }

    /** From 0 to 1 with no speed at either end. */
    static float ease(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }
}
